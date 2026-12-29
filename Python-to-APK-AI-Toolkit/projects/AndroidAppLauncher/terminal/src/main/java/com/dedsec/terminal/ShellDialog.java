package com.dedsec.terminal;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Android dialogs invoked only by the app's local shell. Never accept input in the background. */
final class ShellDialog {
    private static final List<String> kinds=Arrays.asList("text","confirm","checkbox","counter","date","radio","sheet","spinner","time");
    private String kind="text",title="",hint="",values="",range="0,100,0",dateFormat="yyyy-MM-dd";
    private boolean multi,numeric,masked;
    private final CompletableFuture<String> response=new CompletableFuture<>();
    private final TerminalActivity activity;
    private final JSONObject answer=new JSONObject();

    ShellDialog(TerminalActivity a){activity=a;}
    String run(List<String> supplied)throws Exception{
        List<String> args=new ArrayList<>(supplied);
        if(args.size()==1&&(args.get(0).equals("-l")||args.get(0).equals("-h")))
            return "termux-dialog ["+String.join("|",kinds)+"] [-t title]\ntext [-i hint] [-n] [-p] [-m]\ncheckbox|radio|sheet|spinner -v a,b,c\ncounter -r min,max,start\ndate -d yyyy-MM-dd";
        if(!args.isEmpty()&&kinds.contains(args.get(0)))kind=args.remove(0);
        else if(!args.isEmpty()&&!args.get(0).startsWith("-")){
            title=String.join(" ",args);
            args.clear();
        }
        while(!args.isEmpty()){
            String flag=args.remove(0);
            if(flag.equals("-n"))numeric=true;
            else if(flag.equals("-m"))multi=true;
            else if(flag.equals("-p"))masked=true;
            else{
                if(args.isEmpty())throw new IllegalArgumentException();
                String value=args.remove(0);
                switch(flag){
                    case "-t":title=value;break;
                    case "-i":hint=value;break;
                    case "-v":values=value;break;
                    case "-r":range=value;break;
                    case "-d":dateFormat=value;break;
                    default:throw new IllegalArgumentException();
                }
            }
        }
        if(title.length()>500||hint.length()>500||dateFormat.length()>60||values.length()>4096)
            throw new IllegalArgumentException();
        activity.runOnUiThread(()->{
            if(response.isDone()||activity.isFinishing()||!activity.hasWindowFocus()){response.cancel(false);return;}
            try{show();}catch(Exception e){response.completeExceptionally(e);}
        });
        try{return response.get(35,TimeUnit.SECONDS);}
        finally{response.cancel(false);}
    }
    private void finish(int code,String text,int index){
        if(response.isDone())return;
        try{
            if(code==DialogInterface.BUTTON_NEGATIVE)text="";
            answer.put("code",code).put("text",text);
            if(index>=0)answer.put("index",index);
            response.complete(answer.toString());
        }catch(JSONException error){response.completeExceptionally(error);}
    }
    private void show(){
        AlertDialog.Builder b=new AlertDialog.Builder(activity)
            .setTitle("DedSec · "+(title.isEmpty()?kind:title))
            .setNegativeButton(android.R.string.cancel,(d,w)->finish(w,"",-1))
            .setOnCancelListener(d->finish(DialogInterface.BUTTON_NEGATIVE,"",-1));
        String[] options=values.split(",",-1);
        if(options.length>80||(" radio sheet spinner checkbox ".contains(" "+kind+" ")&&values.isEmpty()))
            throw new IllegalArgumentException();
        switch(kind){
            case "text":{
                EditText input=new EditText(activity);
                input.setHint(hint);input.setSingleLine(!multi);
                input.setSaveEnabled(false);
                input.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
                input.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
                int type=numeric?InputType.TYPE_CLASS_NUMBER:InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
                if(masked)type|=numeric?InputType.TYPE_NUMBER_VARIATION_PASSWORD:InputType.TYPE_TEXT_VARIATION_PASSWORD;
                if(multi&&!numeric)type|=InputType.TYPE_TEXT_FLAG_MULTI_LINE;
                input.setInputType(type);
                b.setMessage(activity.t("Your answer goes to the running shell command.","Η απάντηση θα δοθεί στην εντολή που εκτελείται."));
                b.setView(input).setPositiveButton(android.R.string.ok,(d,w)->finish(w,input.getText().toString(),-1));
                break;
            }
            case "confirm":
                b.setMessage(hint).setPositiveButton(android.R.string.ok,(d,w)->finish(w,"yes",-1));break;
            case "sheet":
                b.setItems(options,(d,i)->finish(DialogInterface.BUTTON_POSITIVE,options[i],i));break;
            case "radio":{
                int[] selected={0};
                b.setSingleChoiceItems(options,0,(d,i)->selected[0]=i)
                    .setPositiveButton(android.R.string.ok,(d,w)->finish(w,options[selected[0]],selected[0]));
                break;
            }
            case "spinner":{
                Spinner spinner=new Spinner(activity);
                spinner.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,options));
                b.setView(spinner).setPositiveButton(android.R.string.ok,(d,w)->{
                    int i=spinner.getSelectedItemPosition();
                    if(i>=0)finish(w,options[i],i);else response.cancel(false);
                });
                break;
            }
            case "checkbox":{
                boolean[] selected=new boolean[options.length];
                b.setMultiChoiceItems(options,selected,(d,i,checked)->selected[i]=checked)
                    .setPositiveButton(android.R.string.ok,(d,w)->{
                        try{
                            JSONArray matches=new JSONArray();
                            List<String> labels=new ArrayList<>();
                            for(int i=0;i<options.length;i++)if(selected[i]){
                                matches.put(new JSONObject().put("index",i).put("text",options[i]));
                                labels.add(options[i]);
                            }
                            answer.put("values",matches);
                            finish(w,String.join(", ",labels),-1);
                        }catch(JSONException e){response.completeExceptionally(e);}
                    });
                break;
            }
            case "date":{
                DatePicker day=new DatePicker(activity);
                java.text.SimpleDateFormat format=new java.text.SimpleDateFormat(dateFormat,Locale.getDefault());
                b.setView(day).setPositiveButton(android.R.string.ok,(d,w)->
                    finish(w,format.format(new GregorianCalendar(day.getYear(),day.getMonth(),day.getDayOfMonth()).getTime()),-1));
                break;
            }
            case "time":{
                TimePicker time=new TimePicker(activity);time.setIs24HourView(true);
                b.setView(time).setPositiveButton(android.R.string.ok,(d,w)->
                    finish(w,String.format(Locale.ROOT,"%02d:%02d",time.getHour(),time.getMinute()),-1));
                break;
            }
            case "counter":{
                String[] parts=range.split(",");
                if(parts.length!=3)throw new IllegalArgumentException();
                int low=Integer.parseInt(parts[0]),high=Integer.parseInt(parts[1]),start=Integer.parseInt(parts[2]);
                if(low>start||start>high||(long)high-low>1000000)throw new IllegalArgumentException();
                NumberPicker counter=new NumberPicker(activity);
                counter.setMinValue(0);counter.setMaxValue(high-low);counter.setValue(start-low);
                counter.setFormatter(n->Integer.toString(n+low));
                b.setView(counter).setPositiveButton(android.R.string.ok,(d,w)->finish(w,Integer.toString(low+counter.getValue()),-1));
                break;
            }
            default:throw new IllegalArgumentException();
        }
        AlertDialog dialog=b.show();
        response.whenComplete((v,e)->activity.runOnUiThread(()->{if(dialog.isShowing())dialog.dismiss();}));
    }
}
