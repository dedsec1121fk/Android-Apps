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
    private static final int PICK_FOLDER=1, PICK_DESTINATION=2, PICK_CLOUD=5;
    private static final int EXPORT_APP=75, EXTRACT_DESTINATION=76;
    private String pendingExportPackage;
    private Uri pendingItem,pendingParent,pendingArchive,pendingArchiveParent;
    private String pendingArchiveName;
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
    private AbsListView files;
    private LinearLayout fileArea,crumbs;
    private TextView searchAction,usageBadge;
    private final TextView[] counters=new TextView[16];
    private Uri measuredTree;
    private final ExecutorService summaryWorker=Executors.newSingleThreadExecutor();
    private final ExecutorService thumbWorker=Executors.newFixedThreadPool(2);
    private final android.util.LruCache<String,android.graphics.Bitmap> thumbs=new android.util.LruCache<String,android.graphics.Bitmap>(4096){
        @Override protected int sizeOf(String key,android.graphics.Bitmap bitmap){return Math.max(1,bitmap.getByteCount()/1024);}
    };
    private volatile int generation;
    private boolean greek;
    private String category="";
    private boolean atHome;
    private int palette;
    private int surface(int purple,int light,int oled){
        return palette==1?light:palette==2?oled:purple;
    }
    private LinearLayout browser,root;
    private ScrollView dashboard;
    private TextView heading,nav,selectAll,refreshAction;
    private LinearLayout topBar;
    private void selectionHeader(boolean selecting){
        nav.setText(selecting?"×":"☰");
        nav.setContentDescription(selecting?tr("Clear selection","Ακύρωση επιλογής"):tr("Navigation","Πλοήγηση"));
        selectAll.setVisibility(selecting?View.VISIBLE:View.GONE);
        refreshAction.setVisibility(selecting?View.GONE:View.VISIBLE);
        if(selecting)searchAction.setVisibility(View.GONE);
        else if(!atHome&&activeTile>=0&&activeTile!=7&&activeTile<9)searchAction.setVisibility(View.VISIBLE);
        topBar.setBackgroundColor(selecting?surface(0xff563b72,0xff145886,0xff303030):surface(0xff211c27,0xff1976ba,0xff111111));
    }
    private void selectVisible(){
        if(adapter==null)return;
        for(int i=0;i<adapter.getCount();i++){
            Entry e=adapter.getItem(i);
            if(e.albumLabel==null)selected.put(e.id,e);
        }
        adapter.notifyDataSetChanged();updateCommands();
    }
    private int activeTile=-1;
    private String album;
    private ExplorerMedia preview;
    private Dialog videoDialog;
    private final String[] english={"Main storage","SD card / USB","Downloads","Images","Audio","Videos","Documents","Apps","New files","Cloud","Remote","Access from PC","Storage analysis","Root"};
    private final String[] hellenic={"Κύριος χώρος","Κάρτα SD / USB","Λήψεις","Εικόνες","Ήχος","Βίντεο","Έγγραφα","Εφαρμογές","Νέα αρχεία","Cloud","Απομακρυσμένα","Πρόσβαση από PC","Ανάλυση χώρου","Root"};
    private String label(int i){return (greek?hellenic:english)[i];}
    private int dp(int px){return Math.round(getResources().getDisplayMetrics().density*px);}
    private TextView caption(String text,int size,int color){
        TextView view=new TextView(this);view.setText(text);view.setTextSize(size);view.setTextColor(palette==1?0xff253341:color);view.setGravity(Gravity.CENTER);return view;
    }
    private void selectable(View v){
        android.util.TypedValue value=new android.util.TypedValue();getTheme().resolveAttribute(android.R.attr.selectableItemBackground,value,true);v.setBackgroundResource(value.resourceId);
    }
    private final LinkedHashMap<String,Entry> selected=new LinkedHashMap<>();
    private final ArrayList<Bundle> clipboard=new ArrayList<>();
    private boolean cutting,pasting;
    private LinearLayout commands;
    private void toggleSelection(Entry e){
        if(e.albumLabel!=null){open(e);return;}
        if(selected.remove(e.id)==null)selected.put(e.id,e);
        adapter.notifyDataSetChanged();updateCommands();
    }
    private void command(int icon,String title,Runnable run){
        LinearLayout cell=new LinearLayout(this);cell.setOrientation(1);cell.setGravity(Gravity.CENTER);
        cell.setContentDescription(title);cell.setFocusable(true);selectable(cell);
        cell.setOnClickListener(v->run.run());
        ImageView symbol=new ImageView(this);symbol.setImageResource(icon);
        symbol.setColorFilter(surface(0xffe6ccff,0xff145886,Color.WHITE));
        cell.addView(symbol,dp(24),dp(24));
        TextView item=caption(title,12,0xffeee0fd);item.setSingleLine(true);
        item.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        item.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cell.addView(item,-1,dp(22));
        commands.addView(cell,new LinearLayout.LayoutParams(0,-1,1));
    }
    private void updateCommands(){
        commands.removeAllViews();commands.setVisibility(View.GONE);selectionHeader(!selected.isEmpty());
        if(atHome||activeTile<0||activeTile==7||activeTile>=9)return;
        boolean location=activeTile==0||activeTile==1;
        if(!selected.isEmpty()){
            ArrayList<Entry> batch=new ArrayList<>(selected.values());Entry first=batch.get(0);
            heading.setText(batch.size()+tr(" selected"," επιλεγμένα"));
            commands.setVisibility(View.VISIBLE);
            command(android.R.drawable.ic_menu_save,tr("Copy","Αντιγραφή"),()->stage(false));
            if(batch.stream().allMatch(e->(e.flags&Document.FLAG_SUPPORTS_MOVE)!=0))
                command(android.R.drawable.ic_menu_directions,tr("Move","Μετακίνηση"),()->stage(true));
            if(batch.size()==1&&(first.flags&Document.FLAG_SUPPORTS_RENAME)!=0)
                command(android.R.drawable.ic_menu_edit,tr("Rename","Μετονομασία"),()->nameDialog(first));
            if(batch.stream().allMatch(e->(e.flags&Document.FLAG_SUPPORTS_DELETE)!=0))
                command(android.R.drawable.ic_menu_delete,tr("Delete","Διαγραφή"),()->{if(batch.size()==1)confirmDelete(first);else deleteBatch(batch);});
            command(android.R.drawable.ic_menu_more,tr("More","Περισσότερα"),()->{if(batch.size()==1)actions(first);else batchActions(batch);});
        }else{
            heading.setText(label(activeTile));
            if(location){
                commands.setVisibility(View.VISIBLE);
                if(!clipboard.isEmpty()){
                    command(android.R.drawable.ic_menu_save,(cutting?tr("Move here","Μετακίνηση εδώ"):tr("Paste","Επικόλληση"))+" ("+clipboard.size()+")",this::paste);
                    command(android.R.drawable.ic_menu_add,tr("New folder","Νέος φάκελος"),()->nameDialog(null));
                    command(android.R.drawable.ic_menu_close_clear_cancel,tr("Cancel","Ακύρωση"),()->{if(!pasting){clipboard.clear();updateCommands();}});
                }else{
                    command(android.R.drawable.ic_menu_add,tr("New","Νέο"),this::newItem);
                    command(android.R.drawable.ic_menu_sort_by_size,tr("Sort by","Ταξινόμηση"),this::sortDialog);
                    command(android.R.drawable.ic_menu_view,tr("Show by","Εμφάνιση ως"),this::showBy);
                    command(android.R.drawable.ic_menu_search,tr("Search","Αναζήτηση"),this::recursiveSearch);
                    command(android.R.drawable.ic_menu_agenda,tr("Select all","Επιλογή όλων"),this::selectVisible);
                }
            }
        }
    }
    private void newItem(){
        new AlertDialog.Builder(this).setTitle(tr("New","Νέο")).setItems(new String[]{tr("New folder","Νέος φάκελος"),tr("New text file","Νέο αρχείο κειμένου")},(d,i)->{if(i==0)nameDialog(null);else newText();}).show();
    }
    private void newText(){
        Uri parent=document(current());
        EditText name=new EditText(this);name.setSingleLine(true);name.setText("notes.txt");name.selectAll();
        new AlertDialog.Builder(this).setTitle(tr("New text file","Νέο αρχείο κειμένου")).setView(name)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
                String value=name.getText().toString().trim();
                if(!validName(value))return;
                edit(()->{if(DocumentsContract.createDocument(getContentResolver(),parent,"text/plain",value)==null)throw new java.io.IOException(value);});
            }).show();
    }
    private boolean validName(String name){
        if(!name.isEmpty()&&!name.contains("/")&&!name.equals(".")&&!name.equals(".."))return true;
        Toast.makeText(this,tr("Enter a valid name","Δώστε έγκυρο όνομα"),Toast.LENGTH_SHORT).show();return false;
    }
    private void sortDialog(){
        SharedPreferences prefs=getPreferences(0);
        String[] names={tr("Name","Όνομα"),tr("Size","Μέγεθος"),tr("Last modified","Τελευταία αλλαγή"),tr("File type","Τύπος αρχείου")};
        LinearLayout options=new LinearLayout(this);options.setOrientation(1);options.setPadding(dp(16),0,dp(16),0);
        RadioGroup group=new RadioGroup(this);options.addView(group);
        for(int n=0;n<names.length;n++){RadioButton b=new RadioButton(this);b.setId(View.generateViewId());b.setText(names[n]);group.addView(b);if(n==prefs.getInt("file_sort",0))group.check(b.getId());}
        CheckBox reverse=new CheckBox(this),first=new CheckBox(this);
        reverse.setText(tr("Reverse sort order","Αντίστροφη ταξινόμηση"));reverse.setChecked(prefs.getBoolean("reverse_sort",false));
        first.setText(tr("Folders first","Πρώτα οι φάκελοι"));first.setChecked(prefs.getBoolean("folders_first",true));
        if(activeTile==0||activeTile==1){options.addView(reverse);options.addView(first);}
        new AlertDialog.Builder(this).setTitle(tr("Sort by","Ταξινόμηση")).setView(options).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->{
                int index=group.indexOfChild(group.findViewById(group.getCheckedRadioButtonId()));
                prefs.edit().putInt("file_sort",Math.max(0,index)).putBoolean("reverse_sort",reverse.isChecked()).putBoolean("folders_first",first.isChecked()).apply();list();
            }).show();
    }
    private void clearSelection(){selected.clear();if(adapter!=null)adapter.notifyDataSetChanged();updateCommands();}
    private void stage(boolean move){
        if(pasting)return;clipboard.clear();cutting=move;
        for(Entry e:selected.values()){
            Bundle b=new Bundle();b.putParcelable("uri",document(e.id));b.putParcelable("parent",document(e.parentId));
            b.putString("name",e.name);b.putString("type",e.type);clipboard.add(b);
        }
        clearSelection();
        if(activeTile!=0&&activeTile!=1){activeTile=0;browse();}
    }
    private void paste(){
        if(pasting||clipboard.isEmpty())return;
        Uri target=document(current());boolean move=cutting;pasting=true;
        ArrayList<Bundle> batch=new ArrayList<>(clipboard);
        worker.execute(()->{
            ArrayList<Bundle> remaining=new ArrayList<>(batch);Exception problem=null;
            try{
                for(Bundle b:batch){Uri src=b.getParcelable("uri"),parent=b.getParcelable("parent");String mime=b.getString("type");
                    if(move&&parent.equals(target))throw new java.io.IOException(tr("Already in this folder","Ήδη σε αυτόν τον φάκελο"));
                    transfer(src,parent,target,b.getString("name"),mime,move);remaining.remove(b);
                }
            }catch(Exception e){problem=e;}
            Exception failed=problem;runOnUiThread(()->{
                if(isDestroyed())return;pasting=false;clipboard.clear();clipboard.addAll(remaining);measuredTree=null;
                if(failed!=null)error(failed);
                if(atHome)refreshCounters();else if(activeTile==0||activeTile==1)list();else updateCommands();
            });
        });
    }
    private void home(){
        adapter=null;
        album=null;selected.clear();commands.setVisibility(View.GONE);
        atHome=true;selectionHeader(false);generation++;browser.setVisibility(View.GONE);dashboard.setVisibility(View.VISIBLE);heading.setText("File Explorer");searchAction.setVisibility(View.GONE);search.setVisibility(View.GONE);
        if(counters[14]!=null)counters[14].setText("("+getPreferences(0).getStringSet("bookmarks",Collections.emptySet()).size()+")");
        refreshCounters();
    }
    private void browse(){
        atHome=false;dashboard.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);
        if(activeTile==12&&tree!=null){analysis();return;}
        ((View)crumbs.getParent().getParent()).setVisibility(View.VISIBLE);searchAction.setVisibility(View.VISIBLE);setFileLayout();heading.setText(activeTile>=0?label(activeTile):tr("Files","Αρχεία"));list();
    }
    private static final int ALL_STORAGE=61;
    private String localAuthority(){return getPackageName()+".explorer.storage";}
    private boolean primaryProvider(Uri uri){return uri!=null&&(localAuthority().equals(uri.getAuthority())||"com.android.externalstorage.documents".equals(uri.getAuthority()));}
    private void useVolume(String volume){
        tree=DocumentsContract.buildTreeDocumentUri(localAuthority(),volume+":");folders.clear();folders.add(volume+":");
        getPreferences(0).edit().putString("tree",tree.toString()).apply();
    }
    private void openStorage(){
        if(SharedStorageProvider.allowed(this)){
            if(activeTile==1){
                ArrayList<String> ids=new ArrayList<>(SharedStorageProvider.volumes(this).keySet());ids.remove("primary");
                if(ids.size()>1){new AlertDialog.Builder(this).setTitle(label(1)).setItems(ids.toArray(new String[0]),(d,n)->{useVolume(ids.get(n));browse();}).show();return;}
                if(ids.isEmpty()){pickFolder(true);return;}useVolume(ids.get(0));
            }else{
                useVolume("primary");
                if(activeTile==2){
                    activeTile=0;
                    if(android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).isDirectory())
                        folders.add("primary:"+android.os.Environment.DIRECTORY_DOWNLOADS);
                    else Toast.makeText(this,tr("Downloads unavailable. Showing main storage.","Οι λήψεις δεν είναι διαθέσιμες. Εμφάνιση κύριου χώρου."),Toast.LENGTH_LONG).show();
                }
            }
            browse();return;
        }
        try{
            if(android.os.Build.VERSION.SDK_INT>=30){
                Intent settings=new Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,Uri.parse("package:"+getPackageName()));
                startActivityForResult(settings,ALL_STORAGE);
            }else requestPermissions(new String[]{android.Manifest.permission.READ_EXTERNAL_STORAGE,android.Manifest.permission.WRITE_EXTERNAL_STORAGE},ALL_STORAGE);
        }catch(RuntimeException e){
            try{startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),ALL_STORAGE);}
            catch(RuntimeException unavailable){limitedStorage();}
        }
    }
    private void limitedStorage(){
        new AlertDialog.Builder(this).setMessage(tr("Enable all files access to browse the storage root, or choose a folder.","Ενεργοποιήστε την πρόσβαση σε όλα τα αρχεία ή επιλέξτε φάκελο."))
            .setPositiveButton(tr("Enable access","Ενεργοποίηση πρόσβασης"),(d,w)->openStorage())
            .setNeutralButton(tr("Choose folder","Επιλογή φακέλου"),(d,w)->pickFolder(activeTile==1))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){
        super.onRequestPermissionsResult(code,permissions,results);
        if(code==ALL_STORAGE){if(SharedStorageProvider.allowed(this))openStorage();else limitedStorage();}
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
        if(tile==13){RootEntry.open(this,greek);return;}
        if(!atHome&&(tile==10||tile==11)){home();}
        selected.clear();commands.setVisibility(View.GONE);activeTile=tile;selectionHeader(false);album=null;category="";search.setText("");
        if(tile==0||tile==1){if(!atHome)home();openStorage();return;}
        if(tile==7){apps();return;}
        if(tile==9){cloudLocations();return;}
        if(tile==10){if(dav!=null)dav.close();dav=new ExplorerDav(this,greek);dav.connect(tile==9);return;}
        if(tile==11){pcAccess();return;}
        if(SharedStorageProvider.allowed(this)){openStorage();return;}
        if(tree==null||!primaryProvider(tree)){if(!atHome)home();openStorage();return;}
        browse();
    }
    private boolean hasRemovable(){
        for(android.os.storage.StorageVolume volume:getSystemService(android.os.storage.StorageManager.class).getStorageVolumes()){
            if(volume.isRemovable()&&(android.os.Environment.MEDIA_MOUNTED.equals(volume.getState())||android.os.Environment.MEDIA_MOUNTED_READ_ONLY.equals(volume.getState())))return true;
        }
        return false;
    }
    private void makeDashboard(){
        dashboard=new ScrollView(this);
        root.addView(dashboard,new LinearLayout.LayoutParams(-1,0,1));
        populateDashboard();
    }
    private boolean removableShown;
    private void populateDashboard(){
        removableShown=hasRemovable();dashboard.removeAllViews();
        LinearLayout grid=new LinearLayout(this);grid.setOrientation(1);grid.setPadding(dp(6),dp(10),dp(6),dp(16));dashboard.addView(grid);
        LinearLayout row=null;
        int width=getResources().getConfiguration().screenWidthDp;
        int columns=width>=600?Math.min(6,Math.max(4,width/124)):3;
        int[] order=removableShown?new int[]{0,1,2,3,4,5,6,7,8,9,10,11,12,14,13}:new int[]{0,2,12,3,4,5,6,7,8,9,10,11,14,15,13};
        for(int pos=0;pos<order.length;pos++){
            if(pos%columns==0){row=new LinearLayout(this);row.setGravity(Gravity.START);grid.addView(row,new LinearLayout.LayoutParams(-1,-2));}
            final int i=order[pos];
            LinearLayout cell=new LinearLayout(this);cell.setGravity(Gravity.CENTER_HORIZONTAL);cell.setOrientation(1);cell.setPadding(dp(2),dp(5),dp(2),dp(7));selectable(cell);cell.setFocusable(true);
            cell.setOnClickListener(v->{if(i==14)bookmarks();else if(i==15)locations();else dashboardAction(i);});
            row.addView(cell,new LinearLayout.LayoutParams(0,-2,1));
            int side=dp(width>=600?70:60);
            cell.addView(new ExplorerGlyph(this,i==13?20:i),new LinearLayout.LayoutParams(side,side));
            String title=i==14?tr("Bookmarks","Σελιδοδείκτες"):i==15?tr("Saved locations","Τοποθεσίες"):label(i);
            TextView tileLabel=caption(title,15,0xffeee8f5);tileLabel.setMaxLines(2);tileLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);cell.addView(tileLabel,new LinearLayout.LayoutParams(-1,-2));
            TextView counter=caption("",12,0xffbaafc7);
            if(palette==1)counter.setTextColor(0xff586c7a);
            counter.setMaxLines(2);cell.addView(counter,-1,-2);
            counters[i]=counter;
            if(i==0||i==12){
                java.io.File volume=android.os.Environment.getExternalStorageDirectory();
                long total=volume.getTotalSpace(),used=Math.max(0,total-volume.getUsableSpace());
                if(total>0){
                    int percent=(int)(100.0*used/total);
                    counter.setText(i==0?sizeText(used)+" / "+sizeText(total):percent+tr("% used","% χρήση"));
                    if(i==0){
                        ProgressBar meter=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
                        meter.setProgress(percent);meter.setProgressTintList(android.content.res.ColorStateList.valueOf(percent>90?0xffdc5544:0xff2997de));
                        cell.addView(meter,dp(82),dp(5));
                    }
                }
            }else if(i==1)counter.setText(tr("Mounted","Συνδεδεμένη"));
            else if(i==7)summaryWorker.execute(()->{
                List<android.content.pm.ApplicationInfo> apps=getPackageManager().getInstalledApplications(0);
                long total=0;for(android.content.pm.ApplicationInfo app:apps){if(Thread.currentThread().isInterrupted())return;total+=Math.max(0,installedApkBytes(app));}
                String summary=sizeText(total)+" ("+apps.size()+")";
                runOnUiThread(()->{if(!isDestroyed()&&counter==counters[7])counter.setText(summary);});
            });
            else if(i<9)counter.setText(tree==null?"": "…");
            else if(i==14)counter.setText("("+getPreferences(0).getStringSet("bookmarks",Collections.emptySet()).size()+")");
            if(pos==order.length-1)for(int j=pos%columns;j<columns-1;j++)row.addView(new View(this),new LinearLayout.LayoutParams(0,1,1));
        }
    }

    private android.os.CancellationSignal counterScan;
    private void refreshCounters(){
        Uri scope=SharedStorageProvider.allowed(this)?DocumentsContract.buildTreeDocumentUri(localAuthority(),"primary:"):tree;
        if(scope==null||scope.equals(measuredTree))return;
        if(counterScan!=null)counterScan.cancel();
        final android.os.CancellationSignal scan=new android.os.CancellationSignal();
        counterScan=scan;
        final boolean hidden=getPreferences(0).getBoolean("hidden_files",false);
        measuredTree=scope;
        summaryWorker.execute(()->{
            long[] totals=new long[9];int[] counts=new int[9];
            ArrayDeque<String[]> pending=new ArrayDeque<>();Set<String> seen=new HashSet<>();
            String start=DocumentsContract.getTreeDocumentId(scope);pending.add(new String[]{start,start});
            try{
                while(!pending.isEmpty()){
                    if(scan.isCanceled()||Thread.currentThread().isInterrupted())return;
                    String[] frame=pending.removeFirst();if(!seen.add(frame[0]))continue;
                    Uri uri=DocumentsContract.buildChildDocumentsUriUsingTree(scope,frame[0]);
                    try(Cursor c=getContentResolver().query(uri,columns(),null,null,null,scan)){
                        if(c==null)throw new IllegalStateException("Folder unavailable");
                        while(c.moveToNext()){
                            scan.throwIfCanceled();
                            Entry entry=new Entry(c);if(entry.name.startsWith(".")&&!hidden)continue;
                            if(entry.directory()){pending.add(new String[]{entry.id,frame[1]+"/"+entry.name});continue;}
                            for(int tile=2;tile<=6;tile++)if(matchesTile(entry,tile,frame[1])){counts[tile]++;totals[tile]+=entry.size;}
                            counts[8]++;
                        }
                    }
                }
                runOnUiThread(()->{if(scan.isCanceled()||isDestroyed()||!scope.equals(measuredTree))return;
                    for(int i=2;i<=6;i++)counters[i].setText(android.text.format.Formatter.formatShortFileSize(this,totals[i])+" ("+counts[i]+")");
                    counters[8].setText("("+Math.min(100,counts[8])+")");});
            }catch(RuntimeException ignored){runOnUiThread(()->{if(!scan.isCanceled()&&scope.equals(measuredTree)){
                measuredTree=null;
                for(int i:new int[]{2,3,4,5,6,8})counters[i].setText("—");
            }});}
        });
    }
    private static String[] columns(){return new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED};}
    private void toolbarMenu(View anchor){
        PopupMenu menu=new PopupMenu(this,anchor);
        menu.getMenu().add(tr("Refresh","Ανανέωση")).setOnMenuItemClickListener(i->{refreshCurrent();return true;});
        menu.getMenu().add(tr("Theme","Θέμα")).setOnMenuItemClickListener(item->{
            String[] options={tr("DedSec purple","Μωβ DedSec"),tr("Classic light","Κλασικό φωτεινό"),"OLED"};
            new AlertDialog.Builder(this).setTitle(tr("Theme","Θέμα")).setSingleChoiceItems(options,palette,(d,index)->{
                getPreferences(0).edit().putInt("palette",index).apply();d.dismiss();recreate();
            }).show();return true;
        });
        menu.getMenu().add(tr("Start in main storage","Εκκίνηση στον κύριο χώρο")).setCheckable(true)
            .setChecked(getPreferences(0).getBoolean("start_in_storage",false))
            .setOnMenuItemClickListener(i->{getPreferences(0).edit().putBoolean("start_in_storage",!i.isChecked()).apply();return true;});
        if(atHome){
            menu.getMenu().add(label(12)).setOnMenuItemClickListener(i->{dashboardAction(12);return true;});
            menu.getMenu().add(tr("Saved locations","Αποθηκευμένες τοποθεσίες")).setOnMenuItemClickListener(i->{locations();return true;});
            menu.getMenu().add(tr("Bookmarks","Σελιδοδείκτες")).setOnMenuItemClickListener(i->{bookmarks();return true;});
        }else if(activeTile==7){
            menu.getMenu().add(tr("System app settings","Ρυθμίσεις εφαρμογών συστήματος")).setOnMenuItemClickListener(i->{startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));return true;});
        }else if(activeTile==9){
            menu.getMenu().add(tr("Add Cloud","Προσθήκη cloud")).setOnMenuItemClickListener(i->{addCloud();return true;});
        }else if(activeTile==12){
            // Refresh is provided by the common menu above.
        }else{
            menu.getMenu().add(getPreferences(0).getBoolean("hidden_files",false)?tr("Hide hidden files","Απόκρυψη κρυφών αρχείων"):tr("Show hidden files","Εμφάνιση κρυφών αρχείων")).setOnMenuItemClickListener(i->{getPreferences(0).edit().putBoolean("hidden_files",!getPreferences(0).getBoolean("hidden_files",false)).apply();measuredTree=null;list();return true;});
            menu.getMenu().add(tr("Sort by","Ταξινόμηση")).setOnMenuItemClickListener(i->{sortDialog();return true;});
            menu.getMenu().add(tr("Select all","Επιλογή όλων")).setOnMenuItemClickListener(i->{selectVisible();return true;});
            menu.getMenu().add(tr("Show by","Εμφάνιση ως")+" · "+(currentGrid()?tr("Grid","Πλέγμα"):tr("List","Λίστα"))).setOnMenuItemClickListener(i->{showBy();return true;});
            if(activeTile==0||activeTile==1)menu.getMenu().add(tr("Bookmark this folder","Σελιδοδείκτης φακέλου")).setOnMenuItemClickListener(i->{
                Set<String> marks=new TreeSet<>(getPreferences(0).getStringSet("bookmarks",Collections.emptySet()));marks.add(document(current()).toString());
                getPreferences(0).edit().putStringSet("bookmarks",marks).apply();Toast.makeText(this,tr("Bookmark saved","Ο σελιδοδείκτης αποθηκεύτηκε"),Toast.LENGTH_SHORT).show();return true;});
            if(activeTile==0||activeTile==1){
                menu.getMenu().add(tr("Search subfolders","Αναζήτηση υποφακέλων")).setOnMenuItemClickListener(i->{recursiveSearch();return true;});
                menu.getMenu().add(tr("New text file","Νέο αρχείο κειμένου")).setOnMenuItemClickListener(i->{newText();return true;});
                menu.getMenu().add(tr("Folders first","Πρώτα οι φάκελοι")).setCheckable(true).setChecked(getPreferences(0).getBoolean("folders_first",true))
                    .setOnMenuItemClickListener(i->{getPreferences(0).edit().putBoolean("folders_first",!i.isChecked()).apply();list();return true;});
                menu.getMenu().add(tr("Reverse sort order","Αντίστροφη ταξινόμηση")).setCheckable(true).setChecked(getPreferences(0).getBoolean("reverse_sort",false))
                    .setOnMenuItemClickListener(i->{getPreferences(0).edit().putBoolean("reverse_sort",!i.isChecked()).apply();list();return true;});
            }
            if(activeTile==0||activeTile==1)menu.getMenu().add(tr("New folder","Νέος φάκελος")).setOnMenuItemClickListener(i->{nameDialog(null);return true;});
            menu.getMenu().add(tr("Change location","Αλλαγή τοποθεσίας")).setOnMenuItemClickListener(i->{pickFolder(false);return true;});
            menu.getMenu().add(tr("More","Περισσότερα")).setOnMenuItemClickListener(i->{more();return true;});
        }
        menu.show();
    }
    private static final class SearchFolder{
        final ArrayList<String> ids;final String label;final Entry file;
        SearchFolder(ArrayList<String> ids,String label){this(ids,label,null);}
        SearchFolder(ArrayList<String> ids,String label,Entry file){this.ids=ids;this.label=label;this.file=file;}
    }
    private void recursiveSearch(){
        if(tree==null||folders.isEmpty())return;
        EditText query=new EditText(this);query.setSingleLine(true);query.setHint(tr("File or folder name","Όνομα αρχείου ή φακέλου"));
        new AlertDialog.Builder(this).setTitle(tr("Search subfolders","Αναζήτηση υποφακέλων")).setView(query)
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(tr("Search","Αναζήτηση"),(dialog,which)->{
                String term=query.getText().toString().trim().toLowerCase(Locale.ROOT);
                if(!term.isEmpty())runRecursiveSearch(term);
            }).show();
    }
    private void runRecursiveSearch(String term){
        final Uri scope=tree;
        final ArrayList<String> start=new ArrayList<>(folders);
        final boolean includeHidden=getPreferences(0).getBoolean("hidden_files",false);
        final android.os.CancellationSignal cancellation=new android.os.CancellationSignal();
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);
        TextView summary=new TextView(this);summary.setPadding(dp(16),dp(12),dp(16),dp(8));
        summary.setText(tr("Searching…","Αναζήτηση…"));panel.addView(summary);
        ListView results=new ListView(this);panel.addView(results,new LinearLayout.LayoutParams(-1,dp(360)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("Search results","Αποτελέσματα αναζήτησης"))
            .setView(panel).setNegativeButton(android.R.string.cancel,null).create();
        if(folderSearch!=null)folderSearch.cancel();
        folderSearch=cancellation;
        dialog.setOnDismissListener(d->{cancellation.cancel();if(folderSearch==cancellation)folderSearch=null;});dialog.show();
        worker.execute(()->{
            final ArrayList<SearchFolder> hits=new ArrayList<>();
            ArrayDeque<SearchFolder> pending=new ArrayDeque<>();Set<String> seen=new HashSet<>();
            pending.add(new SearchFolder(start,folderLabel(start.get(start.size()-1))));
            int scanned=0,skipped=0;boolean limited=false;
            try{
                while(!pending.isEmpty()&&!limited){
                    cancellation.throwIfCanceled();
                    SearchFolder frame=pending.removeFirst();
                    String parent=frame.ids.get(frame.ids.size()-1);
                    if(!seen.add(parent))continue;
                    try(Cursor c=getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(scope,parent),columns(),null,null,null,cancellation)){
                        if(c==null){skipped++;continue;}
                        while(c.moveToNext()){
                            cancellation.throwIfCanceled();
                            if(scanned>=20000||hits.size()>=500){limited=true;break;}
                            scanned++;
                            Entry entry=new Entry(c);entry.parentId=parent;
                            if(entry.name==null||(!includeHidden&&entry.name.startsWith(".")))continue;
                            boolean match=entry.name.toLowerCase(Locale.ROOT).contains(term);
                            if(!entry.directory()&&!match)continue;
                            ArrayList<String> path=new ArrayList<>(frame.ids);
                            String label=frame.label+"/"+entry.name;
                            if(entry.directory()){
                                path.add(entry.id);
                                if(path.size()<start.size()+64)pending.add(new SearchFolder(path,label));else skipped++;
                            }
                            if(match)hits.add(new SearchFolder(path,label,entry.directory()?null:entry));
                        }
                    }catch(SecurityException inaccessible){skipped++;}
                }
                final boolean capped=limited;final int unavailable=skipped;final int total=scanned;
                runOnUiThread(()->{
                    if(isDestroyed()||!dialog.isShowing()||cancellation.isCanceled())return;
                    summary.setText(hits.size()+tr(" results · "," αποτελέσματα · ")+total+tr(" entries scanned"," καταχωρίσεις")
                        +(capped?tr(" · limit reached"," · όριο αναζήτησης"):"")
                        +(unavailable>0?" · "+unavailable+tr(" unavailable folders"," μη διαθέσιμοι φάκελοι"):"")
                        +tr("\nTap for folder · Hold a file to open it.","\nΠατήστε για φάκελο · Κρατήστε πατημένο ένα αρχείο για άνοιγμα."));
                    ArrayList<String> labels=new ArrayList<>();for(SearchFolder hit:hits)labels.add(hit.label);
                    results.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels));
                    results.setOnItemLongClickListener((p,v,n,id)->{
                        SearchFolder hit=hits.get(n);
                        if(hit.file==null||!scope.equals(tree))return false;
                        openWith(hit.file);return true;
                    });
                    results.setOnItemClickListener((p,v,n,id)->{
                        SearchFolder hit=hits.get(n);dialog.dismiss();
                        if(!scope.equals(tree))return;
                        folders.clear();folders.addAll(hit.ids);search.setText("");search.setVisibility(View.GONE);category="";album=null;browse();
                    });
                });
            }catch(android.os.OperationCanceledException ignored){}
            catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing())summary.setText(String.valueOf(e.getLocalizedMessage()));});}
        });
    }
    private boolean currentGrid(){
        SharedPreferences prefs=getPreferences(0);
        return prefs.getBoolean("show_by_grid",activeTile==3?prefs.getBoolean("image_grid",true):prefs.getBoolean("grid",false));
    }
    private void showBy(){
        String[] choices={tr("List","Λίστα"),tr("Grid","Πλέγμα")};
        new AlertDialog.Builder(this).setTitle(tr("Show by","Εμφάνιση ως"))
            .setSingleChoiceItems(choices,currentGrid()?1:0,(d,n)->{
                boolean grid=n==1;
                getPreferences(0).edit().putBoolean("show_by_grid",grid).putBoolean("grid",grid).putBoolean("image_grid",grid).apply();
                d.dismiss();setFileLayout();list();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void refreshCurrent(){
        if(pasting){Toast.makeText(this,tr("Wait for the file operation to finish.","Περιμένετε να ολοκληρωθεί η εργασία αρχείων."),Toast.LENGTH_SHORT).show();return;}
        measuredTree=null;thumbs.evictAll();
        if(atHome){populateDashboard();refreshCounters();return;}
        if(activeTile==7){apps();return;}
        if(activeTile==9){cloudLocations();return;}
        if(activeTile==12){analysis();return;}
        if(files!=null)list();
    }
    private void setFileLayout(){
        boolean grid=currentGrid();
        fileArea.removeAllViews();
        if(grid){GridView g=new GridView(this);g.setNumColumns(GridView.AUTO_FIT);g.setColumnWidth(dp(activeTile==3?106:94));g.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);files=g;}
        else files=new ListView(this);
        fileArea.addView(files,new LinearLayout.LayoutParams(-1,-1));
        files.setOnItemClickListener((parent,v,pos,id)->{Entry e=(Entry)parent.getItemAtPosition(pos);if(selected.isEmpty())open(e);else toggleSelection(e);});
        files.setOnItemLongClickListener((parent,v,pos,id)->{toggleSelection((Entry)parent.getItemAtPosition(pos));return true;});
    }
    private String folderLabel(String id){
        String name=id.substring(Math.max(id.lastIndexOf('/'),id.lastIndexOf(':'))+1);
        return name.isEmpty()?label(0):name;
    }
    private void updateCrumbs(){
        crumbs.removeAllViews();
        crumb("⌂",tr("Home","Αρχική"),this::home);
        if(tree==null)return;
        if(activeTile!=0&&activeTile!=1){crumb(label(activeTile),label(activeTile),()->{if(album!=null){album=null;list();}});if(album!=null)crumb(folderLabel(album),folderLabel(album),()->{});return;}
        for(int i=0;i<folders.size();i++){
            final int depth=i;String id=folders.get(i);String name=id.substring(Math.max(id.lastIndexOf('/'),id.lastIndexOf(':'))+1);
            if(name.isEmpty())name=label(activeTile);
            crumb(name,name,()->{while(folders.size()>depth+1)folders.remove(folders.size()-1);search.setText("");list();});
        }
        HorizontalScrollView trail=(HorizontalScrollView)crumbs.getParent();
        trail.post(()->trail.fullScroll(View.FOCUS_RIGHT));
    }
    private void crumb(String value,String description,Runnable click){
        if(crumbs.getChildCount()>0)crumbs.addView(caption("›",16,0xffb5aabc));
        TextView item=caption(value,15,0xffeadcf7);item.setContentDescription(description);item.setPadding(dp(8),0,dp(8),0);selectable(item);item.setOnClickListener(v->click.run());crumbs.addView(item,new LinearLayout.LayoutParams(-2,-1));
    }
    private static class Entry {
        final String id,name,type;
        String parentId,albumLabel,count;boolean countPending;java.lang.ref.WeakReference<TextView> countView;
        long modified;
        final int flags;
        final long size;final boolean sizeKnown;
        Entry(Cursor c){id=c.getString(0);name=c.isNull(1)?"(unnamed)":c.getString(1);type=c.isNull(2)?"application/octet-stream":c.getString(2);flags=c.getInt(3);sizeKnown=!c.isNull(4)&&c.getLong(4)>=0;size=sizeKnown?c.getLong(4):0;modified=c.getLong(5);}
        boolean directory(){return Document.MIME_TYPE_DIR.equals(type);}
        @Override public String toString(){return albumLabel==null?name:albumLabel;}
    }
    private String tr(String en,String el){return greek?el:en;}
    private Button button(LinearLayout row,String title,Runnable action){
        Button b=new Button(this);b.setText(title);b.setAllCaps(false);b.setTextColor(surface(0xffdfc5ff,0xff50256f,Color.WHITE));
        b.setOnClickListener(v->action.run());row.addView(b,new LinearLayout.LayoutParams(0,-2,1));return b;
    }
    @Override protected void attachBaseContext(Context base){
        super.attachBaseContext(com.dedsec.moduleui.ModuleLanguage.wrap(base));
    }
    @Override public void onCreate(Bundle state){
        palette=getPreferences(0).getInt("palette",1);
        if(palette==1)setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);
        greek="el".equals(com.dedsec.moduleui.ModuleLanguage.current(this));
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(surface(0xff100c14,0xffffffff,Color.BLACK));
        root.setOnApplyWindowInsetsListener((v,i)->{v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());return i;});
        LinearLayout bar=topBar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackgroundColor(surface(0xff211c27,0xfff0f5fa,0xff111111));root.addView(bar,new LinearLayout.LayoutParams(-1,dp(56)));
        nav=caption("☰",22,0xffeee4f8);nav.setContentDescription(tr("Navigation","Πλοήγηση"));selectable(nav);bar.addView(nav,new LinearLayout.LayoutParams(dp(52),-1));
        nav.setOnClickListener(v->{if(selected.isEmpty())navigate();else clearSelection();});
        heading=caption("File Explorer",20,0xfffaf5ff);heading.setSingleLine();heading.setEllipsize(android.text.TextUtils.TruncateAt.END);heading.setGravity(Gravity.CENTER_VERTICAL);bar.addView(heading,new LinearLayout.LayoutParams(0,-1,1));
        searchAction=caption("",25,0xffeee4f8);android.graphics.drawable.Drawable glass=getDrawable(android.R.drawable.ic_menu_search).mutate();glass.setTint(Color.WHITE);glass.setBounds(0,0,dp(26),dp(26));searchAction.setCompoundDrawables(glass,null,null,null);searchAction.setPadding(dp(11),0,0,0);searchAction.setContentDescription(tr("Search","Αναζήτηση"));selectable(searchAction);bar.addView(searchAction,new LinearLayout.LayoutParams(dp(48),-1));
        searchAction.setOnClickListener(v->{boolean open=search.getVisibility()!=View.VISIBLE;search.setVisibility(open?View.VISIBLE:View.GONE);if(open){search.requestFocus();getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);}else search.setText("");});
        TextView refresh=refreshAction=caption("↻",24,0xffeee4f8);refresh.setContentDescription(tr("Refresh","Ανανέωση"));selectable(refresh);bar.addView(refresh,new LinearLayout.LayoutParams(dp(40),-1));refresh.setOnClickListener(v->refreshCurrent());
        TextView menu=caption("⋮",24,0xffeee4f8);menu.setContentDescription(tr("Menu","Μενού"));selectable(menu);bar.addView(menu,new LinearLayout.LayoutParams(dp(48),-1));
        menu.setOnClickListener(this::toolbarMenu);
        selectAll=caption(tr("All","Όλα"),15,Color.WHITE);selectAll.setContentDescription(tr("Select all","Επιλογή όλων"));
        selectable(selectAll);selectAll.setOnClickListener(v->selectVisible());bar.addView(selectAll,3,new LinearLayout.LayoutParams(dp(54),-1));
        if(palette==1)for(int n=0;n<bar.getChildCount();n++)((TextView)bar.getChildAt(n)).setTextColor(Color.WHITE);
        selectionHeader(false);
        makeDashboard();
        browser=new LinearLayout(this);browser.setOrientation(1);root.addView(browser,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setBackgroundColor(surface(0xff211c27,0xfff0f5fa,0xff111111));browser.addView(row,new LinearLayout.LayoutParams(-1,dp(46)));
        HorizontalScrollView trail=new HorizontalScrollView(this);trail.setHorizontalScrollBarEnabled(false);row.addView(trail,new LinearLayout.LayoutParams(0,-1,1));
        crumbs=new LinearLayout(this);crumbs.setGravity(Gravity.CENTER_VERTICAL);trail.addView(crumbs,new HorizontalScrollView.LayoutParams(-2,-1));
        usageBadge=caption("",12,0xffe9dff2);usageBadge.setPadding(dp(8),0,dp(8),0);row.addView(usageBadge);
        usageBadge.setOnClickListener(v->{clearSelection();commands.setVisibility(View.GONE);activeTile=12;browse();});
        search=new EditText(this);search.setSingleLine(true);search.setHint(tr("Find in folder","Εύρεση στον φάκελο"));browser.addView(search);
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(adapter!=null){if(!selected.isEmpty())clearSelection();adapter.getFilter().filter(s);}}
            public void afterTextChanged(android.text.Editable s){}
        });
        if(state!=null){pendingArchive=state.getParcelable("pending_archive");pendingArchiveParent=state.getParcelable("pending_archive_parent");pendingArchiveName=state.getString("pending_archive_name");activeTile=state.getInt("tile",-1);pendingItem=state.getParcelable("item");pendingParent=state.getParcelable("parent");pendingName=state.getString("name");pendingType=state.getString("type");pendingMove=state.getBoolean("move");pendingExportPackage=state.getString("export_package");}
        status=new TextView(this);status.setTextColor(surface(Color.WHITE,0xff253341,Color.WHITE));browser.addView(status);
        fileArea=new LinearLayout(this);browser.addView(fileArea,new LinearLayout.LayoutParams(-1,0,1));commands=new LinearLayout(this);commands.setBackgroundColor(surface(0xff302738,0xffedf4fa,0xff212121));commands.setVisibility(View.GONE);root.addView(commands,-1,dp(60));setContentView(root);
        if(state!=null){ArrayList<Bundle> savedClip=state.getParcelableArrayList("clipboard");if(savedClip!=null)clipboard.addAll(savedClip);cutting=state.getBoolean("cutting");}
        if(!getPreferences(0).getBoolean("dashboard_default_v2",false))getPreferences(0).edit().putBoolean("start_in_storage",false).putBoolean("dashboard_default_v2",true).apply();
        String saved=getPreferences(0).getString("tree",null);
        if(saved!=null){
            tree=Uri.parse(saved);
            if(state!=null&&saved.equals(state.getString("tree"))&&state.getStringArrayList("path")!=null)folders.addAll(state.getStringArrayList("path"));
            if(folders.isEmpty())folders.add(DocumentsContract.getTreeDocumentId(tree));
        }
        if(tree!=null&&localAuthority().equals(tree.getAuthority())&&!SharedStorageProvider.allowed(this)){tree=null;folders.clear();}
        if(state==null&&SharedStorageProvider.allowed(this))useVolume("primary");
        if(state==null&&getIntent().getBooleanExtra("root_tools",false)){
            home();RootEntry.open(this,greek);return;
        }
        if(state==null&&!getIntent().getBooleanExtra("open_dashboard",false)&&SharedStorageProvider.allowed(this)&&getPreferences(0).getBoolean("start_in_storage",false)){
            activeTile=0;browse();return;
        }
        if(state==null||state.getBoolean("home",true)||(tree==null&&activeTile!=7&&activeTile!=9))home();else{activeTile=state.getInt("tile",-1);album=state.getString("album");if(activeTile==9)cloudLocations();else if(activeTile==7)apps();else browse();}
    }
    @Override protected void onResume(){
        super.onResume();
        if(greek!="el".equals(com.dedsec.moduleui.ModuleLanguage.current(this)))recreate();
        else if(atHome&&removableShown!=hasRemovable())refreshCurrent();
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);
        if(intent.getBooleanExtra("root_tools",false)){home();RootEntry.open(this,greek);return;}
        if(Intent.ACTION_MAIN.equals(intent.getAction())||intent.getBooleanExtra("open_dashboard",false)){activeTile=-1;search.setText("");home();}
    }
    @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);if(!pasting)b.putParcelableArrayList("clipboard",clipboard);b.putBoolean("cutting",cutting);b.putBoolean("home",atHome);b.putInt("tile",activeTile);b.putString("album",album);b.putParcelable("item",pendingItem);b.putParcelable("parent",pendingParent);
        b.putParcelable("pending_archive",pendingArchive);
        b.putParcelable("pending_archive_parent",pendingArchiveParent);
        b.putString("pending_archive_name",pendingArchiveName);
        b.putString("export_package",pendingExportPackage);b.putString("name",pendingName);b.putString("type",pendingType);b.putBoolean("move",pendingMove);if(tree!=null){b.putString("tree",tree.toString());b.putStringArrayList("path",new ArrayList<>(folders));}}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request==EXTRACT_DESTINATION){
            Uri source=pendingArchive,sourceParent=pendingArchiveParent;
            String name=pendingArchiveName;
            pendingArchive=null;
            pendingArchiveParent=null;
            pendingArchiveName=null;
            if(result==RESULT_OK&&data!=null&&data.getData()!=null&&source!=null&&name!=null){
                Uri treeUri=data.getData();
                Uri folder=DocumentsContract.buildDocumentUriUsingTree(treeUri,DocumentsContract.getTreeDocumentId(treeUri));
                edit(()->ExplorerArchives.extract(getContentResolver(),source,sourceParent,folder,name));
            }
            return;
        }
        if(request==EXPORT_APP){
            String pkg=pendingExportPackage;pendingExportPackage=null;
            if(result==RESULT_OK&&data!=null&&data.getData()!=null&&pkg!=null)exportApp(pkg,data.getData());return;
        }
        if(request==RemoteFtpBrowser.SAVE_FILE){if(result==RESULT_OK&&data!=null&&data.getData()!=null&&remoteFtp!=null)remoteFtp.save(data.getData());return;}
        if(request==71){if(result==RESULT_OK&&data!=null&&data.getData()!=null&&dav!=null)dav.upload(data.getData());return;}
        if(request==ALL_STORAGE){if(SharedStorageProvider.allowed(this))openStorage();else limitedStorage();return;}
        if(request==PICK_CLOUD){
            if(result==RESULT_OK&&data!=null&&data.getData()!=null){
                try{Uri selected=data.getData();getContentResolver().takePersistableUriPermission(selected,data.getFlags()&(READ|WRITE));
                    Set<String> saved=new LinkedHashSet<>(getPreferences(0).getStringSet("cloud_locations",Collections.emptySet()));saved.add(selected.toString());
                    getPreferences(0).edit().putStringSet("cloud_locations",saved).apply();cloudLocations();
                }catch(Exception e){error(e);}
            }
            return;
        }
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
            folders.clear();folders.add(DocumentsContract.getTreeDocumentId(tree));if(activeTile==11){home();pcAccess();}else{if(activeTile==2)activeTile=0;browse();}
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
        final ArrayList<Entry> source=new ArrayList<>(found);
        return new ArrayAdapter<Entry>(this,android.R.layout.simple_list_item_1,found){
            private final Filter substring=new Filter(){
                @Override protected FilterResults performFiltering(CharSequence query){
                    String token=query==null?"":query.toString().trim().toLowerCase(Locale.ROOT);
                    ArrayList<Entry> hits=new ArrayList<>();
                    for(Entry item:source)if(token.isEmpty()||item.toString().toLowerCase(Locale.ROOT).contains(token))hits.add(item);
                    FilterResults result=new FilterResults();result.values=hits;result.count=hits.size();return result;
                }
                @SuppressWarnings("unchecked")
                @Override protected void publishResults(CharSequence query,FilterResults result){
                    if(atHome||activeTile==7||activeTile>=9||adapter==null||adapter.getFilter()!=this||!Objects.equals(query==null?"":query.toString(),search.getText().toString()))return;
                    if(!selected.isEmpty())clearSelection();
                    adapter.setNotifyOnChange(false);adapter.clear();adapter.addAll((ArrayList<Entry>)result.values);adapter.notifyDataSetChanged();
                    status.setText(result.count==0?tr("No matching files","Δεν βρέθηκαν αρχεία"):"");status.setVisibility(result.count==0?View.VISIBLE:View.GONE);
                }
            };
            @Override public Filter getFilter(){return substring;}
            @Override public View getView(int pos,View recycled,ViewGroup parent){
                Entry entry=getItem(pos);
                boolean grid=parent instanceof GridView;
                LinearLayout row=recycled instanceof LinearLayout?(LinearLayout)recycled:new LinearLayout(ExplorerActivity.this);
                row.removeAllViews();row.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);row.setBackgroundColor(selected.containsKey(entry.id)?surface(0xff514060,0xffdac7ec,0xff454545):Color.TRANSPARENT);row.setOrientation(grid?1:0);row.setGravity(grid?Gravity.TOP|Gravity.CENTER_HORIZONTAL:Gravity.CENTER_VERTICAL);
                row.setPadding(dp(grid?3:12),dp(grid?5:7),dp(grid?3:6),dp(grid?5:7));
                int kind=entry.directory()?13:entry.type==null?6:entry.type.startsWith("image/")?3:entry.type.startsWith("audio/")?4:entry.type.startsWith("video/")?5:6;
                int icon=grid?(activeTile==3?98:56):42;
                FrameLayout preview=new FrameLayout(ExplorerActivity.this);row.addView(preview,new LinearLayout.LayoutParams(activeTile==3&&grid?-1:dp(icon),dp(icon)));
                preview.addView(new ExplorerGlyph(ExplorerActivity.this,kind,entry.name),new FrameLayout.LayoutParams(-1,-1));
                if(kind==3){
                    ImageView thumb=new ImageView(ExplorerActivity.this);thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);preview.addView(thumb,new FrameLayout.LayoutParams(-1,-1));loadThumbnail(entry,thumb,dp(icon));
                }
                LinearLayout words=new LinearLayout(ExplorerActivity.this);words.setOrientation(1);words.setPadding(dp(grid?0:6),0,0,0);
                row.addView(words,grid?new LinearLayout.LayoutParams(-1,-2):new LinearLayout.LayoutParams(0,-2,1));
                TextView name=caption(entry.albumLabel==null?entry.name:entry.albumLabel,grid?13:16,0xfff8f2ff);name.setGravity(grid?Gravity.CENTER:Gravity.START);name.setMaxLines(grid?2:1);name.setEllipsize(android.text.TextUtils.TruncateAt.END);words.addView(name);
                if(!grid){
                    TextView meta=caption(entry.directory()?tr("Folder","Φάκελος"):entry.sizeKnown?sizeText(entry.size):tr("Size unknown","Άγνωστο μέγεθος"),12,0xffbdb2c9);meta.setGravity(Gravity.START);words.addView(meta);
                    if(entry.modified>0){TextView date=caption(java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT).format(new Date(entry.modified)),12,0xffbdb2c9);row.addView(date);}
                }
                if(entry.directory()&&!grid&&localAuthority().equals(tree.getAuthority())){
                    TextView count=(TextView)words.getChildAt(1);
                    loadCount(entry,count);
                }
                if(entry.albumLabel==null){
                    if(!selected.isEmpty()){
                        boolean chosen=selected.containsKey(entry.id);
                        TextView mark=caption(chosen?"☑":"☐",22,0xffddbcff);
                        mark.setContentDescription(chosen?tr("Selected","Επιλεγμένο"):tr("Not selected","Μη επιλεγμένο"));
                        if(grid)preview.addView(mark,new FrameLayout.LayoutParams(dp(28),dp(28),Gravity.END|Gravity.TOP));
                        else row.addView(mark,dp(40),dp(44));
                    }else if(!grid){
                        TextView dots=caption("⋮",22,0xffc6bacf);dots.setContentDescription(tr("Actions for ","Ενέργειες για ")+entry.name);
                        dots.setFocusable(false);selectable(dots);dots.setOnClickListener(v->actions(entry));row.addView(dots,dp(42),dp(48));
                    }
                }
                return row;
            }
        };
    }
    private void loadCount(Entry e,TextView target){
        if(e.count!=null){target.setText(e.count);return;}
        int ticket=generation;
        boolean hidden=getPreferences(0).getBoolean("hidden_files",false);
        e.countView=new java.lang.ref.WeakReference<>(target);
        if(e.countPending)return;
        e.countPending=true;
        thumbWorker.execute(()->{
            if(ticket!=generation)return;
            int n=SharedStorageProvider.visibleCount(this,e.id,hidden,()->generation!=ticket);
            runOnUiThread(()->{
                if(isDestroyed()||ticket!=generation)return;
                e.countPending=false;
                e.count=n<0?tr("Folder","Φάκελος"):n+(n==1?tr(" item"," στοιχείο"):tr(" items"," στοιχεία"));
                TextView latest=e.countView.get();if(latest!=null)latest.setText(e.count);e.countView=null;
            });
        });
    }
    private void loadThumbnail(Entry e,ImageView target,int size){
        Uri uri=document(e.id);
        String key=uri.toString()+"#"+e.modified+"@"+size;
        android.graphics.Bitmap cached=thumbs.get(key);
        if(cached!=null){target.setImageBitmap(cached);return;}
        int ticket=generation;
        thumbWorker.execute(()->{
            if(ticket!=generation)return;
            try{
                android.graphics.Bitmap bitmap=android.os.Build.VERSION.SDK_INT>=29?
                    getContentResolver().loadThumbnail(uri,new android.util.Size(size,size),null):
                    DocumentsContract.getDocumentThumbnail(getContentResolver(),uri,new android.graphics.Point(size,size),null);
                if(bitmap!=null){thumbs.put(key,bitmap);runOnUiThread(()->{if(!isDestroyed()&&generation==ticket)target.setImageBitmap(bitmap);});}
            }catch(Exception ignored){}
        });
    }
    private void navigate(){
        Dialog drawer=new Dialog(this);
        ScrollView scroll=new ScrollView(this);LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setBackgroundColor(surface(0xff211c27,0xfff0f5fa,0xff111111));scroll.addView(panel);
        for(int i=-1;i<english.length;i++){
            int tile=i;LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);selectable(line);line.setPadding(dp(16),0,dp(8),0);
            panel.addView(line,new LinearLayout.LayoutParams(-1,dp(48)));
            line.addView(new ExplorerGlyph(this,i<0?0:i==13?20:i),new LinearLayout.LayoutParams(dp(32),dp(32)));
            TextView title=caption(i<0?tr("Home","Αρχική"):label(i),16,0xffefe7f9);title.setPadding(dp(16),0,0,0);line.addView(title);
            line.setOnClickListener(v->{drawer.dismiss();if(tile<0)home();else dashboardAction(tile);});
        }
        drawer.requestWindowFeature(Window.FEATURE_NO_TITLE);drawer.setContentView(scroll);drawer.show();
        Window win=drawer.getWindow();if(win!=null){win.setGravity(Gravity.START);win.setBackgroundDrawableResource(android.R.color.transparent);win.setLayout(Math.min(dp(304),getResources().getDisplayMetrics().widthPixels-dp(56)),-1);}
    }
    private void list(){
        selected.clear();updateCommands();
        updateCrumbs();
        java.io.File volume=android.os.Environment.getExternalStorageDirectory();
        boolean primary=primaryProvider(tree)&&DocumentsContract.getTreeDocumentId(tree).startsWith("primary:");
        usageBadge.setText(primary&&volume.getTotalSpace()>0?((volume.getTotalSpace()-volume.getUsableSpace())*100/volume.getTotalSpace())+tr("% USED","% ΧΡΗΣΗ"):"");
        status.setVisibility(View.VISIBLE);
        int ticket=++generation;adapter=null;entries.clear();files.setAdapter(null);
        if(tree==null){status.setText(tr("Choose a location to browse.","Επιλέξτε τοποθεσία για περιήγηση."));return;}
        final boolean includeHidden=getPreferences(0).getBoolean("hidden_files",false);
        final int sort=getPreferences(0).getInt("file_sort",0);final String kind=category;
        String path=current();final int tile=activeTile;final Uri scope=tree;final String selectedAlbum=album;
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
                        while(c.moveToNext()){
                            if(ticket!=generation||Thread.currentThread().isInterrupted())return;
                            Entry entry=new Entry(c);if(entry.name.startsWith(".")&&!includeHidden)continue;entry.parentId=frame[0];
                            if(!collection)found.add(entry);
                            else if(entry.directory())todo.add(new String[]{entry.id,frame[1]+"/"+entry.name});
                            else if(matchesTile(entry,tile,frame[1]))found.add(entry);
                        }
                    }
                }
                Comparator<Entry> alphabet=Comparator.comparing((Entry e)->e.name,String.CASE_INSENSITIVE_ORDER);
                Comparator<Entry> order=sort==2?Comparator.comparingLong((Entry e)->e.modified).reversed().thenComparing(alphabet):sort==3?Comparator.comparing((Entry e)->String.valueOf(e.type)).thenComparing(alphabet):sort==1?Comparator.comparingLong((Entry e)->e.size).reversed().thenComparing(alphabet):alphabet;
                if((tile==0||tile==1)&&getPreferences(0).getBoolean("reverse_sort",false))order=order.reversed();
                if(sort==1)order=Comparator.comparing((Entry e)->!e.directory()&&!e.sizeKnown).thenComparing(order);
                if((tile!=0&&tile!=1)||getPreferences(0).getBoolean("folders_first",true))
                    order=Comparator.comparing((Entry e)->!e.directory()).thenComparing(order);
                found.sort(order);
                if(tile==3){
                    if(selectedAlbum!=null)found.removeIf(e->!selectedAlbum.equals(e.parentId));
                    else{
                        Map<String,Entry> covers=new LinkedHashMap<>();Map<String,Integer> counts=new HashMap<>();
                        for(Entry image:found){covers.putIfAbsent(image.parentId,image);counts.put(image.parentId,counts.getOrDefault(image.parentId,0)+1);}
                        found.clear();found.addAll(covers.values());
                        for(Entry cover:found)cover.albumLabel=folderLabel(cover.parentId)+" ("+counts.get(cover.parentId)+")";
                        found.sort(Comparator.comparing(e->e.albumLabel,String.CASE_INSENSITIVE_ORDER));
                    }
                }
                if(tile==8){found.sort(Comparator.comparingLong((Entry e)->e.modified).reversed());if(found.size()>100)found.subList(100,found.size()).clear();}
                if(!kind.isEmpty())found.removeIf(e->e.directory()||!e.type.startsWith(kind));
                runOnUiThread(()->{if(isDestroyed()||ticket!=generation)return;entries.addAll(found);adapter=rows(new ArrayList<>(entries));files.setAdapter(adapter);if(search.length()>0)adapter.getFilter().filter(search.getText().toString());status.setText(found.isEmpty()?tr("Empty folder","Κενός φάκελος"):"");status.setVisibility(found.isEmpty()?View.VISIBLE:View.GONE);});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&ticket==generation)status.setText(e.getLocalizedMessage());});}
        });
    }
    private void destination(Entry e,boolean move){
        pendingItem=document(e.id);pendingParent=document(e.parentId);pendingName=e.name;pendingType=e.type;pendingMove=move;
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),PICK_DESTINATION);
    }
    private void transfer(Uri item,Uri parent,Uri folder,String name,String type,boolean move) throws Exception {
        android.content.ContentResolver resolver=getContentResolver();
        if(Document.MIME_TYPE_DIR.equals(type)&&item.getAuthority().equals(folder.getAuthority())&&
            (DocumentsContract.getDocumentId(item).equals(DocumentsContract.getDocumentId(folder))||DocumentsContract.isChildDocument(resolver,item,folder)))
            throw new java.io.IOException(tr("Choose a folder outside the source","Επιλέξτε φάκελο εκτός της προέλευσης"));
        if(move){
            if(!item.getAuthority().equals(folder.getAuthority()))throw new java.io.IOException(tr("Move requires the same storage provider.","Η μετακίνηση απαιτεί τον ίδιο πάροχο αποθήκευσης."));
            if(DocumentsContract.moveDocument(resolver,item,parent,folder)==null)throw new java.io.IOException(tr("Move failed","Η μετακίνηση απέτυχε"));
        }else{
            copyTree(item,folder,name,type,0,new HashSet<>());
        }
    }
    private void copyTree(Uri src,Uri dest,String name,String type,int depth,Set<Uri> ancestors) throws Exception{
        if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException();
        if(depth>128||!ancestors.add(src))throw new java.io.IOException(tr("Folder nesting limit","Όριο εμφώλευσης φακέλων"));
        android.content.ContentResolver resolver=getContentResolver();
        Uri out=DocumentsContract.createDocument(resolver,dest,type==null?"application/octet-stream":type,name);
        if(out==null)throw new java.io.IOException(tr("Cannot create copy","Αδυναμία δημιουργίας αντιγράφου"));
        // A provider returning the original document must never trigger truncation or cleanup.
        if(src.getAuthority().equals(out.getAuthority()) &&
                DocumentsContract.getDocumentId(src).equals(DocumentsContract.getDocumentId(out)))
            throw new java.io.IOException(tr("Copy points to the original file","Το αντίγραφο δείχνει στο αρχικό αρχείο"));
        try{
            if(Document.MIME_TYPE_DIR.equals(type)){
                String id=DocumentsContract.getDocumentId(src);
                try(Cursor c=resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(src,id),columns(),null,null,null)){
                    if(c==null)throw new java.io.IOException(tr("Folder unavailable","Μη διαθέσιμος φάκελος"));
                    Bundle status=c.getExtras();
                    if(status!=null && (status.getBoolean(DocumentsContract.EXTRA_LOADING,false) ||
                            status.getString(DocumentsContract.EXTRA_ERROR)!=null))
                        throw new java.io.IOException(tr("Folder listing incomplete. Refresh and retry.","Η λίστα φακέλου είναι ελλιπής. Κάντε ανανέωση και δοκιμάστε ξανά."));
                    while(c.moveToNext()){Entry child=new Entry(c);copyTree(DocumentsContract.buildDocumentUriUsingTree(src,child.id),out,child.name,child.type,depth+1,ancestors);}
                }
            }else try(java.io.InputStream in=resolver.openInputStream(src);java.io.OutputStream stream=resolver.openOutputStream(out)){
                if(in==null||stream==null)throw new java.io.IOException(tr("File unavailable","Μη διαθέσιμο αρχείο"));
                byte[] buffer=new byte[65536];int count;while((count=in.read(buffer))!=-1){
                    if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException();
                    stream.write(buffer,0,count);
                }
            }
        }catch(Exception e){try{
            if(!DocumentsContract.deleteDocument(resolver,out))
                e.addSuppressed(new java.io.IOException("Partial copy could not be removed"));
        }catch(Exception cleanup){e.addSuppressed(cleanup);}throw e;}finally{ancestors.remove(src);}
    }
    private void open(Entry e){
        if(e.albumLabel!=null){album=e.parentId;search.setText("");list();return;}
        if(!e.directory()&&e.name.toLowerCase(Locale.ROOT).endsWith(".apk")){
            if(e.sizeKnown&&e.size<256){
                Toast.makeText(this,tr("This APK is incomplete or a Git LFS pointer. Download the original file.",
                    "Το APK είναι ελλιπές ή δείκτης Git LFS. Κατέβασε το αρχικό αρχείο."),Toast.LENGTH_LONG).show();
                return;
            }
            Uri item=document(e.id);
            Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(item,"application/vnd.android.package-archive").addFlags(READ);
            view.setClipData(ClipData.newRawUri(e.name,item));
            try{startActivity(view);}catch(Exception error){error(error);}
            return;
        }
        if(e.type!=null&&e.type.startsWith("video/")){openVideo(e);return;}
        if(e.type!=null&&(e.type.startsWith("image/")||e.type.startsWith("audio/"))){
            String family=e.type.substring(0,e.type.indexOf('/')+1);ArrayList<ExplorerMedia.Item> items=new ArrayList<>();int index=0;
            for(int i=0;i<adapter.getCount();i++){
                Entry entry=adapter.getItem(i);if(entry.type==null||!entry.type.startsWith(family))continue;
                if(entry.id.equals(e.id))index=items.size();
                Runnable delete=(entry.flags&Document.FLAG_SUPPORTS_DELETE)!=0?()->confirmDelete(entry):null;
                items.add(new ExplorerMedia.Item(entry.name,entry.type,document(entry.id),entry.size,delete));
            }
            if(!items.isEmpty()){preview=new ExplorerMedia(this,items,index,greek);preview.show();}return;
        }
        if(e.type!=null&&(e.type.startsWith("text/")||"application/json".equals(e.type)||"application/xml".equals(e.type))){
            new ExplorerText(this,worker,document(e.id),e.name,greek,(e.flags&Document.FLAG_SUPPORTS_WRITE)!=0).open();return;
        }
        if(e.directory()){
            folders.add(e.id);if(search.length()>0)search.setText("");search.setVisibility(View.GONE);list();return;
        }
        if(e.name.toLowerCase(Locale.ROOT).matches(".*[.](zip|jar|cbz)")){previewZip(document(e.id),document(e.parentId),e.name);return;}
        if(ExplorerArchives.supported(e.name)){actions(e);return;}
        try{startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(document(e.id),e.type).addFlags(READ));}catch(Exception ex){error(ex);}
    }
    private void openVideo(Entry entry){
        if(videoDialog!=null)videoDialog.dismiss();
        Uri uri=document(entry.id);
        SharedPreferences playback=getPreferences(0);
        String identity=uri.toString()+"|"+entry.size+"|"+entry.modified;
        int resume=identity.equals(playback.getString("last_video",null))
            ?playback.getInt("last_video_position",0):0;
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_NoActionBar);
        videoDialog=dialog;
        LinearLayout page=new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.BLACK);
        LinearLayout header=new LinearLayout(this);
        Button back=button(header,tr("Back","Πίσω"),dialog::dismiss);
        back.setTextColor(Color.WHITE);
        TextView title=new TextView(this);
        title.setText(entry.name);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setMaxLines(2);
        header.addView(title,new LinearLayout.LayoutParams(0,-1,3));
        page.addView(header,new LinearLayout.LayoutParams(-1,dp(56)));
        FrameLayout screen=new FrameLayout(this);
        VideoView video=new VideoView(this);
        screen.addView(video,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        page.addView(screen,new LinearLayout.LayoutParams(-1,0,1));
        page.setOnApplyWindowInsetsListener((view,insets)->{
            view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        MediaController controls=new MediaController(this);
        video.setMediaController(controls);
        video.setOnPreparedListener(player->{
            if(resume>0&&resume<video.getDuration()-1000)video.seekTo(resume);
            video.start();
        });
        video.setOnErrorListener((player,what,extra)->{
            dialog.dismiss();
            if(!isFinishing()&&!isDestroyed())new AlertDialog.Builder(this).setTitle(entry.name)
                .setMessage(tr("This video could not be played here.","Δεν ήταν δυνατή η αναπαραγωγή αυτού του βίντεο εδώ."))
                .setPositiveButton(tr("Open with…","Άνοιγμα με…"),(d,w)->openWith(entry))
                .setNegativeButton(android.R.string.cancel,null).show();
            return true;
        });
        dialog.setOnDismissListener(d->{
            int position=video.getCurrentPosition(),duration=video.getDuration();
            if(duration>0){
                playback.edit().putString("last_video",identity)
                    .putInt("last_video_position",position>0&&position<duration-1000?position:0).apply();
            }
            controls.hide();
            video.stopPlayback();
            if(videoDialog==dialog)videoDialog=null;
        });
        dialog.setContentView(page);
        dialog.show();
        video.setVideoURI(uri);
    }

    private void openWith(Entry entry){
        Uri item=document(entry.id);
        String type=entry.name.toLowerCase(Locale.ROOT).endsWith(".apk")?"application/vnd.android.package-archive":android.text.TextUtils.isEmpty(entry.type)?"application/octet-stream":entry.type;
        Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(item,type).addFlags(READ);
        view.setClipData(ClipData.newRawUri(entry.name,item));
        try{
            startActivity(Intent.createChooser(view,tr("Open with","Άνοιγμα με")));
        }catch(ActivityNotFoundException failure){
            Toast.makeText(this,tr("No app can open this file","Καμία εφαρμογή δεν ανοίγει αυτό το αρχείο"),Toast.LENGTH_LONG).show();
        }
    }

    private void error(Exception e){Toast.makeText(this,e.getLocalizedMessage(),Toast.LENGTH_LONG).show();}
    private interface Edit {void run() throws Exception;}
    private void edit(Edit operation){
        final int ticket=generation;
        worker.execute(()->{
            Exception failure=null;
            try{operation.run();}catch(Exception e){failure=e;}
            final Exception problem=failure;
            runOnUiThread(()->{
                if(isDestroyed()||isFinishing())return;
                measuredTree=null;
                if(problem!=null)error(problem);
                // A batch can change storage even if its last item failed.
                if(atHome)refreshCounters();
                else if(ticket==generation){
                    if(activeTile==12)analysis();
                    else if(activeTile!=7&&activeTile!=9)list();
                }
            });
        });
    }
    private ExplorerFtp ftp;
    private ExplorerDav dav;
    private RemoteFtpBrowser remoteFtp;
    void ftpBrowser(){
        if(remoteFtp!=null)remoteFtp.close();
        remoteFtp=new RemoteFtpBrowser(this,greek);remoteFtp.show();
    }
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
            else if(i==5||i==6){getPreferences(0).edit().putInt("file_sort",i==5?1:0).apply();list();}
            else if(i==7&&tree!=null)usage();
            else if(i==8)locations();
            else if(i==9)startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),3);
            else if(i==10)startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
        }).show();
    }
    private void cloudLocations(){
        atHome=false;generation++;dashboard.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);heading.setText(label(9));
        ((View)crumbs.getParent().getParent()).setVisibility(View.GONE);search.setVisibility(View.GONE);searchAction.setVisibility(View.GONE);status.setVisibility(View.GONE);
        fileArea.removeAllViews();ScrollView scroll=new ScrollView(this);fileArea.addView(scroll,-1,-1);LinearLayout page=new LinearLayout(this);page.setOrientation(1);scroll.addView(page);
        Set<String> saved=getPreferences(0).getStringSet("cloud_locations",Collections.emptySet());
        Set<String> readable=new HashSet<>();
        for(android.content.UriPermission grant:getContentResolver().getPersistedUriPermissions())
            if(grant.isReadPermission())readable.add(grant.getUri().toString());
        for(String shortcut:new LinkedHashSet<>(saved)){
            Uri loc=Uri.parse(shortcut);
            String document;
            try{document=DocumentsContract.getTreeDocumentId(loc);}catch(RuntimeException invalid){document=null;}
            final String id=document;
            boolean available=id!=null&&readable.contains(shortcut);
            TextView account=analysisLine(page,available?folderLabel(id):tr("Unavailable","Μη διαθέσιμο")+" · "+(id==null?loc.getAuthority():folderLabel(id)),18);account.setPadding(dp(18),dp(14),dp(18),dp(14));selectable(account);
            account.setOnLongClickListener(v->{forgetCloudShortcut(shortcut);return true;});
            if(!available){account.setOnClickListener(v->forgetCloudShortcut(shortcut));continue;}
            account.setOnClickListener(v->{tree=loc;folders.clear();folders.add(id);getPreferences(0).edit().putString("tree",loc.toString()).apply();activeTile=0;browse();});
        }
        if(!saved.isEmpty())analysisLine(page,tr("Hold a location to forget its shortcut","Παρατεταμένο πάτημα για αφαίρεση συντόμευσης"),14);
        TextView add=analysisLine(page,tr("＋  Add a cloud location","＋  Προσθήκη τοποθεσίας cloud"),17);add.setGravity(Gravity.CENTER);selectable(add);add.setOnClickListener(v->addCloud());
    }
    private void forgetCloudShortcut(String shortcut){
        new AlertDialog.Builder(this).setTitle(tr("Forget cloud shortcut?","Αφαίρεση συντόμευσης cloud;"))
            .setMessage(tr("Files and Android permissions stay unchanged.","Τα αρχεία και οι άδειες Android δεν αλλάζουν."))
            .setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,i)->{
                Set<String> saved=new LinkedHashSet<>(getPreferences(0).getStringSet("cloud_locations",Collections.emptySet()));
                saved.remove(shortcut);
                getPreferences(0).edit().putStringSet("cloud_locations",saved).apply();
                cloudLocations();
            }).show();
    }
    private void addCloud(){
        String[] providers={tr("Installed storage providers","Εγκατεστημένοι πάροχοι"),"WebDAV · HTTPS"};
        new AlertDialog.Builder(this).setTitle(tr("Add Cloud","Προσθήκη cloud")).setItems(providers,(d,i)->{
            if(i==0){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),PICK_CLOUD);return;}
            if(dav!=null)dav.close();dav=new ExplorerDav(this,greek);dav.connect(true);
        }).show();
    }
    private android.os.CancellationSignal bookmarkQuery,folderSearch;
    private void openBookmark(String mark){
        if(bookmarkQuery!=null)bookmarkQuery.cancel();
        final android.os.CancellationSignal signal=new android.os.CancellationSignal();
        bookmarkQuery=signal;
        final int ticket=generation;
        worker.execute(()->{
            try{
                signal.throwIfCanceled();
                Uri item=Uri.parse(mark);
                String id=DocumentsContract.getDocumentId(item);
                Uri scope=DocumentsContract.buildTreeDocumentUri(item.getAuthority(),DocumentsContract.getTreeDocumentId(item));
                try(Cursor c=getContentResolver().query(item,new String[]{Document.COLUMN_MIME_TYPE},null,null,null,signal)){
                    if(c==null||!c.moveToFirst()||!Document.MIME_TYPE_DIR.equals(c.getString(0)))throw new IllegalStateException();
                }
                runOnUiThread(()->{
                    if(signal.isCanceled()||isDestroyed()||isFinishing()||ticket!=generation||!atHome)return;
                    bookmarkQuery=null;
                    tree=scope;getPreferences(0).edit().putString("tree",tree.toString()).apply();
                    folders.clear();folders.add(DocumentsContract.getTreeDocumentId(tree));if(!current().equals(id))folders.add(id);
                    activeTile=0;album=null;category="";search.setText("");browse();
                });
            }catch(RuntimeException error){
                runOnUiThread(()->{
                    if(signal.isCanceled()||isDestroyed()||isFinishing()||ticket!=generation||!atHome)return;
                    bookmarkQuery=null;
                    Toast.makeText(this,tr("Folder unavailable","Μη διαθέσιμος φάκελος"),Toast.LENGTH_LONG).show();
                });
            }
        });
    }
    private void bookmarks(){
        List<String> marks=new ArrayList<>(new TreeSet<>(getPreferences(0).getStringSet("bookmarks",Collections.emptySet())));
        ArrayList<String> names=new ArrayList<>();for(String mark:marks){
            try{names.add(DocumentsContract.getDocumentId(Uri.parse(mark)));}
            catch(RuntimeException invalid){names.add(tr("Unavailable bookmark","Μη διαθέσιμος σελιδοδείκτης"));}
        }
        AlertDialog.Builder chooser=new AlertDialog.Builder(this).setTitle(tr("Bookmarks","Σελιδοδείκτες"));
        if(marks.isEmpty())chooser.setMessage(tr("Use the folder menu to save a bookmark.","Αποθηκεύστε έναν σελιδοδείκτη από το μενού φακέλου."));
        else chooser.setItems(names.toArray(new String[0]),(d,n)->openBookmark(marks.get(n))).setNeutralButton(tr("Remove","Αφαίρεση"),(d,w)->new AlertDialog.Builder(this).setItems(names.toArray(new String[0]),(dlg,n)->{marks.remove(n);getPreferences(0).edit().putStringSet("bookmarks",new TreeSet<>(marks)).apply();}).show());
        chooser.setNegativeButton(android.R.string.cancel,null).show();
    }
    private static long installedApkBytes(android.content.pm.ApplicationInfo app){
        // Count only readable base and split APKs. A missing split means the total is unknown.
        if(app.sourceDir==null)return -1;
        try{
            long bytes=new java.io.File(app.sourceDir).length();
            if(bytes<=0)return -1;
            if(app.splitSourceDirs!=null)for(String split:app.splitSourceDirs){
                if(split==null)return -1;
                long length=new java.io.File(split).length();
                if(length<=0||Long.MAX_VALUE-bytes<length)return -1;
                bytes+=length;
            }
            return bytes;
        }catch(SecurityException unavailable){return -1;}
    }
    private void apps(){
        atHome=false;int ticket=++generation;dashboard.setVisibility(View.GONE);browser.setVisibility(View.VISIBLE);
        heading.setText(label(7));search.setVisibility(View.GONE);searchAction.setVisibility(View.GONE);
        ((View)crumbs.getParent().getParent()).setVisibility(View.GONE);fileArea.removeAllViews();
        LinearLayout appPage=new LinearLayout(this);appPage.setOrientation(1);fileArea.addView(appPage,-1,-1);
        EditText appSearch=new EditText(this);appSearch.setSingleLine(true);appSearch.setHint(tr("Search apps or package names","Αναζήτηση εφαρμογών ή πακέτων"));appPage.addView(appSearch,-1,-2);
        CheckBox largest=new CheckBox(this);
        largest.setText(tr("Largest APKs first","Μεγαλύτερα APK πρώτα"));
        largest.setChecked(getPreferences(0).getBoolean("apps_by_size",false));
        largest.setEnabled(false);appPage.addView(largest,-1,-2);
        ListView installed=new ListView(this);appPage.addView(installed,new LinearLayout.LayoutParams(-1,0,1));status.setVisibility(View.VISIBLE);status.setText(tr("Loading…","Φόρτωση…"));
        android.content.pm.PackageManager pm=getPackageManager();
        worker.execute(()->{
            ArrayList<android.content.pm.ApplicationInfo> rows=new ArrayList<>(pm.getInstalledApplications(0));
            Map<String,String> titles=new HashMap<>(),keywords=new HashMap<>();
            Map<String,Long> sizes=new HashMap<>();
            for(android.content.pm.ApplicationInfo app:rows){
                if(ticket!=generation||Thread.currentThread().isInterrupted())return;
                String pkg=app.packageName,title=pkg;
                try{CharSequence loaded=app.loadLabel(pm);if(loaded!=null)title=loaded.toString();}
                catch(RuntimeException removed){/* Package changed while listing. */}
                titles.put(pkg,title);keywords.put(pkg,(title+" "+pkg).toLowerCase(Locale.ROOT));
                sizes.put(pkg,installedApkBytes(app));
            }
            Comparator<android.content.pm.ApplicationInfo> alphabetical=Comparator.comparing(
                (android.content.pm.ApplicationInfo app)->titles.get(app.packageName),String.CASE_INSENSITIVE_ORDER).thenComparing(app->app.packageName);
            rows.sort(Comparator.comparing((android.content.pm.ApplicationInfo app)->(app.flags&android.content.pm.ApplicationInfo.FLAG_SYSTEM)!=0)
                .thenComparing(alphabetical));
            ArrayList<android.content.pm.ApplicationInfo> bySize=new ArrayList<>(rows);
            bySize.sort(Comparator.comparingLong((android.content.pm.ApplicationInfo app)->sizes.get(app.packageName)).reversed().thenComparing(alphabetical));
            runOnUiThread(()->{
                if(ticket!=generation||isDestroyed())return;status.setVisibility(View.GONE);
                counters[7].setText("("+rows.size()+")");
                installed.setAdapter(new ArrayAdapter<android.content.pm.ApplicationInfo>(this,android.R.layout.simple_list_item_1,new ArrayList<>(rows)){
                    public View getView(int pos,View recycled,ViewGroup parent){
                        android.content.pm.ApplicationInfo app=getItem(pos);LinearLayout row=new LinearLayout(ExplorerActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(12),dp(7),dp(12),dp(7));
                        ImageView icon=new ImageView(ExplorerActivity.this);icon.setImageDrawable(app.loadIcon(pm));row.addView(icon,dp(44),dp(44));
                        LinearLayout words=new LinearLayout(ExplorerActivity.this);words.setOrientation(1);words.setPadding(dp(12),0,0,0);row.addView(words);
                        TextView name=caption(titles.get(app.packageName),16,Color.WHITE);name.setGravity(Gravity.START);words.addView(name);
                        long bytes=sizes.get(app.packageName);
                        String size=bytes<0?tr("APK size unavailable","Άγνωστο μέγεθος APK"):"APK · "+sizeText(bytes);
                        TextView pkg=caption(app.packageName+"\n"+size,12,0xffc7b8d5);pkg.setGravity(Gravity.START);words.addView(pkg);return row;
                    }
                });
                @SuppressWarnings("unchecked") ArrayAdapter<android.content.pm.ApplicationInfo> appAdapter=(ArrayAdapter<android.content.pm.ApplicationInfo>)installed.getAdapter();
                Runnable showApps=()->{
                    String query=appSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
                    ArrayList<android.content.pm.ApplicationInfo> matches=new ArrayList<>();
                    for(android.content.pm.ApplicationInfo app:(largest.isChecked()?bySize:rows))
                        if(keywords.get(app.packageName).contains(query))matches.add(app);
                    appAdapter.setNotifyOnChange(false);appAdapter.clear();appAdapter.addAll(matches);appAdapter.notifyDataSetChanged();
                    installed.setSelection(0);
                    status.setText(tr("No matching apps","Δεν βρέθηκαν εφαρμογές"));
                    status.setVisibility(matches.isEmpty()?View.VISIBLE:View.GONE);
                };
                largest.setOnCheckedChangeListener((button,checked)->{
                    getPreferences(0).edit().putBoolean("apps_by_size",checked).apply();showApps.run();
                });
                largest.setEnabled(true);
                appSearch.addTextChangedListener(new android.text.TextWatcher(){
                    public void beforeTextChanged(CharSequence s,int a,int c,int f){}
                    public void afterTextChanged(android.text.Editable e){showApps.run();}
                    public void onTextChanged(CharSequence s,int a,int b,int c){}
                });
                showApps.run();
                installed.setOnItemClickListener((parent,v,pos,id)->{
                    android.content.pm.ApplicationInfo app=appAdapter.getItem(pos);String pkg=app.packageName;
                    Intent launch=pm.getLaunchIntentForPackage(pkg);
                    ArrayList<String> choices=new ArrayList<>();ArrayList<Runnable> handlers=new ArrayList<>();
                    if(launch!=null){choices.add(tr("Open","Άνοιγμα"));handlers.add(()->startActivity(launch));}
                    choices.add(tr("App info","Πληροφορίες εφαρμογής"));handlers.add(()->startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg))));
                    choices.add(tr("Export APK / split APKs","Εξαγωγή APK / split APK"));handlers.add(()->{
                        pendingExportPackage=pkg;boolean splits=app.splitSourceDirs!=null&&app.splitSourceDirs.length>0;
                        Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(splits?"application/zip":"application/vnd.android.package-archive").putExtra(Intent.EXTRA_TITLE,pkg+(splits?".zip":".apk"));
                        startActivityForResult(pick,EXPORT_APP);
                    });
                    choices.add(tr("Uninstall","Απεγκατάσταση"));handlers.add(()->startActivity(new Intent(Intent.ACTION_DELETE,Uri.parse("package:"+pkg))));
                    new AlertDialog.Builder(this).setTitle(titles.get(pkg)).setItems(choices.toArray(new String[0]),(dialog,n)->{try{handlers.get(n).run();}catch(RuntimeException ex){error(ex);}}).show();
                });
            });
        });
    }
    private void exportApp(String pkg,Uri output){
        worker.execute(()->{
            try{
                android.content.pm.ApplicationInfo app=getPackageManager().getApplicationInfo(pkg,0);
                boolean splits=app.splitSourceDirs!=null&&app.splitSourceDirs.length>0;
                try(java.io.OutputStream out=getContentResolver().openOutputStream(output,"wt")){
                    if(out==null)throw new java.io.IOException("Cannot open output");
                    if(!splits)copyApk(app.sourceDir,out);
                    else try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(out)){
                        zip.putNextEntry(new java.util.zip.ZipEntry("base.apk"));copyApk(app.sourceDir,zip);zip.closeEntry();
                        for(int i=0;i<app.splitSourceDirs.length;i++){zip.putNextEntry(new java.util.zip.ZipEntry("split-"+i+".apk"));copyApk(app.splitSourceDirs[i],zip);zip.closeEntry();}
                    }
                }
                runOnUiThread(()->{if(!isDestroyed())Toast.makeText(this,tr("APK export complete","Η εξαγωγή APK ολοκληρώθηκε"),Toast.LENGTH_LONG).show();});
            }catch(Exception e){runOnUiThread(()->{if(!isDestroyed())error(e);});}
        });
    }
    private static void copyApk(String path,java.io.OutputStream out)throws java.io.IOException{
        try(java.io.InputStream in=new java.io.FileInputStream(path)){byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new java.io.InterruptedIOException();out.write(buffer,0,n);}}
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
    private TextView analysisLine(LinearLayout card,String value,int size){
        TextView line=caption(value,size,0xffeee6f8);line.setGravity(Gravity.START);line.setPadding(0,dp(4),0,dp(4));card.addView(line);return line;
    }
    private LinearLayout analysisCard(LinearLayout page){
        LinearLayout card=new LinearLayout(this);card.setOrientation(1);card.setPadding(dp(16),dp(12),dp(16),dp(12));card.setBackgroundColor(surface(0xff211c27,0xfff0f5fa,0xff111111));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(dp(8),dp(8),dp(8),0);page.addView(card,lp);return card;
    }
    private String sizeText(long bytes){return android.text.format.Formatter.formatShortFileSize(this,bytes);}
    private void analysis(){
        final Uri scope=tree;final int ticket=++generation;
        commands.setVisibility(View.GONE);heading.setText(label(12));searchAction.setVisibility(View.GONE);search.setVisibility(View.GONE);
        ((View)crumbs.getParent().getParent()).setVisibility(View.GONE);
        fileArea.removeAllViews();ScrollView scroll=new ScrollView(this);fileArea.addView(scroll,-1,-1);
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);scroll.addView(page);
        String id=DocumentsContract.getTreeDocumentId(scope);
        if(primaryProvider(scope)&&id.startsWith("primary:")){
            java.io.File volume=android.os.Environment.getExternalStorageDirectory();
            LinearLayout storage=analysisCard(page);analysisLine(storage,label(0)+"   "+sizeText(volume.getUsableSpace())+tr(" free"," ελεύθερα"),19);
            int pct=(int)((volume.getTotalSpace()-volume.getUsableSpace())*100/Math.max(1,volume.getTotalSpace()));TextView percent=analysisLine(storage,pct+"%",28);percent.setGravity(Gravity.CENTER);
            ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setProgress(pct);storage.addView(bar,-1,dp(12));
        }
        LinearLayout groups=analysisCard(page);analysisLine(groups,folderLabel(id),20);
        TextView busy=analysisLine(groups,tr("Calculating…","Υπολογισμός…"),14);
        LinearLayout large=analysisCard(page);analysisLine(large,tr("Large files","Μεγάλα αρχεία"),20);analysisLine(large,tr("Files larger than 10 MB","Αρχεία άνω των 10 MB"),14);
        status.setVisibility(View.GONE);
        worker.execute(()->{
            long[] sizes=new long[5];ArrayList<Entry> largest=new ArrayList<>();Set<String> seen=new HashSet<>();ArrayDeque<String> pending=new ArrayDeque<>();pending.add(id);
            try{
                while(!pending.isEmpty()){
                    if(ticket!=generation||Thread.currentThread().isInterrupted())return;
                    String parent=pending.remove();if(!seen.add(parent))continue;
                    try(Cursor c=getContentResolver().query(DocumentsContract.buildChildDocumentsUriUsingTree(scope,parent),columns(),null,null,null)){
                        if(c==null)throw new java.io.IOException(tr("Provider unavailable","Μη διαθέσιμος πάροχος"));
                        while(c.moveToNext()){
                            Entry e=new Entry(c);if(e.directory()){pending.add(e.id);continue;}
                            int group=4;for(int tile=3;tile<=6;tile++)if(matchesTile(e,tile,parent)){group=tile-3;break;}
                            sizes[group]+=e.size;if(e.size>10_000_000){e.parentId=parent;largest.add(e);largest.sort((a,b)->Long.compare(b.size,a.size));if(largest.size()>10)largest.remove(10);}
                        }
                    }
                }
                runOnUiThread(()->{
                    if(ticket!=generation||isDestroyed())return;groups.removeView(busy);
                    for(int i=0;i<5;i++)analysisLine(groups,(i==4?tr("Other files","Άλλα αρχεία"):label(i+3))+"    "+sizeText(sizes[i]),15);
                    if(largest.isEmpty())analysisLine(large,tr("No files over 10 MB","Δεν υπάρχουν αρχεία άνω των 10 MB"),14);
                    for(Entry e:largest){TextView line=analysisLine(large,e.name+"    "+sizeText(e.size),15);selectable(line);line.setOnClickListener(v->actions(e));}
                });
            }catch(Exception e){runOnUiThread(()->{if(ticket==generation)busy.setText(e.getLocalizedMessage());});}
        });
    }
    private android.os.CancellationSignal sizeScan;
    private void usage(){measureFolder(current(),folderLabel(current()));}
    private void measureFolder(String start,String title){measureSelection(start,title,Collections.emptyList());}
    private void measureSelection(String start,String title,List<Entry> batch){
        final Uri location=tree;
        if(sizeScan!=null)sizeScan.cancel();
        final android.os.CancellationSignal scan=new android.os.CancellationSignal();
        sizeScan=scan;
        AlertDialog report=new AlertDialog.Builder(this).setTitle(title)
            .setMessage(tr("Calculating folder size…","Υπολογισμός μεγέθους…"))
            .setNegativeButton(android.R.string.cancel,null).create();
        report.setOnDismissListener(d->{scan.cancel();if(sizeScan==scan)sizeScan=null;});
        report.show();
        worker.execute(()->{
            ArrayDeque<String> queue=new ArrayDeque<>();Set<String> visited=new HashSet<>();
            if(start!=null)queue.add(start);
            Set<String> directFiles=new HashSet<>();
            long bytes=0,count=0,unknown=0,unavailable=0;
            try{
                for(Entry item:batch){
                    scan.throwIfCanceled();
                    if(item.directory()){queue.addLast(item.id);continue;}
                    if(!directFiles.add(item.id))continue;
                    count++;
                    if(item.sizeKnown)bytes=Math.addExact(bytes,item.size);else unknown++;
                }
                while(!queue.isEmpty()){
                    if(scan.isCanceled()||Thread.currentThread().isInterrupted())return;
                    String next=queue.removeFirst();if(!visited.add(next))continue;
                    Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(location,next);
                    try(Cursor cursor=getContentResolver().query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE},null,null,null,scan)){
                        if(cursor==null){unavailable++;continue;}
                        if(cursor.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING,false))unavailable++;
                        while(cursor.moveToNext()){
                            scan.throwIfCanceled();
                            if(Document.MIME_TYPE_DIR.equals(cursor.getString(1))){
                                String id=cursor.getString(0);
                                if(id!=null)queue.addLast(id);else unavailable++;
                            }else{
                                if(!directFiles.isEmpty()&&directFiles.contains(cursor.getString(0)))continue;
                                count++;
                                long size=cursor.isNull(2)?-1:cursor.getLong(2);
                                if(size<0)unknown++;else bytes=Math.addExact(bytes,size);
                            }
                        }
                    }catch(SecurityException denied){unavailable++;}
                }
                String result=count+tr(" files · "," αρχεία · ")+(start==null?visited.size()+tr(" folders"," φάκελοι"):(visited.size()-1)+tr(" subfolders"," υποφάκελοι"))
                    +"\n"+android.text.format.Formatter.formatFileSize(this,bytes)+" ("+bytes+" B)"
                    +(unknown==0?"":"\n"+unknown+tr(" files with unknown size"," αρχεία αγνώστου μεγέθους"))
                    +(unavailable==0?"":"\n"+tr("Partial result. Unavailable or loading folders — ","Μερικό αποτέλεσμα. Μη διαθέσιμοι φάκελοι ή σε φόρτωση — ")+unavailable);
                runOnUiThread(()->{
                    if(isDestroyed()||scan.isCanceled()||!report.isShowing())return;
                    report.setMessage(result);report.getButton(DialogInterface.BUTTON_NEGATIVE).setText(android.R.string.ok);
                });
            }catch(android.os.OperationCanceledException cancelled){/* Dialog dismissed. */}
            catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&report.isShowing()&&!scan.isCanceled())
                report.setMessage(tr("Could not calculate folder size","Αδυναμία υπολογισμού μεγέθους φακέλου"));});}
        });
    }
    private void nameDialog(Entry e){
        Uri item=document(e==null?current():e.id);
        EditText text=new EditText(this);text.setSingleLine(true);if(e!=null){text.setText(e.name);int dot=e.name.lastIndexOf('.');text.setSelection(0,!e.directory()&&dot>0?dot:e.name.length());}
        new AlertDialog.Builder(this).setTitle(e==null?tr("New folder","Νέος φάκελος"):tr("Rename","Μετονομασία")).setView(text)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
                String name=text.getText().toString().trim();if(!validName(name))return;
                edit(()->{Uri result=e==null?DocumentsContract.createDocument(getContentResolver(),item,Document.MIME_TYPE_DIR,name):DocumentsContract.renameDocument(getContentResolver(),item,name);if(result==null)throw new java.io.IOException(tr("Change failed","Η αλλαγή απέτυχε"));});
            }).show();
    }
    private void deleteBatch(ArrayList<Entry> batch){
                ArrayList<Uri> items=new ArrayList<>();for(Entry e:batch)items.add(document(e.id));
                new AlertDialog.Builder(this).setTitle(tr("Delete permanently?","Οριστική διαγραφή;")).setMessage(batch.size()+tr(" items"," αντικείμενα"))
                    .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->edit(()->{
                        for(Uri item:items)if(!DocumentsContract.deleteDocument(getContentResolver(),item))throw new java.io.IOException(tr("Deletion stopped; some items may already be deleted","Η διαγραφή σταμάτησε· ορισμένα αρχεία ίσως διαγράφηκαν"));
                    })).show();
    }
    private void batchActions(ArrayList<Entry> batch){
        ArrayList<String> labels=new ArrayList<>();ArrayList<Runnable> handlers=new ArrayList<>();
        labels.add(tr("Calculate total size","Συνολικό μέγεθος"));handlers.add(()->measureSelection(null,batch.size()+tr(" selected"," επιλεγμένα"),batch));
        if(batch.stream().allMatch(e->(e.flags&Document.FLAG_SUPPORTS_DELETE)!=0)){
            labels.add(tr("Delete selected","Διαγραφή επιλεγμένων"));handlers.add(()->{
                deleteBatch(batch);
            });
        }
        if(batch.stream().noneMatch(Entry::directory)){
            labels.add(tr("Share selected","Κοινοποίηση επιλεγμένων"));handlers.add(()->{
                ArrayList<Uri> items=new ArrayList<>();for(Entry e:batch)items.add(document(e.id));
                Intent send=new Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM,items).addFlags(READ);
                ClipData clip=ClipData.newRawUri("Files",items.get(0));for(int i=1;i<items.size();i++)clip.addItem(new ClipData.Item(items.get(i)));send.setClipData(clip);
                startActivity(Intent.createChooser(send,tr("Share","Κοινοποίηση")));
            });
        }
        labels.add(tr("Invert selection","Αντιστροφή επιλογής"));handlers.add(()->{
            if(adapter==null)return;
            for(int n=0;n<adapter.getCount();n++){
                Entry entry=adapter.getItem(n);if(entry.albumLabel!=null)continue;
                if(selected.remove(entry.id)==null)selected.put(entry.id,entry);
            }
            adapter.notifyDataSetChanged();updateCommands();
        });
        if(batch.stream().allMatch(e->Objects.equals(e.parentId,batch.get(0).parentId))){
            labels.add(tr("Compress selected to ZIP / 7z","Συμπίεση επιλεγμένων σε ZIP / 7z"));handlers.add(()->compressSelection(batch));
        }
        new AlertDialog.Builder(this).setTitle(batch.size()+tr(" selected"," επιλεγμένα")).setItems(labels.toArray(new String[0]),(d,n)->handlers.get(n).run()).setNegativeButton(android.R.string.cancel,null).show();
    }
    private void compressSelection(ArrayList<Entry> batch){
        Uri scope=tree,parent=document(batch.get(0).parentId);ArrayList<Uri> items=new ArrayList<>();ArrayList<String> names=new ArrayList<>(),types=new ArrayList<>();
        for(Entry e:batch){items.add(document(e.id));names.add(e.name);types.add(e.type);}
        EditText name=new EditText(this);name.setSingleLine(true);name.setText(batch.size()==1?batch.get(0).name+".zip":"Archive.zip");name.selectAll();
        android.widget.LinearLayout options=new android.widget.LinearLayout(this);
        options.setOrientation(android.widget.LinearLayout.VERTICAL);
        options.addView(name);
        Spinner format=new Spinner(this);
        format.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"ZIP","7z"}));
        options.addView(format);
        format.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onNothingSelected(AdapterView<?> v){}
            public void onItemSelected(AdapterView<?> v,View row,int pos,long id){
                name.setText(name.getText().toString().replaceFirst("(?i)[.](zip|7z)$","")+(pos==0?".zip":".7z"));
            }
        });
        android.widget.Spinner mode=new android.widget.Spinner(this);
        mode.setAdapter(new android.widget.ArrayAdapter<String>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{
            tr("Balanced","Ισορροπημένη"),tr("Fast","Γρήγορη"),tr("Maximum compression","Μέγιστη συμπίεση"),tr("Store (encrypted ZIP uses Balanced)","Χωρίς συμπίεση (ισορροπημένη για ZIP με κωδικό)")}));
        options.addView(mode);
        EditText password=archivePassword();options.addView(password);
        new AlertDialog.Builder(this).setTitle(tr("Compress to ZIP / 7z","Συμπίεση σε ZIP / 7z")).setView(options).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok,(d,w)->{
                String value=name.getText().toString().trim();if(value.isEmpty()||value.contains("/")||value.contains("\\"))return;
                String output=value.replaceFirst("(?i)[.](zip|7z)$","")+(format.getSelectedItemPosition()==1?".7z":".zip");
                int level=new int[]{6,1,9,0}[Math.max(0,mode.getSelectedItemPosition())];
                char[] key=takePassword(password);
                edit(()->{try{ExplorerArchives.compressBatch(getContentResolver(),scope,parent,output,items,names,types,level,key);}
                    finally{Arrays.fill(key,(char)0);}});
            }).show();
    }
    private void properties(Entry e){
        Uri uri=document(e.id);
        String modified=e.modified>0?java.text.DateFormat.getDateTimeInstance().format(new Date(e.modified)):"—";
        String details=tr("Name: ","Όνομα: ")+e.name+"\n"+tr("Location: ","Τοποθεσία: ")+e.parentId+"\n"+
            tr("Type: ","Τύπος: ")+e.type+"\n"+tr("Size: ","Μέγεθος: ")+(e.directory()?tr("Folder","Φάκελος"):e.sizeKnown?sizeText(e.size)+" ("+e.size+" B)":tr("Unknown","Άγνωστο"))+"\n"+tr("Modified: ","Τροποποίηση: ")+modified;
        AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(tr("Properties","Ιδιότητες")).setMessage(details).setPositiveButton(android.R.string.ok,null);
        if(e.directory())dialog.setNeutralButton(tr("Calculate size","Υπολογισμός μεγέθους"),(d,w)->measureFolder(e.id,e.name));
        if(!e.directory())dialog.setNeutralButton("SHA-256",(d,w)->inspectDigest(uri,e));
        dialog.show();
    }
    // Accept a raw digest or the matching entry from a GNU SHA256SUMS list.
    static String expectedHash(String input,String fileName){
        String raw=input.trim();
        if(raw.matches("[a-fA-F0-9]{64}"))return raw;
        String found=null;
        for(String row:input.split("\\r?\\n")){
            if(row.length()<67||row.charAt(64)!=' '||(row.charAt(65)!=' '&&row.charAt(65)!='*'))continue;
            String name=row.substring(66);
            if(name.startsWith("./"))name=name.substring(2);
            if(!name.equals(fileName))continue;
            String value=row.substring(0,64);
            if(!value.matches("[a-fA-F0-9]{64}")||(found!=null&&!found.equalsIgnoreCase(value)))return "";
            found=value;
        }
        return found==null?"":found;
    }
    private void inspectDigest(Uri uri,Entry entry){
        java.util.concurrent.atomic.AtomicBoolean stop=new java.util.concurrent.atomic.AtomicBoolean();
        ProgressDialog progress=new ProgressDialog(this);
        progress.setMessage(tr("Checking file…","Έλεγχος αρχείου…"));
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setIndeterminate(!entry.sizeKnown||entry.size==0);
        progress.setMax(100);
        progress.setOnCancelListener(d->stop.set(true));
        progress.setButton(DialogInterface.BUTTON_NEGATIVE,getString(android.R.string.cancel),(d,w)->stop.set(true));
        progress.show();
        worker.execute(()->{
            try(java.io.InputStream in=getContentResolver().openInputStream(uri)){
                if(in==null)throw new java.io.IOException(entry.name);
                java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
                byte[] buffer=new byte[65536];int n,last=0;long read=0;
                while((n=in.read(buffer))!=-1){
                    if(stop.get()||isDestroyed()||Thread.currentThread().isInterrupted())return;
                    digest.update(buffer,0,n);read+=n;
                    if(entry.sizeKnown&&entry.size>0){
                        int percent=(int)Math.min(100,100d*read/entry.size);
                        if(percent>last){last=percent;runOnUiThread(()->{if(progress.isShowing())progress.setProgress(percent);});}
                    }
                }
                if(entry.sizeKnown&&read!=entry.size)throw new java.io.IOException(tr("File size changed. Check the file again.","Το μέγεθος άλλαξε. Έλεγξε ξανά το αρχείο."));
                StringBuilder hex=new StringBuilder();for(byte b:digest.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
                runOnUiThread(()->{
                    if(isDestroyed()||isFinishing()||stop.get())return;
                    EditText expected=new EditText(this);
                    expected.setHint(tr("Paste SHA-256 or SHA256SUMS","Επικόλληση SHA-256 ή SHA256SUMS"));
                    expected.setMaxLines(5);
                    expected.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
                    AlertDialog result=new AlertDialog.Builder(this).setTitle("SHA-256").setMessage(entry.name+"\n"+hex)
                        .setView(expected).setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(tr("Compare","Σύγκριση"),null)
                        .setNeutralButton(tr("Copy","Αντιγραφή"),(x,y)->getSystemService(ClipboardManager.class)
                            .setPrimaryClip(ClipData.newPlainText("SHA-256",hex.toString()))).show();
                    result.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v->{
                        String value=expectedHash(expected.getText().toString(),entry.name);
                        if(!value.matches("[0-9a-fA-F]{64}")){
                            expected.setError(tr("Enter 64 hex digits or a unique checksum for this filename","Δώσε 64 δεκαεξαδικά ψηφία ή μοναδικό άθροισμα για αυτό το όνομα αρχείου"));return;
                        }
                        boolean same=value.equalsIgnoreCase(hex.toString());
                        result.setMessage(entry.name+"\n"+hex+"\n\n"+(same?tr("Checksums match","Τα αθροίσματα ταιριάζουν"):
                            tr("Mismatch. Do not install this copy.","Ασυμφωνία. Μην εγκαταστήσεις αυτό το αντίγραφο.")));
                        expected.setEnabled(false);result.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
                    });
                });
            }catch(Exception ex){runOnUiThread(()->{if(!isDestroyed()&&!stop.get())error(ex);});}
            finally{runOnUiThread(()->{if(!isDestroyed()&&progress.isShowing())progress.dismiss();});}
        });
    }
    private void confirmDelete(Entry entry){
        Uri item=document(entry.id);
        new AlertDialog.Builder(this).setTitle(tr("Delete permanently?","Οριστική διαγραφή;")).setMessage(entry.name)
            .setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->edit(()->{
                if(!DocumentsContract.deleteDocument(getContentResolver(),item))throw new java.io.IOException(tr("Delete failed","Η διαγραφή απέτυχε"));
            })).show();
    }
    private EditText archivePassword(){
        EditText field=new EditText(this);
        field.setHint(tr("Password (optional)","Κωδικός (προαιρετικός)"));
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setSaveEnabled(false);field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return field;
    }
    private char[] takePassword(EditText field){
        char[] key=new char[field.length()];
        field.getText().getChars(0,key.length,key,0);field.getText().clear();return key;
    }
    private void archiveAction(Uri source,Uri parent,String name,boolean check,String selected){
        EditText field=archivePassword();
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle(check?tr("Test archive","Έλεγχος αρχείου"):tr("Extract here","Εξαγωγή εδώ"));
        if(selected!=null)b.setMessage(selected);
        if(name.toLowerCase(Locale.ROOT).endsWith(".7z")||selected==null&&name.toLowerCase(Locale.ROOT).matches(".*[.](zip|jar|cbz)"))b.setView(field);
        b.setNegativeButton(android.R.string.cancel,null).setPositiveButton(android.R.string.ok,(d,w)->{
            char[] key=takePassword(field);
            edit(()->{
                try{
                    ExplorerArchives.process(getContentResolver(),source,parent,parent,name,key,selected,check);
                    if(check)runOnUiThread(()->Toast.makeText(this,tr("All entries read successfully","Όλες οι καταχωρίσεις διαβάστηκαν επιτυχώς"),Toast.LENGTH_LONG).show());
                }finally{Arrays.fill(key,(char)0);}
            });
        }).show();
    }
    private void previewZip(Uri source,Uri parent,String name){
        java.util.concurrent.atomic.AtomicBoolean cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);
        TextView status=new TextView(this);status.setPadding(dp(18),dp(10),dp(18),dp(10));
        boolean seven=name.toLowerCase(Locale.ROOT).endsWith(".7z");
        status.setText(seven?tr("Reading 7z…","Ανάγνωση 7z…"):tr("Reading ZIP…","Ανάγνωση ZIP…"));panel.addView(status);
        EditText filter=new EditText(this);filter.setSingleLine(true);
        filter.setHint(seven?tr("Search 7z paths","Αναζήτηση διαδρομών 7z"):tr("Search ZIP paths","Αναζήτηση διαδρομών ZIP"));
        filter.setVisibility(View.GONE);panel.addView(filter);
        ListView names=new ListView(this);panel.addView(names,new LinearLayout.LayoutParams(-1,dp(300)));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(name).setView(panel).setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnDismissListener(d->cancelled.set(true));dialog.show();
        worker.execute(()->{
            if(cancelled.get())return;
            try{
                final ExplorerZipIndex index;
                if(seven)index=ExplorerArchives.listSeven(getContentResolver(),source,cancelled);
                else try(java.io.InputStream input=getContentResolver().openInputStream(source)){
                    if(input==null)throw new java.io.FileNotFoundException(name);
                    index=ExplorerZipIndex.read(input,cancelled);
                }
                runOnUiThread(()->{
                    if(isDestroyed()||!dialog.isShowing())return;
                    String total=index.names.size()+tr(" entries"," καταχωρίσεις")
                        +(index.limited?tr(" · partial preview"," · μερική προεπισκόπηση"):"");
                    status.setText(total);
                    ArrayAdapter<String> rows=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>(index.names));
                    names.setOnItemClickListener((v,row,pos,id)->{
                        String path=rows.getItem(pos);
                        if(path==null||path.contains("?")||path.endsWith("…")){
                            Toast.makeText(this,tr("Cannot select a shortened path","Μη διαθέσιμη σύντομη διαδρομή"),Toast.LENGTH_SHORT).show();return;
                        }
                        dialog.dismiss();archiveAction(source,parent,name,false,path);
                    });
                    names.setAdapter(rows);filter.setVisibility(View.VISIBLE);
                    filter.addTextChangedListener(new android.text.TextWatcher(){
                        public void beforeTextChanged(CharSequence value,int start,int count,int after){}
                        public void onTextChanged(CharSequence value,int start,int before,int count){}
                        public void afterTextChanged(android.text.Editable value){
                            String query=value.toString().trim();
                            ArrayList<String> hits=index.matching(query);
                            rows.setNotifyOnChange(false);rows.clear();rows.addAll(hits);rows.notifyDataSetChanged();
                            status.setText(query.isEmpty()?total:hits.size()+" / "+total);
                            names.setSelection(0);
                        }
                    });
                });
            }catch(Exception error){runOnUiThread(()->{if(!isDestroyed()&&dialog.isShowing())status.setText(tr("Cannot preview archive","Αδυναμία προεπισκόπησης αρχείου")+": "+error.getMessage());});}
        });
    }
    private void actions(Entry entry){
        if(entry.albumLabel!=null){open(entry);return;}
        ArrayList<String> names=new ArrayList<>();ArrayList<Runnable> handlers=new ArrayList<>();
        Uri item=document(entry.id);
        {names.add(tr("Copy to…","Αντιγραφή σε…"));handlers.add(()->destination(entry,false));}
        if((entry.flags&Document.FLAG_SUPPORTS_MOVE)!=0){names.add(tr("Move to…","Μετακίνηση σε…"));handlers.add(()->destination(entry,true));}
        if(entry.directory()){
            names.add(tr("Add bookmark","Προσθήκη σελιδοδείκτη"));handlers.add(()->{
                Set<String> marks=new TreeSet<>(getPreferences(0).getStringSet("bookmarks",Collections.emptySet()));
                marks.add(item.toString());getPreferences(0).edit().putStringSet("bookmarks",marks).apply();
                Toast.makeText(this,tr("Bookmark saved","Ο σελιδοδείκτης αποθηκεύτηκε"),Toast.LENGTH_SHORT).show();
            });
        }
        names.add(tr("Copy path","Αντιγραφή διαδρομής"));handlers.add(()->{
            String path=item.toString();
            if(localAuthority().equals(item.getAuthority())){int sep=entry.id.indexOf(':');if(sep>0){
                java.io.File base=SharedStorageProvider.volumes(this).get(entry.id.substring(0,sep));
                if(base!=null)path=new java.io.File(base,entry.id.substring(sep+1)).getAbsolutePath();
            }}
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(entry.name,path));
            Toast.makeText(this,tr("Path copied","Η διαδρομή αντιγράφηκε"),Toast.LENGTH_SHORT).show();
        });
        names.add(tr("Properties","Ιδιότητες"));handlers.add(()->properties(entry));
        names.add(tr("Compress to ZIP / 7z","Συμπίεση σε ZIP / 7z"));handlers.add(()->compressSelection(new ArrayList<>(Collections.singletonList(entry))));
        if(!entry.directory()){
            names.add(tr("Open with…","Άνοιγμα με…"));
            handlers.add(()->openWith(entry));
            Uri parent=document(entry.parentId);
            if(entry.name.toLowerCase(Locale.ROOT).matches(".*[.](zip|jar|cbz)")){
                names.add(tr("Preview ZIP contents","Προεπισκόπηση ZIP"));handlers.add(()->previewZip(item,parent,entry.name));
            }
            if(entry.name.toLowerCase(Locale.ROOT).endsWith(".7z")){
                names.add(tr("Preview 7z contents","Προεπισκόπηση 7z"));handlers.add(()->previewZip(item,parent,entry.name));
            }
            if(entry.name.toLowerCase(Locale.ROOT).matches(".*[.](zip|jar|cbz|7z)")){
                names.add(tr("Extract with password…","Εξαγωγή με κωδικό…"));handlers.add(()->archiveAction(item,parent,entry.name,false,null));
            }
            if(ExplorerArchives.supported(entry.name)){
                names.add(tr("Test archive","Έλεγχος αρχείου"));handlers.add(()->archiveAction(item,parent,entry.name,true,null));
            }
            if(ExplorerArchives.supported(entry.name)){
                names.add(tr("Extract here","Εξαγωγή εδώ"));handlers.add(()->edit(()->ExplorerArchives.extract(getContentResolver(),item,parent,parent,entry.name)));
                names.add(tr("Extract to…","Εξαγωγή σε…"));
                handlers.add(()->{
                    pendingArchive=item;
                    pendingArchiveParent=parent;
                    pendingArchiveName=entry.name;
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),EXTRACT_DESTINATION);
                });
            }
            names.add(tr("Share","Κοινοποίηση"));handlers.add(()->{
                Intent send=new Intent(Intent.ACTION_SEND).setType(entry.type).putExtra(Intent.EXTRA_STREAM,item).addFlags(READ);
                send.setClipData(ClipData.newRawUri(entry.name,item));startActivity(Intent.createChooser(send,entry.name));});
        }
        if((entry.flags&Document.FLAG_SUPPORTS_RENAME)!=0){names.add(tr("Rename","Μετονομασία"));handlers.add(()->nameDialog(entry));}
        if((entry.flags&Document.FLAG_SUPPORTS_DELETE)!=0){names.add(tr("Delete","Διαγραφή"));handlers.add(()->confirmDelete(entry));}
        if(!names.isEmpty())new AlertDialog.Builder(this).setTitle(entry.name).setItems(names.toArray(new String[0]),(d,i)->handlers.get(i).run()).show();
    }
    @Override public void onBackPressed(){if(!selected.isEmpty()){clearSelection();return;}if(atHome){super.onBackPressed();return;}if(search.getVisibility()==View.VISIBLE){search.setText("");search.setVisibility(View.GONE);return;}if(album!=null){album=null;list();return;}if((activeTile==0||activeTile==1)&&folders.size()>1){folders.remove(folders.size()-1);list();}else home();}
    @Override protected void onStop(){
        if(bookmarkQuery!=null){bookmarkQuery.cancel();bookmarkQuery=null;}
        if(videoDialog!=null)videoDialog.dismiss();
        super.onStop();
    }
    @Override protected void onDestroy(){generation++;if(sizeScan!=null)sizeScan.cancel();if(counterScan!=null)counterScan.cancel();if(folderSearch!=null)folderSearch.cancel();if(preview!=null)preview.close();if(ftp!=null)ftp.close();if(dav!=null)dav.close();if(remoteFtp!=null)remoteFtp.close();worker.shutdownNow();summaryWorker.shutdownNow();thumbWorker.shutdownNow();super.onDestroy();}
}
