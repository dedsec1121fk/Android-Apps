package com.dedsec.terminal;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.util.*;
import org.json.*;

/** Storage Access Framework. Only trees explicitly granted to Terminal through its picker. */
final class DocumentApi {
    private static final String[] FIELDS={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,Document.COLUMN_LAST_MODIFIED,Document.COLUMN_SIZE};
    private final DeviceApi device;
    private final TerminalActivity activity;
    private final ContentResolver resolver;
    private final SharedPreferences grants;
    private static final int ACCESS=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    DocumentApi(DeviceApi d,TerminalActivity a){
        device=d;activity=a;
        resolver=a.getContentResolver();
        grants=a.getSharedPreferences("terminal_trees",0);
    }
    private static void require(boolean valid){if(!valid)throw new IllegalArgumentException();}
    private Uri choose()throws Exception{
        Intent result=device.pick(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(ACCESS|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION));
        Uri tree=result.getData();
        require(tree!=null&&"content".equals(tree.getScheme())&&DocumentsContract.isTreeUri(tree));
        int granted=result.getFlags()&ACCESS;
        resolver.takePersistableUriPermission(tree,granted);
        grants.edit().putBoolean(tree.toString(),true).apply();
        return tree;
    }
    private List<Uri> trees(boolean write){
        List<Uri> result=new ArrayList<>();
        for(UriPermission p:resolver.getPersistedUriPermissions()){
            Uri tree=p.getUri();
            if(DocumentsContract.isTreeUri(tree)&&grants.getBoolean(tree.toString(),false)&&p.isReadPermission()
                  &&(!write||p.isWritePermission()))result.add(tree);
        }
        return result;
    }
    private Uri checked(String text,boolean write){
        Uri value=Uri.parse(text);
        require("content".equals(value.getScheme())&&DocumentsContract.isTreeUri(value)
            &&value.getQuery()==null&&value.getFragment()==null);
        for(Uri tree:trees(write)){
            if(!tree.getAuthority().equals(value.getAuthority())||
                !DocumentsContract.getTreeDocumentId(tree).equals(DocumentsContract.getTreeDocumentId(value)))continue;
            String root=DocumentsContract.getTreeDocumentId(tree);
            Uri folder=DocumentsContract.buildDocumentUriUsingTree(tree,root);
            if(tree.equals(value)||folder.equals(value))return folder;
            if(DocumentsContract.isDocumentUri(activity,value)){
                Uri normalized=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getDocumentId(value));
                require(value.equals(normalized));
                // Providers enforce isChildDocument for tree-scoped operations.
                return normalized;
            }
        }
        throw new IllegalArgumentException();
    }
    private JSONObject metadata(Uri tree,Cursor c)throws JSONException{
        Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0));
        return new JSONObject().put("name",c.getString(1)).put("type",c.getString(2))
            .put("uri",doc.toString()).put("last_modified",c.isNull(3)?JSONObject.NULL:c.getLong(3))
            .put("length",c.isNull(4)?JSONObject.NULL:c.getLong(4));
    }
    private JSONObject stat(Uri uri)throws Exception{
        try(Cursor c=resolver.query(uri,FIELDS,null,null,null)){
            if(c==null||!c.moveToFirst())throw new FileNotFoundException();
            return metadata(uri,c);
        }
    }
    private void confirm(String command,Uri uri)throws Exception{
        device.confirm(command,stat(uri).getString("name")+"\n"+uri.toString());
    }
    String run(String name,List<String> args)throws Exception{
        if(name.equals("termux-saf-managedir")){
            require(args.isEmpty());
            return choose().toString();
        }
        if(name.equals("termux-saf-dirs")){
            require(args.isEmpty());
            JSONArray dirs=new JSONArray();
            for(Uri tree:trees(false))dirs.put(tree.toString());
            return dirs.toString();
        }
        String mime="application/octet-stream";
        if(name.equals("termux-saf-create")&&args.size()==4&&args.get(0).equals("-t")){
            args.remove(0);mime=args.remove(0);
            require(mime.matches("[A-Za-z0-9+.-]+/[A-Za-z0-9+.\\\\_-]+")&&!mime.equals(Document.MIME_TYPE_DIR));
        }
        if(name.equals("termux-saf-mkdir")||name.equals("termux-saf-create")){
            require(args.size()==2);
            Uri folder=checked(args.get(0),true);
            String leaf=args.get(1);
            require(!leaf.isEmpty()&&!leaf.contains("/")&&!leaf.contains("\\")&&!leaf.equals(".")&&!leaf.equals("..")&&leaf.length()<=255);
            device.confirm(name,stat(folder).getString("name")+"\n"+leaf);
            Uri made=DocumentsContract.createDocument(resolver,folder,name.endsWith("mkdir")?Document.MIME_TYPE_DIR:mime,leaf);
            if(made==null)throw new IOException();
            return made.toString();
        }
        require(args.size()==1);
        Uri doc=checked(args.get(0),name.equals("termux-saf-rm"));
        switch(name){
            case "termux-saf-stat":return stat(doc).toString();
            case "termux-saf-ls":{
                Uri list=DocumentsContract.buildChildDocumentsUriUsingTree(doc,DocumentsContract.getDocumentId(doc));
                JSONArray entries=new JSONArray();
                try(Cursor c=resolver.query(list,FIELDS,null,null,null)){
                    if(c==null)throw new IOException();
                    while(c.moveToNext()){
                        require(entries.length()<20000);
                        entries.put(metadata(doc,c));
                    }
                }
                return entries.toString();
            }
            case "termux-saf-rm":
                require(!DocumentsContract.getDocumentId(doc).equals(DocumentsContract.getTreeDocumentId(doc)));
                device.confirm(name,device.t("Delete this item and its contents?","Διαγραφή του στοιχείου και των περιεχομένων του;")
                    +"\n"+stat(doc).getString("name")+"\n"+doc);
                if(!DocumentsContract.deleteDocument(resolver,doc))throw new IOException();
                return "";
            case "dedsec-saf-revoke":{
                Uri tree=Uri.parse(args.get(0));
                require(trees(false).contains(tree));
                device.confirm(name,tree.toString());
                resolver.releasePersistableUriPermission(tree,ACCESS);
                grants.edit().remove(tree.toString()).apply();
                return "";
            }
            default:throw new IllegalArgumentException();
        }
    }
    private static void transfer(InputStream source,OutputStream dest)throws IOException{
        if(source==null||dest==null)throw new IOException();
        byte[] chunk=new byte[32768];long bytes=0;
        for(int n;(n=source.read(chunk))!=-1;){
            bytes+=n;
            if(bytes>128L*1024*1024)throw new IOException("128 MiB limit");
            dest.write(chunk,0,n);
        }
    }
    void stream(boolean write,String value,InputStream in,OutputStream out)throws Exception{
        Uri doc=checked(value,write);
        File tmp=File.createTempFile("terminal-transfer-",".part",activity.getCacheDir());
        try{
            if(write){
                try(FileOutputStream file=new FileOutputStream(tmp)){transfer(in,file);}
                device.confirm("termux-saf-write",device.t("Overwrite this file?","Αντικατάσταση αρχείου;")+"\n"
                    +stat(doc).getString("name")+"\n"+doc+"\n"+tmp.length()+" bytes");
                try(InputStream staged=new FileInputStream(tmp);OutputStream selected=resolver.openOutputStream(doc,"wt")){
                    transfer(staged,selected);
                }
                out.write(0);
            }else{
                confirm("termux-saf-read",doc);
                try(InputStream selected=resolver.openInputStream(doc);OutputStream file=new FileOutputStream(tmp)){
                    transfer(selected,file);
                }
                try(FileInputStream staged=new FileInputStream(tmp)){
                    out.write(0);
                    transfer(staged,out);
                }
            }
            out.flush();
        }finally{tmp.delete();}
    }
}
