package com.dedsec.applauncher;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Touch-first client of the original bilingual Smart Notes JSON store. */
public final class SmartNotesActivity extends Activity {
    private static final int BG=0xff100e18, CARD=0xff201c2b, FG=0xfff1e9fa, MUTED=0xffc2b5d1, ACCENT=0xffc99ef1;
    private static final int MAX_BYTES=8*1024*1024;
    private String lang="en"; private boolean reminders,readable;
    private JSONObject data,undoSnapshot;
    private Button undoButton;
    private LinearLayout root,items;
    private EditText search;
    private TextView count;
    private LocalDate filterDate;
    private String t(String en,String el){return "el".equals(lang)?el:en;}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView label(String text,int size,int color){TextView v=new TextView(this);v.setText(text);v.setTextSize(size);v.setTextColor(color);return v;}
    private Button btn(String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(FG);b.setMinHeight(dp(48));b.setBackgroundTintList(ColorStateList.valueOf(CARD));b.setOnClickListener(v->action.run());return b;}
    private void weight(LinearLayout row,Button b){row.addView(b,new LinearLayout.LayoutParams(0,-2,1));}
    private EditText field(String hint,boolean multi){EditText e=new EditText(this);e.setHint(hint);e.setTextColor(FG);e.setHintTextColor(MUTED);e.setTextSize(16);e.setPadding(dp(12),dp(10),dp(12),dp(10));e.setBackground(shape(CARD,12));e.setSingleLine(!multi);e.setInputType(InputType.TYPE_CLASS_TEXT|(multi?InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES:InputType.TYPE_TEXT_FLAG_CAP_SENTENCES));if(multi){e.setGravity(Gravity.TOP|Gravity.START);e.setMinLines(5);}return e;}
    private File path(){return new File(getFilesDir(),"original_scripts/smartnotes/"+lang+"/.smart_notes.json");}
    private void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    private static byte[] encode(JSONObject value) {
        return value.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] digest(JSONObject value) throws java.security.NoSuchAlgorithmException {
        return java.security.MessageDigest.getInstance("SHA-256").digest(encode(value));
    }

    private android.util.AtomicFile undoFile() {
        return new android.util.AtomicFile(new File(getNoBackupFilesDir(), "smart-notes-undo-"+lang));
    }

    private JSONObject readNotes() throws IOException, JSONException {
        File f=path();
        if(f.length()>MAX_BYTES)throw new IOException("Notes too large");
        try {
            byte[] raw=new android.util.AtomicFile(f).readFully();
            if(raw.length>MAX_BYTES)throw new IOException("Notes too large");
            return new JSONObject(new String(raw,StandardCharsets.UTF_8));
        } catch(FileNotFoundException missing) {
            if(f.exists()||new File(f.getPath()+".bak").exists())throw missing;
            return new JSONObject();
        }
    }

    private void load(){
        readable=false;
        data=new JSONObject();
        undoSnapshot=null;
        try {
            data=readNotes();
            readable=true;
        } catch(Exception failure) {
            toast(t("Cannot read existing notes. Changes are blocked to protect your data.","Αδυναμία ανάγνωσης. Οι αλλαγές αποκλείστηκαν για προστασία των δεδομένων."));
            return;
        }
        android.util.AtomicFile journal=undoFile();
        try(DataInputStream input=new DataInputStream(journal.openRead())) {
            byte[] expected=new byte[32];
            input.readFully(expected);
            int length=input.readInt();
            if(length<2||length>MAX_BYTES||!Arrays.equals(expected,digest(data)))return;
            byte[] previous=new byte[length];
            input.readFully(previous);
            undoSnapshot=new JSONObject(new String(previous,StandardCharsets.UTF_8));
        } catch(Exception ignored) {
            // Legacy notes and interrupted or stale undo records still open normally.
        }
    }

    private static void writeFile(android.util.AtomicFile file,byte[] content) throws IOException {
        FileOutputStream stream=file.startWrite();
        try {
            stream.write(content);
            file.finishWrite(stream);
        } catch(IOException failure) {
            file.failWrite(stream);
            throw failure;
        }
    }

