package com.dedsec.applauncher;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import org.json.*;

/** Preview the same private snapshot that will be restored. */
final class BackupReview {
    static final int EXPORT_LOCKED=6097;
    static final long LIMIT=BuiltInDataBackup.MAX_BYTES+100L*1024*1024;
    private static String t(Activity a,String en,String el){return LauncherPortableBackup.t(a,en,el);}
    static void exportLocked(Activity a){
        Intent i=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE,"DedSec-Backup.dsb");
        a.startActivityForResult(i,EXPORT_LOCKED);
    }
    private static EditText field(Activity a,String hint){
        EditText text=new EditText(a);text.setSingleLine(true);text.setHint(hint);
        text.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        text.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        text.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        text.setSaveEnabled(false);return text;
    }
    private static char[] value(EditText text){
        char[] chars=new char[text.length()];text.getText().getChars(0,chars.length,chars,0);return chars;
    }
    static void password(Activity a,Uri uri,boolean exporting){
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        int pad=Math.round(20*a.getResources().getDisplayMetrics().density);form.setPadding(pad,0,pad,0);
        EditText first=field(a,t(a,"Password","Κωδικός"));
        EditText again=field(a,t(a,"Confirm password","Επιβεβαίωση κωδικού"));
        form.addView(first);if(exporting)form.addView(again);
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(t(a,"Protected backup","Προστατευμένο αντίγραφο"))
            .setMessage(exporting?t(a,"Use at least 12 characters. A lost password cannot be recovered.","Τουλάχιστον 12 χαρακτήρες. Δεν υπάρχει ανάκτηση κωδικού."):t(a,"Enter the password to preview this backup.","Βάλε τον κωδικό για προεπισκόπηση."))
            .setView(form).setPositiveButton(android.R.string.ok,null).setNegativeButton(android.R.string.cancel,null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->{first.getText().clear();again.getText().clear();});
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(first.length()<(exporting?12:1)){first.setError(t(a,"Password too short","Πολύ μικρός κωδικός"));return;}
            if(exporting&&!android.text.TextUtils.equals(first.getText(),again.getText())){
                again.setError(t(a,"Passwords differ","Οι κωδικοί διαφέρουν"));return;
            }
            char[] pass=value(first);dialog.dismiss();
            if(exporting)LauncherPortableBackup.run(a,true,()->{
                try{return LauncherPortableBackup.write(a,uri,pass);}finally{Arrays.fill(pass,'\0');}
            });
            else inspect(a,uri,pass);
        });
    }
    static void inspect(Activity a,Uri uri,char[] pass){
        LauncherPortableBackup.run(a,false,()->{
            File snapshot=null;
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(a.getContentResolver().openInputStream(uri)))){
                in.mark(8);int magic=in.readInt();in.reset();
                if(magic==ProtectedBackup.MAGIC&&pass==null){
                    a.runOnUiThread(()->{if(live(a))password(a,uri,false);});return "LEGACY";
                }
                if(pass==null&&(magic>>>16)!=0x504b){
                    a.runOnUiThread(()->{if(live(a))legacy(a,uri);});return "LEGACY";
                }
                File cache=new File(a.getCacheDir(),"layout-review");
                if(!cache.isDirectory()&&!cache.mkdirs())throw new IOException("Backup cache unavailable");
                File[] old=cache.listFiles();
                if(old!=null)for(File f:old)if(f.lastModified()<System.currentTimeMillis()-86400000L)f.delete();
                snapshot=File.createTempFile("review-",".zip",cache);
                try(OutputStream out=new BufferedOutputStream(new FileOutputStream(snapshot))){
                    if(pass==null)LauncherPortableBackup.copy(in,out,LIMIT);
                    else try{ProtectedBackup.unlock(in,out,pass,LIMIT);}
                    catch(java.security.GeneralSecurityException bad){
                        throw new IOException(t(a,"Wrong password or damaged backup.","Λάθος κωδικός ή κατεστραμμένο αντίγραφο."));
                    }
                }
                JSONObject manifest;
                try(ZipFile zip=new ZipFile(snapshot)){
                    ZipEntry e=zip.getEntry("layout.json");if(e==null)throw new IOException("Missing layout");
                    ByteArrayOutputStream buf=new ByteArrayOutputStream();
                    try(InputStream source=zip.getInputStream(e)){LauncherPortableBackup.copy(source,buf,1024*1024);}
                    manifest=new JSONObject(buf.toString("UTF-8"));
                }
                int version=manifest.getInt("schema");
                if((version!=2&&version!=3)||!"dedsec-launcher-layout".equals(manifest.getString("format")))
                    throw new IOException("Unsupported launcher backup");
                int widgets=manifest.getJSONArray("widgets").length(), icons=manifest.getJSONObject("icons").length();
                JSONArray marks=manifest.optJSONArray("explorer_bookmarks");
                int files=manifest.optInt("built_in_files",0);
                String[] labels={
                    t(a,"Home layout & settings","Αρχική και ρυθμίσεις")+" ("+icons+t(a," icons, "," εικονίδια, ")+widgets+" widgets)",
                    t(a,"Built-in files, including notes","Αρχεία εφαρμογών και σημειώσεις")+" ("+files+")",
                    t(a,"File Explorer & bookmarks","Αρχεία και σελιδοδείκτες")+" ("+(marks==null?0:marks.length())+")",
                    t(a,"Terminal display","Εμφάνιση τερματικού")};
                boolean[] available={true,files>0,manifest.has("explorer_display")||marks!=null,manifest.has("terminal_display")};
                File ready=snapshot;
                a.runOnUiThread(()->{if(live(a))preview(a,ready,labels,available);else ready.delete();});
                snapshot=null;
                return "LEGACY";
            }finally{
                if(snapshot!=null)snapshot.delete();
                if(pass!=null)Arrays.fill(pass,'\0');
            }
        });
    }
    private static boolean live(Activity a){return !a.isFinishing()&&!a.isDestroyed();}
    private static void legacy(Activity a,Uri uri){
        new AlertDialog.Builder(a).setTitle(t(a,"Restore old layout?","Επαναφορά παλιάς διάταξης;"))
            .setMessage(t(a,"Legacy JSON restores the layout as one group.","Το παλιό JSON επαναφέρει όλη τη διάταξη."))
            .setPositiveButton(android.R.string.ok,(d,w)->LauncherLayoutTransfer.onResult(a,LauncherLayoutTransfer.IMPORT,Activity.RESULT_OK,new Intent().setData(uri)))
            .setNegativeButton(android.R.string.cancel,null).show();
    }
    private static void preview(Activity a,File file,String[] labels,boolean[] available){
        LinearLayout rows=new LinearLayout(a);rows.setOrientation(LinearLayout.VERTICAL);
        CheckBox[] fields=new CheckBox[labels.length];
        for(int i=0;i<fields.length;i++)if(available[i]){
            CheckBox field=new CheckBox(a);field.setText(labels[i]);field.setChecked(true);fields[i]=field;rows.addView(field);
        }
        ScrollView scroll=new ScrollView(a);scroll.addView(rows);
        boolean[] taken={false};
        AlertDialog dialog=new AlertDialog.Builder(a).setTitle(t(a,"Restore launcher backup?","Επαναφορά διάταξης;"))
            .setMessage(t(a,"Selected settings and matching files will be overwritten. Bookmarks merge. Folder access may need permission again.","Θα αντικατασταθούν οι επιλεγμένες ρυθμίσεις και τα αντίστοιχα αρχεία. Οι σελιδοδείκτες συγχωνεύονται. Ίσως χρειαστούν άδειες."))
            .setView(scroll).setPositiveButton(android.R.string.ok,null).setNegativeButton(android.R.string.cancel,null).create();
        dialog.setOnDismissListener(d->{if(!taken[0])file.delete();});dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            boolean[] selected=new boolean[fields.length];boolean any=false;
            for(int i=0;i<fields.length;i++)any|=selected[i]=fields[i]!=null&&fields[i].isChecked();
            if(!any){Toast.makeText(a,t(a,"Choose at least one group","Επίλεξε τουλάχιστον μία ομάδα"),0).show();return;}
            taken[0]=true;dialog.dismiss();
            LauncherPortableBackup.run(a,false,()->{try{return LauncherPortableBackup.read(a,file,selected);}finally{file.delete();}});
        });
    }
}
