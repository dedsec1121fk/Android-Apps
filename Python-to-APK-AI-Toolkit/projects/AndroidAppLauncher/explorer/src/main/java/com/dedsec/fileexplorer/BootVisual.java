package com.dedsec.fileexplorer;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Builds a data-only Magisk module, leaving the firmware partitions untouched. */
final class BootVisual {
    private static final long LIMIT=128L*1024*1024;
    private BootVisual(){}
    static String install(Context context,Uri selected,Uri loop,boolean greek)throws Exception{
        File art=File.createTempFile("boot-art",".tmp",context.getCacheDir());
        File module=File.createTempFile("boot-module",".zip",context.getCacheDir());
        File loopFile=null;
        try{
            String file=loop==null?"bootanimation.zip":"bootsamsung.qmg";
            String directory=RootToolsActivity.su("command -v magisk >/dev/null || exit 1; for d in /product/media /system/media; do if [ -f \"$d/"+file+"\" ]; then echo \"$d\"; break; fi; done").trim();
            if(!directory.equals("/system/media")&&!directory.equals("/product/media"))throw new IOException(greek?"Δεν βρέθηκε συμβατή εργοστασιακή εικόνα.":"No matching stock animation was found.");
            stage(context,selected,art);
            if(loop==null)verifyZip(art);
            else{
                loopFile=File.createTempFile("boot-loop",".tmp",context.getCacheDir());
                stage(context,loop,loopFile);verifyQmg(art);verifyQmg(loopFile);
                RootToolsActivity.su("test -f "+directory+"/bootsamsungloop.qmg");
            }
            String prefix=directory.equals("/product/media")?"system/product/media/":"system/media/";
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(module))){
                zip.putNextEntry(new ZipEntry("module.prop"));
                zip.write(("id=dedsec_boot_visual\nname=DedSec Boot Visual\nversion=1\nversionCode=1\nauthor=DedSec\ndescription=User-selected startup animation\n").getBytes("UTF-8"));zip.closeEntry();
                add(zip,prefix+file,art);
                if(loopFile!=null)add(zip,prefix+"bootsamsungloop.qmg",loopFile);
            }
            RootToolsActivity.su("magisk --install-module "+RootToolsActivity.quote(module.getAbsolutePath()));
            return greek?"Η μονάδα εγκαταστάθηκε. Ισχύει από την επόμενη εκκίνηση.":"Module installed. The animation changes on the next reboot.";
        }finally{art.delete();module.delete();if(loopFile!=null)loopFile.delete();}
    }
    static String installPreset(Context context,int preset,boolean greek)throws Exception{
        File art=File.createTempFile("dedsec-boot-preset",".zip",context.getCacheDir());
        File module=File.createTempFile("dedsec-boot-module",".zip",context.getCacheDir());
        try{
            String directory=RootToolsActivity.su("command -v magisk >/dev/null || exit 1; for d in /product/media /system/media; do if [ -f \"$d/bootanimation.zip\" ]; then echo \"$d\"; break; fi; done").trim();
            if(!directory.equals("/system/media")&&!directory.equals("/product/media"))
                throw new IOException(greek?"Η συσκευή απαιτεί άλλη μορφή, π.χ. Samsung QMG. Χρησιμοποίησε τον κατάλογο Samsung.":"This device has no compatible stock bootanimation.zip. For Samsung One UI, use the QMG catalog instead.");
            try(OutputStream out=new FileOutputStream(art)){writePreset(preset,out);}
            verifyZip(art);
            String prefix=directory.equals("/product/media")?"system/product/media/":"system/media/";
            try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(module))){
                zip.putNextEntry(new ZipEntry("module.prop"));
                zip.write(("id=dedsec_boot_visual\nname=DedSec Boot Visual\nversion=2\nversionCode=2\nauthor=DedSec\ndescription=Original DedSec startup animation preset\n").getBytes("UTF-8"));zip.closeEntry();
                add(zip,prefix+"bootanimation.zip",art);
            }
            RootToolsActivity.su("magisk --install-module "+RootToolsActivity.quote(module.getAbsolutePath()));
            return greek?"Η μονάδα εγκαταστάθηκε. Ισχύει από την επόμενη εκκίνηση.":"Module installed. Review Magisk before rebooting.";
        }finally{art.delete();module.delete();}
    }
    static void writePreset(int preset,OutputStream out)throws IOException{
        if(preset<0||preset>2)throw new IllegalArgumentException("Invalid preset");
        int width=360,height=800;
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(width,height,android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas=new android.graphics.Canvas(image);
        android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int color=preset==0?0xffc99ef1:preset==1?0xff4ceab1:0xffe6e6e6;
        try(ZipOutputStream zip=new ZipOutputStream(out)){
            stored(zip,"desc.txt",("360 800 24\np 0 0 part0\n").getBytes("UTF-8"));
            for(int i=0;i<36;i++){
                canvas.drawColor(0xff000000);
                float progress=(float)i/36f;
                paint.setColor(color);paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(3f);
                for(int ring=0;ring<3;ring++){
                    float radius=45+ring*21;
                    android.graphics.RectF box=new android.graphics.RectF(180-radius,340-radius,180+radius,340+radius);
                    canvas.drawArc(box,progress*360*(ring%2==0?1:-1)+ring*80,110+ring*35,false,paint);
                }
                paint.setStyle(android.graphics.Paint.Style.FILL);paint.setTypeface(android.graphics.Typeface.MONOSPACE);
                paint.setTextAlign(android.graphics.Paint.Align.CENTER);paint.setTextSize(34);
                canvas.drawText("DEDSEC",180,485,paint);
                paint.setTextSize(12);canvas.drawText(preset==0?"SYSTEM ONLINE":preset==1?"INITIALIZING":"BOOT SEQUENCE",180,515,paint);
                java.io.ByteArrayOutputStream png=new java.io.ByteArrayOutputStream();
                if(!image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,png))throw new IOException("Frame encoding failed");
                stored(zip,String.format(Locale.ROOT,"part0/%04d.png",i),png.toByteArray());
            }
        }finally{image.recycle();}
    }
    private static void stored(ZipOutputStream zip,String name,byte[] bytes)throws IOException{
        CRC32 crc=new CRC32();crc.update(bytes);ZipEntry entry=new ZipEntry(name);
        entry.setMethod(ZipEntry.STORED);entry.setSize(bytes.length);entry.setCompressedSize(bytes.length);entry.setCrc(crc.getValue());
        zip.putNextEntry(entry);zip.write(bytes);zip.closeEntry();
    }
    private static void stage(Context context,Uri uri,File dest)throws IOException{
        try(InputStream in=context.getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(dest)){
            if(in==null)throw new IOException("Unable to read animation");
            byte[] buf=new byte[65536];long total=0;int n;while((n=in.read(buf))!=-1){total+=n;if(total>LIMIT)throw new IOException("Animation exceeds 128 MiB");out.write(buf,0,n);}
        }
    }
    private static void verifyQmg(File file)throws IOException{
        try(InputStream in=new FileInputStream(file)){if(file.length()<16||in.read()!='Q'||in.read()!='G')throw new IOException("Expected a Samsung QMG animation");}
    }
    private static void verifyZip(File file)throws IOException{
        try(ZipFile zip=new ZipFile(file)){
            ZipEntry desc=zip.getEntry("desc.txt");if(desc==null||desc.getSize()<=0||desc.getSize()>65536)throw new IOException("Missing or invalid desc.txt");
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(zip.getInputStream(desc),"UTF-8"))){
                String header=reader.readLine();if(header==null||!header.trim().matches("[1-9][0-9]*\\s+[1-9][0-9]*\\s+[1-9][0-9]*(?:\\s+.*)?"))throw new IOException("Invalid animation dimensions or frame rate");
            }
            boolean frames=false;long expanded=0;
            for(Enumeration<? extends ZipEntry> it=zip.entries();it.hasMoreElements();){
                ZipEntry entry=it.nextElement();long size=entry.getSize();
                if(size<0||size>LIMIT||expanded>4*LIMIT-size)throw new IOException("Animation too large");
                expanded+=size;
                if(entry.getName().matches("[^/]+/[^/]+\\.png")&&size>0)frames=true;
            }
            if(!frames)throw new IOException("No animation frames");
        }
    }
    private static void add(ZipOutputStream zip,String name,File file)throws IOException{
        zip.putNextEntry(new ZipEntry(name));java.nio.file.Files.copy(file.toPath(),zip);zip.closeEntry();
    }
}
