package com.dedsec.fileexplorer;

import android.app.*;
import android.content.ContentResolver;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;

/** Edits UTF-8 documents with a bounded read and checks for external edits before saving. */
final class ExplorerText {
    private static final int LIMIT=1024*1024;
    private final Activity host;
    private final ExecutorService worker;
    private final Uri file;
    private final String name;
    private final boolean greek,writable;
    private byte[] original;
    private Dialog window;
    private EditText content;
    private Button save;
    private boolean busy;
    ExplorerText(Activity host,ExecutorService worker,Uri file,String name,boolean greek,boolean writable){
        this.host=host;this.worker=worker;this.file=file;this.name=name;this.greek=greek;this.writable=writable;
    }
    private String tr(String en,String el){return greek?el:en;}
    private byte[] read() throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] buffer=new byte[8192];
        try(InputStream input=host.getContentResolver().openInputStream(file)){
            if(input==null)throw new FileNotFoundException(name);
            for(int n;(n=input.read(buffer))!=-1;){if(n+data.size()>LIMIT)throw new IOException(tr("Text editor limit is 1 MiB","Όριο επεξεργαστή 1 MiB"));data.write(buffer,0,n);}
        }
        return data.toByteArray();
    }
    private void error(Exception e){if(!host.isDestroyed())new AlertDialog.Builder(host).setTitle(name).setMessage(e.toString()).setPositiveButton(android.R.string.ok,null).show();}
    void open(){
        worker.execute(()->{
            try{original=read();String value=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(original)).toString();
                host.runOnUiThread(()->{if(!host.isDestroyed()&&!host.isFinishing())show(value);});
            }catch(Exception e){host.runOnUiThread(()->error(e));}
        });
    }
    private void show(String value){
        window=new Dialog(host,android.R.style.Theme_Material_NoActionBar);
        LinearLayout page=new LinearLayout(host);page.setOrientation(1);page.setBackgroundColor(0xff100c14);
        LinearLayout bar=new LinearLayout(host);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setBackgroundColor(0xff211c27);page.addView(bar,-1,-2);
        Button back=new Button(host);back.setText("‹");back.setContentDescription(tr("Back","Πίσω"));bar.addView(back);back.setOnClickListener(v->leave(value));
        TextView title=new TextView(host);title.setText(name);title.setSingleLine();title.setEllipsize(android.text.TextUtils.TruncateAt.END);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        save=new Button(host);save.setText(tr("Save","Αποθήκευση"));save.setAllCaps(false);if(writable)bar.addView(save);save.setOnClickListener(v->write());
        content=new EditText(host);content.setTextSize(16);content.setTypeface(Typeface.MONOSPACE);content.setGravity(Gravity.TOP|Gravity.START);
        content.setText(value);if(!writable){content.setKeyListener(null);content.setTextIsSelectable(true);}page.addView(content,-1,-1);
        window.setContentView(page);window.setCancelable(false);window.setOnKeyListener((d,key,event)->{if(key!=KeyEvent.KEYCODE_BACK)return false;if(event.getAction()==KeyEvent.ACTION_UP)leave(value);return true;});
        window.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);window.show();
    }
    private void leave(String initial){
        if(busy)return;
        if(!initial.contentEquals(content.getText()))new AlertDialog.Builder(host).setMessage(tr("Discard changes?","Απόρριψη αλλαγών;")).setNegativeButton(android.R.string.cancel,null).setPositiveButton(tr("Discard","Απόρριψη"),(d,w)->window.dismiss()).show();
        else window.dismiss();
    }
    private void write(){
        if(busy)return;byte[] updated=content.getText().toString().getBytes(StandardCharsets.UTF_8);
        if(updated.length>LIMIT){error(new IOException(tr("Text editor limit is 1 MiB","Όριο επεξεργαστή 1 MiB")));return;}
        busy=true;save.setEnabled(false);content.setEnabled(false);
        worker.execute(()->{
            try{
                if(!Arrays.equals(original,read()))throw new IOException(tr("The file changed since it was opened.","Το αρχείο άλλαξε μετά το άνοιγμα."));
                try(OutputStream out=host.getContentResolver().openOutputStream(file,"wt")){
                    if(out==null)throw new FileNotFoundException(name);out.write(updated);
                }
                host.runOnUiThread(()->{if(window.isShowing())window.dismiss();});
            }catch(Exception e){host.runOnUiThread(()->{if(!host.isDestroyed()){busy=false;save.setEnabled(true);content.setEnabled(true);error(e);}});}
        });
    }
}
