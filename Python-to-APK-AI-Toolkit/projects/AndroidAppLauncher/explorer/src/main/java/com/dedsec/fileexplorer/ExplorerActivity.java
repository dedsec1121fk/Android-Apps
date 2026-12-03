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
    private volatile int generation;
    private boolean greek;
    private String category="";
    private boolean largestFirst,atHome;
    private LinearLayout browser,root;
    private ScrollView dashboard;
    private TextView heading;
    private int activeTile=-1;
    private final String[] english={"Main storage","SD card","Downloads","Images","Audio","Videos","Documents","Apps","New files","Cloud","Remote","Access from PC","Storage analysis"};
    private final String[] hellenic={"Κύριος χώρος","Κάρτα SD","Λήψεις","Εικόνες","Ήχος","Βίντεο","Έγγραφα","Εφαρμογές","Νέα αρχεία","Cloud","Απομακρυσμένα","Πρόσβαση από PC","Ανάλυση χώρου"};
    private String label(int i){return (greek?hellenic:english)[i];}
    private int dp(int px){return Math.round(getResources().getDisplayMetrics().density*px);}
    private TextView caption(String text,int size,int color){
        TextView view=new TextView(this);view.setText(text);view.setTextSize(size);view.setTextColor(color);view.setGravity(Gravity.CENTER);return view;
    }
    private void selectable(View v){
        android.util.TypedValue value=new android.util.TypedValue();getTheme().resolveAttribute(android.R.attr.selectableItemBackground,value,true);v.setBackgroundResource(value.resourceId);
    }
    private void home(){
        atHome=true;generation++;browser.setVisibility(View.GONE);dashboard.setVisibility(View.VISIBLE);heading.setText("File Explorer");
    }
    private void browse(){
        atHome=false;dashboard.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);
        heading.setText(activeTile>=0?label(activeTile):tr("Files","Αρχεία"));list();
    }
    private void pickFolder(boolean removable){
        android.os.storage.StorageManager manager=getSystemService(android.os.storage.StorageManager.class);
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        if(android.os.Build.VERSION.SDK_INT>=29){
            for(android.os.storage.StorageVolume volume:manager.getStorageVolumes())if(removable?volume.isRemovable():volume.isPrimary()){pick=volume.createOpenDocumentTreeIntent();break;}
        }
        startActivityForResult(pick,PICK_FOLDER);
    }
    private void dashboardAction(int tile){
        activeTile=tile;category="";search.setText("");
        if(tile==0){if(tree!=null)browse();else pickFolder(false);return;}
        if(tile==1){pickFolder(true);return;}
        if(tile==7){startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));return;}
        if(tile==9||tile==10){if(dav!=null)dav.close();dav=new ExplorerDav(this,greek);dav.connect(tile==9);return;}
        if(tile==11){pcAccess();return;}
        if(tile==12){if(tree==null){pickFolder(false);return;}browse();usage();return;}
        if(tree==null){pickFolder(false);return;}
        browse();
    }
    private void makeDashboard(){
        dashboard=new ScrollView(this);
        LinearLayout grid=new LinearLayout(this);grid.setOrientation(1);grid.setPadding(dp(6),dp(10),dp(6),dp(18));dashboard.addView(grid);
        LinearLayout row=null;
        for(int i=0;i<english.length;i++){
            if(i%3==0){row=new LinearLayout(this);row.setGravity(Gravity.START);grid.addView(row,new LinearLayout.LayoutParams(-1,-2));}
            final int tile=i;
            LinearLayout cell=new LinearLayout(this);cell.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);cell.setOrientation(1);cell.setPadding(0,dp(8),0,dp(4));selectable(cell);cell.setOnClickListener(v->dashboardAction(tile));cell.setFocusable(true);
            row.addView(cell,new LinearLayout.LayoutParams(0,-2,1));cell.addView(new ExplorerGlyph(this,i),new LinearLayout.LayoutParams(dp(54),dp(54)));
            cell.addView(caption(label(i),14,0xffeee8f5),new LinearLayout.LayoutParams(-1,-2));
            if(i==0){java.io.File volume=android.os.Environment.getExternalStorageDirectory();
                String used=android.text.format.Formatter.formatShortFileSize(this,volume.getTotalSpace()-volume.getUsableSpace());
                String total=android.text.format.Formatter.formatShortFileSize(this,volume.getTotalSpace());cell.addView(caption(used+" / "+total,11,0xffbaafc7));}
            if(i==1){boolean present=false;for(android.os.storage.StorageVolume volume:getSystemService(android.os.storage.StorageManager.class).getStorageVolumes())if(volume.isRemovable()&&android.os.Environment.MEDIA_MOUNTED.equals(volume.getState()))present=true;
                cell.addView(caption(present?tr("Mounted","Συνδεδεμένη"):tr("No card","Χωρίς κάρτα"),11,0xffbaafc7));}
            if(i==english.length-1)for(int j=i%3;j<2;j++)row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        }
        root.addView(dashboard,new LinearLayout.LayoutParams(-1,0,1));
    }

    private static class Entry {
        final String id,name,type;
        String parentId;
        long modified;
        final int flags;
        final long size;
        Entry(Cursor c){id=c.getString(0);name=c.getString(1);type=c.getString(2);flags=c.getInt(3);size=c.isNull(4)?0:c.getLong(4);modified=c.getLong(5);}
        boolean directory(){return Document.MIME_TYPE_DIR.equals(type);}
        @Override public String toString(){return name;}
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
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(0xff100c14);
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(12+i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),12+i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackgroundColor(0xff211c27);root.addView(bar,new LinearLayout.LayoutParams(-1,dp(54)));
        TextView nav=caption("☰",22,0xffeee4f8);nav.setContentDescription(tr("Navigation","Πλοήγηση"));selectable(nav);bar.addView(nav,new LinearLayout.LayoutParams(dp(52),-1));
        nav.setOnClickListener(v->new AlertDialog.Builder(this).setItems(greek?hellenic:english,(dialog,i)->dashboardAction(i)).show());
        heading=caption("File Explorer",20,0xfffaf5ff);heading.setGravity(Gravity.CENTER_VERTICAL);bar.addView(heading,new LinearLayout.LayoutParams(0,-1,1));
        TextView menu=caption("⋮",24,0xffeee4f8);menu.setContentDescription(tr("Menu","Μενού"));selectable(menu);bar.addView(menu,new LinearLayout.LayoutParams(dp(48),-1));
        menu.setOnClickListener(v->{if(atHome)locations();else more();});
        makeDashboard();
        browser=new LinearLayout(this);browser.setOrientation(1);root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout row=new LinearLayout(this);browser.addView(row);
        button(row,tr("Location","Τοποθεσία"),()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),PICK_FOLDER));
        button(row,tr("New folder","Νέος φάκελος"),()->{if(tree!=null)nameDialog(null);});
        button(row,tr("More","Περισσότερα"),this::more);
        search=new EditText(this);search.setSingleLine(true);search.setHint(tr("Find in folder","Εύρεση στον φάκελο"));browser.addView(search);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(adapter!=null)adapter.getFilter().filter(s);}
            public void afterTextChanged(android.text.Editable s){}
        });
        if(state!=null){pendingItem=state.getParcelable("item");pendingParent=state.getParcelable("parent");pendingName=state.getString("name");pendingType=state.getString("type");pendingMove=state.getBoolean("move");}
        status=new TextView(this);status.setTextColor(Color.WHITE);browser.addView(status);
        files=new ListView(this);browser.addView(files,new LinearLayout.LayoutParams(-1,0,1));setContentView(root);
        files.setOnItemClickListener((parent,v,pos,id)->open((Entry)parent.getItemAtPosition(pos)));
        files.setOnItemLongClickListener((parent,v,pos,id)->{actions((Entry)parent.getItemAtPosition(pos));return true;});
        String saved=getPreferences(0).getString("tree",null);
        if(saved!=null){
            tree=Uri.parse(saved);
            if(state!=null&&saved.equals(state.getString("tree"))&&state.getStringArrayList("path")!=null)folders.addAll(state.getStringArrayList("path"));
            if(folders.isEmpty())folders.add(DocumentsContract.getTreeDocumentId(tree));
        }
        if(state==null||state.getBoolean("home",true))home();else{activeTile=state.getInt("tile",-1);browse();}
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putBoolean("home",atHome);b.putInt("tile",activeTile);b.putParcelable("item",pendingItem);b.putParcelable("parent",pendingParent);
        b.putString("name",pendingName);b.putString("type",pendingType);b.putBoolean("move",pendingMove);if(tree!=null){b.putString("tree",tree.toString());b.putStringArrayList("path",new ArrayList<>(folders));}}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==4){if(result==RESULT_OK&&data!=null&&data.getData()!=null&&dav!=null)dav.download(data.getData());return;}
        if(request==3){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null){
                Uri file=data.getData();
                try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(file,getContentResolver().getType(file)).addFlags(READ));}catch(Exception e){error(e);}
            }
            return;
        }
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
            folders.clear();folders.add(DocumentsContract.getTreeDocumentId(tree));if(activeTile==11){home();pcAccess();}else{browse();if(activeTile==12)usage();}
        }catch(Exception e){error(e);}
    }
    private Uri document(String id){return DocumentsContract.buildDocumentUriUsingTree(tree,id);}
    private String current(){return folders.get(folders.size()-1);}
    private boolean matchesTile(Entry entry,int tile,String relative){
        String type=entry.type==null?"":entry.type;
        switch(tile){
        case 2:return relative.toLowerCase(Locale.ROOT).matches(".*(?:^|/|:)downloads?(?:/.*|$)");
        case 3:return type.startsWith("image/");
        case 4:return type.startsWith("audio/");
        case 5:return type.startsWith("video/");
        case 6:return type.startsWith("text/")||type.equals("application/pdf")||type.contains("document")||type.contains("spreadsheet")||type.contains("presentation")||type.contains("msword")||type.contains("ms-excel")||type.contains("rtf");
        case 8:return true;
        default:return false;
        }
    }
    private ArrayAdapter<Entry> rows(ArrayList<Entry> found){
        return new ArrayAdapter<Entry>(this,android.R.layout.simple_list_item_1,found){
            @Override public View getView(int pos,View recycled,ViewGroup parent){
                Entry entry=getItem(pos);
                LinearLayout row=(LinearLayout)recycled;
                if(row==null){row=new LinearLayout(ExplorerActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(6),dp(12),dp(6));}
                row.removeAllViews();
                int kind=entry.directory()?13:entry.type.startsWith("image/")?3:entry.type.startsWith("audio/")?4:entry.type.startsWith("video/")?5:6;
                row.addView(new ExplorerGlyph(ExplorerActivity.this,kind),new LinearLayout.LayoutParams(dp(42),dp(42)));
                LinearLayout words=new LinearLayout(ExplorerActivity.this);words.setOrientation(1);words.setPadding(dp(12),0,0,0);row.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                TextView name=caption(entry.name,16,0xfff8f2ff);name.setGravity(Gravity.START);words.addView(name);
                String date=entry.modified>0?java.text.DateFormat.getDateInstance().format(new Date(entry.modified)):"";
                TextView meta=caption(entry.directory()?date:android.text.format.Formatter.formatShortFileSize(ExplorerActivity.this,entry.size)+"  "+date,12,0xffbdb2c9);meta.setGravity(Gravity.START);words.addView(meta);
                return row;
            }
        };
    }
    private void list(){
        int ticket=++generation;adapter=null;entries.clear();files.setAdapter(null);
        if(tree==null){status.setText(tr("Choose a location to browse.","Επιλέξτε τοποθεσία για περιήγηση."));return;}
        final boolean sortBySize=largestFirst;final String kind=category;
        String path=current();final int tile=activeTile;final Uri scope=tree;
        final boolean collection=tile>=2&&tile<=6||tile==8;
        status.setText(tr("Loading…","Φόρτωση…"));
        worker.execute(()->{
            ArrayList<Entry> found=new ArrayList<>();
            String[] columns={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED};
            try{
                ArrayDeque<String[]> todo=new ArrayDeque<>();Set<String> seen=new HashSet<>();
                String start=collection?DocumentsContract.getTreeDocumentId(scope):path;
                todo.add(new String[]{start,start});
                while(!todo.isEmpty()){
                    if(ticket!=generation||Thread.currentThread().isInterrupted())return;
                    String[] frame=todo.removeFirst();if(!seen.add(frame[0]))continue;
                    Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(scope,frame[0]);
                    try(Cursor c=getContentResolver().query(children,columns,null,null,null)){
                        if(c==null)throw new java.io.IOException(tr("Provider unavailable","Μη διαθέσιμος πάροχος"));
                        while(c.moveToNext()){Entry entry=new Entry(c);entry.parentId=frame[0];
                            if(!collection)found.add(entry);
                            else if(entry.directory())todo.add(new String[]{entry.id,frame[1]+"/"+entry.name});
                            else if(matchesTile(entry,tile,frame[1]))found.add(entry);
                        }
                    }
                }
                Comparator<Entry> alphabet=Comparator.comparing((Entry e)->e.name,String.CASE_INSENSITIVE_ORDER);
                Comparator<Entry> order=sortBySize?Comparator.comparingLong((Entry e)->e.size).reversed().thenComparing(alphabet):alphabet;
                found.sort(Comparator.comparing((Entry e)->!e.directory()).thenComparing(order));
                if(tile==8){found.sort(Comparator.comparingLong((Entry e)->e.modified).reversed());if(found.size()>100)found.subList(100,found.size()).clear();}
                if(!kind.isEmpty())found.removeIf(e->e.directory()||!e.type.startsWith(kind));
                runOnUiThread(()->{if(isDestroyed()||ticket!=generation)return;entries.addAll(found);adapter=rows(new ArrayList<>(entries));files.setAdapter(adapter);if(search.length()>0)adapter.getFilter().filter(search.getText().toString());status.setText(path+" · "+found.size());});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&ticket==generation)status.setText(e.getLocalizedMessage());});}
        });
    }
    private void destination(Entry e,boolean move){
        pendingItem=document(e.id);pendingParent=document(e.parentId);pendingName=e.name;pendingType=e.type;pendingMove=move;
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
    private ExplorerFtp ftp;
    private ExplorerDav dav;
    private void pcAccess(){
        if(tree==null){pickFolder(false);return;}
        new AlertDialog.Builder(this).setTitle(label(11)).setMessage(tr("Share this folder read-only over FTP on a trusted local network. FTP traffic is unencrypted.","Κοινή χρήση φακέλου μόνο για ανάγνωση μέσω FTP σε έμπιστο τοπικό δίκτυο. Η κίνηση δεν κρυπτογραφείται.")+"\n"+DocumentsContract.getTreeDocumentId(tree))
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Start","Έναρξη"),(d,w)->{
                final Uri location=tree;
                worker.execute(()->{
                    try{ExplorerFtp session=new ExplorerFtp(getContentResolver(),location);
                        runOnUiThread(()->{
                            if(isDestroyed()||isFinishing()||!hasWindowFocus()&&isChangingConfigurations()){session.close();return;}
                            if(ftp!=null)ftp.close();ftp=session;
                            AlertDialog access=new AlertDialog.Builder(this).setTitle(label(11)).setMessage(session.address+"\n"+tr("User","Χρήστης")+": dedsec\n"+tr("Password","Κωδικός")+": "+session.password)
                                .setPositiveButton(tr("Stop sharing","Διακοπή"),null).create();
                            access.setOnDismissListener(dialog->{session.close();if(ftp==session)ftp=null;});access.show();
                        });
                    }catch(Exception e){runOnUiThread(()->{if(!isDestroyed())error(e);});}
                });
            }).show();
    }
    private void more(){
        String[] labels={tr("All files","Όλα τα αρχεία"),tr("Images","Εικόνες"),tr("Videos","Βίντεο"),tr("Audio","Ήχος"),tr("Text","Κείμενο"),
            tr("Sort by size","Κατά μέγεθος"),tr("Sort by name","Κατά όνομα"),tr("Folder usage","Χρήση φακέλου"),tr("Saved locations","Αποθηκευμένες τοποθεσίες"),
            tr("Open document from a provider","Άνοιγμα εγγράφου από πάροχο"),tr("Installed apps","Εγκατεστημένες εφαρμογές")};
        new AlertDialog.Builder(this).setItems(labels,(d,i)->{
            if(i<5){category=new String[]{"","image/","video/","audio/","text/"}[i];list();}
            else if(i==5||i==6){largestFirst=i==5;list();}
            else if(i==7&&tree!=null)usage();
            else if(i==8)locations();
            else if(i==9)startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),3);
            else if(i==10)startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
        }).show();
    }
    private void locations(){
        ArrayList<Uri> uris=new ArrayList<>();
        for(android.content.UriPermission grant:getContentResolver().getPersistedUriPermissions())
            if(grant.isReadPermission()&&DocumentsContract.isTreeUri(grant.getUri()))uris.add(grant.getUri());
        String[] names=new String[uris.size()];for(int i=0;i<names.length;i++)names[i]=DocumentsContract.getTreeDocumentId(uris.get(i));
        new AlertDialog.Builder(this).setTitle(tr("Saved locations","Αποθηκευμένες τοποθεσίες")).setItems(names,(d,i)->{
            tree=uris.get(i);folders.clear();folders.add(names[i]);category="";search.setText("");
            getPreferences(0).edit().putString("tree",tree.toString()).apply();activeTile=0;browse();
        }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void usage(){
        Uri location=tree;String start=current();int token=generation;
        status.setText(tr("Calculating folder size…","Υπολογισμός μεγέθους…"));
        worker.execute(()->{
            ArrayDeque<String> queue=new ArrayDeque<>();Set<String> visited=new HashSet<>();queue.add(start);
            long bytes=0,count=0,unknown=0;
            try{
                while(!queue.isEmpty()){
                    if(Thread.currentThread().isInterrupted())return;
                    String next=queue.removeFirst();if(!visited.add(next))continue;
                    Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(location,next);
                    try(Cursor c=getContentResolver().query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE},null,null,null)){
                        if(c==null)throw new java.io.IOException(tr("Provider unavailable","Μη διαθέσιμος πάροχος"));
                        while(c.moveToNext()){
                            if(Document.MIME_TYPE_DIR.equals(c.getString(1)))queue.addLast(c.getString(0));
                            else{count++;if(c.isNull(2))unknown++;else bytes+=c.getLong(2);}
                        }
                    }
                }
                String result=count+tr(" files · "," αρχεία · ")+android.text.format.Formatter.formatFileSize(this,bytes)
                    +(unknown==0?"":" · "+unknown+tr(" of unknown size"," αγνώστου μεγέθους"));
                runOnUiThread(()->{if(!isDestroyed()&&generation==token)status.setText(result);});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&generation==token)status.setText(e.getLocalizedMessage());});}
        });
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
            Uri parent=document(entry.parentId);
            names.add(tr("Compress to ZIP","Συμπίεση σε ZIP"));handlers.add(()->edit(()->ExplorerArchives.compress(getContentResolver(),item,parent,entry.name)));
            if(entry.name.toLowerCase(Locale.ROOT).endsWith(".zip")){
                names.add(tr("Extract ZIP here","Εξαγωγή ZIP εδώ"));handlers.add(()->edit(()->ExplorerArchives.extract(getContentResolver(),item,parent,entry.name)));
            }
            names.add(tr("Share","Κοινοποίηση"));handlers.add(()->{
                Intent send=new Intent(Intent.ACTION_SEND).setType(entry.type).putExtra(Intent.EXTRA_STREAM,item).addFlags(READ);
                send.setClipData(ClipData.newRawUri(entry.name,item));startActivity(Intent.createChooser(send,entry.name));});
        }
        if((entry.flags&Document.FLAG_SUPPORTS_RENAME)!=0){names.add(tr("Rename","Μετονομασία"));handlers.add(()->nameDialog(entry));}
        if((entry.flags&Document.FLAG_SUPPORTS_DELETE)!=0){names.add(tr("Delete","Διαγραφή"));handlers.add(()->new AlertDialog.Builder(this).setTitle(tr("Delete permanently?","Οριστική διαγραφή;")).setMessage(entry.name)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->edit(()->{if(!DocumentsContract.deleteDocument(getContentResolver(),item))throw new java.io.IOException(tr("Delete failed","Η διαγραφή απέτυχε"));})).show());}
        if(!names.isEmpty())new AlertDialog.Builder(this).setTitle(entry.name).setItems(names.toArray(new String[0]),(d,i)->handlers.get(i).run()).show();
    }
    @Override public void onBackPressed(){if(atHome){super.onBackPressed();return;}if((activeTile==0||activeTile==1)&&folders.size()>1){folders.remove(folders.size()-1);list();}else home();}
    @Override protected void onDestroy(){generation++;if(ftp!=null)ftp.close();if(dav!=null)dav.close();worker.shutdownNow();super.onDestroy();}
}
