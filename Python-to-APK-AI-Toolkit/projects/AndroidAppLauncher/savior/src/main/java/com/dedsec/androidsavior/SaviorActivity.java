package com.dedsec.androidsavior;

import android.app.Activity;
import android.content.Intent;
import android.content.Context;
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
    private static final int SOURCE_TREE=107, SET_DEST=108, EXPORT_CLI=109, EXPORT_JOB=110;
    private final ArrayList<Uri> sourceTrees=new ArrayList<>();
    private Uri restoreUri; private volatile boolean busy;
    private static final int VAULT_IN=105,VAULT_OUT=106;
    private Uri vaultSource; private boolean vaultDecrypt;
    private boolean el;
    private String pendingJob;
    private static final int BATCH=111, MERGE=112, DOWNLOAD=113, CLOUD_FOLDER=114;
    private String t(String en,String gr){return el?gr:en;}
    @Override protected void attachBaseContext(Context base){
        super.attachBaseContext(com.dedsec.moduleui.ModuleLanguage.wrap(base));
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        if(b!=null){
            pendingJob=b.getString("pendingJob");
            if(b.containsKey("files"))sources.addAll(b.<Uri>getParcelableArrayList("files"));
            if(b.containsKey("trees"))sourceTrees.addAll(b.<Uri>getParcelableArrayList("trees"));
        }
        el="el".equals(com.dedsec.moduleui.ModuleLanguage.current(this));
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,28,24,24);l.setBackgroundColor(0xff14111d);
        ScrollView scroll=new ScrollView(this);scroll.addView(l);setContentView(scroll);
        TextView title=new TextView(this);title.setText("Android Savior");title.setTextColor(0xffc99ef1);title.setTextSize(26);l.addView(title);
        status=new TextView(this);status.setTextColor(-1);status.setText(t("Portable file and APK backup. Archives are not encrypted; never include password exports, keys or tokens.","Φορητά αντίγραφα αρχείων και APK. Τα ZIP δεν είναι κρυπτογραφημένα· μην προσθέτεις κωδικούς, κλειδιά ή διακριτικά."));l.addView(status);
        button(l,t("Select files","Επιλογή αρχείων"),()->pick(PICK,"*/*",true));
        button(l,t("Add a source folder","Προσθήκη φακέλου πηγής"),()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),SOURCE_TREE));
        button(l,t("Clear selected sources","Εκκαθάριση επιλογής"),()->{sources.clear();sourceTrees.clear();say(t("Selection cleared","Η επιλογή καθαρίστηκε"));});
        button(l,t("Connect a storage folder","Σύνδεση φακέλου αποθήκευσης"),
            ()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),CLOUD_FOLDER));
        button(l,t("Batch backup • one ZIP per selected file","Μαζικά αντίγραφα • ένα ZIP ανά αρχείο"),()->chooseOutput(BATCH));
        button(l,t("Combine selected Savior ZIPs","Συνδυασμός επιλεγμένων ZIP Savior"),()->chooseOutput(MERGE));
        button(l,t("Download selected Savior ZIPs","Λήψη επιλεγμένων ZIP Savior"),()->chooseOutput(DOWNLOAD));
        apps=new CheckBox(this);apps.setTextColor(-1);apps.setText(t("Include visible user-installed APKs (including splits)","Συμπερίληψη ορατών APK χρήστη (και split)"));l.addView(apps);
        root=new CheckBox(this);root.setTextColor(-1);root.setText(t("Create an additional root-assisted ZIP (APKs, game expansions and module inventory)","Πρόσθετο ZIP με root (APK, επεκτάσεις παιχνιδιών και κατάλογος μονάδων)"));l.addView(root);
        button(l,t("Create backup ZIP","Δημιουργία αντιγράφου ZIP"),()->{
            if(root.isChecked()){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),SET_DEST);return;}
            Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE);
            i.putExtra(Intent.EXTRA_TITLE,"AndroidSavior-"+System.currentTimeMillis()+".zip");startActivityForResult(i,SAVE);
        });
        button(l,t("Verify or restore backup","Έλεγχος ή επαναφορά αντιγράφου"),()->pick(OPEN,"*/*",false));
        button(l,t("Encrypt a password-manager export","Κρυπτογράφηση εξαγωγής κωδικών"),()->{vaultDecrypt=false;pick(VAULT_IN,"*/*",false);});
        button(l,t("Decrypt a saved vault","Αποκρυπτογράφηση αποθηκευμένου θησαυροφυλακίου"),()->{vaultDecrypt=true;pick(VAULT_IN,"*/*",false);});
        button(l,t("Cloud accounts and backup workflows","Λογαριασμοί cloud και ροές αντιγράφων"),()->new android.app.AlertDialog.Builder(this)
            .setMessage(t("For a single Drive backup choose Drive in Android’s Save dialog. For encrypted repeatable jobs export the Termux script. Run cloud-connect for Drive or Cloudflare R2, or git-connect github / git-connect gitlab for a private repository. Run workflow with your job JSON.","Για αντίγραφο στο Drive επίλεξε Drive στην αποθήκευση Android. Για επαναλαμβανόμενα κρυπτογραφημένα αντίγραφα εξήγαγε το σενάριο Termux. Εκτέλεσε cloud-connect για Drive ή Cloudflare R2, ή git-connect github / git-connect gitlab για ιδιωτικό αποθετήριο. Εκτέλεσε workflow με το JSON της εργασίας."))
            .setPositiveButton(t("Export Termux script","Εξαγωγή σεναρίου Termux"),(d,w)->{
                Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/x-python").addCategory(Intent.CATEGORY_OPENABLE);
                i.putExtra(Intent.EXTRA_TITLE,"Android Savior.py");startActivityForResult(i,EXPORT_CLI);
            }).setNegativeButton(android.R.string.cancel,null).show());
        button(l,t("Create backup workflow","Δημιουργία εργασίας αντιγράφων"),this::chooseWorkflowProvider);
        button(l,t("Google Password Manager","Διαχείριση κωδικών Google"),()->link("https://passwords.google.com/"));
        button(l,t("Official password/passkey transfer","Επίσημη μεταφορά κωδικών/passkeys"),()->link("https://support.google.com/chrome/answer/13068232"));
        button(l,"Google Takeout",()->link("https://takeout.google.com/"));
        button(l,t("Google account recovery and security","Ανάκτηση και ασφάλεια λογαριασμού Google"),()->link("https://myaccount.google.com/security"));
        button(l,t("Private app data: Neo Backup (root)","Ιδιωτικά δεδομένα: Neo Backup (root)"),()->link("https://github.com/NeoApplications/Neo-Backup"));
    }
    private void chooseWorkflowProvider(){
        String[] providers={"Google Drive","Cloudflare R2","GitHub","GitLab"};
        new android.app.AlertDialog.Builder(this).setTitle(t("Backup destination","Προορισμός αντιγράφου"))
            .setItems(providers,(dialog,index)->editWorkflow(providers[index],index))
            .setNegativeButton(android.R.string.cancel,null).show();
    }

    private EditText workflowField(LinearLayout fields,String hint,boolean multiple){
        EditText text=new EditText(this);
        text.setSingleLine(!multiple);
        text.setHint(hint);
        fields.addView(text,new LinearLayout.LayoutParams(-1,-2));
        return text;
    }

    private void editWorkflow(String name,int destination){
        boolean git=destination>=2;
        String provider=git?(destination==2?"github":"gitlab"):"rclone";
        ScrollView scroll=new ScrollView(this);
        LinearLayout fields=new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        int padding=(int)(20*getResources().getDisplayMetrics().density);
        fields.setPadding(padding,0,padding,0);
        scroll.addView(fields);
        TextView instructions=new TextView(this);
        instructions.setText(git
            ?t("Connect in Termux with git-connect. Enter a private repository and the public age recipient.","Συνδέσου στο Termux με git-connect. Βάλε ιδιωτικό αποθετήριο και τον δημόσιο παραλήπτη age.")
            :t("Connect in Termux with cloud-connect. Use the name of the encrypted rclone remote.","Συνδέσου στο Termux με cloud-connect. Βάλε το όνομα του κρυπτογραφημένου απομακρυσμένου προορισμού rclone."));
        fields.addView(instructions);
        EditText paths=workflowField(fields,t("Termux source paths, one per line","Διαδρομές πηγής Termux, μία ανά γραμμή"),true);
        EditText directory=workflowField(fields,t("Local backup folder, e.g. ~/backups","Τοπικός φάκελος, π.χ. ~/backups"),false);
        EditText remote=workflowField(fields,git?"owner/private-repository":"encrypted:phone",false);
        EditText recipient=git?workflowField(fields,t("Public age recipient","Δημόσιος παραλήπτης age"),false):null;
        android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle(name).setView(scroll)
            .setPositiveButton(t("Export job JSON","Εξαγωγή εργασίας JSON"),null)
            .setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnShowListener(ignored->dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            JSONArray selected=new JSONArray();
            for(String line:paths.getText().toString().split("\r?\n")){
                String path=line.trim();
                if(!path.isEmpty())selected.put(path);
            }
            if(selected.length()==0){paths.setError(t("Enter at least one path","Βάλε τουλάχιστον μία διαδρομή"));return;}
            String output=directory.getText().toString().trim();
            if(output.isEmpty()){directory.setError(t("Enter a folder path","Βάλε διαδρομή φακέλου"));return;}
            String target=remote.getText().toString().trim();
            String pattern=git?"[a-zA-Z0-9_][a-zA-Z0-9_.-]*(/[a-zA-Z0-9_][a-zA-Z0-9_.-]*)+"
                :"[a-zA-Z0-9_][a-zA-Z0-9 _-]*:[a-zA-Z0-9_/-]*";
            if(!target.matches(pattern)){remote.setError(t("Check the destination format","Έλεγξε τη μορφή του προορισμού"));return;}
            String age=git?recipient.getText().toString().trim():"";
            if(git&&!age.matches("age1[0-9a-z]{58}")){
                recipient.setError(t("Enter the public age recipient","Βάλε τον δημόσιο παραλήπτη age"));return;
            }
            try{
                JSONObject job=new JSONObject().put("provider",provider).put("sources",selected).put("directory",output)
                    .put("apks",apps.isChecked()).put("root",root.isChecked());
                if(git)job.put("repository",target).put("age_recipient",age);
                else job.put("remote",target);
                pendingJob=job.toString(2);
                Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"AndroidSavior-job.json");
                startActivityForResult(save,EXPORT_JOB);
                dialog.dismiss();
            }catch(JSONException error){say(error.getMessage());}
        }));
        dialog.show();
    }

    @Override protected void onSaveInstanceState(Bundle state){
        state.putString("pendingJob",pendingJob);
        state.putParcelableArrayList("files",sources);
        state.putParcelableArrayList("trees",sourceTrees);
        super.onSaveInstanceState(state);
    }

    private void button(LinearLayout l,String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->{if(!busy)action.run();});l.addView(b);}
    private void link(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){say(url);}}
    private void say(String s){runOnUiThread(()->status.setText(s));}
    private void pick(int code,String type,boolean multi){Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(type).addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,multi);startActivityForResult(i,code);}
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);if(result!=RESULT_OK||data==null)return;
        Uri uri=data.getData();
        if(code==CLOUD_FOLDER&&uri!=null){
            try{
                getContentResolver().takePersistableUriPermission(uri,data.getFlags()&
                    (Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
                getSharedPreferences("savior",MODE_PRIVATE).edit().putString("folder",uri.toString()).apply();
                say(t("Storage folder connected","Ο φάκελος συνδέθηκε"));
            }catch(SecurityException error){say(t("Provider denied persistent access","Ο πάροχος αρνήθηκε τη μόνιμη πρόσβαση"));}
            return;
        }
        if((code==BATCH||code==MERGE||code==DOWNLOAD)&&uri!=null){processFiles(code,uri);return;}
        if(code==SOURCE_TREE&&uri!=null){
            if(!sourceTrees.contains(uri))sourceTrees.add(uri);
            say(t("Folders selected: ","Επιλεγμένοι φάκελοι: ")+sourceTrees.size());return;
        }
        if(code==EXPORT_JOB&&uri!=null&&pendingJob!=null){
            byte[] job=pendingJob.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            pendingJob=null;
            work(()->{
                try(OutputStream output=getContentResolver().openOutputStream(uri,"wt")){
                    if(output==null)throw new IOException("Cannot write workflow");
                    output.write(job);
                }
                say(t("Run the exported job with Android Savior.py workflow","Εκτέλεσε την εργασία με Android Savior.py workflow"));
            });return;
        }
        if(code==EXPORT_CLI&&uri!=null){
            work(()->{try(InputStream src=getAssets().open("Android Savior.py");OutputStream dst=getContentResolver().openOutputStream(uri,"wt")){
                if(dst==null)throw new IOException("Cannot write script");copy(src,dst,LIMIT);
            }say(t("Script exported","Το σενάριο εξήχθη"));});return;
        }
        if(code==SET_DEST&&uri!=null){
            boolean includeApps=apps.isChecked();
            ArrayList<Uri> selected=new ArrayList<>(sources),trees=new ArrayList<>(sourceTrees);
            work(()->{
                if(trees.contains(uri))throw new IOException("Select a destination outside the source folders");
                Uri parent=DocumentsContract.buildDocumentUriUsingTree(uri,DocumentsContract.getTreeDocumentId(uri));
                Uri folder=child(parent,DocumentsContract.Document.MIME_TYPE_DIR,"AndroidSavior-"+System.currentTimeMillis());
                writePart(folder,"portable.zip",selected,trees,includeApps,false);
                try{
                    writePart(folder,"root-assisted.zip",Collections.emptyList(),Collections.emptyList(),true,true);
                    say(t("Both backup parts saved","Αποθηκεύτηκαν και τα δύο αντίγραφα"));
                }catch(Exception rootFailure){
                    say(t("Portable ZIP verified and saved. Root-assisted backup failed: ",
                          "Το φορητό ZIP ελέγχθηκε και αποθηκεύτηκε. Αποτυχία αντιγράφου root: ")+rootFailure.getMessage());
                }
            });return;
        }
        if(code==VAULT_IN&&data.getData()!=null){vaultSource=data.getData();Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").addCategory(Intent.CATEGORY_OPENABLE);i.putExtra(Intent.EXTRA_TITLE,vaultDecrypt?"restored-export":"AndroidSavior.asv");startActivityForResult(i,VAULT_OUT);return;}
        if(code==VAULT_OUT&&data.getData()!=null&&vaultSource!=null){askVault(vaultSource,data.getData(),vaultDecrypt);vaultSource=null;return;}
        if(code==PICK){sources.clear();if(data.getClipData()!=null){for(int n=0;n<data.getClipData().getItemCount();n++)sources.add(data.getClipData().getItemAt(n).getUri());}else if(data.getData()!=null)sources.add(data.getData());say(t("Selected files: ","Επιλεγμένα αρχεία: ")+sources.size());}
        else if(code==SAVE&&data.getData()!=null){Uri out=data.getData();boolean a=apps.isChecked(),r=root.isChecked();ArrayList<Uri> selected=new ArrayList<>(sources);ArrayList<Uri> trees=new ArrayList<>(sourceTrees);work(()->backup(out,selected,trees,a,r));}
        else if(code==OPEN&&data.getData()!=null){restoreUri=data.getData();new android.app.AlertDialog.Builder(this).setTitle(t("Backup action","Ενέργεια αντιγράφου"))
            .setItems(new String[]{t("Verify only","Μόνο έλεγχος"),t("Verify and extract to new folder","Έλεγχος και εξαγωγή σε νέο φάκελο")},(d,n)->{
                if(n==0){Uri u=restoreUri;work(()->readArchive(u,null));}
                else startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),DEST);
            }).show();}
        else if(code==DEST&&data.getData()!=null&&restoreUri!=null){Uri u=restoreUri, dest=data.getData();work(()->readArchive(u,dest));}
    }

    private void askVault(Uri src,Uri dst,boolean decrypt){
        if(src.equals(dst)){say("Choose a different destination");return;}
        LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(24,12,24,12);
        TextView info=new TextView(this);info.setText(decrypt?t("The restored export will be plaintext. Import it into your password manager and remove the plaintext copy.","Η εξαγωγή θα είναι μη κρυπτογραφημένη. Εισαγωγή στον διαχειριστή κωδικών και διαγραφή του αντιγράφου."):t("Choose a separate passphrase, 16–128 printable ASCII characters. No recovery if forgotten. Export your own file using your password manager first.","Επίλεξε ξεχωριστή συνθηματική φράση 16–128 χαρακτήρων ASCII. Δεν ανακτάται αν ξεχαστεί."));l.addView(info);
        EditText first=new EditText(this);first.setInputType(129);first.setHint("Passphrase");l.addView(first);
        EditText second=new EditText(this);second.setInputType(129);second.setHint("Confirm");if(!decrypt)l.addView(second);
        new android.app.AlertDialog.Builder(this).setTitle("Android Savior Vault").setView(l).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->{
                char[] pw=new char[first.length()];first.getText().getChars(0,pw.length,pw,0);
                boolean valid=pw.length>=16&&pw.length<=128;for(char c:pw)if(c<32||c>126)valid=false;
                if(!decrypt){if(second.length()!=pw.length)valid=false;else for(int n=0;n<pw.length;n++)if(second.getText().charAt(n)!=pw[n])valid=false;}
                first.setText("");second.setText("");
                if(!valid){Arrays.fill(pw,'\0');say(t("Invalid passphrase or confirmation","Μη έγκυρη συνθηματική φράση"));return;}
                work(()->{try{vault(src,dst,decrypt,pw);}finally{Arrays.fill(pw,'\0');}});
            }).show();
    }
    private void vault(Uri source,Uri destination,boolean decrypt,char[] password)throws Exception{
        final int max=8*1024*1024;byte[] data=null,key=null,result=null;
        javax.crypto.spec.PBEKeySpec spec=null;
        try{
            ByteArrayOutputStream buf=new ByteArrayOutputStream();
            try(InputStream in=input(source)){copy(in,buf,max+(decrypt?48:0));}
            data=buf.toByteArray();buf.reset();
            byte[] salt=new byte[16],nonce=new byte[12],header=new byte[32];
            if(decrypt){
                if(data.length<48||data[0]!='A'||data[1]!='S'||data[2]!='V'||data[3]!='1')throw new IOException("Invalid vault");
                System.arraycopy(data,0,header,0,32);System.arraycopy(data,4,salt,0,16);System.arraycopy(data,20,nonce,0,12);
            }else{
                java.security.SecureRandom rng=new java.security.SecureRandom();rng.nextBytes(salt);rng.nextBytes(nonce);
                header[0]='A';header[1]='S';header[2]='V';header[3]='1';
                System.arraycopy(salt,0,header,4,16);System.arraycopy(nonce,0,header,20,12);
            }
            spec=new javax.crypto.spec.PBEKeySpec(password,salt,600000,256);
            key=javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            javax.crypto.Cipher cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(decrypt?javax.crypto.Cipher.DECRYPT_MODE:javax.crypto.Cipher.ENCRYPT_MODE,
                new javax.crypto.spec.SecretKeySpec(key,"AES"),new javax.crypto.spec.GCMParameterSpec(128,nonce));
            cipher.updateAAD(header);
            try{result=decrypt?cipher.doFinal(data,32,data.length-32):cipher.doFinal(data);}
            catch(javax.crypto.AEADBadTagException e){throw new IOException("Wrong passphrase or damaged vault");}
            try(OutputStream out=getContentResolver().openOutputStream(destination,"wt")){
                if(out==null)throw new IOException("No destination");if(!decrypt)out.write(header);out.write(result);
            }
            say(decrypt?t("Export decrypted. Import it and remove the plaintext copy.","Η εξαγωγή αποκρυπτογραφήθηκε. Εισαγωγή και διαγραφή του αντιγράφου."):t("Encrypted vault saved.","Το κρυπτογραφημένο αρχείο αποθηκεύτηκε."));
        }finally{
            if(spec!=null)spec.clearPassword();if(key!=null)Arrays.fill(key,(byte)0);if(data!=null)Arrays.fill(data,(byte)0);if(result!=null)Arrays.fill(result,(byte)0);
        }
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
    private void addExpansionFiles(ZipOutputStream zip,JSONArray entries,JSONArray warnings,long[] total)throws Exception{
        String base="/storage/emulated/0/Android/obb/";
        Process list=new ProcessBuilder("su","-c","find "+base+" -type f -name '*.obb'").start();
        try(BufferedReader lines=new BufferedReader(new InputStreamReader(list.getInputStream()))){
            String path;
            while((path=lines.readLine())!=null){
                if(!path.startsWith(base))continue;
                String[] parts=path.substring(base.length()).split("/",-1);
                if(parts.length!=2||!parts[0].matches("[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)+"))continue;
                if(!parts[1].matches("(main|patch)[.][0-9]+[.]"+java.util.regex.Pattern.quote(parts[0])+"[.]obb"))continue;
                Process read=new ProcessBuilder("su","-c","cat '"+path+"'").start();
                try{
                    add(zip,entries,"files/root/Android/obb/"+parts[0]+"/"+parts[1],read.getInputStream(),total);
                    if(read.waitFor()!=0)throw new IOException("Cannot read "+parts[1]);
                }finally{read.destroy();}
            }
            if(list.waitFor()!=0)warnings.put("Android OBB directory unavailable");
        }finally{list.destroy();}
    }
    private void writePart(Uri parent,String name,List<Uri> selected,List<Uri> trees,boolean apps,boolean root)throws Exception{
        Uri output=child(parent,"application/zip",name);
        try{backup(output,selected,trees,apps,root);}
        catch(Exception failure){
            try{DocumentsContract.deleteDocument(getContentResolver(),output);}
            catch(Exception cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
    }
    private void addTree(ZipOutputStream zip,JSONArray entries,Uri tree,String prefix,String docId,Set<String> seen,long[] total,Uri output)throws Exception{
        if(!seen.add(docId))throw new IOException("Repeated directory");
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,docId);
        String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE};
        try(Cursor cursor=getContentResolver().query(children,columns,null,null,null)){
            if(cursor==null)throw new IOException("Cannot enumerate folder");
            while(cursor.moveToNext()){
                String id=cursor.getString(0);
                if(tree.getAuthority().equals(output.getAuthority())&&id.equals(DocumentsContract.getDocumentId(output)))
                    throw new IOException("Choose a destination outside selected folders");
                String name=prefix+"/"+safePart(cursor.getString(1));
                if(DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2)))
                    addTree(zip,entries,tree,name,id,seen,total,output);
                else add(zip,entries,name,input(DocumentsContract.buildDocumentUriUsingTree(tree,id)),total);
            }
        }
    }
    private void backup(Uri out,List<Uri> selected,List<Uri> trees,boolean includeApps,boolean useRoot)throws Exception{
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
                for(int i=0;i<trees.size();i++){
                    Uri tree=trees.get(i);
                    addTree(z,entries,tree,"files/folder-"+i,DocumentsContract.getTreeDocumentId(tree),new HashSet<>(),total,out);
                }
                if(useRoot)addExpansionFiles(z,entries,warnings,total);
                if(useRoot)add(z,entries,"files/root/device-inventory.json",new ByteArrayInputStream(manifest.getJSONArray("magisk_module_names").toString().getBytes("UTF-8")),total);
                if(includeApps)for(ApplicationInfo a:getPackageManager().getInstalledApplications(0)){
                    if((a.flags&ApplicationInfo.FLAG_SYSTEM)!=0)continue;
                    packages.put(a.packageName);ArrayList<String> paths=new ArrayList<>();paths.add(a.sourceDir);if(a.splitSourceDirs!=null)Collections.addAll(paths,a.splitSourceDirs);
                    for(int i=0;i<paths.size();i++){File f=new File(paths.get(i));if(useRoot&&!f.canRead()&&f.getAbsolutePath().startsWith("/data/app/")){
                            String path=f.getAbsolutePath().replace("'","'\"'\"'");
                            Process reader=new ProcessBuilder("su","-c","cat '"+path+"'").start();
                            try{add(z,entries,"apks/"+a.packageName+"/"+i+"-"+safePart(f.getName()),reader.getInputStream(),total);
                                if(reader.waitFor()!=0)throw new IOException("APK read failed: "+a.packageName);
                            }finally{reader.destroy();}
                            continue;
                        }
                        if(!f.canRead()){warnings.put("Unreadable APK: "+a.packageName);continue;}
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
    private void chooseOutput(int action){
        if(sources.size()<(action==MERGE?2:1)){
            say(t("Select files first. Combining requires two or more ZIPs.","Επίλεξε αρχεία. Για συνδυασμό χρειάζονται τουλάχιστον δύο ZIP."));
            return;
        }
        Runnable browse=()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),action);
        String saved=getSharedPreferences("savior",MODE_PRIVATE).getString("folder",null);
        if(saved==null||action==DOWNLOAD){browse.run();return;}
        new android.app.AlertDialog.Builder(this).setTitle(t("Destination","Προορισμός"))
            .setMessage(Uri.decode(saved))
            .setPositiveButton(t("Use connected folder","Συνδεδεμένος φάκελος"),(dialog,which)->processFiles(action,Uri.parse(saved)))
            .setNeutralButton(t("Browse","Αναζήτηση"),(dialog,which)->browse.run())
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private void processFiles(int action,Uri tree){
        List<Uri> selected=new ArrayList<>(sources);
        work(()->{
            Uri base=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
            Uri folder=child(base,DocumentsContract.Document.MIME_TYPE_DIR,"Savior-"+System.currentTimeMillis());
            if(action==MERGE){
                mergeFiles(folder,selected);
            }else{
                int index=0;
                for(Uri source:selected){
                    String name=String.format(Locale.ROOT,"%03d-",++index)+safePart(display(source));
                    if(action==BATCH)writePart(folder,name+".zip",Collections.singletonList(source),Collections.emptyList(),false,false);
                    else{
                        File cached=File.createTempFile("download-",".zip",getCacheDir());
                        try{
                            cacheVerified(source,cached);
                            publishArchive(folder,name,cached);
                        }finally{cached.delete();}
                    }
                }
            }
            say(t("Processed files: ","Αρχεία που ολοκληρώθηκαν: ")+selected.size());
        });
    }
    private JSONObject cacheVerified(Uri source,File cached)throws Exception{
        try(InputStream in=input(source);OutputStream out=new FileOutputStream(cached)){
            copy(in,out,LIMIT+256*1024*1024);
        }
        return verify(cached);
    }
    private void publishArchive(Uri folder,String name,File cached)throws Exception{
        Uri destination=child(folder,"application/zip",name);
        try(InputStream in=new FileInputStream(cached);OutputStream out=getContentResolver().openOutputStream(destination,"wt")){
            if(out==null)throw new IOException("Cannot write archive");
            copy(in,out,cached.length());
        }catch(Exception failure){
            try{DocumentsContract.deleteDocument(getContentResolver(),destination);}
            catch(Exception cleanup){failure.addSuppressed(cleanup);}
            throw failure;
        }
    }
    private void mergeFiles(Uri folder,List<Uri> archives)throws Exception{
        File merged=File.createTempFile("combined-",".zip",getCacheDir());
        try{
            JSONArray entries=new JSONArray();
            long[] total={0};
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(merged))){
                int index=0;
                for(Uri archive:archives){
                    String prefix="files/snapshot-"+(++index)+"/";
                    File cached=File.createTempFile("snapshot-",".zip",getCacheDir());
                    try{
                        JSONArray items=cacheVerified(archive,cached).getJSONArray("entries");
                        try(ZipFile source=new ZipFile(cached)){
                            for(int i=0;i<items.length();i++){
                                String path=items.getJSONObject(i).getString("path");
                                try(InputStream in=source.getInputStream(source.getEntry(path))){
                                    add(zip,entries,prefix+path,in,total);
                                }
                            }
                        }
                    }finally{cached.delete();}
                }
                JSONObject manifest=new JSONObject().put("format","android-savior").put("version",1)
                    .put("mode","portable").put("created",new Date().toString()).put("entries",entries)
                    .put("packages",new JSONArray()).put("warnings",new JSONArray());
                zip.putNextEntry(new ZipEntry("manifest.json"));
                zip.write(manifest.toString().getBytes("UTF-8"));
                zip.closeEntry();
            }
            verify(merged);
            publishArchive(folder,"combined.zip",merged);
        }finally{merged.delete();}
    }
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
                    for(int i=0;i<entries.length();i++){
                        if(i%25==0)say(t("Restoring files ","Επαναφορά αρχείων ")+(i+1)+"/"+entries.length());
                        JSONObject e=entries.getJSONObject(i);String name=e.getString("path");String[] parts=name.split("/");String path="";Uri parent=folder;
                        for(int k=0;k<parts.length-1;k++){String next=path+"/"+parts[k];Uri d=dirs.get(next);if(d==null){d=child(parent,DocumentsContract.Document.MIME_TYPE_DIR,parts[k]);dirs.put(next,d);}parent=d;path=next;}
                        Uri dest=child(parent,"application/octet-stream",parts[parts.length-1]);
                        try(InputStream in=z.getInputStream(z.getEntry(name));OutputStream out=getContentResolver().openOutputStream(dest,"wt")){if(out==null)throw new IOException("Cannot write "+name);if(copy(in,out,e.getLong("size"))!=e.getLong("size"))throw new IOException("Incomplete restore: "+name);}
                    }
                }
            }
            say((tree==null?t("Verified: ","Ελέγχθηκαν: "):t("Verified and extracted: ","Ελέγχθηκαν και εξήχθησαν: "))+entries.length()+t(" entries. APK installation is manual."," αρχεία. Η εγκατάσταση APK γίνεται χειροκίνητα."));
        }finally{temp.delete();}
    }
}
