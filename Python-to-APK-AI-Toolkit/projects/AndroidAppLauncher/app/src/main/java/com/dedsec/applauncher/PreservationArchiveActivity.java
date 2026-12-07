package com.dedsec.applauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

public final class PreservationArchiveActivity extends Activity {
    private static final String ZIP="save_dedsec_project.zip";
    private static final int EXPORT=6814;
    private static final class Item {
        final String name,asset;
        final long offset,length;
        Item(String name,String asset,long offset,long length){
            this.name=name;this.asset=asset;this.offset=offset;this.length=length;
        }
    }
    private final Map<String,Item> items=new LinkedHashMap<>();
    private final Item complete=new Item("Save-DedSec-Project.zip",ZIP,0,-1);
    private String pending;
    private TextView status;
    private boolean greek,exporting;
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(LauncherLanguage.wrap(base));}
    private String t(String en,String el){return greek?el:en;}
    private void button(LinearLayout root,String label,Runnable action){
        Button b=new Button(this);b.setAllCaps(false);b.setText(label);
        b.setOnClickListener(v->action.run());root.addView(b);
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        greek="el".equals(LauncherLanguage.current(this));
        pending=state==null?null:state.getString("pending");
        ScrollView scroll=new ScrollView(this);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24,24,24,24);scroll.setBackgroundColor(0xff100a1d);
        TextView title=new TextView(this);title.setText("SAVE DEDSEC PROJECT");
        title.setTextColor(0xffc99ef1);title.setTextSize(24);root.addView(title);
        status=new TextView(this);status.setTextColor(Color.WHITE);
        status.setText(t("Save the complete backup or individual files. The main project export contains the entire tracked repository.","Αποθήκευσε όλο το αντίγραφο ή μεμονωμένα αρχεία. Η εξαγωγή του κύριου έργου περιέχει ολόκληρο το αποθετήριο αρχείων."));root.addView(status);
        items.put(complete.name,complete);
        button(root,t("Export complete ZIP","Εξαγωγή πλήρους ZIP"),()->chooseDestination(complete));
        List<String> repos=new ArrayList<>(),apks=new ArrayList<>();
        try(BufferedReader reader=new BufferedReader(new InputStreamReader(getAssets().open("preservation-index.json"),"UTF-8"))){
            StringBuilder json=new StringBuilder();String line;
            while((line=reader.readLine())!=null)json.append(line);
            JSONArray rows=new JSONArray(json.toString());
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                String path=row.getString("path");
                boolean apk=path.endsWith(".apk");
                String name=apk?path.substring(path.lastIndexOf('/')+1):path.substring(0,path.indexOf('/'))+".tar.gz";
                items.put(name,new Item(name,ZIP,row.getLong("offset"),row.getLong("length")));
                (apk?apks:repos).add(name);
            }
        }catch(IOException|JSONException error){status.setText(t("Could not read the archive index.","Αδυναμία ανάγνωσης ευρετηρίου."));}
        try{
            String[] installers=getAssets().list("restore");
            if(installers!=null)for(String name:installers)if(name.endsWith(".apk")&&!items.containsKey(name)){
                items.put(name,new Item(name,"restore/"+name,0,-1));apks.add(name);
            }
        }catch(IOException ignored){}
        addPicker(root,t("Save individual repository","Αποθήκευση μεμονωμένου αποθετηρίου"),repos);
        addPicker(root,t("Save standalone APK","Αποθήκευση ανεξάρτητου APK"),apks);
        button(root,t("Back","Πίσω"),this::finish);
        scroll.addView(root);LauncherSafeInsets.apply(scroll);setContentView(scroll);
    }
    private void addPicker(LinearLayout root,String title,List<String> names){
        if(names.isEmpty())return;
        Collections.sort(names,String.CASE_INSENSITIVE_ORDER);
        button(root,title,()->new AlertDialog.Builder(this).setTitle(title)
            .setItems(names.toArray(new String[0]),(dialog,n)->chooseDestination(items.get(names.get(n)))).show());
    }
    private void chooseDestination(Item item){
        if(exporting)return;
        pending=item.name;
        String mime=item.name.endsWith(".apk")?"application/vnd.android.package-archive":
            item==complete?"application/zip":"application/gzip";
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(mime).putExtra(Intent.EXTRA_TITLE,item.name),EXPORT);
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);state.putString("pending",pending);
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=EXPORT)return;
        Item item=items.get(pending);pending=null;
        if(result!=RESULT_OK||data==null||data.getData()==null||item==null)return;
        Uri uri=data.getData();exporting=true;
        status.setText(t("Saving ","Αποθήκευση ")+item.name+"…");
        new Thread(()->{
            String message;
            try{
                if(item.length>=0){
                    try(AssetFileDescriptor fd=getAssets().openFd(ZIP);FileInputStream input=fd.createInputStream()){
                        if(input.skip(item.offset)!=item.offset)throw new EOFException();
                        copy(input,uri,item.length);
                    }
                }else try(InputStream input=getAssets().open(item.asset)){copy(input,uri,-1);}
                message=t("Saved ","Αποθηκεύτηκε ")+item.name;
                ModuleNotifications.post(this,"com.dedsec.archive","Save DedSec Project",message);
            }catch(Exception e){
                try{android.provider.DocumentsContract.deleteDocument(getContentResolver(),uri);}catch(Exception ignored){}
                message=t("Save failed. ","Αποτυχία αποθήκευσης. ")+e.getMessage();
            }
            String resultText=message;
            runOnUiThread(()->{exporting=false;if(!isDestroyed())status.setText(resultText);});
        },"dedsec-archive-export").start();
    }
    private void copy(InputStream input,Uri destination,long remaining)throws IOException{
        try(OutputStream output=getContentResolver().openOutputStream(destination,"wt")){
            if(output==null)throw new IOException("Cannot open destination");
            byte[] buffer=new byte[128*1024];
            while(remaining!=0){
                int n=input.read(buffer,0,remaining<0?buffer.length:(int)Math.min(buffer.length,remaining));
                if(n<0){if(remaining>0)throw new EOFException();break;}
                output.write(buffer,0,n);if(remaining>0)remaining-=n;
            }
        }
    }
}
