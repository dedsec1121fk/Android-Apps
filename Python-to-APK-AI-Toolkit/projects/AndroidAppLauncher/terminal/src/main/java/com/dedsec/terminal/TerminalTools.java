package com.dedsec.terminal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;

public final class TerminalTools {
    private static final String[][] TOOLS={
        {"filetype","File Type Checker","Έλεγχος τύπου αρχείου"},
        {"fileconverter","File Converter","Μετατροπή αρχείων"},
        {"tree","Tree Explorer","Δέντρο αρχείων"},
        {"smartnotes","Smart Notes","Έξυπνες σημειώσεις"},
        {"qr","QR Code Generator","Δημιουργία κωδικού QR"},
        {"linkshield","Link Shield","Έλεγχος συνδέσμων"},
        {"password","Password Master","Διαχείριση κωδικών"},
        {"detective","Detective","Ντετέκτιβ"},
        {"tamagotchi","Tamagotchi","Tamagotchi"},
        {"buzz","Buzz","Buzz"},
        {"ctfgod","CTF God","CTF God"},
        {"petfriends","Pet Friends","Pet Friends"},
        {"terminalarcade","Terminal Arcade","Terminal Arcade"}
    };
    public static String title(String key,String lang){
        for(String[] tool:TOOLS)if(key.equals(tool[0]))return tool["el".equals(lang)?2:1];
        return "DedSec Terminal";
    }
    public static String language(Context c){
        return "el".equals(c.getResources().getConfiguration().getLocales().get(0).getLanguage())?"el":"en";
    }
    public static void menu(Activity a,boolean greek){
        String[] labels=new String[TOOLS.length];
        for(int i=0;i<labels.length;i++)labels[i]=TOOLS[i][greek?2:1];
        new AlertDialog.Builder(a).setTitle(greek?"Σενάρια DedSec":"DedSec scripts")
            .setItems(labels,(d,i)->{
                String key=TOOLS[i][0];
                if(a.getPackageName().equals("com.dedsec.applauncher")){
                    // Route through Home so launcher pauses still apply.
                    a.startActivity(new Intent().setClassName(a,a.getPackageName()+".HomeActivity")
                        .putExtra("fk_open_embedded","script."+key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }else{
                    a.startActivity(new Intent(a,com.dedsec.applauncher.OriginalScriptActivity.class)
                        .putExtra("script",key).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
            }).show();
    }
    public static void notifyUser(Context c,String key,String title,String message){
        NotificationManager m=c.getSystemService(NotificationManager.class);
        if(m==null||!m.areNotificationsEnabled())return;
        String id="terminal_tools";
        m.createNotificationChannel(new NotificationChannel(id,"DedSec Terminal",NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(key.hashCode(),new Notification.Builder(c,id).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentTitle(title).setContentText(message).build());
    }
    private TerminalTools(){}
}
