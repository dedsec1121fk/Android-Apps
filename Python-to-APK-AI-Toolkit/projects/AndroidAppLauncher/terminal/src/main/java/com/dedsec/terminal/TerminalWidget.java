package com.dedsec.terminal;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;

/** Launch fixed destinations only. No command, filename or script from an Intent. */
public final class TerminalWidget extends AppWidgetProvider {
    static final String SHORTCUTS="com.dedsec.terminal.SHORTCUTS";
    @Override public void onUpdate(Context c,AppWidgetManager manager,int[] ids){
        String pkg=c.getPackageName();
        boolean builtin=pkg.equals("com.dedsec.applauncher");
        boolean el="el".equals(TerminalTools.language(c));
        int layout=c.getResources().getIdentifier("dedsec_terminal_card","layout",pkg);
        RemoteViews card=new RemoteViews(pkg,layout);
        String[] actions={"terminal_launch","terminal_scripts","terminal_tools"};
        for(int i=0;i<actions.length;i++){
            int target=c.getResources().getIdentifier(actions[i],"id",pkg);
            Intent open;
            if(builtin){
                String dest=new String[]{"com.dedsec.terminal","script.qr","script.fileconverter"}[i];
                open=new Intent().setClassName(pkg,pkg+".HomeActivity").putExtra("fk_open_embedded",dest);
            }else{
                open=i==2?new Intent(c,PythonActivity.class):new Intent(c,TerminalActivity.class);
                if(i==1)open.setAction(SHORTCUTS);
            }
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if(i==1)card.setTextViewText(target,builtin?"QR":el?"Σενάρια":"Scripts");
            if(i==2)card.setTextViewText(target,builtin?(el?"Μετατροπή":"Convert"):"Python");
            card.setOnClickPendingIntent(target,PendingIntent.getActivity(c,i,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT));
        }
        manager.updateAppWidget(ids,card);
    }
}
