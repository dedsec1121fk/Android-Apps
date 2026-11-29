package com.dedsec.applauncher;

import android.content.Context;
import android.util.AtomicFile;
import org.json.JSONObject;
import org.json.JSONArray;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Explicit HTTPS checks; data-only updates. Executable app code remains APK-signed. */
final class OfflineContentUpdates {
    private static final String API="https://api.github.com/repos/dedsec1121fk/";
    private static final String LIVE="https://ded-sec.space/startup-manifest.json";
    private static final String SURVIVAL="Offline-Survival-Project";
    private static final String DATABASE="Offline Survival Database.json";
    private static final int MAX_METADATA=4*1024*1024, MAX_DATABASE=32*1024*1024;
    private OfflineContentUpdates(){}
    static byte[] read(InputStream input,int maximum)throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] block=new byte[32768];int n;
        while((n=input.read(block))!=-1){
            if(out.size()+n>maximum)throw new IOException("Update exceeds size limit");
            out.write(block,0,n);
        }
        return out.toByteArray();
    }
    private static byte[] fetch(String url,int maximum)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(12000);c.setReadTimeout(20000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent","DedSecLauncherOffline/1");
        c.setRequestProperty("Cache-Control","no-cache");
        try{
            if(c.getResponseCode()!=200)throw new IOException("Update source HTTP "+c.getResponseCode());
            try(InputStream in=c.getInputStream()){return read(in,maximum);}
        }finally{c.disconnect();}
    }
    static JSONObject object(byte[] bytes)throws Exception{return new JSONObject(new String(bytes,StandardCharsets.UTF_8));}
    private static String revision(String value)throws Exception{
        if(!value.matches("[0-9a-f]{40}"))throw new SecurityException("Invalid source revision");
        return value;
    }
    private static JSONObject commit(String repo)throws Exception{
        return object(fetch(API+repo+"/commits/main",MAX_METADATA));
    }
    static final class WebsiteStatus {
        final boolean sourceChanged,liveChanged,liveKnown;
        WebsiteStatus(boolean source,boolean live,boolean known){sourceChanged=source;liveChanged=live;liveKnown=known;}
    }
    static WebsiteStatus website(JSONObject bundled)throws Exception{
        String packaged=revision(bundled.getString("revision"));
        String current=revision(commit("dedsec1121fk.github.io").getString("sha"));
        String live=object(fetch(LIVE,MAX_METADATA)).getString("version");
        if(!live.matches("[0-9a-f]{24}"))throw new IOException("Invalid live website manifest");
        String baseline=bundled.optString("liveVersionAtBuild","");
        boolean known=baseline.matches("[0-9a-f]{24}");
        return new WebsiteStatus(!packaged.equals(current),known&&!baseline.equals(live),known);
    }
    static final class SurvivalStatus {
        final String revision,blob;
        final long size;
        final boolean databaseChanged,sourceChanged;
        SurvivalStatus(String revision,String blob,long size,boolean databaseChanged,boolean sourceChanged){
            this.revision=revision;this.blob=blob;this.size=size;this.databaseChanged=databaseChanged;this.sourceChanged=sourceChanged;
        }
    }
    private static String blob(byte[] bytes)throws Exception{
        MessageDigest sha=MessageDigest.getInstance("SHA-1");
        sha.update(("blob "+bytes.length+"\0").getBytes(StandardCharsets.UTF_8));
        StringBuilder hex=new StringBuilder();
        for(byte value:sha.digest(bytes))hex.append(String.format(Locale.ROOT,"%02x",value&255));
        return hex.toString();
    }
    static SurvivalStatus survival(File root,JSONObject bundled)throws Exception{
        JSONObject latest=commit(SURVIVAL);
        String rev=revision(latest.getString("sha"));
        String tree=revision(latest.getJSONObject("commit").getJSONObject("tree").getString("sha"));
        JSONObject treeJson=object(fetch(API+SURVIVAL+"/git/trees/"+tree,MAX_METADATA));
        if(treeJson.optBoolean("truncated"))throw new IOException("Incomplete source tree");
        JSONArray rows=treeJson.getJSONArray("tree");String hash=null;long size=0;
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(DATABASE.equals(row.optString("path"))&&"blob".equals(row.optString("type"))){
                hash=revision(row.getString("sha"));size=row.getLong("size");break;
            }
        }
        if(hash==null||size<=0||size>MAX_DATABASE)throw new IOException("Invalid database metadata");
        File db=new File(root,DATABASE);
        byte[] local;
        try(InputStream in=new FileInputStream(db)){local=read(in,MAX_DATABASE);}
        return new SurvivalStatus(rev,hash,size,!hash.equals(blob(local)),!rev.equals(revision(bundled.getString("revision"))));
    }
    static synchronized void updateDatabase(File root,SurvivalStatus update)throws Exception{
        byte[] bytes=fetch("https://raw.githubusercontent.com/dedsec1121fk/"+SURVIVAL+"/"+revision(update.revision)+"/Offline%20Survival%20Database.json",MAX_DATABASE);
        if(bytes.length!=update.size||!blob(bytes).equals(update.blob))
            throw new SecurityException("Database source hash mismatch");
        File target=new File(root,DATABASE);
        JSONObject previous;
        try(InputStream in=new FileInputStream(target)){previous=object(read(in,MAX_DATABASE));}
        JSONObject next=object(bytes);
        // A change in schema needs a compatible signed app update instead.
        java.util.Iterator<String> keys=previous.keys();
        while(keys.hasNext()){
            String key=keys.next();
            if(!next.has(key))throw new IOException("Database schema changed; update the launcher");
            Object old=previous.get(key),value=next.get(key);
            if((old instanceof JSONObject&&!(value instanceof JSONObject))||(old instanceof JSONArray&&!(value instanceof JSONArray)))
                throw new IOException("Database schema changed; update the launcher");
        }
        JSONObject languages=next.getJSONObject("languages");
        for(String language:new String[]{"en","el"}){
            JSONArray groups=languages.getJSONObject(language).getJSONArray("source_groups");
            if(groups.length()==0)throw new IOException("Empty language database");
            for(int i=0;i<groups.length();i++){
                JSONObject group=groups.getJSONObject(i);
                String path=group.getString("path");
                if(path.isEmpty()||path.startsWith("/")||path.contains("..")||path.contains("\\"))
                    throw new IOException("Invalid database source path");
                JSONArray records=group.getJSONArray("records");
                for(int n=0;n<records.length();n++)records.getJSONObject(n);
            }
        }
        AtomicFile atomic=new AtomicFile(target);
        FileOutputStream out=null;
        try{out=atomic.startWrite();out.write(bytes);atomic.finishWrite(out);}
        catch(Exception e){if(out!=null)atomic.failWrite(out);throw e;}
    }
}
