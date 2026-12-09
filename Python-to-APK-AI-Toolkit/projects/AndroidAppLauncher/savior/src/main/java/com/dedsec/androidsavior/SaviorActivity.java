package com.dedsec.androidsavior;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

public final class SaviorActivity extends Activity {
    private static final int PICK=101, SAVE=102, OPEN=103, DEST=104;
    private static final long LIMIT=16L*1024*1024*1024;
    private final ArrayList<Uri> sources=new ArrayList<>();
    private TextView status; private CheckBox apps,root;
    private Uri restoreUri; private volatile boolean busy;
    private boolean el;
    private String t(String en,String gr){return el?gr:en;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        el="el".equals(getSharedPreferences("ui",MODE_PRIVATE).getString("language",Locale.getDefault().getLanguage()));
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,28,24,24);l.setBackgroundColor(0xff14111d);
        ScrollView scroll=new ScrollView(this);scroll.addView(l);setContentView(scroll);
        TextView title=new TextView(this);title.setText("Android Savior");title.setTextColor(0xffc99ef1);title.setTextSize(26);l.addView(title);
        status=new TextView(this);status.setTextColor(-1);status.setText(t("Portable file and APK backup. Archives are not encrypted; never include password exports, keys or tokens.","Φορητά αντίγραφα αρχείων και APK. Τα ZIP δεν είναι κρυπτογραφημένα· μην προσθέτεις κωδικούς, κλειδιά ή διακριτικά."));l.addView(status);
        button(l,t("Select files","Επιλογή αρχείων"),()->pick(PICK,"*/*",true));
        apps=new CheckBox(this);apps.setTextColor(-1);apps.setText(t("Include visible user-installed APKs (including splits)","Συμπερίληψη ορατών APK χρήστη (και split)"));l.addView(apps);
        root=new CheckBox(this);root.setTextColor(-1);root.setText(t("Root-assisted mode: Magisk module names only","Λειτουργία root: μόνο ονόματα μονάδων Magisk"));l.addView(root);
        button(l,t("Create backup ZIP","Δημιουργία αντιγράφου ZIP"),()->{
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE);
            i.putExtra(Intent.EXTRA_TITLE,"AndroidSavior-"+System.currentTimeMillis()+".zip");startActivityForResult(i,SAVE);
        });
        button(l,t("Verify or restore backup","Έλεγχος ή επαναφορά αντιγράφου"),()->pick(OPEN,"*/*",false));
        button(l,t("Google Password Manager","Διαχείριση κωδικών Google"),()->link("https://passwords.google.com/"));
        button(l,t("Official password/passkey transfer","Επίσημη μεταφορά κωδικών/passkeys"),()->link("https://support.google.com/chrome/answer/13068232"));
        button(l,"Google Takeout",()->link("https://takeout.google.com/"));
        button(l,t("Google account recovery and security","Ανάκτηση και ασφάλεια λογαριασμού Google"),()->link("https://myaccount.google.com/security"));
        button(l,t("Private app data: Neo Backup (root)","Ιδιωτικά δεδομένα: Neo Backup (root)"),()->link("https://github.com/NeoApplications/Neo-Backup"));
    }
    private void button(LinearLayout l,String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->{if(!busy)action.run();});l.addView(b);}
    private void link(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){say(url);}}
    private void say(String s){runOnUiThread(()->status.setText(s));}
    private void pick(int code,String type,boolean multi){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,multi);startActivityForResult(i,code);}
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);if(result!=RESULT_OK||data==null)return;
        if(code==PICK){sources.clear();if(data.getClipData()!=null){for(int n=0;n<data.getClipData().getItemCount();n++)sources.add(data.getClipData().getItemAt(n).getUri());}else if(data.getData()!=null)sources.add(data.getData());say(t("Selected files: ","Επιλεγμένα αρχεία: ")+sources.size());}
        else if(code==SAVE&&data.getData()!=null){Uri out=data.getData();boolean a=apps.isChecked(),r=root.isChecked();ArrayList<Uri> selected=new ArrayList<>(sources);work(()->backup(out,selected,a,r));}
        else if(code==OPEN&&data.getData()!=null){restoreUri=data.getData();new android.app.AlertDialog.Builder(this).setTitle(t("Backup action","Ενέργεια αντιγράφου"))
            .setItems(new String[]{t("Verify only","Μόνο έλεγχος"),t("Verify and extract to new folder","Έλεγχος και εξαγωγή σε νέο φάκελο")},(d,n)->{
                if(n==0){Uri u=restoreUri;work(()->readArchive(u,null));}
                else startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),DEST);
            }).show();}
        else if(code==DEST&&data.getData()!=null&&restoreUri!=null){Uri u=restoreUri, dest=data.getData();work(()->readArchive(u,dest));}
    }
    private interface Task{void run()throws Exception;}
    private void work(Task task){if(busy)return;busy=true;say(t("Working — keep this screen open.","Εργασία — κράτησε ανοιχτή την οθόνη."));
        new Thread(()->{try{task.run();}catch(Exception e){say(t("Failed: ","Αποτυχία: ")+e.getMessage());}finally{busy=false;}},"AndroidSavior").start();}
    private static String safePart(String s){String p=s.replaceAll("[/\\\\\\p{Cntrl}]","_");return p.isEmpty()||p.equals(".")||p.equals("..")?"file":p;}
    private String display(Uri u){try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)return safePart(c.getString(0));}catch(Exception ignored){}return "file";}
    private InputStream input(Uri u)throws IOException{InputStream i=getContentResolver().openInputStream(u);if(i==null)throw new IOException("Unable to read document");return i;}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte v:b)s.append(String.format(Locale.ROOT,"%02x",v&255));return s.toString();}
    private static void add(ZipOutputStream z,JSONArray entries,String name,InputStream in,long[] total)throws Exception{
        try(InputStream src=in){MessageDigest h=MessageDigest.getInstance("SHA-256");z.putNextEntry(new ZipEntry(name));byte[] buf=new byte[65536];int n;long size=0;while((n=src.read(buf))!=-1){total[0]+=n;size+=n;if(total[0]>LIMIT)throw new IOException("16 GiB limit");h.update(buf,0,n);z.write(buf,0,n);}z.closeEntry();entries.put(new JSONObject().put("path",name).put("size",size).put("sha256",hex(h.digest())));}
    }
    private void backup(Uri out,List<Uri> selected,boolean includeApps,boolean useRoot)throws Exception{
        File temp=File.createTempFile("savior-",".zip",getCacheDir());
        try{
            JSONArray entries=new JSONArray(),packages=new JSONArray(),warnings=new JSONArray();long[] total={0};
            JSONObject manifest=new JSONObject().put("format","android-savior").put("version",1).put("created",new Date().toString()).put("mode",useRoot?"root-assisted":"portable").put("entries",entries).put("packages",packages).put("warnings",warnings);
            if(useRoot){Process p=new ProcessBuilder("su","-c","id -u; ls -1 /data/adb/modules").redirectErrorStream(true).start();
                JSONArray modules=new JSONArray();try(BufferedReader r=new BufferedReader(new InputStreamReader(p.getInputStream()))){String first=r.readLine();if(!"0".equals(first))throw new IOException("Root not granted");String s;while((s=r.readLine())!=null){if(s.matches("[A-Za-z0-9_.-]+"))modules.put(s);}}
                if(p.waitFor()!=0)warnings.put("Module inventory unavailable");manifest.put("magisk_module_names",modules);}
            try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(temp)))){
                z.setLevel(3);
                for(int n=0;n<selected.size();n++)add(z,entries,"files/"+n+"/"+display(selected.get(n)),input(selected.get(n)),total);
                if(includeApps)for(ApplicationInfo a:getPackageManager().getInstalledApplications(0)){
                    if((a.flags&ApplicationInfo.FLAG_SYSTEM)!=0)continue;
                    packages.put(a.packageName);ArrayList<String> paths=new ArrayList<>();paths.add(a.sourceDir);if(a.splitSourceDirs!=null)Collections.addAll(paths,a.splitSourceDirs);
                    for(int i=0;i<paths.size();i++){File f=new File(paths.get(i));if(!f.canRead()){warnings.put("Unreadable APK: "+a.packageName);continue;}
                        add(z,entries,"apks/"+a.packageName+"/"+i+"-"+safePart(f.getName()),new FileInputStream(f),total);}
                }
                if(entries.length()==0)throw new IOException("No accessible files");
                z.putNextEntry(new ZipEntry("manifest.json"));z.write(manifest.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));z.closeEntry();
            }
            verify(temp);
            try(InputStream in=new FileInputStream(temp);OutputStream dst=getContentResolver().openOutputStream(out,"wt")){if(dst==null)throw new IOException("No backup destination");copy(in,dst,LIMIT+256*1024*1024);}
            say(t("Backup verified and saved: ","Το αντίγραφο ελέγχθηκε και αποθηκεύτηκε: ")+entries.length()+t(" entries; warnings: "," αρχεία· προειδοποιήσεις: ")+warnings.length());
        }finally{temp.delete();}
    }
    private static long copy(InputStream in,OutputStream out,long limit)throws IOException{byte[] b=new byte[65536];int n;long size=0;while((n=in.read(b))!=-1){size+=n;if(size>limit)throw new IOException("Size limit exceeded");out.write(b,0,n);}return size;}
    private static void safePath(String n)throws IOException{if(n.isEmpty()||n.startsWith("/")||n.contains("\\")||n.indexOf(0)>=0)throw new IOException("Unsafe archive path");for(String s:n.split("/",-1))if(s.isEmpty()||s.equals(".")||s.equals(".."))throw new IOException("Unsafe archive path");}
    private static JSONObject verify(File f)throws Exception{
        try(ZipFile z=new ZipFile(f)){
            Set<String> names=new HashSet<>();Enumeration<? extends ZipEntry> it=z.entries();while(it.hasMoreElements()){ZipEntry e=it.nextElement();safePath(e.getName());if(e.isDirectory()||!names.add(e.getName())||names.size()>200000)throw new IOException("Invalid ZIP entries");}
            ZipEntry m=z.getEntry("manifest.json");if(m==null)throw new IOException("Missing manifest");
            ByteArrayOutputStream buf=new ByteArrayOutputStream();try(InputStream in=z.getInputStream(m)){copy(in,buf,16*1024*1024);}
            JSONObject j=new JSONObject(buf.toString("UTF-8"));if(!"android-savior".equals(j.getString("format"))||j.getInt("version")!=1)throw new IOException("Unsupported backup");
            JSONArray es=j.getJSONArray("entries");long total=0;names.remove("manifest.json");
            for(int i=0;i<es.length();i++){JSONObject e=es.getJSONObject(i);String n=e.getString("path");safePath(n);if(!(n.startsWith("files/")||n.startsWith("apks/"))||!names.remove(n))throw new IOException("Manifest mismatch");
                ZipEntry entry=z.getEntry(n);long size=e.getLong("size");if(size<0||entry.getSize()!=size||size>LIMIT-total)throw new IOException("Invalid file size");total+=size;
                MessageDigest hash=MessageDigest.getInstance("SHA-256");try(InputStream in=z.getInputStream(entry)){byte[] b=new byte[65536];int k;long count=0;while((k=in.read(b))!=-1){count+=k;if(count>size)throw new IOException("Size mismatch");hash.update(b,0,k);}if(count!=size)throw new IOException("Size mismatch");}
                if(!hex(hash.digest()).equals(e.getString("sha256")))throw new IOException("Checksum mismatch: "+n);
            }
            if(!names.isEmpty())throw new IOException("Unlisted archive files");
            return j;
        }
    }
    private Uri child(Uri parent,String mime,String name)throws IOException{Uri u=DocumentsContract.createDocument(getContentResolver(),parent,mime,name);if(u==null)throw new IOException("Cannot create "+name);return u;}
    private void readArchive(Uri source,Uri tree)throws Exception{
        File temp=File.createTempFile("savior-restore-",".zip",getCacheDir());
        try{
            try(InputStream in=input(source);OutputStream out=new FileOutputStream(temp)){copy(in,out,LIMIT+256*1024*1024);}
            JSONObject j=verify(temp);JSONArray entries=j.getJSONArray("entries");
            if(tree!=null){
                Uri base=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
                Uri folder=child(base,DocumentsContract.Document.MIME_TYPE_DIR,"AndroidSavior-restored-"+System.currentTimeMillis());
                Map<String,Uri> dirs=new HashMap<>();dirs.put("",folder);
                try(ZipFile z=new ZipFile(temp)){
                    for(int i=0;i<entries.length();i++){JSONObject e=entries.getJSONObject(i);String name=e.getString("path");String[] parts=name.split("/");String path="";Uri parent=folder;
                        for(int k=0;k<parts.length-1;k++){String next=path+"/"+parts[k];Uri d=dirs.get(next);if(d==null){d=child(parent,DocumentsContract.Document.MIME_TYPE_DIR,parts[k]);dirs.put(next,d);}parent=d;path=next;}
                        Uri dest=child(parent,"application/octet-stream",parts[parts.length-1]);
                        try(InputStream in=z.getInputStream(z.getEntry(name));OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new IOException("Cannot write "+name);copy(in,out,e.getLong("size"));}
                    }
                }
            }
            say((tree==null?t("Verified: ","Ελέγχθηκαν: "):t("Verified and extracted: ","Ελέγχθηκαν και εξήχθησαν: "))+entries.length()+t(" entries. APK installation is manual."," αρχεία. Η εγκατάσταση APK γίνεται χειροκίνητα."));
        }finally{temp.delete();}
    }
}
