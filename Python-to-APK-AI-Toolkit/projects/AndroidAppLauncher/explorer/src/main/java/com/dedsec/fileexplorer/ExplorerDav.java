package com.dedsec.fileexplorer;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import android.util.Xml;
import org.xmlpull.v1.XmlPullParser;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Browse a user-selected HTTPS WebDAV collection. Credentials last for this session. */
final class ExplorerDav {
    private final ExplorerActivity activity;
    private final boolean greek;
    private URI root,selected,uploadDirectory;
    private String auth;
    private boolean closed;
    ExplorerDav(ExplorerActivity activity,boolean greek){this.activity=activity;this.greek=greek;}
    private String t(String en,String el){return greek?el:en;}
    void connect(boolean cloud){
        LinearLayout form=new LinearLayout(activity);form.setOrientation(1);int pad=(int)(18*activity.getResources().getDisplayMetrics().density);form.setPadding(pad,0,pad,0);
        EditText url=field(form,"https://server.example/dav/");url.setInputType(17);
        EditText user=field(form,t("Username","Όνομα χρήστη"));EditText password=field(form,t("Password","Κωδικός"));password.setInputType(129);
        new AlertDialog.Builder(activity).setTitle(cloud?t("Cloud storage","Χώρος cloud"):t("Remote storage","Απομακρυσμένος χώρος")).setMessage("WebDAV · HTTPS").setView(form)
            .setNegativeButton(android.R.string.cancel,null)
            .setNeutralButton(cloud?t("Other providers","Άλλοι πάροχοι"):"FTP / FTPS",(d,w)->{if(cloud)activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),3);else activity.ftpBrowser();})
            .setPositiveButton(t("Connect","Σύνδεση"),(d,w)->{
                try{
                    URI address=URI.create(url.getText().toString().trim()).normalize();
                    if(!"https".equalsIgnoreCase(address.getScheme())||address.getHost()==null||address.getUserInfo()!=null||address.getQuery()!=null||address.getFragment()!=null)throw new IOException(t("Enter an HTTPS collection URL","Δώστε διεύθυνση HTTPS"));
                    root=collection(address);
                    if(user.length()>0)auth="Basic "+android.util.Base64.encodeToString((user.getText()+":"+password.getText()).getBytes(StandardCharsets.UTF_8),android.util.Base64.NO_WRAP);
                    browse(root);
                }catch(Exception e){failure(e);}
            }).show();
    }
    private EditText field(LinearLayout form,String hint){EditText field=new EditText(activity);field.setSingleLine(true);field.setHint(hint);form.addView(field);return field;}
    private URI collection(URI uri){String s=uri.toASCIIString();return URI.create(s.endsWith("/")?s:s+"/");}
    private boolean allowed(URI uri){
        return uri.getHost()!=null&&"https".equalsIgnoreCase(uri.getScheme())&&root.getHost().equalsIgnoreCase(uri.getHost())&&(uri.getPort()==-1?443:uri.getPort())==(root.getPort()==-1?443:root.getPort())&&uri.getUserInfo()==null&&uri.getFragment()==null&&(collection(uri).getRawPath().startsWith(root.getRawPath()));
    }
    private final okhttp3.OkHttpClient client=new okhttp3.OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build();
    private okhttp3.Request.Builder request(URI uri)throws Exception{
        if(!allowed(uri))throw new IOException(t("Unexpected server address","Μη αναμενόμενος διακομιστής"));
        okhttp3.Request.Builder builder=new okhttp3.Request.Builder().url(uri.toURL());
        if(auth!=null)builder.header("Authorization",auth);return builder;
    }
    private static class Item{URI uri;String label;boolean dir;}
    private ArrayList<Item> children(URI uri)throws Exception{
        okhttp3.RequestBody body=okhttp3.RequestBody.create(okhttp3.MediaType.parse("application/xml; charset=utf-8"),"<propfind xmlns='DAV:'><prop><displayname/><resourcetype/></prop></propfind>");
        try(okhttp3.Response c=client.newCall(request(uri).header("Depth","1").method("PROPFIND",body).build()).execute()){
            if(c.code()!=207||c.body()==null)throw new IOException("WebDAV HTTP "+c.code());
            ArrayList<Item> items=new ArrayList<>();
            try(InputStream in=c.body().byteStream()){
                XmlPullParser xml=Xml.newPullParser();xml.setInput(in,"UTF-8");Item row=null;
                for(int e=xml.getEventType();e!=XmlPullParser.END_DOCUMENT;e=xml.next()){
                    String name=xml.getName();
                    if(e==XmlPullParser.START_TAG){
                        if("response".equals(name))row=new Item();
                        else if(row!=null&&"href".equals(name))row.uri=uri.resolve(xml.nextText()).normalize();
                        else if(row!=null&&"displayname".equals(name))row.label=xml.nextText();
                        else if(row!=null&&"collection".equals(name))row.dir=true;
                    }else if(e==XmlPullParser.END_TAG&&"response".equals(name)&&row!=null){
                        if(row.uri!=null&&allowed(row.uri)&&!collection(row.uri).equals(collection(uri))){
                            if(row.label==null||row.label.isEmpty())row.label=Uri.parse(row.uri.toString()).getLastPathSegment();
                            items.add(row);if(items.size()>10000)throw new IOException(t("Collection too large","Πολύ μεγάλη συλλογή"));
                        }row=null;
                    }
                }
            }
            items.sort(Comparator.comparing((Item i)->!i.dir).thenComparing(i->i.label,String.CASE_INSENSITIVE_ORDER));return items;
        }
    }
    private void browse(URI uri){
        new Thread(()->{
            try{List<Item> items=children(uri);activity.runOnUiThread(()->{
                if(!alive())return;
                ArrayList<String> labels=new ArrayList<>();for(Item item:items)labels.add((item.dir?"▸  ":"")+item.label);
                AlertDialog.Builder menu=new AlertDialog.Builder(activity).setTitle(uri.getHost()+uri.getPath())
                    .setItems(labels.toArray(new String[0]),(d,i)->{Item item=items.get(i);if(item.dir)browse(collection(item.uri));else{
                        selected=item.uri;activity.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,item.label),4);
                    }}).setNegativeButton(android.R.string.cancel,null);
                menu.setPositiveButton(t("Add","Προσθήκη"),(dialog,n)->new AlertDialog.Builder(activity)
                    .setItems(new String[]{t("Upload file","Μεταφόρτωση αρχείου"),t("New folder","Νέος φάκελος")},(actions,i)->{
                        if(i==0){uploadDirectory=uri;activity.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                            .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),71);}
                        else{EditText name=new EditText(activity);name.setSingleLine(true);new AlertDialog.Builder(activity).setTitle(t("New folder","Νέος φάκελος")).setView(name)
                            .setPositiveButton(android.R.string.ok,(a,b)->write(uri,name.getText().toString(),null)).setNegativeButton(android.R.string.cancel,null).show();}
                    }).show());
                if(!root.equals(uri))menu.setNeutralButton(t("Up","Πάνω"),(d,w)->browse(uri.resolve("../")));menu.show();
            });}catch(Exception e){activity.runOnUiThread(()->failure(e));}
        },"Explorer-DAV-list").start();
    }
    void upload(Uri source){
        URI directory=uploadDirectory;uploadDirectory=null;
        if(directory==null)return;
        try(android.database.Cursor row=activity.getContentResolver().query(source,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(row==null||!row.moveToFirst())throw new IOException(t("Unknown filename","Άγνωστο όνομα αρχείου"));
            write(directory,row.getString(0),source);
        }catch(Exception e){failure(e);}
    }
    private void write(URI directory,String name,Uri source){
        if(name==null||name.isEmpty()||name.equals(".")||name.equals("..")||name.contains("/")||name.contains("\\")){
            failure(new IOException(t("Invalid name","Μη έγκυρο όνομα")));return;
        }
        new Thread(()->{
            try{
                URI target=directory.resolve("./"+Uri.encode(name));
                okhttp3.RequestBody body=source==null?okhttp3.RequestBody.create(null,new byte[0]):new okhttp3.RequestBody(){
                    public okhttp3.MediaType contentType(){return okhttp3.MediaType.parse("application/octet-stream");}
                    public void writeTo(okio.BufferedSink sink)throws IOException{
                        try(InputStream input=activity.getContentResolver().openInputStream(source)){
                            if(input==null)throw new IOException("Unable to read file");
                            byte[] buffer=new byte[65536];int count;
                            while((count=input.read(buffer))!=-1)sink.write(buffer,0,count);
                        }
                    }
                };
                try(okhttp3.Response response=client.newCall(request(target).header("If-None-Match","*").method(source==null?"MKCOL":"PUT",body).build()).execute()){
                    if(!response.isSuccessful())throw new IOException("WebDAV HTTP "+response.code());
                }
                activity.runOnUiThread(()->{if(alive())browse(directory);});
            }catch(Exception e){activity.runOnUiThread(()->failure(e));}
        },"Explorer-DAV-write").start();
    }
    void download(Uri destination){
        URI file=selected;if(file==null)return;
        new Thread(()->{
            try{
                try(okhttp3.Response c=client.newCall(request(file).get().build()).execute()){if(c.code()!=200||c.body()==null)throw new IOException("HTTP "+c.code());
                    try(InputStream in=c.body().byteStream();OutputStream out=activity.getContentResolver().openOutputStream(destination,"wt")){
                        if(out==null)throw new IOException();byte[] buf=new byte[32768];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
                    }
                }
                activity.runOnUiThread(()->{if(alive())Toast.makeText(activity,t("File saved","Το αρχείο αποθηκεύτηκε"),Toast.LENGTH_SHORT).show();});
            }catch(Exception e){activity.runOnUiThread(()->failure(e));}
        },"Explorer-DAV-download").start();
    }
    private boolean alive(){return !closed&&!activity.isFinishing()&&!activity.isDestroyed();}
    void close(){closed=true;auth=null;client.dispatcher().cancelAll();}
    private void failure(Exception error){if(alive())Toast.makeText(activity,String.valueOf(error.getLocalizedMessage()),Toast.LENGTH_LONG).show();}
}