    private boolean write(JSONObject next,boolean recordUndo){
        if(!readable)return false;
        try {
            if(!Arrays.equals(digest(data),digest(readNotes()))){
                load();
                build();
                toast(t("Notes changed elsewhere. The latest version was loaded.","Οι σημειώσεις άλλαξαν αλλού. Φορτώθηκε η τελευταία έκδοση."));
                return false;
            }
            byte[] newNotes=encode(next);
            if(newNotes.length>MAX_BYTES)throw new IOException("Notes too large");
            File parent=path().getParentFile();
            if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Notes folder unavailable");
            if(recordUndo){
                byte[] previous=encode(data);
                ByteArrayOutputStream bytes=new ByteArrayOutputStream(previous.length+36);
                DataOutputStream journal=new DataOutputStream(bytes);
                journal.write(digest(next));
                journal.writeInt(previous.length);
                journal.write(previous);
                writeFile(undoFile(),bytes.toByteArray());
            }
            writeFile(new android.util.AtomicFile(path()),newNotes);
            data=next;
            return true;
        } catch(Exception failure){
            toast(t("Save failed; existing notes kept.","Αποτυχία αποθήκευσης· οι υπάρχουσες σημειώσεις διατηρήθηκαν."));
            return false;
        }
    }

    private boolean save(JSONObject next){
        JSONObject previous=data;
        if(previous.toString().equals(next.toString()))return true;
        if(!write(next,true))return false;
        undoSnapshot=previous;
        updateUndoButton();
        return true;
    }

    private void updateUndoButton(){
        if(undoButton!=null)undoButton.setEnabled(readable&&undoSnapshot!=null);
    }

    private void undoLastAction(){
        if(undoSnapshot==null||!write(undoSnapshot,false))return;
        undoFile().delete();
        undoSnapshot=null;
        updateUndoButton();
        render();
        toast(t("Last change undone","Η τελευταία αλλαγή αναιρέθηκε"));
    }

    private String selectedLanguage(){
        return "el".equals(LauncherLanguage.current(this))?"el":"en";
    }

