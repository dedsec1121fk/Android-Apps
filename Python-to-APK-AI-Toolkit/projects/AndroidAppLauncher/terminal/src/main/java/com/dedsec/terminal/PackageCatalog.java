package com.dedsec.terminal;

import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Build;
import android.system.Os;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;

/** Commands are symlinks to Android-installed APK libraries. Never run package maintainer scripts. */
final class PackageCatalog {
    private final TerminalActivity activity;
    private final File nativeDir;
    private final String[] apiCommands;
    private final SharedPreferences prefs;
    private final SortedMap<String,JSONObject> tools=new TreeMap<>();
    private final Set<String> disabled=new HashSet<>();
    private File prefix;
    private volatile boolean ready;
    private static final Set<String> required=new HashSet<>(Arrays.asList("bash","dash","coreutils","termux-api","python"));
    static final class Problem extends Exception {
        Problem(String message){super(message);}
    }

    PackageCatalog(TerminalActivity a,String[] apiCommands){
        this.apiCommands=apiCommands.clone();
        activity=a;
        nativeDir=new File(a.getApplicationInfo().nativeLibraryDir);
        prefs=a.getSharedPreferences("terminal_packages",0);
    }
    boolean bundled(){return new File(nativeDir,"libdst_bash.so").isFile();}
    private String t(String en,String el){return activity.t(en,el);}
    private static String text(InputStream in)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] chunk=new byte[8192];
        for(int n;(n=in.read(chunk))!=-1;)out.write(chunk,0,n);
        return new String(out.toByteArray(),StandardCharsets.UTF_8);
    }
    private static File inside(File root,String path)throws IOException{
        File file=new File(root,path);
        if(!file.getCanonicalPath().startsWith(root.getCanonicalPath()+File.separator))
            throw new IOException("Invalid catalog path");
        return file;
    }
    private static void extract(InputStream stream,File dir)throws IOException{
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(stream,65536))){
            byte[] buf=new byte[32768];
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                if(e.isDirectory())continue;
                File dest=inside(dir,e.getName());
                Files.createDirectories(dest.getParentFile().toPath());
                try(FileOutputStream file=new FileOutputStream(dest)){
                    for(int n;(n=zip.read(buf))!=-1;)file.write(buf,0,n);
                }
            }
        }
    }
    private void link(File file,String library)throws Exception{
        if(!library.matches("lib(?:dst_[a-z0-9]+|dedsecpty)\\.so"))throw new IOException("Invalid binary name");
        File target=new File(nativeDir,library);
        if(!target.isFile())throw new IOException("APK missing "+library);
        Os.symlink(target.toString(),file.toString());
    }
    private void commands(String name,boolean enable)throws Exception{
        if(name.equals("termux-api"))return;
        JSONObject map=tools.get(name).getJSONObject("commands");
        File bin=inside(prefix,"bin");
        for(Iterator<String> it=map.keys();it.hasNext();){
            String cmd=it.next();
            if(cmd.contains("/")||cmd.equals(".")||cmd.equals(".."))throw new IOException("Invalid command");
            File dest=new File(bin,cmd);
            if(Files.isSymbolicLink(dest.toPath())){
                if(enable&&Files.readSymbolicLink(dest.toPath()).toString().equals(new File(nativeDir,map.getString(cmd)).toString()))continue;
                Files.delete(dest.toPath());
            }
            if(enable)link(dest,map.getString(cmd));
        }
    }
    private static void remove(File dir){
        if(!Files.isSymbolicLink(dir.toPath())&&dir.isDirectory()){
            File[] files=dir.listFiles();
            if(files!=null)for(File f:files)remove(f);
        }
        dir.delete();
    }
    // Keep a permanent interpreter path for pip entry points and downloaded scripts.
    // Replace the link only after the new APK runtime is completely staged.
    private static File bind(File parent,String name,String destination)throws Exception{
        File active=new File(parent,name);
        if(Files.isSymbolicLink(active.toPath())&&Files.readSymbolicLink(active.toPath()).toString().equals(destination))
            return active;
        File tmp=new File(parent,".link-"+UUID.randomUUID());
        try{
            Os.symlink(destination,tmp.toString());
            Os.rename(tmp.toString(),active.toString());
        }finally{tmp.delete();}
        return active;
    }
    private void prepare()throws Exception{
        synchronized(PackageCatalog.class){prepareLocked();}
    }
    private void prepareLocked()throws Exception{
        String abi=null;
        for(String candidate:Build.SUPPORTED_ABIS){
            if(candidate.contains("64")!=android.os.Process.is64Bit())continue;
            if(Arrays.asList(activity.getAssets().list("packages")).contains(candidate+".json")){abi=candidate;break;}
        }
        if(abi==null)throw new IOException("No package index for this Android ABI");
        JSONObject index;
        try(InputStream in=activity.getAssets().open("packages/"+abi+".json")){
            index=new JSONObject(text(in));
        }
        JSONObject catalog=index.getJSONObject("packages");
        for(Iterator<String> it=catalog.keys();it.hasNext();){
            String name=it.next();
            tools.put(name,catalog.getJSONObject(name));
        }
        tools.put("termux-api",new JSONObject().put("version","built-in").put("description",
            t("DedSec Android API subset. Run dedsec-api to list commands.","Υποσύνολο του Android API. Δες τις εντολές με dedsec-api.")));
        disabled.clear();
        disabled.addAll(prefs.getStringSet("disabled",Collections.emptySet()));
        disabled.removeAll(required);
        File parent=new File(activity.getFilesDir(),"terminal-packages");
        Files.createDirectories(parent.toPath());
        String stamp=abi+"/"+nativeDir+"/"+activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).lastUpdateTime;
        String old=prefs.getString("directory","");
        if(old.matches("runtime-[0-9]+")&&stamp.equals(prefs.getString("stamp",""))){
            File existing=inside(parent,old);
            if(new File(existing,"bin/bash").isFile()&&new File(existing,"share/dedsec/sources.json").isFile()){
                bind(parent,"usr",existing.getName());
                prefix=existing;
                return;
            }
        }
        prefix=Files.createTempDirectory(parent.toPath(),"runtime-").toFile();
        try{
            extract(activity.getAssets().open("packages/common.zip"),prefix);
            extract(activity.getAssets().open("packages/"+abi+".zip"),prefix);
            JSONObject files=index.getJSONObject("files");
            for(Iterator<String> it=files.keys();it.hasNext();){
                String path=it.next();
                File out=inside(prefix,path);
                Files.createDirectories(out.getParentFile().toPath());
                link(out,files.getString(path));
            }
            File bin=new File(prefix,"bin");
            Files.createDirectories(bin.toPath());
            for(String cmd:new String[]{"pkg","apt","apt-get","apt-cache","dpkg","dpkg-query"})link(new File(bin,cmd),"libdedsecpty.so");
            for(String cmd:apiCommands)link(new File(bin,cmd),"libdedsecpty.so");
            for(String tool:tools.keySet())if(!disabled.contains(tool))commands(tool,true);
            bind(parent,"usr",prefix.getName());
        }catch(Exception e){remove(prefix);throw e;}
        if(!prefs.edit().putString("directory",prefix.getName()).putString("stamp",stamp).commit())
            throw new IOException("Package state");
        // Scripts installed by 0.12 may contain the first runtime's absolute path.
        // Leave that one name as an alias, without editing any user scripts.
        String legacy=prefs.getString("legacyRuntime",null);
        if(legacy==null){
            legacy=old.matches("runtime-[0-9]+")?old:"";
            prefs.edit().putString("legacyRuntime",legacy).apply();
        }
        File[] children=parent.listFiles();
        if(children!=null)for(File f:children){
            if(f.equals(prefix)||!f.getName().matches("runtime-[0-9]+"))continue;
            if(f.getName().equals(legacy)){
                if(!Files.isSymbolicLink(f.toPath()))remove(f);
                bind(parent,legacy,"usr");
            }else remove(f);
        }
    }

    synchronized void configure(Map<String,String> env)throws Exception{
        if(!bundled())return;
        if(!ready){prepare();ready=true;}
        if(!new File(prefix,"bin/python").isFile())commands("python",true);
        environment(activity,prefix,env);
    }
    static void environment(android.content.Context activity,File prefix,Map<String,String> env){
        File stable=new File(prefix.getParentFile(),"usr");
        String root=stable.isDirectory()?stable.toString():prefix.toString();
        String pythonUser=new File(activity.getFilesDir(),"python-user").toString();
        String repo=new File(activity.getFilesDir(),"repository").toString();
        String active=repo+"/current";
        env.put("DEDSEC_REPOSITORY",repo);
        env.put("TERMUX_APP__DATA_DIR",activity.getDataDir().toString());
        env.put("TERMUX_APP__LEGACY_DATA_DIR",activity.getDataDir().toString());
        env.put("TERMUX__PREFIX",root);
        if(env.get("HOME")!=null){
            env.put("TERMUX__HOME",env.get("HOME"));
            env.put("XDG_CONFIG_HOME",env.get("HOME")+"/.config");
            env.put("XDG_CACHE_HOME",env.get("HOME")+"/.cache");
            env.put("XDG_DATA_HOME",env.get("HOME")+"/.local/share");
        }
        env.put("TERMUX_VERSION","0.15");
        // Official Termux compatibility library, scoped to the shell process tree only.
        env.put("DEDSEC_SHELL_RUNTIME",root+"/lib/libtermux-exec.so");
        String ca=root+"/etc/tls/cert.pem";
        env.put("PREFIX",root);
        env.put("TERMUX_APP__PACKAGE_NAME",activity.getPackageName());
        env.put("TERMUX_APP__APP_VERSION_NAME","0.15");
        env.put("SHELL",root+"/bin/bash");
        env.put("DEDSEC_BASH",root+"/bin/bash");
        env.put("PATH",root+"/bin:"+active+"/bin:"+pythonUser+"/bin:"+env.get("PATH"));
        env.put("LD_LIBRARY_PATH",root+"/lib:"+active+"/lib");
        env.put("XDG_DATA_DIRS",active+"/share:"+root+"/share");
        env.put("NODE_PATH",active+"/lib/node_modules");
        env.put("NODE_EXTRA_CA_CERTS",ca);
        env.put("TERMINFO",root+"/share/terminfo");
        env.put("LANG","C.UTF-8");
        env.put("HISTFILE","/dev/null");
        env.put("PYTHONHOME",root);
        // Keep site-packages tied to the bundled interpreter's ABI across upgrades.
        File[] versions=new File(prefix,"lib").listFiles(f->f.isDirectory()&&f.getName().matches("python3\\.[0-9]+"));
        if(versions!=null&&versions.length==1)
            env.put("PYTHONPATH",active+"/lib/"+versions[0].getName()+"/site-packages");
        env.put("PKG_CONFIG_PATH",active+"/lib/pkgconfig:"+active+"/share/pkgconfig:"+root+"/lib/pkgconfig");
        env.put("CMAKE_PREFIX_PATH",active+":"+root);
        env.put("MANPATH",active+"/share/man:"+root+"/share/man");
        env.put("C_INCLUDE_PATH",active+"/include:"+root+"/include");
        env.put("CPLUS_INCLUDE_PATH",active+"/include:"+root+"/include");
        env.put("LIBRARY_PATH",active+"/lib:"+root+"/lib");
        env.put("PYTHONUSERBASE",pythonUser);
        env.put("PIP_USER","1");
        env.put("PIP_DISABLE_PIP_VERSION_CHECK","1");
        env.put("PIP_CERT",ca);
        env.put("SSL_CERT_FILE",ca);
        env.put("CURL_CA_BUNDLE",ca);
        env.put("REQUESTS_CA_BUNDLE",ca);
        env.put("GIT_SSL_CAINFO",ca);
        env.put("GIT_EXEC_PATH",root+"/libexec/git-core");
        env.put("GIT_TEMPLATE_DIR",root+"/share/git-core/templates");
        env.put("MAGIC",root+"/share/misc/magic.mgc");
        env.put("TMUX_TMPDIR",activity.getCacheDir().toString());
        env.put("EDITOR","nano");
    }

    private String resolve(String name)throws JSONException,Problem{
        if(tools.containsKey(name))return name;
        for(Map.Entry<String,JSONObject> e:tools.entrySet()){
            JSONObject cmds=e.getValue().optJSONObject("commands");
            if(cmds!=null&&cmds.has(name))return e.getKey();
        }
        throw new Problem(t("Outside the offline catalog","Εκτός τοπικού καταλόγου")+" · "+name);
    }
    private String status(String name){
        return name+" "+tools.get(name).optString("version")+" "+
            (disabled.contains(name)?t("[available]","[διαθέσιμο]"):t("[installed]","[εγκατεστημένο]"));
    }
    private String usage(){
        return t("Bundled tools update with the APK. For Termux Main use pkg update and pkg install NAME.",
                 "Τα ενσωματωμένα πακέτα ενημερώνονται με το APK. Για το Termux Main δώσε pkg update και pkg install ΟΝΟΜΑ.")+
            "\npkg list-all | list-installed | search TEXT | show PKG | install PKG... | uninstall PKG...\n"+
            "pip install --only-binary=:all: PACKAGE\n"+t("Sources","Πηγές")+" · $PREFIX/share/dedsec/sources.json";
    }
    synchronized String run(List<String> values)throws Exception{
        if(!ready)throw new Problem(t("Package catalog is starting","Εκκίνηση καταλόγου"));
        List<String> args=new ArrayList<>(values);
        args.removeAll(Arrays.asList("-y","--yes","-q","--no-install-recommends"));
        String op=args.isEmpty()?"help":args.remove(0);
        if(op.equals("help")||op.equals("--help"))return usage();
        if(op.equals("update")||op.equals("upgrade")){
            if(!args.isEmpty())throw new Problem(usage());
            return t("Offline catalog only. Install a newer signed APK to update.",
                     "Τοπικός κατάλογος. Ενημέρωση με νεότερο υπογεγραμμένο APK.");
        }
        if(op.equals("list")||op.equals("list-all")||op.equals("list-installed")||op.equals("search")){
            boolean installed=op.equals("list-installed")||args.remove("--installed");
            String query=String.join(" ",args).toLowerCase(Locale.ROOT);
            List<String> out=new ArrayList<>();
            for(String name:tools.keySet()){
                if(installed&&disabled.contains(name))continue;
                JSONObject row=tools.get(name);
                if((name+" "+row.optString("description")+" "+row.optString("commands")).toLowerCase(Locale.ROOT).contains(query))
                    out.add(status(name));
            }
            return String.join("\n",out);
        }
        if(args.isEmpty())throw new Problem(usage());
        Set<String> names=new LinkedHashSet<>();
        for(String arg:args)names.add(resolve(arg));
        if(op.equals("show")||op.equals("info")||op.equals("files")){
            List<String> result=new ArrayList<>();
            for(String name:names){
                JSONObject pkg=tools.get(name);
                JSONObject commands=pkg.optJSONObject("commands");
                List<String> titles=new ArrayList<>();
                if(commands!=null)commands.keys().forEachRemaining(titles::add);
                else if(name.equals("termux-api"))Collections.addAll(titles,apiCommands);
                Collections.sort(titles);
                result.add(status(name)+"\n"+pkg.optString("description")+"\n"+String.join(" ",titles));
            }
            return String.join("\n",result);
        }
        boolean install=op.equals("install")||op.equals("reinstall");
        if(!install&&!op.equals("remove")&&!op.equals("uninstall"))throw new Problem(usage());
        if(!install&&!Collections.disjoint(names,required))
            throw new Problem(t("Required by Terminal","Απαιτείται από το Terminal"));
        if(install&&names.contains("python-pip"))names.add("python");
        if(!install&&names.contains("python"))names.add("python-pip");
        Set<String> before=new HashSet<>(disabled);
        try{
            for(String name:names){
                commands(name,install);
                if(install)disabled.remove(name);else disabled.add(name);
            }
            if(!prefs.edit().putStringSet("disabled",new HashSet<>(disabled)).commit())throw new IOException();
        }catch(Exception e){
            disabled.clear();disabled.addAll(before);
            for(String name:names)commands(name,!before.contains(name));
            throw e;
        }
        List<String> result=new ArrayList<>();
        for(String name:names)result.add(status(name));
        return String.join("\n",result);
    }
    void show(){
        if(!ready){activity.report(t("Packages are starting","Εκκίνηση πακέτων"));return;}
        List<String> names=new ArrayList<>(tools.keySet());
        String[] rows=new String[names.size()];
        synchronized(this){for(int i=0;i<rows.length;i++)rows[i]=status(names.get(i));}
        new AlertDialog.Builder(activity).setTitle(t("Offline packages","Τοπικά πακέτα"))
            .setItems(rows,(d,i)->detail(names.get(i)))
            .setNeutralButton("Termux Main",(d,w)->online())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void online(){
        String[] commands={"pkg update","pkg search ","pkg install ","pkg show ","pkg list-installed","pkg upgrade","pkg remove ",
            "pkg install --dry-run ","pkg list-upgradable","pkg check","pkg reinstall "};
        String[] choices={t("Update package list","Ενημέρωση καταλόγου"),t("Search","Αναζήτηση"),
            t("Install","Εγκατάσταση"),t("Details","Πληροφορίες"),t("Installed packages","Εγκατεστημένα πακέτα"),
            t("Upgrade downloaded packages","Αναβάθμιση ληφθέντων πακέτων"),t("Remove","Αφαίρεση"),
            t("Preview installation","Προεπισκόπηση εγκατάστασης"),t("Available upgrades","Διαθέσιμες αναβαθμίσεις"),
            t("Check installed files","Έλεγχος εγκατεστημένων αρχείων"),t("Reinstall","Επανεγκατάσταση")};
        new AlertDialog.Builder(activity).setTitle("Termux Main").setItems(choices,(d,i)->activity.preparePackageCommand(commands[i]))
            .setNeutralButton(t("Help","Βοήθεια"),(d,w)->activity.report(usage()+"\n"+
                t("Complete the command and press Send. Downloaded tools appear in $DEDSEC_REPOSITORY/current/bin.",
                  "Συμπλήρωσε την εντολή και πάτησε Αποστολή. Νέα εργαλεία στο $DEDSEC_REPOSITORY/current/bin.")))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void detail(String name){
        try{
            String info=run(Arrays.asList("show",name));
            boolean install=disabled.contains(name);
            AlertDialog.Builder dialog=new AlertDialog.Builder(activity).setTitle(name).setMessage(info)
                .setNegativeButton(android.R.string.cancel,null);
            if(!required.contains(name))dialog.setPositiveButton(install?t("Install","Εγκατάσταση"):t("Remove","Αφαίρεση"),(d,w)->
                new Thread(()->{
                    try{String result=run(Arrays.asList(install?"install":"remove",name));
                        activity.runOnUiThread(()->activity.report(result));}
                    catch(Exception failure){activity.runOnUiThread(()->activity.report(t("Package change failed","Αποτυχία αλλαγής πακέτου")));}
                },"terminal-package").start());
            dialog.show();
        }catch(Exception failure){activity.report(failure.toString());}
    }
}
