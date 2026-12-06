package com.dedsec.fileexplorer;

import android.app.*;
import android.content.*;
import android.net.Uri;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;

/** Original module templates; upstream downloads are clearly external. */
final class BundledRootCatalog {
    private BundledRootCatalog(){}
    static String t(boolean greek,String en,String el){return greek?el:en;}
    static void show(RootToolsActivity activity,boolean greek){
        String[] labels={
            "DedSec Systemless Hosts · "+t(greek,"Built in","Ενσωματωμένο"),
            "DedSec BusyBox Shortcut · "+t(greek,"Built in","Ενσωματωμένο"),
            "BusyBox NDK 1.36.1 · "+t(greek,"Official download","Επίσημη λήψη"),
            "bindhosts 2.1.5 · "+(hasUpstream(activity)?t(greek,"Bundled ZIP","Ενσωματωμένο ZIP"):t(greek,"Official download","Επίσημη λήψη"))
        };
        new AlertDialog.Builder(activity).setTitle(t(greek,"Available Magisk modules","Διαθέσιμες μονάδες Magisk"))
            .setItems(labels,(d,n)->{
                if(n<2){
                    String description=n==0?
                        t(greek,"Creates a systemless copy of your current hosts file for a compatible hosts manager. It does not block ads by itself. Do not combine with another hosts module.",
                            "Δημιουργεί αντίγραφο hosts χωρίς αλλαγή firmware για συμβατό διαχειριστή. Δεν αποκλείει διαφημίσεις μόνο του. Μην το συνδυάζεις με άλλη μονάδα hosts."):
                        t(greek,"Adds dedsec-busybox as a command for root shells, using Magisk's existing BusyBox binary. No external executable is included or replaced.",
                            "Προσθέτει εντολή dedsec-busybox για root shell μέσω του υπάρχοντος BusyBox του Magisk. Δεν περιλαμβάνει ούτε αντικαθιστά εξωτερικό εκτελέσιμο.");
                    new AlertDialog.Builder(activity).setTitle(labels[n]).setMessage(description+"\n\n"+t(greek,
                        "Installation is optional, requires root and may require reboot. Review recovery options first.",
                        "Η εγκατάσταση είναι προαιρετική, απαιτεί root και ίσως επανεκκίνηση. Ελέγξτε τις επιλογές ανάκτησης."))
                        .setNegativeButton(android.R.string.cancel,null)
                        .setNeutralButton(t(greek,"Save ZIP","Αποθήκευση ZIP"),(a,w)->activity.saveBundledModule(n))
                        .setPositiveButton(t(greek,"Install with Magisk","Εγκατάσταση με Magisk"),(a,w)->activity.installBundledModule(n)).show();
                }else if(n==3&&hasUpstream(activity)){
                    new AlertDialog.Builder(activity).setTitle(labels[n])
                        .setMessage(t(greek,"Original bindhosts release ZIP, included offline with upstream SHA-256 verification. By xx and KOWX712, WTFPL-2.0. Export, review and install manually in Magisk; do not combine with other hosts overlays.",
                            "Αρχικό ZIP bindhosts, διαθέσιμο εκτός σύνδεσης με έλεγχο SHA-256. Δημιουργοί xx και KOWX712, WTFPL-2.0. Εξαγωγή, έλεγχος και χειροκίνητη εγκατάσταση στο Magisk· όχι μαζί με άλλη μονάδα hosts."))
                        .setNeutralButton(t(greek,"Source","Πηγή"),(a,w)->open(activity,"https://github.com/bindhosts/bindhosts/releases/tag/v2.1.5"))
                        .setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(t(greek,"Save ZIP","Αποθήκευση ZIP"),(a,w)->activity.saveBundledModule(n)).show();
                }else{
                    String url=n==2?"https://github.com/Magisk-Modules-Repo/busybox-ndk/releases/tag/13614":
                        "https://github.com/bindhosts/bindhosts/releases/tag/v2.1.5";
                    new AlertDialog.Builder(activity).setTitle(labels[n])
                        .setMessage(t(greek,"This is a third-party module, not bundled in the APK. Review the upstream source and compatibility before installing it manually in Magisk.",
                            "Είναι μονάδα τρίτου, όχι ενσωματωμένη στο APK. Ελέγξτε την πηγή και τη συμβατότητα πριν την εγκατάσταση μέσω Magisk."))
                        .setNegativeButton(android.R.string.cancel,null)
                        .setPositiveButton(t(greek,"Open official release","Επίσημη έκδοση"),(a,w)->open(activity,url)).show();
                }
            }).setNegativeButton(android.R.string.cancel,null).show();
    }
    static void open(Activity activity,String url){
        try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
        catch(ActivityNotFoundException e){android.widget.Toast.makeText(activity,url,android.widget.Toast.LENGTH_LONG).show();}
    }
    static String name(int choice){
        if(choice==0)return "dedsec-systemless-hosts.zip";
        if(choice==1)return "dedsec-busybox-shortcut.zip";
        if(choice==3)return "bindhosts-2.1.5.zip";
        throw new IllegalArgumentException("Invalid module");
    }
    static void write(int choice,OutputStream output)throws IOException{
        if(choice<0||choice>1)throw new IllegalArgumentException("Invalid generated module");
        try(ZipOutputStream zip=new ZipOutputStream(output)){
            if(choice==0){
                entry(zip,"module.prop","id=dedsec_systemless_hosts\nname=DedSec Systemless Hosts\nversion=1.0\nversionCode=1\nauthor=DedSec\ndescription=Systemless hosts starter, preserves current hosts content\n");
                entry(zip,"customize.sh","#!/system/bin/sh\n"+
                    "[ -f /system/etc/hosts ] || abort 'Stock hosts file missing'\n"+
                    "for d in /data/adb/modules/* /data/adb/modules_update/*; do\n"+
                    "  [ -d \"$d\" ] || continue\n"+
                    "  [ \"$d\" = /data/adb/modules/dedsec_systemless_hosts ] && continue\n"+
                    "  [ \"$d\" = /data/adb/modules_update/dedsec_systemless_hosts ] && continue\n"+
                    "  [ ! -f \"$d/system/etc/hosts\" ] || abort 'Another hosts overlay exists; review it in Magisk first'\n"+
                    "done\nmkdir -p \"$MODPATH/system/etc\" || abort 'mkdir failed'\n"+
                    "cp /system/etc/hosts \"$MODPATH/system/etc/hosts\" || abort 'copy failed'\n"+
                    "set_perm \"$MODPATH/system/etc/hosts\" 0 0 0644\n");
            }else{
                entry(zip,"module.prop","id=dedsec_busybox_shortcut\nname=DedSec BusyBox Shortcut\nversion=1.0\nversionCode=1\nauthor=DedSec\ndescription=Root shell shortcut to Magisk built-in BusyBox\n");
                entry(zip,"customize.sh","#!/system/bin/sh\n"+
                    "[ -x /data/adb/magisk/busybox ] || abort 'Magisk BusyBox not found'\n"+
                    "set_perm \"$MODPATH/system/bin/dedsec-busybox\" 0 0 0755\n");
                entry(zip,"system/bin/dedsec-busybox","#!/system/bin/sh\n"+
                    "[ \"$(id -u)\" = 0 ] || { echo 'Run from an authorized root shell'; exit 1; }\n"+
                    "[ -x /data/adb/magisk/busybox ] || exit 1\n"+
                    "exec /data/adb/magisk/busybox \"$@\"\n");
            }
        }
    }
    private static boolean hasUpstream(Context context){
        try(InputStream ignored=context.getAssets().open("root_catalog/bindhosts.json")){return true;}
        catch(IOException e){return false;}
    }
    static void export(Context context,int choice,OutputStream out)throws Exception{
        if(choice!=3){write(choice,out);return;}
        byte[] manifest;
        try(InputStream in=context.getAssets().open("root_catalog/bindhosts.json")){
            ByteArrayOutputStream data=new ByteArrayOutputStream();
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){if(data.size()+n>65536)throw new IOException("Manifest too large");data.write(buf,0,n);}manifest=data.toByteArray();
        }
        org.json.JSONObject info=new org.json.JSONObject(new String(manifest,StandardCharsets.UTF_8));
        String expected=info.getString("sha256");
        long size=info.getLong("size");
        if(!expected.matches("[0-9a-f]{64}")||size<=0||size>32L*1024*1024)throw new IOException("Invalid asset manifest");
        java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
        // Verify the exact APK asset first, then export the same bytes.
        long count=0;
        try(InputStream in=context.getAssets().open("root_catalog/bindhosts.zip")){
            byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){count+=n;if(count>size)throw new IOException("Unexpected asset length");digest.update(buf,0,n);}
        }
        StringBuilder actual=new StringBuilder();for(byte b:digest.digest())actual.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        if(count!=size||!expected.equals(actual.toString()))throw new IOException("Bundled bindhosts integrity check failed");
        try(InputStream in=context.getAssets().open("root_catalog/bindhosts.zip")){
            byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
        }
    }
    static String install(Context context,int choice)throws Exception{
        File file=File.createTempFile("dedsec-module-", ".zip",context.getCacheDir());
        try{
            try(OutputStream output=new FileOutputStream(file)){write(choice,output);}
            ModulePack.inspect(file);
            RootToolsActivity.su("test \"$(id -u)\" = 0 && command -v magisk >/dev/null");
            return RootToolsActivity.su("magisk --install-module "+RootToolsActivity.quote(file.getAbsolutePath()));
        }finally{file.delete();}
    }
    private static void entry(ZipOutputStream zip,String path,String text)throws IOException{
        zip.putNextEntry(new ZipEntry(path));zip.write(text.getBytes(StandardCharsets.UTF_8));zip.closeEntry();
    }
}
