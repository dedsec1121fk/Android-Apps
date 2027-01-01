package com.dedsec.launcherupgrade;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

public class Upgrade extends Activity {
    static final String PKG="com.dedsec.applauncher";
    static final String CERT="8468565a2fbeabcf83725e3db0a71784c2fd0171dcf7705daef8a8a39177980d";
    static final boolean GR=Locale.getDefault().getLanguage().equals("el");
    static String t(String en,String el){return GR?el:en;}
    static final String FULL="e7d86158c89278502d550e797ff97016bc468442562302cb5a75ca27280696e0";
    static final long BYTES=Arm64.FULL_SIZE;
    static Upgrade foreground;
    TextView info,status;
    Button choose,download,allow,install;
    SharedPreferences records;
    boolean busy,arm64;
    Uri picked;
    String hash;
    long required;

    static String hex(byte[] data){
        StringBuilder s=new StringBuilder();
        for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));
        return s.toString();
    }

    Button button(LinearLayout box,String title){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);box.addView(b);return b;
    }
    TextView label(LinearLayout box,int size){
        TextView v=new TextView(this);v.setTextSize(size);v.setTextColor(0xfff0ecff);v.setPadding(0,20,0,20);
        box.addView(v);return v;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        records=getSharedPreferences("result",0);
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(42,94,42,110);
        scroll.setBackgroundColor(Color.rgb(21,17,30));
        scroll.addView(box);
        setContentView(scroll);
        TextView title=label(box,22);
        title.setText("DedSec Launcher  3.3.154");title.setTextColor(0xffcfacff);
        info=label(box,16);
        choose=button(box,t("Choose downloaded APK","Επιλογή APK από τις Λήψεις"));
        download=button(box,t("Download from GitHub","Λήψη από GitHub"));
        allow=button(box,t("Allow installs in Settings","Άδεια εγκατάστασης στις Ρυθμίσεις"));
        install=button(box,t("Continue to Android installer","Συνέχεια στην εγκατάσταση Android"));
        status=label(box,16);status.setTextIsSelectable(true);
        choose.setOnClickListener(v->{
            try{
                Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                picker.putExtra("android.provider.extra.INITIAL_URI",Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload"));
                startActivityForResult(picker,24);
            }catch(RuntimeException e){failure(e.toString());}
        });
        allow.setOnClickListener(v->{
            try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));}
            catch(RuntimeException e){failure(e.toString());}
        });
        download.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("DedSec Launcher 3.3.154")
            .setMessage(t("Download "+((BYTES+999999)/1000000)+" MB from GitHub and check the file before Android asks for approval?",
                "Λήψη "+((BYTES+999999)/1000000)+" MB από GitHub και έλεγχος του αρχείου πριν από την επιβεβαίωση του Android;"))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Download","Λήψη"),(d,w)->{
                picked=null;hash=FULL;required=BYTES;start(false);
            }).show());
        install.setOnClickListener(v->start(false));
    }
    @Override public void onStart(){super.onStart();foreground=this;}
    @Override public void onStop(){if(foreground==this)foreground=null;super.onStop();}
    @Override public void onResume(){super.onResume();render();}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=24||result!=RESULT_OK||data==null||data.getData()==null)return;
        if(!"content".equals(data.getData().getScheme()))return;
        picked=data.getData();hash=null;start(true);
    }
    void render(){
        if(busy)return;
        for(Button b:new Button[]{choose,allow,download,install})b.setVisibility(android.view.View.GONE);
        PackageManager pm=getPackageManager();
        List<String> abis=Arrays.asList(Build.SUPPORTED_ABIS);
        arm64=abis.contains("arm64-v8a");
        info.setText(Build.MODEL+" · Android "+Build.VERSION.RELEASE+" · "+(arm64?"ARM64":"ARMv7")+
            " · "+android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)+" B\n");
        status.setText(records.getString("last",""));
        if(!arm64&&!abis.contains("armeabi-v7a")){info.append(abis.toString());return;}
        try{
            PackageInfo p=pm.getPackageInfo(PKG,Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
            Signature[] certs=Build.VERSION.SDK_INT>=28?p.signingInfo.getApkContentsSigners():p.signatures;
            String cert=hex(MessageDigest.getInstance("SHA-256").digest(certs[0].toByteArray()));
            long code=Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;
            info.append(t("Installed ","Εγκατεστημένη ")+p.versionName+" ("+code+")\n");
            if(certs.length!=1||!CERT.equals(cert)){
                info.append(t("Signing key mismatch. Keep your data. Use the original signing key.","Διαφορετική υπογραφή. Κράτησε τα δεδομένα σου. Χρειάζεται το αρχικό κλειδί.")+"\nSHA-256 "+cert);return;
            }
            if(code>=174){info.append(t("Already up to date","Ήδη ενημερωμένο"));return;}
            info.append(t("Signing certificate matches.","Η υπογραφή ταιριάζει."));
        }catch(PackageManager.NameNotFoundException e){
            info.append(t("New installation","Νέα εγκατάσταση"));
        }catch(Exception e){info.append(e.toString());return;}
        info.append(t("\nCheck a 3.3.154 file on this phone first. No upload.","\nΈλεγξε πρώτα το αρχείο 3.3.154 στη συσκευή. Δεν μεταφορτώνεται."));
        choose.setVisibility(android.view.View.VISIBLE);
        if(pm.canRequestPackageInstalls()){
            download.setVisibility(android.view.View.VISIBLE);
            if(picked!=null&&hash!=null)install.setVisibility(android.view.View.VISIBLE);
        }else allow.setVisibility(android.view.View.VISIBLE);
    }
    void failure(String text){
        records.edit().putString("last",text).apply();
        runOnUiThread(()->status.setText(text));
    }
    void start(boolean verifyOnly){
        if(busy)return;
        busy=true;
        records.edit().remove("last").apply();
        for(Button b:new Button[]{choose,allow,download,install})b.setEnabled(false);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progress(t("Checking…","Έλεγχος…"));
        new Thread(()->{
            try{
                if(verifyOnly)checkFile();
                else stage();
            }catch(Exception e){failure(e.toString());}
            finally{runOnUiThread(()->{
                busy=false;
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                for(Button b:new Button[]{choose,allow,download,install})b.setEnabled(true);
                if(!isFinishing())render();
            });}
        },"check-apk").start();
    }
    void checkFile()throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        long count=0,last=-1;
        try(InputStream in=source()){
            if(in==null)throw new IOException("Cannot read APK");
            byte[] buf=new byte[512*1024];
            for(int n;(n=in.read(buf))!=-1;){
                count+=n;if(count>BYTES)break;
                md.update(buf,0,n);
                if(count/10000000!=last){last=count/10000000;progress(t("Checking ","Έλεγχος ")+count/1000000+" MB");}
            }
        }
        String actual=hex(md.digest());
        if(count==BYTES&&actual.equals(FULL)){required=BYTES;hash=FULL;}
        else if(count==Arm64.SIZE&&actual.equals(Arm64.SHA)&&arm64){required=Arm64.SIZE;hash=actual;}
        else{
            hash=null;
            failure(t("File mismatch. No install attempted. Choose the correct 3.3.154 APK or download again.",
                "Το αρχείο δεν ταιριάζει. Δεν έγινε εγκατάσταση. Επίλεξε το σωστό APK 3.3.154 ή κάνε νέα λήψη.")+
                "\n"+count+(count>BYTES?"+":"")+" B · "+t("Expected ","Αναμένονται ")+BYTES+(arm64?" / "+Arm64.SIZE:"")+" B");return;
        }
        records.edit().putString("last",t("File verified · SHA-256 matches. Continue to install.","Επαληθεύτηκε το SHA-256. Συνέχισε για εγκατάσταση.")+"\n"+required+" B").apply();
    }
    InputStream source()throws IOException{
        if(picked!=null)return getContentResolver().openInputStream(picked);
        java.net.URL url=new java.net.URL("https://github.com/dedsec1121fk/Android-Apps/releases/download/launcher-v3.3.154-arm-53131087301/DedSec-Launcher-3.3.154-ARM.apk");
        for(int hop=0;hop<4;hop++){
            if(!"https".equals(url.getProtocol()) || !("github.com".equals(url.getHost()) ||
                    "release-assets.githubusercontent.com".equals(url.getHost()) ||
                    "objects.githubusercontent.com".equals(url.getHost())))throw new IOException("Unexpected redirect");
            javax.net.ssl.HttpsURLConnection c=(javax.net.ssl.HttpsURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("Accept-Encoding","identity");
            int code=c.getResponseCode();
            if(code==200)return new BufferedInputStream(c.getInputStream(),256*1024);
            String location=c.getHeaderField("Location");
            c.disconnect();
            if(code<300||code>=400||location==null)throw new IOException("GitHub HTTP "+code);
            url=new java.net.URL(url,location);
        }
        throw new IOException("Too many redirects");
    }
    void progress(String s){runOnUiThread(()->status.setText(s));}
    void stage()throws Exception{
        PackageInstaller installer=getPackageManager().getPackageInstaller();
        int id=-1;
        boolean sent=false;
        try(InputStream input=source()){
            if(input==null)throw new IOException("Cannot read APK");
            PackageInstaller.SessionParams params=new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(PKG);
            params.setSize(required);
            if(Build.VERSION.SDK_INT>=31)params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
            id=installer.createSession(params);
            try(PackageInstaller.Session session=installer.openSession(id)){
                MessageDigest digest=MessageDigest.getInstance("SHA-256");
                byte[] buf=new byte[512*1024];
                long total=0,last=-1;
                try(OutputStream out=session.openWrite("base.apk",0,required)){
                    for(int n;(n=input.read(buf))!=-1;){
                        total+=n;
                        if(total>required)break;
                        digest.update(buf,0,n);
                        out.write(buf,0,n);
                        long percent=total*100/required;
                        if(percent!=last){progress(t("Verifying ","Έλεγχος ")+percent+"%"); last=percent;}
                    }
                    if(total!=required||!hash.equals(hex(digest.digest())))
                        throw new IOException(t("Wrong or incomplete APK. Download again.","Λάθος ή ελλιπές APK. Κάνε νέα λήψη.")+" · "+total+" / "+required);
                    session.fsync(out);
                }
                Intent result=new Intent(this,Result.class).setAction(String.valueOf(id));
                int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
                PendingIntent callback=PendingIntent.getBroadcast(this,id,result,flags);
                if(!records.edit().putInt("session",id).putString("last",
                    t("Verified. Confirm in Android.","Επαληθεύτηκε. Επιβεβαίωσε στο Android.")).commit())
                    throw new IOException("Session state");
                session.commit(callback.getIntentSender());
                sent=true;
            }
        }finally{
            if(!sent&&id>=0)try{installer.abandonSession(id);}catch(Exception ignored){}
        }
    }
}
