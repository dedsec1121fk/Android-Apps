package com.dedsec.applauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.widget.Toast;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Explicit, small, portable launcher-layout backup through Android SAF.
 * Does NOT read app databases, credentials, tokens, emergency data or keys.
 * This lets users retain launcher preferences when moving from an ephemeral
 * debug signature to their first persistently signed production installation.
 */
final class LauncherLayoutTransfer {
    static final int EXPORT=6018, IMPORT=6019;
    private static final int MAX_BACKUP=16384;
    private LauncherLayoutTransfer(){}

    static void export(Activity a){
        Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE,"DedSecLauncher-Layout.json");
        a.startActivityForResult(intent,EXPORT);
    }
    static void importBackup(Activity a){
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        a.startActivityForResult(intent,IMPORT);
    }
    static boolean onResult(Activity a,int requestCode,int resultCode,Intent result){
        if(requestCode!=EXPORT && requestCode!=IMPORT)return false;
        if(resultCode!=Activity.RESULT_OK || result==null || result.getData()==null)return true;
        Uri selected=result.getData();
        try{
            if(requestCode==EXPORT){
                SharedPreferences p=a.getSharedPreferences("launcher",Activity.MODE_PRIVATE);
                JSONObject j=new JSONObject();
                j.put("format","dedsec-launcher-layout");
                j.put("schema",1);
                j.put("columns",bounded(p.getInt("columns",4),3,7,"columns"));
                j.put("rows",bounded(p.getInt("rows",5),3,8,"rows"));
                j.put("text",bounded(p.getInt("text",12),10,20,"text"));
                j.put("wallpaper",bounded(p.getInt("wallpaper",0),0,1,"wallpaper"));
                j.put("drawer",p.getBoolean("drawer",true));
                j.put("pinned",safePinned(p.getString("pinned","")));
                String locale=a.getSharedPreferences("ui",Activity.MODE_PRIVATE)
                    .getString("language","");
                j.put("language",language(locale));
                byte[] data=(j.toString(2)+"\n").getBytes(StandardCharsets.UTF_8);
                if(data.length>MAX_BACKUP)throw new IllegalArgumentException("Backup too large");
                try(OutputStream output=a.getContentResolver().openOutputStream(selected,"w")){
                    if(output==null)throw new IllegalStateException("No backup destination");
                    output.write(data);
                    output.flush();
                }
                Toast.makeText(a,R.string.layout_exported,Toast.LENGTH_LONG).show();
            }else{
                ByteArrayOutputStream output=new ByteArrayOutputStream();
                try(InputStream in=a.getContentResolver().openInputStream(selected)){
                    if(in==null)throw new IllegalStateException("Cannot open backup");
                    byte[] buf=new byte[2048];int n;
                    while((n=in.read(buf))!=-1){
                        if(output.size()+n>MAX_BACKUP)
                            throw new SecurityException("Backup size limit exceeded");
                        output.write(buf,0,n);
                    }
                }
                JSONObject j=new JSONObject(new String(output.toByteArray(),StandardCharsets.UTF_8));
                if(!"dedsec-launcher-layout".equals(j.getString("format"))
                    || j.getInt("schema")!=1)
                    throw new IllegalArgumentException("Not a DedSec launcher layout backup");
                // Validate the COMPLETE backup before writing any preferences.
                int columns=bounded(j.getInt("columns"),3,7,"columns");
                int rows=bounded(j.getInt("rows"),3,8,"rows");
                int size=bounded(j.getInt("text"),10,20,"text");
                int wall=bounded(j.getInt("wallpaper"),0,1,"wallpaper");
                boolean drawer=j.getBoolean("drawer");
                String pinned=safePinned(j.getString("pinned"));
                String locale=language(j.getString("language"));
                a.getSharedPreferences("launcher",Activity.MODE_PRIVATE).edit()
                    .putInt("columns",columns).putInt("rows",rows)
                    .putInt("text",size).putInt("wallpaper",wall)
                    .putBoolean("drawer",drawer).putString("pinned",pinned)
                    .apply();
                a.getSharedPreferences("ui",Activity.MODE_PRIVATE)
                    .edit().putString("language",locale).apply();
                Toast.makeText(a,R.string.layout_imported,Toast.LENGTH_LONG).show();
                a.recreate();
            }
        }catch(Exception e){
            Toast.makeText(a,a.getString(R.string.error,e.getMessage()),
                Toast.LENGTH_LONG).show();
        }
        return true;
    }
    private static int bounded(int value,int min,int max,String label){
        if(value<min || value>max)throw new IllegalArgumentException("Invalid "+label);
        return value;
    }
    private static String language(String locale){
        if("en".equals(locale) || "el".equals(locale) || "".equals(locale))
            return locale;
        throw new IllegalArgumentException("Invalid language");
    }
    private static String safePinned(String items){
        if(items==null || items.length()>4096)
            throw new IllegalArgumentException("Invalid favorites");
        if(items.isEmpty())return "";
        String[] tokens=items.split("\\|",-1);
        if(tokens.length>80)throw new IllegalArgumentException("Too many favorites");
        StringBuilder validated=new StringBuilder();
        for(String token:tokens){
            if(!token.matches("[a-zA-Z0-9._:-]{1,160}"))
                throw new IllegalArgumentException("Invalid favorite package");
            if(validated.length()>0)validated.append("|");
            validated.append(token);
        }
        return validated.toString();
    }
}
