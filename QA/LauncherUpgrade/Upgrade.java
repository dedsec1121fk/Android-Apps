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
    TextView info, status;
    Button choose,download;
    boolean busy,arm64;
    String variant;
    long required;
    String hash;

    static String hex(byte[] data){
        StringBuilder s=new StringBuilder();
        for(byte b:data)s.append(String.format(Locale.ROOT,"%02x",b&255));
        return s.toString();
    }

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        ScrollView scroll=new ScrollView(this);
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(48,80,48,48);
        box.setBackgroundColor(Color.rgb(24,18,36));
        scroll.addView(box);
        setContentView(scroll);
        TextView title=new TextView(this);
        title.setText("DedSec Launcher  •  3.3.149");
        title.setTextSize(23);
        title.setTextColor(0xffcfacff);
        box.addView(title);
        info=new TextView(this);info.setTextSize(17);info.setPadding(0,40,0,40);box.addView(info);
        choose=new Button(this);
        box.addView(choose);
        download=new Button(this);
        download.setText(t("Download from GitHub","Λήψη από GitHub"));
        box.addView(download);
        download.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("DedSec Launcher 3.3.149 · "+variant)
            .setMessage(t("Download and verify the signed update from GitHub? Use Wi-Fi if possible.","Λήψη και έλεγχος της υπογεγραμμένης ενημέρωσης από GitHub; Προτίμησε Wi-Fi.")+" ("+(required/1000000+1)+" MB)")
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(t("Download","Λήψη"),(d,w)->start(null)).show());
        status=new TextView(this);status.setTextSize(16);status.setTextIsSelectable(true);
        status.setPadding(0,30,0,30);box.addView(status);
        choose.setOnClickListener(v->{
            try {
                if(!getPackageManager().canRequestPackageInstalls()){
                    startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())));
                }else{
                    Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
                    pick.putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                        android.provider.DocumentsContract.buildDocumentUri(
                            "com.android.externalstorage.documents","primary:Download"));
                    startActivityForResult(pick,20);
                }
            }catch(Exception e){status.setText(e.toString());}
        });
    }
    @Override public void onResume(){
        super.onResume();
        if(busy)return;
        choose.setEnabled(false);
        download.setVisibility(android.view.View.GONE);
        try{
            PackageManager pm=getPackageManager();
            PackageInfo p=pm.getPackageInfo(PKG,Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
            Signature[] certs=Build.VERSION.SDK_INT>=28?p.signingInfo.getApkContentsSigners():p.signatures;
            String cert=hex(MessageDigest.getInstance("SHA-256").digest(certs[0].toByteArray()));
            long code=Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;
            List<String> abis=Arrays.asList(Build.SUPPORTED_ABIS);
            arm64=abis.contains("arm64-v8a");
            variant=arm64?"ARM64":"ARMv7";
            required=arm64?603928463L:597494123L;
            hash=arm64?"5a10688d2bfbe43e048abc53723672f8437bac25eceb22604dc50d0238db1f8c":"b96190fbff085a88572b879b3724da9855bed87e703be6305150527c109c578b";
            info.setText(Build.MODEL+"  ·  Android "+Build.VERSION.RELEASE+"\n"+t("Installed","Εγκατεστημένη")+" "+p.versionName+" ("+code+")\n\n");
            if(!arm64&&!abis.contains("armeabi-v7a"))throw new IOException(abis.toString());
            if(certs.length!=1||!CERT.equals(cert))throw new IOException(t("Different signing key. Keep your data. Ask for the original signer.","Άλλη υπογραφή. Κράτησε τα δεδομένα σου. Χρειάζεται το αρχικό κλειδί.")+"\nSHA-256 "+cert);
            if(code>=169)throw new IOException(t("This version or a newer build is already installed.","Έχεις ήδη αυτή ή νεότερη έκδοση."));
            info.append(t("Select the downloaded file","Επίλεξε το αρχείο από τις Λήψεις")+"\nDedSec-Launcher-3.3.149-"+variant+".apk\n\n"+
                t("Checks the file on this phone. Android will ask you to approve the update. You can remove this helper afterwards.","Έλεγχος στη συσκευή. Το Android θα ζητήσει έγκριση ενημέρωσης. Μετά μπορείς να αφαιρέσεις το βοηθητικό πρόγραμμα."));
            choose.setText(pm.canRequestPackageInstalls()?t("Choose APK","Επιλογή APK"):t("Allow installs in Settings","Άδεια εγκατάστασης στις Ρυθμίσεις"));
            choose.setEnabled(true);
            if(pm.canRequestPackageInstalls())download.setVisibility(android.view.View.VISIBLE);
        }catch(PackageManager.NameNotFoundException e){info.setText(t("Launcher is not installed in this profile.","Ο Launcher δεν είναι εγκατεστημένος σε αυτό το προφίλ."));}
        catch(Exception e){info.append(e.getMessage());}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=20||result!=RESULT_OK||data==null||data.getData()==null||busy)return;
        start(data.getData());
    }
    void start(Uri uri){
        if(busy)return;
        busy=true;
        choose.setEnabled(false);
        download.setEnabled(false);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        progress(t("Preparing update…","Προετοιμασία ενημέρωσης…"));
        new Thread(()->stage(uri)).start();
    }
    InputStream source(Uri uri)throws IOException{
        if(uri!=null)return getContentResolver().openInputStream(uri);
        java.net.URL url=new java.net.URL("https://github.com/dedsec1121fk/DedSec-Project/releases/download/apps-v3.3.149-test-52614835104/DedSec-Launcher-3.3.149-"+variant+".apk");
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
    void stage(Uri uri){
        PackageInstaller installer=getPackageManager().getPackageInstaller();
        int id=-1;
        boolean sent=false;
        try(InputStream input=source(uri)){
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
                        throw new IOException(t("Wrong or incomplete APK. Download again.","Λάθος ή ελλιπές APK. Κάνε νέα λήψη.")+" "+variant+" · "+total+" / "+required);
                    session.fsync(out);
                }
                Intent result=new Intent(this,Result.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                int flags=PendingIntent.FLAG_UPDATE_CURRENT|(Build.VERSION.SDK_INT>=31?PendingIntent.FLAG_MUTABLE:0);
                PendingIntent callback=PendingIntent.getActivity(this,id,result,flags);
                progress(t("Verified. Confirm the Android update.","Ο έλεγχος πέτυχε. Επιβεβαίωσε την ενημέρωση."));
                session.commit(callback.getIntentSender());
                sent=true;
            }
        }catch(Exception e){progress(e.toString());}
        finally{
            if(!sent&&id>=0)try{installer.abandonSession(id);}catch(Exception ignored){}
            runOnUiThread(()->{busy=false;
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                if(!isFinishing()){choose.setEnabled(true);download.setEnabled(true);}});
        }
    }
}
