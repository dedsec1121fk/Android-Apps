package com.dedsec.fileexplorer;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public final class ExplorerActivity extends Activity {
    private static final int PICK_FOLDER=1, PICK_DESTINATION=2;
    private Uri pendingItem,pendingParent;
    private String pendingName,pendingType;
    private boolean pendingMove;
    private ArrayAdapter<Entry> adapter;
    private EditText search;
    private static final int READ=Intent.FLAG_GRANT_READ_URI_PERMISSION, WRITE=Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ArrayList<String> folders=new ArrayList<>();
    private final ArrayList<Entry> entries=new ArrayList<>();
    private Uri tree;
    private TextView status;
    private ListView files;
    private int generation;
    private boolean greek;

    private static class Entry {
        final String id,name,type;
        final int flags;
        Entry(Cursor c){id=c.getString(0);name=c.getString(1);type=c.getString(2);flags=c.getInt(3);}
        boolean directory(){return Document.MIME_TYPE_DIR.equals(type);}
        @Override public String toString(){return (directory()?"▸  ":"    ")+name;}
    }
    private String tr(String en,String el){return greek?el:en;}
    private Button button(LinearLayout row,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(0xffdfc5ff);
        b.setOnClickListener(v->action.run());row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;
    }
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        String lang=getIntent().getStringExtra("launcher_language");
        greek="el".equals(lang==null?Locale.getDefault().getLanguage():lang);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff100c14);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(12+i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),12+i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        TextView title=new TextView(this);title.setText("File Explorer");title.setTextSize(26);title.setTextColor(0xffddbcff);root.addView(title);
        LinearLayout row=new LinearLayout(this);root.addView(row);
        button(row,tr("Location","Τοποθεσία"),()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),PICK_FOLDER));
        button(row,tr("New folder","Νέος φάκελος"),()->{if(tree!=null)nameDialog(null);});
        search=new EditText(this);search.setSingleLine(true);search.setHint(tr("Find in folder","Εύρεση στον φάκελο"));root.addView(search);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(adapter!=null)adapter.getFilter().filter(s);}
            public void afterTextChanged(android.text.Editable s){}
        });
        if(state!=null){pendingItem=state.getParcelable("item");pendingParent=state.getParcelable("parent");pendingName=state.getString("name");pendingType=state.getString("type");pendingMove=state.getBoolean("move");}
        status=new TextView(this);status.setTextColor(Color.WHITE);root.addView(status);
        files=new ListView(this);root.addView(files,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        files.setOnItemClickListener((parent,v,pos,id)->open((Entry)parent.getItemAtPosition(pos)));
        files.setOnItemLongClickListener((parent,v,pos,id)->{actions((Entry)parent.getItemAtPosition(pos));return true;});
        String saved=getPreferences(0).getString("tree",null);
        if(saved!=null){
            tree=Uri.parse(saved);
            if(state!=null&&saved.equals(state.getString("tree"))&&state.getStringArrayList("path")!=null)folders.addAll(state.getStringArrayList("path"));
            if(folders.isEmpty())folders.add(DocumentsContract.getTreeDocumentId(tree));
        }
        list();
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putParcelable("item",pendingItem);b.putParcelable("parent",pendingParent);
        b.putString("name",pendingName);b.putString("type",pendingType);b.putBoolean("move",pendingMove);if(tree!=null){b.putString("tree",tree.toString());b.putStringArrayList("path",new ArrayList<>(folders));}}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==PICK_DESTINATION){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null&&pendingItem!=null){
                Uri dest=data.getData();Uri folder=DocumentsContract.buildDocumentUriUsingTree(dest,DocumentsContract.getTreeDocumentId(dest));
                Uri item=pendingItem,parent=pendingParent;String name=pendingName,type=pendingType;boolean move=pendingMove;
                edit(()->transfer(item,parent,folder,name,type,move));
            }
            pendingItem=null;return;
        }
        if(request!=PICK_FOLDER||result!=RESULT_OK||data==null||data.getData()==null)return;
        try{
            Uri selected=data.getData();getContentResolver().takePersistableUriPermission(selected,data.getFlags()&(READ|WRITE));
            tree=selected;getPreferences(0).edit().putString("tree",tree.toString()).apply();
            folders.clear();folders.add(DocumentsContract.getTreeDocumentId(tree));list();
        }catch(Exception e){error(e);}
    }
    private Uri document(String id){return DocumentsContract.buildDocumentUriUsingTree(tree,id);}
    private String current(){return folders.get(folders.size()-1);}
    private void list(){
        int ticket=++generation;adapter=null;entries.clear();files.setAdapter(null);
        if(tree==null){status.setText(tr("Choose a location to browse.","Επιλέξτε τοποθεσία για περιήγηση."));return;}
        String path=current();Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,path);
        status.setText(tr("Loading…","Φόρτωση…"));
        worker.execute(()->{
            ArrayList<Entry> found=new ArrayList<>();
            String[] columns={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS};
            try(Cursor c=getContentResolver().query(children,columns,null,null,null)){
                if(c==null)throw new java.io.IOException(tr("Provider unavailable","Μη διαθέσιμος πάροχος"));
                while(c.moveToNext())found.add(new Entry(c));
                found.sort(Comparator.comparing((Entry e)->!e.directory()).thenComparing(e->e.name,String.CASE_INSENSITIVE_ORDER));
                runOnUiThread(()->{if(isDestroyed()||ticket!=generation)return;entries.addAll(found);adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>(entries));files.setAdapter(adapter);if(search.length()>0)adapter.getFilter().filter(search.getText().toString());status.setText(path+" · "+found.size());});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&ticket==generation)status.setText(e.getLocalizedMessage());});}
        });
    }
    private void destination(Entry e,boolean move){
        pendingItem=document(e.id);pendingParent=document(current());pendingName=e.name;pendingType=e.type;pendingMove=move;
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),PICK_DESTINATION);
    }
    private void transfer(Uri item,Uri parent,Uri folder,String name,String type,boolean move) throws Exception {
        android.content.ContentResolver resolver=getContentResolver();
        if(move){
            if(!item.getAuthority().equals(folder.getAuthority()))throw new java.io.IOException(tr("Move requires the same storage provider.","Η μετακίνηση απαιτεί τον ίδιο πάροχο αποθήκευσης."));
            if(DocumentsContract.moveDocument(resolver,item,parent,folder)==null)throw new java.io.IOException(tr("Move failed","Η μετακίνηση απέτυχε"));
        }else if(Document.MIME_TYPE_DIR.equals(type)){
            if(!item.getAuthority().equals(folder.getAuthority())||DocumentsContract.copyDocument(resolver,item,folder)==null)throw new java.io.IOException(tr("Folder copy unavailable here","Μη διαθέσιμη αντιγραφή φακέλου εδώ"));
        }else{
            Uri output=DocumentsContract.createDocument(resolver,folder,type,name);
            if(output==null)throw new java.io.IOException(tr("Cannot create copy","Αδυναμία δημιουργίας αντιγράφου"));
            try(java.io.InputStream in=resolver.openInputStream(item);java.io.OutputStream out=resolver.openOutputStream(output)){
                if(in==null||out==null)throw new java.io.IOException(tr("File unavailable","Μη διαθέσιμο αρχείο"));
                byte[] buffer=new byte[65536];int count;while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
            }catch(Exception e){DocumentsContract.deleteDocument(resolver,output);throw e;}
        }
    }
    private void open(Entry e){
        if(e.directory()){folders.add(e.id);list();return;}
        try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(document(e.id),e.type).addFlags(READ));}catch(Exception ex){error(ex);}
    }
    private void error(Exception e){Toast.makeText(this,e.getLocalizedMessage(),Toast.LENGTH_LONG).show();}
    private interface Edit {void run() throws Exception;}
    private void edit(Edit operation){
        worker.execute(()->{try{operation.run();runOnUiThread(()->{if(!isDestroyed())list();});}catch(Exception e){runOnUiThread(()->{if(!isDestroyed())error(e);});}});
    }
    private void nameDialog(Entry e){
        Uri item=document(e==null?current():e.id);
        EditText text=new EditText(this);text.setSingleLine(true);if(e!=null){text.setText(e.name);text.selectAll();}
        new AlertDialog.Builder(this).setTitle(e==null?tr("New folder","Νέος φάκελος"):tr("Rename","Μετονομασία")).setView(text)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
                String name=text.getText().toString().trim();if(name.isEmpty()||name.contains("/"))return;
                edit(()->{Uri result=e==null?DocumentsContract.createDocument(getContentResolver(),item,Document.MIME_TYPE_DIR,name):DocumentsContract.renameDocument(getContentResolver(),item,name);if(result==null)throw new java.io.IOException(tr("Change failed","Η αλλαγή απέτυχε"));});
            }).show();
    }
    private void actions(Entry entry){
        ArrayList<String> names=new ArrayList<>();ArrayList<Runnable> handlers=new ArrayList<>();
        Uri item=document(entry.id);
        if(!entry.directory()||(entry.flags&Document.FLAG_SUPPORTS_COPY)!=0){names.add(tr("Copy to…","Αντιγραφή σε…"));handlers.add(()->destination(entry,false));}
        if((entry.flags&Document.FLAG_SUPPORTS_MOVE)!=0){names.add(tr("Move to…","Μετακίνηση σε…"));handlers.add(()->destination(entry,true));}
        if(!entry.directory()){
            names.add(tr("Share","Κοινοποίηση"));handlers.add(()->{
                Intent send=new Intent(Intent.ACTION_SEND).setType(entry.type).putExtra(Intent.EXTRA_STREAM,item).addFlags(READ);
                send.setClipData(ClipData.newRawUri(entry.name,item));startActivity(Intent.createChooser(send,entry.name));});
        }
        if((entry.flags&Document.FLAG_SUPPORTS_RENAME)!=0){names.add(tr("Rename","Μετονομασία"));handlers.add(()->nameDialog(entry));}
        if((entry.flags&Document.FLAG_SUPPORTS_DELETE)!=0){names.add(tr("Delete","Διαγραφή"));handlers.add(()->new AlertDialog.Builder(this).setTitle(tr("Delete permanently?","Οριστική διαγραφή;")).setMessage(entry.name)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->edit(()->{if(!DocumentsContract.deleteDocument(getContentResolver(),item))throw new java.io.IOException(tr("Delete failed","Η διαγραφή απέτυχε"));})).show());}
        if(!names.isEmpty())new AlertDialog.Builder(this).setTitle(entry.name).setItems(names.toArray(new String[0]),(d,i)->handlers.get(i).run()).show();
    }
    @Override public void onBackPressed(){if(folders.size()>1){folders.remove(folders.size()-1);list();}else super.onBackPressed();}
    @Override protected void onDestroy(){generation++;worker.shutdownNow();super.onDestroy();}
}
