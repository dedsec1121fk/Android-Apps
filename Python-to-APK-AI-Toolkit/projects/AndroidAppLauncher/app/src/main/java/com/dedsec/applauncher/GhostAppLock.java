package com.dedsec.applauncher;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.os.SystemClock;
import android.text.InputType;
import android.util.Base64;
import android.widget.EditText;
import android.widget.Toast;
import java.util.*;
import java.security.SecureRandom;
import java.security.MessageDigest;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Local launcher access gate. Not an OS-wide app lock. */
final class GhostAppLock {
    private static final String PREF="ghost_app_lock_v1";
    private static boolean prompting;
    private static int failures;
    private static long blockedUntil;
    private static SharedPreferences prefs(Activity a){return a.getSharedPreferences(PREF,0);}
    private static String t(Activity a,String en,String el){return "el".equals(a.getResources().getConfiguration().getLocales().get(0).getLanguage())?el:en;}
    private static byte[] hash(String pin,byte[] salt)throws Exception{
        PBEKeySpec spec=new PBEKeySpec(pin.toCharArray(),salt,120000,256);
        try{return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();}
        finally{spec.clearPassword();}
    }
    private static EditText field(Activity a){
        EditText e=new EditText(a);e.setSingleLine(true);e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setHint(t(a,"PIN (4–12 digits)","PIN (4–12 ψηφία)"));return e;
    }
    private static boolean configured(Activity a){return prefs(a).contains("hash")&&prefs(a).contains("salt");}
    static boolean isLocked(Activity a,String key){return prefs(a).getStringSet("apps",Collections.emptySet()).contains(key);}
    static boolean protect(Activity a,String key,Runnable action){
        if(!configured(a)||!prefs(a).getStringSet("apps",Collections.emptySet()).contains(key))return false;
        authenticate(a,action);return true;
    }
    private static void authenticate(Activity a,Runnable action){
        if(prompting)return;
        if(SystemClock.elapsedRealtime()<blockedUntil){Toast.makeText(a,t(a,"Wait 30 seconds before retrying","Περίμενε 30 δευτερόλεπτα"),Toast.LENGTH_SHORT).show();return;}
        EditText input=field(a);prompting=true;
        AlertDialog d=new AlertDialog.Builder(a).setTitle(t(a,"App lock — enter PIN","Κλείδωμα εφαρμογής — PIN")).setView(input)
            .setPositiveButton(t(a,"Unlock","Ξεκλείδωμα"),null).setNegativeButton(android.R.string.cancel,null).create();
        d.setOnDismissListener(v->prompting=false);
        d.setOnShowListener(v->d.getButton(-1).setOnClickListener(w->{
            try{
                SharedPreferences p=prefs(a);
                byte[] salt=Base64.decode(p.getString("salt",""),Base64.NO_WRAP);
                byte[] expected=Base64.decode(p.getString("hash",""),Base64.NO_WRAP);
                if(MessageDigest.isEqual(hash(input.getText().toString(),salt),expected)){
                    failures=0;d.dismiss();action.run();return;
                }
            }catch(Exception ignored){}
            input.setText("");input.setError(t(a,"Incorrect PIN","Λάθος PIN"));
            if(++failures>=5){failures=0;blockedUntil=SystemClock.elapsedRealtime()+30000;d.dismiss();}
        }));
        d.show();
    }
    static void settings(Activity a){
        Runnable menu=()->new AlertDialog.Builder(a).setTitle(t(a,"Launcher app lock","Κλείδωμα εφαρμογών launcher"))
            .setItems(new String[]{t(a,"Choose locked apps","Επιλογή εφαρμογών"),t(a,"Set/change PIN","Ορισμός/αλλαγή PIN"),t(a,"Remove PIN and all locks","Αφαίρεση PIN και κλειδωμάτων")},(d,i)->{
                if(i==0){if(configured(a))choose(a);else setPin(a,()->choose(a));}
                if(i==1)setPin(a,()->{});
                if(i==2)new AlertDialog.Builder(a).setMessage(t(a,"Remove all launcher locks?","Αφαίρεση όλων των κλειδωμάτων;")).setPositiveButton(android.R.string.ok,(x,y)->prefs(a).edit().clear().apply()).setNegativeButton(android.R.string.cancel,null).show();
            }).setNegativeButton(android.R.string.cancel,null).show();
        if(configured(a))authenticate(a,menu);else menu.run();
    }
    private static void setPin(Activity a,Runnable next){
        EditText first=field(a),second=field(a);second.setHint(t(a,"Confirm PIN","Επιβεβαίωση PIN"));
        android.widget.LinearLayout box=new android.widget.LinearLayout(a);box.setOrientation(1);box.addView(first);box.addView(second);
        AlertDialog d=new AlertDialog.Builder(a).setTitle(t(a,"Set app lock PIN","Ορισμός PIN")).setView(box)
            .setPositiveButton(android.R.string.ok,null).setNegativeButton(android.R.string.cancel,null).create();
        d.setOnShowListener(v->d.getButton(-1).setOnClickListener(w->{
            String pin=first.getText().toString();
            if(!pin.matches("[0-9]{4,12}")||!pin.equals(second.getText().toString())){second.setError(t(a,"PINs must match (4–12 digits)","Τα PIN πρέπει να ταιριάζουν (4–12 ψηφία)"));return;}
            try{
                byte[] salt=new byte[32];new SecureRandom().nextBytes(salt);
                if(!prefs(a).edit().putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP)).putString("hash",Base64.encodeToString(hash(pin,salt),Base64.NO_WRAP)).commit())throw new IllegalStateException();
                d.dismiss();next.run();
            }catch(Exception e){second.setError(t(a,"Could not save PIN","Αδυναμία αποθήκευσης PIN"));}
        }));d.show();
    }
    private static void choose(Activity a){
        TreeMap<String,String> apps=new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for(ResolveInfo r:a.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0)){
            if(r.activityInfo==null||r.activityInfo.packageName.equals(a.getPackageName()))continue;
            apps.put(r.loadLabel(a.getPackageManager())+" ("+r.activityInfo.packageName+")",r.activityInfo.packageName);
        }
        for(DedSecCatalog.Item item:DedSecCatalog.APPS){
            if("com.dedsec.ghost".equals(item.packageName)||item.packageName.contains("ghost"))continue;
            apps.put(item.name+" (DedSec)","embedded:"+item.packageName);
        }
        String[] labels=apps.keySet().toArray(new String[0]);Set<String> selected=new HashSet<>(prefs(a).getStringSet("apps",Collections.emptySet()));
        boolean[] checks=new boolean[labels.length];for(int i=0;i<labels.length;i++)checks[i]=selected.contains(apps.get(labels[i]));
        new AlertDialog.Builder(a).setTitle(t(a,"Require PIN when opened from DedSec","PIN κατά την εκκίνηση από DedSec"))
            .setMultiChoiceItems(labels,checks,(d,i,on)->{if(on)selected.add(apps.get(labels[i]));else selected.remove(apps.get(labels[i]));})
            .setPositiveButton(android.R.string.ok,(d,i)->prefs(a).edit().putStringSet("apps",selected).apply()).setNegativeButton(android.R.string.cancel,null).show();
    }
}
