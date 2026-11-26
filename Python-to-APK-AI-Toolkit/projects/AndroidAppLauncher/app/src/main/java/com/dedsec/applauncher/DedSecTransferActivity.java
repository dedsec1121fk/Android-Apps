package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** User-approved, SAF-only phone migration. No root, account scraping,
 * blanket storage permission, secret/token extraction or silent installs. */
public final class DedSecTransferActivity extends Activity {
    @Override protected void attachBaseContext(android.content.Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}

    private static final int PICK_FILES=201,PICK_PHOTOS=202,
        SAVE_BACKUP=203,OPEN_BACKUP=204,PICK_DESTINATION=205,
        OPEN_APP_LIST=206;
    private static final long FILE_LIMIT=2L*1024*1024*1024;
    private static final long TOTAL_LIMIT=8L*1024*1024*1024;
    private static final int MAX_FILES=1200;
    private final ArrayList<Uri> selected=new ArrayList<>();
    private final AtomicBoolean busy=new AtomicBoolean(false);
    private Uri pendingImport,lastExport;
    private TextView status;
    private boolean greek;
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private String t(String en,String el){return greek?el:en;}
    private TextView label(String value,int size){
        TextView result=new TextView(this);
        result.setTextColor(Color.WHITE);result.setText(value);result.setTextSize(size);
        result.setPadding(dp(2),dp(8),dp(2),dp(8));
        return result;
    }
    private void button(LinearLayout root,String title,Runnable callback){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF7C3AED));
        root.addView(b,new LinearLayout.LayoutParams(-1,dp(52)));
        b.setOnClickListener(v->callback.run());
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        getWindow().setStatusBarColor(0xFF090710);
        getWindow().setNavigationBarColor(0xFF090710);
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF100A1D);
        root.setPadding(dp(18),dp(14),dp(18),dp(40));
        scroll.addView(root);setContentView(scroll);
        root.addView(label("DedSec Transfer · "+t("Phone migration","Μεταφορά κινητού"),25));
        root.addView(label(t("Transfer selected photos/documents and a list of installed apps "
            +"using a portable ZIP. The Android file picker grants access only to files you select. "
            +"No permission to read your entire device is requested.",
            "Μεταφορά επιλεγμένων φωτογραφιών/αρχείων και λίστας εγκατεστημένων εφαρμογών "
            +"σε ZIP. Ο επιλογέας Android δίνει πρόσβαση μόνο στα αρχεία που διαλέγεις."),14));
        button(root,t("1 · Choose photos / videos","1 · Επιλογή φωτογραφιών / βίντεο"),
            ()->pick("image/*",PICK_PHOTOS));
        button(root,t("Choose documents and other files","Επιλογή εγγράφων και άλλων αρχείων"),
            ()->pick("*/*",PICK_FILES));
        button(root,t("2 · Export selected files + app list","2 · Εξαγωγή αρχείων και λίστας εφαρμογών"),
            this::requestExport);
        button(root,t("Share last exported ZIP","Κοινοποίηση τελευταίου ZIP"),
            this::shareLast);
        button(root,t("3 · Import ZIP into chosen folder on new phone",
            "3 · Εισαγωγή ZIP σε επιλεγμένο φάκελο νέου κινητού"),this::requestImport);
        button(root,t("View app list from ZIP / reinstall manually",
            "Λίστα εφαρμογών από ZIP / χειροκίνητη εγκατάσταση"),this::pickAppList);
        button(root,t("Android account sync and official backup",
            "Συγχρονισμός λογαριασμών και επίσημα αντίγραφα"),this::openAccounts);
        status=label(t("Nothing selected yet.","Δεν έχουν επιλεγεί αρχεία."),14);
        root.addView(status);
        root.addView(label(t("IMPORTANT: Android prevents an ordinary app from copying other "
            +"apps' private data, passwords, login tokens and protected accounts. "
            +"This ZIP does not contain those. Use Google's or the phone manufacturer's "
            +"device migration / cloud restore for supported app data and sign in again as needed. "
            +"ZIPs are NOT encrypted: store or share only with a recipient you trust.",
            "ΣΗΜΑΝΤΙΚΟ: Το Android δεν επιτρέπει αντιγραφή ιδιωτικών δεδομένων άλλων εφαρμογών, "
            +"κωδικών ή συνδεδεμένων λογαριασμών. Το ZIP δεν τα περιέχει. "
            +"Χρησιμοποίησε την επίσημη μεταφορά του Android/κατασκευαστή και συνδέσου ξανά όπου χρειάζεται. "
            +"Τα ZIP ΔΕΝ είναι κρυπτογραφημένα."),12));
    }
    private void pick(String mime,int request){
        if(busy.get())return;
        Intent chooser=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        chooser.addCategory(Intent.CATEGORY_OPENABLE);
        chooser.setType(mime);
        if(request==PICK_PHOTOS){
            chooser.setType("*/*");
            chooser.putExtra(Intent.EXTRA_MIME_TYPES,
                new String[]{"image/*","video/*"});
        }
        chooser.putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try{startActivityForResult(chooser,request);}
        catch(Exception error){notifyError(error);}
    }
    private void requestExport(){
        if(busy.get())return;
        if(selected.size()>MAX_FILES){status.setText(t("Too many files.","Πάρα πολλά αρχεία."));return;}
        new AlertDialog.Builder(this).setTitle(t("Export on this phone","Εξαγωγή"))
            .setMessage(t("Export "+selected.size()+" selected files plus an app-list manifest? "
                +"The ZIP is not encrypted. Choose a safe location in Android's system picker.",
                "Εξαγωγή "+selected.size()+" επιλεγμένων αρχείων και λίστας εφαρμογών; "
                +"Το ZIP δεν είναι κρυπτογραφημένο. Διάλεξε ασφαλή τοποθεσία."))
            .setPositiveButton(t("Choose ZIP destination","Επιλογή προορισμού"),
                (d,w)->{
                    Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    save.addCategory(Intent.CATEGORY_OPENABLE);
                    save.setType("application/zip");
                    save.putExtra(Intent.EXTRA_TITLE,"DedSec-Phone-Transfer.zip");
                    startActivityForResult(save,SAVE_BACKUP);
                })
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private String displayName(Uri uri){
        try(Cursor c=getContentResolver().query(uri,new String[]{
            OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null && c.moveToFirst() && !c.isNull(0))return c.getString(0);
        }catch(Exception ignored){}
        return "document";
    }
    private static String safeName(String input){
        String out=input==null?"document":input.replaceAll("[^a-zA-Z0-9._ -]","_");
        out=out.replace("..","_").trim();
        if(out.isEmpty()||out.startsWith("."))out="document";
        if(out.length()>100)out=out.substring(0,100);
        return out;
    }
    private JSONArray apps(){
        JSONArray list=new JSONArray();
        PackageManager pm=getPackageManager();
        Intent launch=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        HashSet<String> seen=new HashSet<>();
        for(ResolveInfo entry:pm.queryIntentActivities(launch,0)){
            if(entry.activityInfo==null)continue;
            String pkg=entry.activityInfo.packageName;
            if(pkg.equals(getPackageName()) || !seen.add(pkg))continue;
            JSONObject item=new JSONObject();
            try{
                item.put("package",pkg);
                item.put("label",String.valueOf(entry.loadLabel(pm)));
                list.put(item);
            }catch(Exception ignored){}
        }
        return list;
    }
    private void exportArchive(Uri destination){
        if(!busy.compareAndSet(false,true))return;
        ArrayList<Uri> files=new ArrayList<>(selected);
        status.setText(t("Exporting...","Εξαγωγή..."));
        new Thread(()->{
            try(OutputStream sink=getContentResolver().openOutputStream(destination,"w")){
                if(sink==null)throw new java.io.IOException("Cannot open ZIP output");
                try(ZipOutputStream zip=new ZipOutputStream(sink)){
                    JSONObject meta=new JSONObject();
                    meta.put("format","dedsec-phone-transfer");
                    meta.put("schema",1);
                    meta.put("files",files.size());
                    meta.put("note","No passwords, private app data or accounts are exported.");
                    writeText(zip,"transfer.json",meta.toString());
                    writeText(zip,"apps.json",apps().toString());
                    long total=0;int done=0;
                    byte[] buffer=new byte[65536];
                    for(Uri file:files){
                        if(done>=MAX_FILES)throw new java.io.IOException("Too many files");
                        String name="files/"+String.format(Locale.ROOT,"%04d-",done)+
                            safeName(displayName(file));
                        try(InputStream input=getContentResolver().openInputStream(file)){
                            if(input==null)throw new java.io.IOException("File permission unavailable");
                            zip.putNextEntry(new ZipEntry(name));
                            int n;long size=0;
                            while((n=input.read(buffer))!=-1){
                                size+=n;total+=n;
                                if(size>FILE_LIMIT || total>TOTAL_LIMIT)
                                    throw new java.io.IOException("Export size limit reached");
                                zip.write(buffer,0,n);
                            }
                            zip.closeEntry();
                        }
                        done++;
                    }
                    final int result=done;
                    runOnUiThread(()->{
                        lastExport=destination;selected.clear();
                        status.setText(t("Exported ","Εξήχθησαν ")+result+
                            t(" files. Use Share to send ZIP to the new phone.",
                                " αρχεία. Μοιράσου το ZIP με το νέο κινητό."));
                    });
                }
            }catch(Exception error){
                runOnUiThread(()->notifyError(error));
            }finally{busy.set(false);}
        },"dedsec-transfer-export").start();
    }
    private static void writeText(ZipOutputStream zip,String name,String content)throws Exception{
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        zip.closeEntry();
    }
    private void shareLast(){
        if(lastExport==null){status.setText(t("Export first.","Πρώτα κάνε εξαγωγή."));return;}
        Intent send=new Intent(Intent.ACTION_SEND);
        send.setType("application/zip");
        send.putExtra(Intent.EXTRA_STREAM,lastExport);
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newUri(getContentResolver(),"DedSec Transfer",lastExport));
        try{startActivity(Intent.createChooser(send,
            t("Share transfer ZIP","Κοινοποίηση ZIP")));}
        catch(Exception error){notifyError(error);}
    }
    private void requestImport(){
        if(busy.get())return;
        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        open.addCategory(Intent.CATEGORY_OPENABLE);
        open.setType("application/zip");
        open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(open,OPEN_BACKUP);
    }
    private void pickAppList(){
        Intent open=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        open.addCategory(Intent.CATEGORY_OPENABLE);
        open.setType("application/zip");
        open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(open,OPEN_APP_LIST);
    }
    private void chooseDestination(){
        Intent target=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        target.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        startActivityForResult(target,PICK_DESTINATION);
    }
    private void openAccounts(){
        new AlertDialog.Builder(this)
            .setTitle(t("Official device migration","Επίσημη μεταφορά Android"))
            .setMessage(t("Android and the app providers control account login and "
                +"private app backups. Open the system settings and find Backup, "
                +"Google, Accounts or the manufacturer's transfer tool. "
                +"No account passwords will be copied by DedSec.",
                "Το Android και οι εφαρμογές ελέγχουν τη σύνδεση λογαριασμών "
                +"και τα ιδιωτικά αντίγραφα. Άνοιξε Ρυθμίσεις > Αντίγραφα / "
                +"Λογαριασμοί / Google ή την εφαρμογή μεταφοράς του κατασκευαστή."))
            .setPositiveButton(t("Android Settings","Ρυθμίσεις Android"),(d,w)->{
                try{startActivity(new Intent(Settings.ACTION_SYNC_SETTINGS));}
                catch(Exception e){startActivity(new Intent(Settings.ACTION_SETTINGS));}
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK||data==null)return;
        Uri uri=data.getData();
        if(request==PICK_FILES||request==PICK_PHOTOS){
            ClipData clips=data.getClipData();
            if(clips!=null){
                for(int i=0;i<clips.getItemCount();i++){
                    Uri selectedUri=clips.getItemAt(i).getUri();
                    if(selectedUri!=null&&!selected.contains(selectedUri)&&selected.size()<MAX_FILES)
                        selected.add(selectedUri);
                }
            }
            if(uri!=null&&!selected.contains(uri)&&selected.size()<MAX_FILES)
                selected.add(uri);
            status.setText(t("Selected ","Επιλέχθηκαν ")+selected.size()+
                t(" files. Ready to export."," αρχεία. Έτοιμα για εξαγωγή."));
            return;
        }
        if(request==SAVE_BACKUP && uri!=null){exportArchive(uri);return;}
        if(request==OPEN_BACKUP && uri!=null){
            pendingImport=uri;
            new AlertDialog.Builder(this)
                .setTitle(t("Restore files","Επαναφορά αρχείων"))
                .setMessage(t("Only files in the ZIP's files/ folder will be restored. "
                    +"You must explicitly choose the destination directory. "
                    +"Apps and account logins cannot be restored silently.",
                    "Μόνο τα αρχεία στον φάκελο files/ του ZIP θα εξαχθούν. "
                    +"Επίλεξε ρητά φάκελο προορισμού. Εφαρμογές και λογαριασμοί "
                    +"δεν επαναφέρονται αυτόματα."))
                .setPositiveButton(t("Choose folder","Επιλογή φακέλου"),
                    (d,w)->chooseDestination())
                .setNegativeButton(android.R.string.cancel,null).show();
            return;
        }
        if(request==PICK_DESTINATION && uri!=null && pendingImport!=null){
            importArchive(pendingImport,uri);return;
        }
        if(request==OPEN_APP_LIST && uri!=null){readAppList(uri);}
    }
    private void importArchive(Uri archive,Uri tree){
        if(!busy.compareAndSet(false,true))return;
        status.setText(t("Restoring files...","Επαναφορά αρχείων..."));
        new Thread(()->{
            int saved=0;long total=0;
            try(InputStream source=getContentResolver().openInputStream(archive)){
                if(source==null)throw new java.io.IOException("Cannot open ZIP");
                String parentId=DocumentsContract.getTreeDocumentId(tree);
                Uri parent=DocumentsContract.buildDocumentUriUsingTree(tree,parentId);
                try(ZipInputStream zip=new ZipInputStream(source)){
                    byte[] buffer=new byte[65536];
                    ZipEntry entry;int examined=0;
                    while((entry=zip.getNextEntry())!=null){
                        if(++examined>MAX_FILES+10)throw new java.io.IOException("Too many ZIP entries");
                        String raw=entry.getName();
                        if(entry.isDirectory() || !raw.startsWith("files/")){
                            zip.closeEntry();continue;
                        }
                        String name=raw.substring(6);
                        if(name.isEmpty() || name.indexOf('/')>=0 || name.indexOf('\\')>=0 ||
                            name.equals(".") || name.equals("..") || name.contains("..") ||
                            name.length()>160)
                            throw new java.io.IOException("Unsafe ZIP path");
                        if(entry.getSize()>FILE_LIMIT)throw new java.io.IOException("File too big");
                        Uri target=DocumentsContract.createDocument(
                            getContentResolver(),parent,"application/octet-stream",name);
                        if(target==null)throw new java.io.IOException("Could not create "+name);
                        long count=0;
                        try(OutputStream output=getContentResolver().openOutputStream(target,"w")){
                            if(output==null)throw new java.io.IOException("Cannot write "+name);
                            int n;
                            while((n=zip.read(buffer))!=-1){
                                count+=n;total+=n;
                                if(count>FILE_LIMIT || total>TOTAL_LIMIT)
                                    throw new java.io.IOException("ZIP exceeds size limit");
                                output.write(buffer,0,n);
                            }
                        }catch(Exception copyError){
                            try{DocumentsContract.deleteDocument(getContentResolver(),target);}
                            catch(Exception ignored){}
                            throw copyError;
                        }
                        saved++;zip.closeEntry();
                    }
                }
                final int count=saved;
                runOnUiThread(()->status.setText(t("Restored ","Επαναφέρθηκαν ")+count+
                    t(" files. Restore apps from the app list separately.",
                        " αρχεία. Εγκατάστησε χωριστά τις εφαρμογές της λίστας.")));
            }catch(Exception error){runOnUiThread(()->notifyError(error));}
            finally{busy.set(false);}
        },"dedsec-transfer-restore").start();
    }
    private void readAppList(Uri file){
        if(!busy.compareAndSet(false,true))return;
        new Thread(()->{
            try(InputStream source=getContentResolver().openInputStream(file)){
                if(source==null)throw new java.io.IOException("No archive");
                try(ZipInputStream zip=new ZipInputStream(source)){
                    ZipEntry e;int scanned=0;
                    while((e=zip.getNextEntry())!=null && ++scanned<MAX_FILES+10){
                        if(!"apps.json".equals(e.getName()))continue;
                        java.io.ByteArrayOutputStream output=new java.io.ByteArrayOutputStream();
                        byte[] buf=new byte[8192];int n;
                        while((n=zip.read(buf))!=-1){
                            if(output.size()+n>1024*1024)
                                throw new java.io.IOException("App manifest too large");
                            output.write(buf,0,n);
                        }
                        JSONArray list=new JSONArray(output.toString("UTF-8"));
                        ArrayList<String> packages=new ArrayList<>();
                        ArrayList<String> labels=new ArrayList<>();
                        for(int i=0;i<Math.min(list.length(),500);i++){
                            JSONObject app=list.optJSONObject(i);
                            if(app==null)continue;
                            String pkg=app.optString("package","");
                            if(!pkg.matches("[a-zA-Z][a-zA-Z0-9._]{2,180}"))continue;
                            packages.add(pkg);
                            labels.add(app.optString("label",pkg)+" · "+pkg);
                        }
                        runOnUiThread(()->new AlertDialog.Builder(this)
                            .setTitle(t("Apps to reinstall","Εφαρμογές για επανεγκατάσταση"))
                            .setItems(labels.toArray(new String[0]),(dialog,which)->{
                                String pkg=packages.get(which);
                                try{startActivity(new Intent(Intent.ACTION_VIEW,
                                    Uri.parse("market://details?id="+pkg)));}
                                catch(Exception noStore){
                                    startActivity(new Intent(Intent.ACTION_VIEW,
                                        Uri.parse("https://play.google.com/store/apps/details?id="+pkg)));
                                }
                            })
                            .setPositiveButton(android.R.string.ok,null).show());
                        return;
                    }
                }
                runOnUiThread(()->status.setText(t("No app inventory in this ZIP.",
                    "Το ZIP δεν περιέχει λίστα εφαρμογών.")));
            }catch(Exception error){runOnUiThread(()->notifyError(error));}
            finally{busy.set(false);}
        },"dedsec-transfer-app-list").start();
    }
    private void notifyError(Exception error){
        status.setText(t("Transfer error: ","Σφάλμα μεταφοράς: ")+error.getMessage());
    }
}
