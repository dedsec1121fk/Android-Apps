package com.dedsec.terminal;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.os.*;

/** Two rows of thumb keys. Modifier state belongs to the active tab only. */
final class TerminalKeys extends LinearLayout {
    private final TerminalActivity activity;
    private Button ctrl,alt;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Runnable repeating;
    private static final String[][] LABELS={
        {"☰","ESC","/","−","HOME","↑","END","PGUP"},
        {"⌨","TAB","CTRL","ALT","←","↓","→","PGDN"}
    };
    private static final String[][] CODES={
        {"menu","\033","/","-","\033[H","\033[A","\033[F","\033[5~"},
        {"keyboard","\t","ctrl","alt","\033[D","\033[B","\033[C","\033[6~"}
    };
    TerminalKeys(TerminalActivity a){
        super(a);activity=a;
        setOrientation(VERTICAL);
        setBackgroundColor(0xff111113);
        for(int y=0;y<2;y++){
            LinearLayout row=new LinearLayout(a);
            addView(row,new LayoutParams(-1,dp(39)));
            for(int x=0;x<8;x++){
                String name=LABELS[y][x], code=CODES[y][x];
                Button key=new Button(a,null,android.R.attr.borderlessButtonStyle);
                key.setText(name);key.setAllCaps(false);key.setSingleLine();
                key.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
                key.setMinHeight(0);key.setMinimumHeight(0);key.setMinWidth(0);key.setMinimumWidth(0);
                key.setPadding(0,0,0,0);key.setGravity(Gravity.CENTER);
                key.setTextSize(name.length()==1?18:12);key.setTextColor(0xffeeeeee);
                if(Build.VERSION.SDK_INT>=26)key.setAutoSizeTextTypeUniformWithConfiguration(8,name.length()==1?19:13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
                key.setFocusable(false);
                row.addView(key,new LayoutParams(0,-1,1));
                if("ctrl".equals(code))ctrl=key;
                if("alt".equals(code))alt=key;
                if("menu".equals(code))key.setContentDescription(a.t("Sessions","Συνεδρίες"));
                if("keyboard".equals(code))key.setContentDescription(a.t("Keyboard","Πληκτρολόγιο"));
                key.setOnClickListener(v->press(code));
                if(code.startsWith("\033[")){
                    key.setOnLongClickListener(v->{
                        stop();
                        repeating=new Runnable(){
                            @Override public void run(){
                                if(!key.isPressed()||!key.isShown()){stop();return;}
                                press(code);handler.postDelayed(this,85);
                            }
                        };
                        repeating.run();return true;
                    });
                    key.setOnTouchListener((v,e)->{
                        if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)stop();
                        return false;
                    });
                }else if("keyboard".equals(code))key.setOnLongClickListener(v->{a.pasteLive();return true;});
                else if("menu".equals(code))key.setOnLongClickListener(v->{a.createLive();return true;});
                else if("ctrl".equals(code))key.setOnLongClickListener(v->{reset();a.typeLive("\003");return true;});
            }
        }
        reset();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void stop(){if(repeating!=null)handler.removeCallbacks(repeating);repeating=null;}
    private void flag(Button b,boolean on){
        b.setSelected(on);
        b.setTextColor(on?0xff121212:0xffeeeeee);
        b.setBackgroundColor(on?0xffc8acff:0xff111113);
    }
    void reset(){stop();flag(ctrl,false);flag(alt,false);}
    private void press(String code){
        switch(code){
            case "ctrl":flag(ctrl,!ctrl.isSelected());break;
            case "alt":flag(alt,!alt.isSelected());break;
            case "menu":activity.sessionsMenu();break;
            case "keyboard":activity.toggleKeyboard();break;
            default:activity.typeLive(code);
        }
    }
    String apply(String data){
        boolean c=ctrl.isSelected(),a=alt.isSelected();
        if(data.isEmpty()||(!c&&!a))return data;
        flag(ctrl,false);flag(alt,false);
        if(data.matches("\\u001b[\\[O][ABCDHF]"))
            return "\033[1;"+(1+(c?4:0)+(a?2:0))+data.charAt(2);
        if(data.matches("\\u001b\\[[56]~"))
            return data.substring(0,3)+";"+(1+(c?4:0)+(a?2:0))+"~";
        if(c){
            char h=Character.toUpperCase(data.charAt(0));
            if(h>='@'&&h<='_')data=(char)(h&31)+data.substring(1);
            else if(h==' ')data="\000"+data.substring(1);
            else if(h=='?')data="\177"+data.substring(1);
        }
        return a?"\033"+data:data;
    }
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
}
