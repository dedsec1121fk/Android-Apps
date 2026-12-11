package com.dedsec.applauncher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.widget.*;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

/** Opt-in ChatGPT plan session. Inference results are displayed as text or images. */
public final class FKPlanActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final List<String> history=new ArrayList<>();
    private boolean busy, greek;
    private LinearLayout panel;
    private Spinner models, mode;
    private EditText prompt;
    private TextView status, transcript;
    private ImageView image;
    private File lastImage;
    private String t(String en,String el){return greek?el:en;}

    public final class Browser {
        public void openUrl(String address){
            runOnUiThread(()->{
                if(!isFinishing()&&!isDestroyed())
                    startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(address)));
            });
        }
    }

    private interface Operation { void run(PyObject client)throws Exception; }
    private void run(String message,Operation operation){
        if(busy)return;
        busy=true;
        status.setText(message);
        worker.execute(()->{
            try{
                EmbeddedPythonRuntime.start(getApplicationContext());
                operation.run(Python.getInstance().getModule("fk_chatgpt"));
            }catch(Exception error){
                ui(()->status.setText(error.getMessage()));
            }finally{ui(()->busy=false);}
        });
    }
    private void ui(Runnable update){
        runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())update.run();});
    }
    private void button(String label,Runnable action){
        Button b=new Button(this);b.setText(label);b.setAllCaps(false);
        b.setOnClickListener(v->action.run());panel.addView(b);
    }

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        greek="el".equals(getIntent().getStringExtra("language"));
        ScrollView scroll=new ScrollView(this);
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        int space=(int)(16*getResources().getDisplayMetrics().density);
        panel.setPadding(space,space,space,space);scroll.addView(panel);setContentView(scroll);
        status=new TextView(this);panel.addView(status);
        button(t("Continue with ChatGPT","Συνέχεια με ChatGPT"),()->run(t("Complete sign-in in your browser","Ολοκλήρωσε τη σύνδεση στον περιηγητή"),client->{
            String account=client.callAttr("android_sign_in",getNoBackupFilesDir().getPath(),new Browser()).toString();
            List<String> names=new ArrayList<>();
            for(PyObject name:client.callAttr("models").asList())names.add(name.toString());
            ui(()->{models.setAdapter(choices(names));status.setText(account);});
        }));
        models=new Spinner(this);panel.addView(models);
        mode=new Spinner(this);
        mode.setAdapter(choices(java.util.Arrays.asList(t("Everyday","Καθημερινά"),t("Work","Εργασία"),t("Write a script","Σενάριο"),t("Generate image","Δημιουργία εικόνας"))));panel.addView(mode);
        transcript=new TextView(this);transcript.setTextIsSelectable(true);panel.addView(transcript);
        image=new ImageView(this);image.setAdjustViewBounds(true);panel.addView(image);
        prompt=new EditText(this);prompt.setMinLines(2);prompt.setHint(t("Message FK","Μήνυμα στο FK"));
        prompt.setText(getIntent().getStringExtra("prompt"));panel.addView(prompt);
        button(t("Send","Αποστολή"),this::submit);
        button(t("Save last image","Αποθήκευση τελευταίας εικόνας"),()->{
            if(lastImage!=null)startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .setType("image/png").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"FK.png"),1);
        });
        button(t("New conversation","Νέα συνομιλία"),()->{if(!busy){history.clear();transcript.setText("");image.setImageDrawable(null);lastImage=null;}});
        button(t("Disconnect account","Αποσύνδεση"),()->run("",client->{
            client.callAttr("disconnect",getNoBackupFilesDir().getPath());
            ui(()->{models.setAdapter(choices(java.util.Collections.emptyList()));history.clear();transcript.setText("");image.setImageDrawable(null);lastImage=null;status.setText(t("Disconnected","Αποσυνδέθηκε"));});
        }));
    }

    private ArrayAdapter<String> choices(List<String> labels){
        ArrayAdapter<String> items=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);
        items.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return items;
    }

    private void submit(){
        String message=prompt.getText().toString().trim();
        if(message.isEmpty()||busy)return;
        Object selected=models.getSelectedItem();
        if(selected==null){status.setText(t("Connect and select a model first","Συνδέσου και επίλεξε μοντέλο"));return;}
        String task=new String[]{"everyday","work","script","image"}[mode.getSelectedItemPosition()];
        File output=new File(getCacheDir(),"FK-"+UUID.randomUUID()+".png");
        String context=new org.json.JSONArray(history).toString();
        run(t("Waiting for ChatGPT…","Αναμονή απάντησης…"),client->{
            String result=client.callAttr("ask",selected.toString(),message,task,output.getPath(),context).toString();
            ui(()->{
                String reply=result;
                if(task.equals("image")){
                    lastImage=output;image.setImageBitmap(BitmapFactory.decodeFile(output.getPath()));
                    reply=t("Image generated","Η εικόνα δημιουργήθηκε");
                }
                history.add(message);history.add(reply);
                while(history.size()>8){history.remove(0);history.remove(0);}
                transcript.append("\n"+t("You","Εσύ")+": "+message+"\nFK: "+reply+"\n");
                status.setText("");prompt.setText("");
            });
        });
    }

    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=1||result!=RESULT_OK||data==null||data.getData()==null||lastImage==null)return;
        File source=lastImage;Uri target=data.getData();
        run(t("Saving…","Αποθήκευση…"),client->{
            try(InputStream in=Files.newInputStream(source.toPath());OutputStream out=getContentResolver().openOutputStream(target,"wt")){
                if(out==null)throw new java.io.IOException("Cannot open destination");
                byte[] buffer=new byte[65536];int count;
                while((count=in.read(buffer))!=-1)out.write(buffer,0,count);
            }
            ui(()->status.setText(t("Image saved","Η εικόνα αποθηκεύτηκε")));
        });
    }
    @Override protected void onDestroy(){worker.shutdownNow();super.onDestroy();}
}
