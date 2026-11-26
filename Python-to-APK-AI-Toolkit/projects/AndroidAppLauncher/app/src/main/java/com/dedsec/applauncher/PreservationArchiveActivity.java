package com.dedsec.applauncher;
import android.app.Activity;
import android.content.Intent;
import android.content.Context;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.*;
import java.io.*;

public final class PreservationArchiveActivity extends Activity {
    private static final String ASSET="save_dedsec_project.zip";
    private static final int EXPORT=6814;
    private TextView status;
    private boolean greek,exporting;
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}
    private String t(String en,String el){return greek?el:en;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);greek="el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(24,24,24,24);root.setBackgroundColor(0xff100a1d);LauncherSafeInsets.apply(root);
        TextView title=new TextView(this);title.setText("SAVE DEDSEC PROJECT");title.setTextColor(0xffc99ef1);title.setTextSize(24);root.addView(title);
        status=new TextView(this);status.setTextColor(Color.WHITE);status.setText(t("Offline preservation ZIP built into the APK. Its original copy cannot be deleted separately from the installed launcher. No extraction is needed to export a copy.","Ενσωματωμένο ZIP διατήρησης στο APK. Το πρωτότυπο δεν διαγράφεται χωριστά από τον εγκατεστημένο launcher. Εξαγωγή χωρίς αποσυμπίεση."));root.addView(status);
        Button export=new Button(this);export.setAllCaps(false);export.setText(t("Export complete ZIP","Εξαγωγή πλήρους ZIP"));export.setOnClickListener(v->{if(exporting)return;Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/zip").putExtra(Intent.EXTRA_TITLE,"Save-DedSec-Project.zip");startActivityForResult(i,EXPORT);});root.addView(export);
        Button back=new Button(this);back.setText(t("Back","Πίσω"));back.setOnClickListener(v->finish());root.addView(back);setContentView(root);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=EXPORT||result!=RESULT_OK||data==null||data.getData()==null||exporting)return;
        exporting=true;status.setText(t("Exporting archive…","Εξαγωγή αρχείου…"));
        android.net.Uri uri=data.getData();
        new Thread(()->{
            String error=null;
            try(InputStream input=getAssets().open(ASSET);OutputStream output=getContentResolver().openOutputStream(uri,"w")){
                if(output==null)throw new IOException("Cannot open destination");
                byte[] buffer=new byte[128*1024];int n;while((n=input.read(buffer))!=-1)output.write(buffer,0,n);
                output.flush();
            }catch(Exception e){error=e.getMessage()==null?"Export failed":e.getMessage();}
            String failure=error;runOnUiThread(()->{exporting=false;if(!isDestroyed())status.setText(failure==null?t("ZIP exported. The embedded original remains intact.","Το ZIP εξήχθη. Το ενσωματωμένο πρωτότυπο παραμένει."):t("Export failed: ","Αποτυχία εξαγωγής: ")+failure);});
        },"dedsec-archive-export").start();
    }
}
