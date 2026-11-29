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
        final String revision;
        WebsiteStatus(String revision,boolean source,boolean live,boolean known){this.revision=revision;sourceChanged=source;liveChanged=live;liveKnown=known;}
    }
    static WebsiteStatus website(JSONObject bundled)throws Exception{
        String packaged=revision(bundled.getString("revision"));
        String current=revision(commit("dedsec1121fk.github.io").getString("sha"));
        String live="";
        try{live=object(fetch(LIVE,MAX_METADATA)).optString("version","");}catch(Exception ignored){}
        String baseline=bundled.optString("liveVersionAtBuild","");
        boolean known=baseline.matches("[a-f0-9]{24}")&&live.matches("[a-f0-9]{24}");
        return new WebsiteStatus(current,!packaged.equals(current),known&&!baseline.equals(live),known);
    }
    private static final long MAX_WEBSITE=240L*1024*1024;
    static File websiteCache(Context context){return new File(context.getFilesDir(),"offline-website-current.zip");}
    private static boolean allowedAssetHost(URL url){
        if(!"https".equalsIgnoreCase(url.getProtocol()))return false;
        String h=url.getHost().toLowerCase(Locale.ROOT);
        return h.equals("github.com")||h.equals("release-assets.githubusercontent.com")||h.equals("objects.githubusercontent.com")||h.equals("github-releases.githubusercontent.com");
    }
    static synchronized File downloadWebsite(Context context,String requested)throws Exception{
        String rev=revision(requested);
        JSONObject release=object(fetch(API+"dedsec1121fk.github.io/releases/tags/offline-site-"+rev,MAX_METADATA));
        if(release.optBoolean("draft")||!release.getString("tag_name").equals("offline-site-"+rev))throw new IOException("Website snapshot not published");
        JSONArray assets=release.getJSONArray("assets");
        JSONObject match=null;
        for(int i=0;i<assets.length();i++){
            JSONObject item=assets.getJSONObject(i);
            if("dedsec-offline-website.zip".equals(item.optString("name"))&&"uploaded".equals(item.optString("state"))){match=item;break;}
        }
        if(match==null)throw new IOException("Website snapshot unavailable");
        long expected=match.getLong("size");String hash=match.getString("digest");
        if(expected<=1024||expected>MAX_WEBSITE||!hash.matches("sha256:[0-9a-f]{64}"))throw new SecurityException("Invalid snapshot metadata");
        String canonical="https://github.com/dedsec1121fk/dedsec1121fk.github.io/releases/download/offline-site-"+rev+"/dedsec-offline-website.zip";
        if(!canonical.equals(match.getString("browser_download_url")))throw new SecurityException("Unexpected snapshot source");
        File target=websiteCache(context),partial=new File(context.getFilesDir(),"offline-website-current.partial");
        partial.delete();
        try{
            URL url=new URL(canonical);HttpURLConnection connection=null;
            try{
                boolean connected=false;
                for(int redirects=0;redirects<6;redirects++){
                    if(!allowedAssetHost(url))throw new SecurityException("Unsafe snapshot redirect");
                    connection=(HttpURLConnection)url.openConnection();
                    connection.setConnectTimeout(15000);connection.setReadTimeout(30000);connection.setInstanceFollowRedirects(false);
                    connection.setRequestProperty("User-Agent","DedSecLauncherOffline/1");
                    int status=connection.getResponseCode();
                    if(status==200){connected=true;break;}
                    if(status!=301&&status!=302&&status!=303&&status!=307&&status!=308)throw new IOException("Snapshot HTTP "+status);
                    String next=connection.getHeaderField("Location");connection.disconnect();connection=null;
                    if(next==null)throw new IOException("Missing redirect");
                    url=new URL(url,next);
                }
                if(!connected||connection==null)throw new IOException("Too many redirects");
                MessageDigest sha=MessageDigest.getInstance("SHA-256");long size=0;
                try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(partial)){
                    byte[] buffer=new byte[65536];int n;
                    while((n=in.read(buffer))!=-1){
                        size+=n;if(size>expected)throw new IOException("Snapshot exceeds expected size");
                        out.write(buffer,0,n);sha.update(buffer,0,n);
                    }out.getFD().sync();
                }
                StringBuilder hex=new StringBuilder("sha256:");for(byte value:sha.digest())hex.append(String.format(Locale.ROOT,"%02x",value&255));
                if(size!=expected||!hash.equals(hex.toString()))throw new SecurityException("Website snapshot digest mismatch");
            }finally{if(connection!=null)connection.disconnect();}
            try(java.util.zip.ZipFile archive=new java.util.zip.ZipFile(partial)){
                if(archive.getEntry("index.html")==null||archive.getEntry("assets/boot.js")==null||archive.size()>50000)throw new IOException("Incomplete website snapshot");
                long uncompressed=0;
                java.util.Enumeration<? extends java.util.zip.ZipEntry> entries=archive.entries();
                while(entries.hasMoreElements()){
                    java.util.zip.ZipEntry e=entries.nextElement();String name=e.getName();
                    if(name.startsWith("/")||name.contains("\\")||java.util.Arrays.asList(name.split("/")).contains("..")||e.getSize()<0)throw new SecurityException("Unsafe snapshot entry");
                    uncompressed+=e.getSize();if(uncompressed>950000000L)throw new IOException("Snapshot expansion too large");
                }
                java.util.zip.ZipEntry metadata=archive.getEntry(".dedsec-source.json");
                if(metadata==null)throw new IOException("Missing snapshot revision");
                try(InputStream in=archive.getInputStream(metadata)){
                    if(!rev.equals(object(read(in,32768)).getString("revision")))throw new SecurityException("Snapshot revision mismatch");
                }
            }
            // Recheck the current branch before activating a newly downloaded copy.
            if(!rev.equals(revision(commit("dedsec1121fk.github.io").getString("sha"))))throw new IOException("Website changed during download; retry");
            java.nio.file.Files.move(partial.toPath(),target.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return target;
        }finally{partial.delete();}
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