    private JSONObject copy()throws JSONException{return new JSONObject(data.toString());}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        lang=selectedLanguage();
        if(state!=null)reminders=state.getBoolean("reminders");
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            |WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        load();
        build();
        openSearchNote(getIntent());
    }

    @Override protected void onResume(){
        super.onResume();
        if(!editing&&!lang.equals(selectedLanguage())){
            filterDate=null;
            build();
        }
    }

    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        if(editing){intent.removeExtra("universal_note_query");return;}
        lang=selectedLanguage();
        load();
        build();
        openSearchNote(intent);
    }
    private void openSearchNote(Intent intent){
        if(intent==null)return;
        String title=intent.getStringExtra("universal_note_query");intent.removeExtra("universal_note_query");
        if(title==null||title.startsWith("_")||!readable||!(data.opt(title) instanceof String))return;
        android.app.KeyguardManager manager=getSystemService(android.app.KeyguardManager.class);
        if(manager==null||manager.isDeviceLocked()||manager.isKeyguardLocked()||GhostAppLock.isLocked(this,"embedded:script.smartnotes"))return;
        reminders=false;filterDate=null;editor(title);
    }

    @Override protected void onSaveInstanceState(Bundle state){
        state.putBoolean("reminders",reminders);
        super.onSaveInstanceState(state);
    }

    private void build(){
        editing=false;editorExit=null;
        String selected=selectedLanguage();
        if(!lang.equals(selected)){
            lang=selected;
            filterDate=null;
            load();
        }
        root=new LinearLayout(this);root.setOrientation(1);root.setBackgroundColor(BG);root.setPadding(dp(16),dp(8),dp(16),dp(12));root.setFocusableInTouchMode(true);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);
        Button back=btn("‹",this::finish);back.setContentDescription(t("Back","Πίσω"));header.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView title=label("Smart Notes",24,FG);title.setTypeface(null,Typeface.BOLD);title.setPadding(dp(12),0,0,0);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        undoButton=btn(t("Undo","Αναίρεση"),this::undoLastAction);
        undoButton.setContentDescription(t("Undo last saved change","Αναίρεση τελευταίας αποθηκευμένης αλλαγής"));
        header.addView(undoButton,new LinearLayout.LayoutParams(-2,dp(48)));
        updateUndoButton();
        root.addView(header);
        LinearLayout tabs=new LinearLayout(this);Button n=btn(t("Notes","Σημειώσεις"),()->{reminders=false;filterDate=null;build();});Button r=btn(t("Reminders","Υπενθυμίσεις"),()->{reminders=true;build();});(reminders?r:n).setTextColor(ACCENT);weight(tabs,n);weight(tabs,r);root.addView(tabs);
        search=field(t("Search title or content","Αναζήτηση τίτλου ή κειμένου"),false);search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);root.addView(search,new LinearLayout.LayoutParams(-1,dp(52)));
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){render();}public void afterTextChanged(Editable e){}});
        if(reminders){LinearLayout filters=new LinearLayout(this);weight(filters,btn(filterDate==null?t("Calendar","Ημερολόγιο"):filterDate.toString(),this::chooseFilter));weight(filters,btn(t("All dates","Όλες οι ημερομηνίες"),()->{filterDate=null;build();}));root.addView(filters);}
        count=label("",13,MUTED);count.setPadding(0,dp(12),0,dp(6));root.addView(count);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);items=new LinearLayout(this);items.setOrientation(1);scroll.addView(items,new ScrollView.LayoutParams(-1,-2));root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Button add=btn(reminders?t("+ New reminder","+ Νέα υπενθύμιση"):t("+ New note","+ Νέα σημείωση"),()->{if(reminders)reminderEditor();else editor(null);});add.setTextColor(BG);add.setBackgroundTintList(ColorStateList.valueOf(ACCENT));add.setEnabled(readable);root.addView(add,new LinearLayout.LayoutParams(-1,dp(56)));
        LauncherSafeInsets.apply(root);setContentView(root);root.requestFocus();render();
    }
    private boolean match(String a,String b){String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);return (a+" "+b).toLowerCase(Locale.ROOT).contains(q);}
    private LinearLayout card(String title,String preview,Runnable action){
        LinearLayout v=new LinearLayout(this);v.setOrientation(1);v.setPadding(dp(14),dp(12),dp(14),dp(12));v.setBackground(shape(CARD,14));
        TextView h=label(title,18,FG);h.setTypeface(null,Typeface.BOLD);h.setMaxLines(2);h.setEllipsize(TextUtils.TruncateAt.END);v.addView(h);
        TextView p=label(preview,15,MUTED);p.setMaxLines(4);p.setEllipsize(TextUtils.TruncateAt.END);p.setPadding(0,dp(5),0,0);v.addView(p);
        if(action!=null){v.setOnClickListener(x->action.run());v.setFocusable(true);}
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(10);items.addView(v,lp);return v;
    }
    private JSONArray listReminders(){JSONArray a=data.optJSONArray("_reminders");return a==null?new JSONArray():a;}
    private void render(){
        if(items==null||count==null)return;items.removeAllViews();int total=0;
        if(!readable){count.setText(t("Storage error","Σφάλμα αποθήκευσης"));return;}
        if(!reminders){
            ArrayList<String> keys=new ArrayList<>();Iterator<String> it=data.keys();while(it.hasNext()){String k=it.next();if(!"_reminders".equals(k))keys.add(k);}Collections.sort(keys,String.CASE_INSENSITIVE_ORDER);
            for(String k:keys){String value=data.optString(k,"");if(!match(k,value))continue;total++;card(k,value.isEmpty()?t("Empty note","Κενή σημείωση"):value,()->editor(k));}
        }else{
            JSONArray a=listReminders();ArrayList<Integer> indexes=new ArrayList<>();for(int i=0;i<a.length();i++)if(a.optJSONObject(i)!=null)indexes.add(i);
            indexes.sort(Comparator.comparingLong(i->timestamp(a.optJSONObject(i).optString("datetime"))));
            for(int i:indexes){JSONObject r=a.optJSONObject(i);String title=r.optString("title"),body=r.optString("text"),date=r.optString("datetime");if(!match(title,body))continue;if(filterDate!=null&&!date.startsWith(filterDate.toString()))continue;total++;
                card(title,displayDate(date)+"\n"+body,()->new AlertDialog.Builder(this).setTitle(title).setMessage(displayDate(date)+"\n\n"+body).setNegativeButton(android.R.string.cancel,null).setNeutralButton(t("Delete","Διαγραφή"),(d,w)->deleteReminder(i)).setPositiveButton(t("Schedule again","Προγραμματισμός"),(d,w)->schedule(r)).show());
            }
        }
        count.setText(total+" "+(reminders?t("reminders","υπενθυμίσεις"):t("notes","σημειώσεις")));
        if(total==0){TextView empty=label(reminders?t("No reminders here. Add one with the button below.","Δεν υπάρχουν υπενθυμίσεις εδώ. Πρόσθεσε μία παρακάτω."):t("No matching notes. Create a note or change your search.","Δεν βρέθηκαν σημειώσεις. Δημιούργησε μία ή άλλαξε αναζήτηση."),16,MUTED);empty.setPadding(dp(8),dp(24),dp(8),0);items.addView(empty);}
    }
    private void hideKeyboard(){View v=getCurrentFocus();if(v!=null){InputMethodManager manager=getSystemService(InputMethodManager.class);if(manager!=null)manager.hideSoftInputFromWindow(v.getWindowToken(),0);}}
    /** Notebook rules are drawn behind the native editable text, including
     * wrapped lines, selection, cursor and scrolling. No HTML editor required. */
    private final class RuledNoteField extends EditText {
        private final android.graphics.Paint rule=new android.graphics.Paint();
        RuledNoteField(){
            super(SmartNotesActivity.this);
            setHint(t("Write your note…","Γράψε τη σημείωση…"));
            setTextColor(FG);setHintTextColor(MUTED);setTextSize(17);
            setBackgroundColor(Color.TRANSPARENT);setPadding(dp(16),dp(10),dp(16),dp(12));
            setGravity(Gravity.TOP|Gravity.START);
            setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE|InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            setLineSpacing(dp(7),1f);setHorizontallyScrolling(false);
            setVerticalScrollBarEnabled(true);
            rule.setColor(0x356D5285);rule.setStrokeWidth(Math.max(1,dp(1)));
        }
        @Override protected void onDraw(android.graphics.Canvas canvas){
            int saved=canvas.save();
            canvas.clipRect(getScrollX()+getTotalPaddingLeft(),getScrollY(),getScrollX()+getWidth()-getTotalPaddingRight(),getScrollY()+getHeight());
            android.text.Layout layout=getLayout();
            int left=getScrollX()+getTotalPaddingLeft(),right=getScrollX()+getWidth()-getTotalPaddingRight();
            int top=getTotalPaddingTop(),bottom=getScrollY()+getHeight(),step=Math.max(1,getLineHeight());
            int y=top+step;
            if(layout!=null&&layout.getLineCount()>0){
                int first=layout.getLineForVertical(Math.max(0,getScrollY()-top));
                for(int line=first;line<layout.getLineCount();line++){
                    y=top+layout.getLineBottom(line);
                    if(y>bottom)break;
                    canvas.drawLine(left,y,right,y,rule);
                }
                y=top+layout.getLineBottom(layout.getLineCount()-1)+step;
            }
            if(y<getScrollY())y+=(getScrollY()-y)/step*step;
            for(;y<=bottom;y+=step)canvas.drawLine(left,y,right,y,rule);
            canvas.restoreToCount(saved);super.onDraw(canvas);
        }
    }

    private Runnable editorExit;
    private void editor(String old){
        hideKeyboard();
        final String originalTitle=old==null?"":old,originalBody=old==null?"":data.optString(old,"");
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setBackgroundColor(BG);
        page.setPadding(dp(10),dp(6),dp(10),dp(8));
        EditText title=field(t("Title","Τίτλος"),false);
        title.setBackgroundColor(Color.TRANSPARENT);title.setTextSize(24);title.setTypeface(null,Typeface.BOLD);
        title.setPadding(dp(16),dp(12),dp(16),dp(10));
        EditText body=new RuledNoteField();
        title.setText(originalTitle);body.setText(originalBody);
        final EditText[] fields={title,body};
        final SmartNotesEditHistory history=new SmartNotesEditHistory();
        final boolean[] applying={false};
        Button undo=btn("↶",()->{}),redo=btn("↷",()->{});
        undo.setContentDescription(t("Undo edit","Αναίρεση επεξεργασίας"));
        redo.setContentDescription(t("Redo edit","Επανάληψη επεξεργασίας"));
        undo.setTextSize(25);redo.setTextSize(25);
        Runnable updateHistory=()->{
            undo.setEnabled(history.canUndo());redo.setEnabled(history.canRedo());
            undo.setAlpha(history.canUndo()?1f:.38f);redo.setAlpha(history.canRedo()?1f:.38f);
        };
        java.util.function.Consumer<Boolean> replay=reverse->{
            SmartNotesEditHistory.Edit edit=reverse?history.takeUndo():history.takeRedo();
            if(edit==null)return;
            EditText field=fields[edit.field];
            String current=reverse?edit.inserted:edit.removed,replacement=reverse?edit.removed:edit.inserted;
            Editable text=field.getText();int end=edit.start+current.length();
            if(edit.start<0||end>text.length()||!current.contentEquals(text.subSequence(edit.start,end))){
                history.clear();updateHistory.run();return;
            }
            applying[0]=true;
            try{
                text.replace(edit.start,end,replacement);
                field.requestFocus();
                int a=reverse?edit.selectionStart:edit.start+replacement.length();
                int b=reverse?edit.selectionEnd:a;
                field.setSelection(Math.max(0,Math.min(a,text.length())),Math.max(0,Math.min(b,text.length())));
            }finally{applying[0]=false;updateHistory.run();}
        };
        undo.setOnClickListener(v->replay.accept(true));redo.setOnClickListener(v->replay.accept(false));
        for(int index=0;index<fields.length;index++){
            final int fieldIndex=index;EditText field=fields[index];
            field.setOnFocusChangeListener((v,focused)->{if(!applying[0])history.breakGroup();});
            field.addTextChangedListener(new TextWatcher(){
                private String removed="";private int selStart,selEnd;
                public void beforeTextChanged(CharSequence value,int start,int count,int after){
                    if(applying[0])return;
                    removed=value.subSequence(start,start+count).toString();
                    selStart=field.getSelectionStart();selEnd=field.getSelectionEnd();
                }
                public void onTextChanged(CharSequence value,int start,int before,int count){
                    if(applying[0])return;
                    history.record(new SmartNotesEditHistory.Edit(fieldIndex,start,removed,
                        value.subSequence(start,start+count).toString(),selStart,selEnd,SystemClock.elapsedRealtime()));
                    updateHistory.run();
                }
                public void afterTextChanged(Editable value){}
            });
        }
        updateHistory.run();
        Runnable saveNote=()->{
            String k=title.getText().toString().trim();
            if(k.isEmpty()||"_reminders".equals(k)){title.requestFocus();title.setError(t("Choose a valid title","Επίλεξε έγκυρο τίτλο"));return;}
            if(!k.equals(old)&&data.has(k)){title.requestFocus();title.setError(t("Title already exists","Ο τίτλος υπάρχει ήδη"));return;}
            try{JSONObject next=copy();if(old!=null&&!old.equals(k))next.remove(old);
                next.put(k,body.getText().toString());if(save(next)){hideKeyboard();build();}
            }catch(JSONException failure){toast(t("Save failed","Αποτυχία αποθήκευσης"));}
        };
        editorExit=()->{
            if(originalTitle.equals(title.getText().toString())&&originalBody.equals(body.getText().toString())){hideKeyboard();build();return;}
            new AlertDialog.Builder(this).setTitle(t("Unsaved changes","Μη αποθηκευμένες αλλαγές"))
                .setMessage(t("Save this note before leaving?","Αποθήκευση της σημείωσης πριν την έξοδο;"))
                .setNegativeButton(android.R.string.cancel,null)
                .setNeutralButton(t("Discard","Απόρριψη"),(d,w)->{hideKeyboard();build();})
                .setPositiveButton(t("Save","Αποθήκευση"),(d,w)->saveNote.run()).show();
        };
        LinearLayout head=new LinearLayout(this);head.setGravity(Gravity.CENTER_VERTICAL);
        Button back=btn("‹",()->editorExit.run());back.setContentDescription(t("Back to notes","Πίσω στις σημειώσεις"));back.setTextSize(28);
        head.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView heading=label(old==null?t("New note","Νέα σημείωση"):t("Edit note","Επεξεργασία"),18,FG);heading.setTypeface(null,Typeface.BOLD);heading.setSingleLine(true);heading.setEllipsize(TextUtils.TruncateAt.END);heading.setPadding(dp(8),0,0,0);
        head.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        Button done=btn(t("Save","Αποθήκευση"),saveNote);done.setTextColor(ACCENT);
        head.addView(done,new LinearLayout.LayoutParams(-2,dp(48)));page.addView(head);
        LinearLayout toolbar=new LinearLayout(this);toolbar.setGravity(Gravity.CENTER_VERTICAL);
        weight(toolbar,undo);weight(toolbar,redo);
        Button share=btn(t("Share","Κοινοποίηση"),()->startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT,title.getText().toString()).putExtra(Intent.EXTRA_TEXT,body.getText().toString()),null)));
        share.setContentDescription(t("Share note text","Κοινοποίηση κειμένου"));weight(toolbar,share);
        if(old!=null){
            Button delete=btn(t("Delete","Διαγραφή"),()->new AlertDialog.Builder(this).setMessage(t("Delete this note?","Διαγραφή σημείωσης;")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Delete","Διαγραφή"),(d,w)->{
                try{JSONObject next=copy();next.remove(old);if(save(next)){hideKeyboard();build();}}
                catch(JSONException e){toast(t("Delete failed","Αποτυχία διαγραφής"));}
            }).show());weight(toolbar,delete);
        }
        page.addView(toolbar,new LinearLayout.LayoutParams(-1,dp(50)));
        LinearLayout paper=new LinearLayout(this);paper.setOrientation(1);paper.setBackground(shape(CARD,16));
        LinearLayout.LayoutParams paperParams=new LinearLayout.LayoutParams(-1,0,1);paperParams.topMargin=dp(6);
        paper.addView(title,new LinearLayout.LayoutParams(-1,-2));
        View divider=new View(this);divider.setBackgroundColor(0x506D5285);
        LinearLayout.LayoutParams dividerParams=new LinearLayout.LayoutParams(-1,dp(1));dividerParams.setMargins(dp(16),0,dp(16),0);paper.addView(divider,dividerParams);
        paper.addView(body,new LinearLayout.LayoutParams(-1,0,1));page.addView(paper,paperParams);
        LauncherSafeInsets.apply(page);setContentView(page);body.requestFocus();editing=true;
    }
    private boolean editing;
    @Override public void onBackPressed(){if(editing&&editorExit!=null)editorExit.run();else super.onBackPressed();}
    private void chooseFilter(){LocalDate d=filterDate==null?LocalDate.now():filterDate;new DatePickerDialog(this,(v,y,m,day)->{filterDate=LocalDate.of(y,m+1,day);build();},d.getYear(),d.getMonthValue()-1,d.getDayOfMonth()).show();}
    private ZoneId zone(){try{File f=new File(path().getParentFile(),".smart_notes_config.json");if(f.isFile()&&f.length()<65536){JSONObject cfg=new JSONObject(new String(java.nio.file.Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8));String z=cfg.optString("timezone");if(!z.isEmpty())return ZoneId.of(z);}}catch(Exception ignored){}return ZoneId.systemDefault();}
    private long timestamp(String iso){try{return OffsetDateTime.parse(iso).toInstant().toEpochMilli();}catch(Exception e){try{return LocalDateTime.parse(iso).atZone(zone()).toInstant().toEpochMilli();}catch(Exception ignored){return Long.MAX_VALUE;}}}
    private String displayDate(String iso){try{long ms=timestamp(iso);if(ms==Long.MAX_VALUE)return iso;return DateTimeFormatter.ofPattern("dd MMM yyyy, HH:mm",Locale.forLanguageTag(lang)).format(Instant.ofEpochMilli(ms).atZone(zone()));}catch(Exception e){return iso;}}
    private void reminderEditor(){
        hideKeyboard();LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(16),dp(8),dp(16),dp(8));panel.setBackgroundColor(BG);
        EditText title=field(t("Reminder title","Τίτλος υπενθύμισης"),false),body=field(t("Details","Λεπτομέρειες"),true);panel.addView(title);panel.addView(body);
        ZonedDateTime[] at={ZonedDateTime.now(zone()).plusHours(1).withSecond(0).withNano(0)};
        Button date=btn(displayDate(at[0].toOffsetDateTime().toString()),()->{});date.setOnClickListener(v->new DatePickerDialog(this,(dv,y,m,d)->new TimePickerDialog(this,(tv,h,min)->{at[0]=LocalDateTime.of(y,m+1,d,h,min).atZone(zone());date.setText(displayDate(at[0].toOffsetDateTime().toString()));},at[0].getHour(),at[0].getMinute(),true).show(),at[0].getYear(),at[0].getMonthValue()-1,at[0].getDayOfMonth()).show());panel.addView(date);
        panel.addView(label(t("Timezone: ","Ζώνη ώρας: ")+zone(),13,MUTED));ScrollView scroll=new ScrollView(this);scroll.addView(panel);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(t("New reminder","Νέα υπενθύμιση")).setView(scroll).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Save","Αποθήκευση"),null).create();dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x->{String name=title.getText().toString().trim();if(name.isEmpty()){title.setError(t("Enter title","Γράψε τίτλο"));return;}if(!at[0].toInstant().isAfter(Instant.now())){toast(t("Choose a future time","Επίλεξε μελλοντική ώρα"));return;}try{JSONObject n=copy();JSONArray a=n.optJSONArray("_reminders");if(a==null){a=new JSONArray();n.put("_reminders",a);}JSONObject r=new JSONObject().put("title",name).put("datetime",at[0].toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)).put("text",body.getText().toString());a.put(r);if(save(n)){dialog.dismiss();render();schedule(r);}}catch(JSONException e){toast(t("Save failed","Αποτυχία αποθήκευσης"));}}));dialog.show();
    }
    private JSONObject pendingSchedule;
    private String pendingScheduleLanguage;
    private void schedule(JSONObject r){long at=timestamp(r.optString("datetime"));if(at==Long.MAX_VALUE||at<=System.currentTimeMillis()){toast(t("Reminder time has passed or is invalid.","Η ώρα πέρασε ή δεν είναι έγκυρη."));return;}if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){pendingSchedule=r;pendingScheduleLanguage=lang;requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},818);return;}boolean ok=SmartNotesReminderReceiver.schedule(this,lang,r.optString("title"),r.optString("datetime"),r.optString("text"),at);toast(ok?t("Saved and scheduled. Android may delay delivery.","Αποθηκεύτηκε και προγραμματίστηκε. Το Android ίσως καθυστερήσει."):t("Saved but notifications are not scheduled. Check notification settings.","Αποθηκεύτηκε χωρίς ειδοποίηση. Έλεγξε τις ρυθμίσεις."));}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] g){super.onRequestPermissionsResult(code,p,g);if(code==818&&pendingSchedule!=null){JSONObject r=pendingSchedule;String scheduledLang=pendingScheduleLanguage;pendingSchedule=null;pendingScheduleLanguage=null;if(g.length>0&&g[0]==android.content.pm.PackageManager.PERMISSION_GRANTED){if(lang.equals(scheduledLang))schedule(r);else{boolean ok=SmartNotesReminderReceiver.schedule(this,scheduledLang,r.optString("title"),r.optString("datetime"),r.optString("text"),timestamp(r.optString("datetime")));toast(ok?t("Reminder scheduled.","Προγραμματίστηκε η υπενθύμιση."):t("Reminder saved without notification.","Η υπενθύμιση αποθηκεύτηκε χωρίς ειδοποίηση."));}}else toast(t("Reminder saved without notification.","Η υπενθύμιση αποθηκεύτηκε χωρίς ειδοποίηση."));}}
    private void deleteReminder(int i){new AlertDialog.Builder(this).setMessage(t("Delete this reminder?","Διαγραφή υπενθύμισης;")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(t("Delete","Διαγραφή"),(d,w)->{try{JSONObject n=copy();JSONArray a=n.optJSONArray("_reminders");if(a!=null){a.remove(i);if(save(n))render();}}catch(JSONException e){toast(t("Delete failed","Αποτυχία διαγραφής"));}}).show();}
}
