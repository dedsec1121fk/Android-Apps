package com.dedsec.fileexplorer;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Full-screen preview for files selected from an authorized location. */
final class ExplorerMedia {
    static final class Item {
        final String name, type;
        final Uri uri;
        final Runnable delete;
        final long size;
        Item(String name,String type,Uri uri,long size,Runnable delete){
            this.name=name;this.type=type;this.uri=uri;this.size=size;this.delete=delete;
        }
    }
    private final Activity host;
    private final List<Item> playlist;
    private final boolean audio,greek;
    private final Dialog dialog;
    private final Handler timer=new Handler(Looper.getMainLooper());
    private final ExecutorService images=Executors.newSingleThreadExecutor();
    private ImageView art;
    private TextView title,position,play,elapsed,total;
    private SeekBar seek;
    private MediaPlayer player;
    private boolean ready;
    private int index,request;
    private String tr(String en,String el){return greek?el:en;}
    private int dp(int value){return Math.round(value*host.getResources().getDisplayMetrics().density);}
    ExplorerMedia(Activity host,List<Item> playlist,int index,boolean greek){
        this.host=host;this.playlist=playlist;this.index=index;this.greek=greek;
        audio=playlist.get(index).type.startsWith("audio/");
        dialog=new Dialog(host,android.R.style.Theme_Material_NoActionBar);
    }
    private TextView text(String value,int sp){
        TextView v=new TextView(host);v.setTextColor(0xfff1e8ff);v.setGravity(Gravity.CENTER);v.setTextSize(sp);v.setText(value);return v;
    }
    private TextView action(LinearLayout row,String value,String label,Runnable callback){
        TextView v=text(value,18);v.setContentDescription(label);v.setFocusable(true);
        row.addView(v,new LinearLayout.LayoutParams(0,-1,1));v.setOnClickListener(w->callback.run());return v;
    }
    void show(){
        LinearLayout root=new LinearLayout(host);root.setOrientation(1);root.setBackgroundColor(0xff100c14);
        LinearLayout bar=new LinearLayout(host);bar.setGravity(Gravity.CENTER_VERTICAL);root.addView(bar,-1,dp(56));
        TextView back=text("‹",32);bar.addView(back,dp(52),-1);back.setContentDescription(tr("Back","Πίσω"));back.setOnClickListener(v->dialog.dismiss());
        LinearLayout labels=new LinearLayout(host);labels.setOrientation(1);bar.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
        position=text("",16);title=text("",14);position.setGravity(Gravity.START);title.setGravity(Gravity.START);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);labels.addView(position);labels.addView(title);
        art=new ImageView(host);art.setScaleType(ImageView.ScaleType.FIT_CENTER);root.addView(art,new LinearLayout.LayoutParams(-1,0,1));
        art.setOnTouchListener(new View.OnTouchListener(){
            float down;
            public boolean onTouch(View v,android.view.MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN){down=e.getX();return true;}
                if(e.getAction()==MotionEvent.ACTION_UP && Math.abs(e.getX()-down)>dp(48))change(e.getX()<down?1:-1);
                return true;
            }
        });
        if(audio){
            LinearLayout time=new LinearLayout(host);time.setGravity(Gravity.CENTER_VERTICAL);root.addView(time,-1,dp(48));
            elapsed=text("0:00",12);total=text("0:00",12);time.addView(elapsed,dp(52),-2);
            seek=new SeekBar(host);time.addView(seek,new LinearLayout.LayoutParams(0,-2,1));time.addView(total,dp(52),-2);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
                public void onProgressChanged(SeekBar s,int progress,boolean user){if(user&&ready)player.seekTo(progress);}
            });
        }
        LinearLayout controls=new LinearLayout(host);root.addView(controls,-1,dp(58));
        if(audio){
            action(controls,"◀",tr("Previous","Προηγούμενο"),()->change(-1));
            play=action(controls,"▶",tr("Play or pause","Αναπαραγωγή ή παύση"),()->{if(ready){if(player.isPlaying())player.pause();else player.start();tick();}});
            action(controls,"▶|",tr("Next","Επόμενο"),()->change(1));
        }else{
            action(controls,tr("Share","Κοινοποίηση"),tr("Share","Κοινοποίηση"),this::share);
            action(controls,tr("Delete","Διαγραφή"),tr("Delete","Διαγραφή"),()->{Runnable remove=playlist.get(index).delete;if(remove!=null){dialog.dismiss();remove.run();}}).setEnabled(playlist.get(index).delete!=null);
            action(controls,tr("Info","Στοιχεία"),tr("Info","Στοιχεία"),()->{Item i=playlist.get(index);new AlertDialog.Builder(host).setTitle(i.name).setMessage(i.type+"\n"+android.text.format.Formatter.formatFileSize(host,i.size)).setPositiveButton(android.R.string.ok,null).show();});
        }
        dialog.setContentView(root);dialog.setOnDismissListener(d->{request++;release();images.shutdownNow();});dialog.show();display();
    }
    private void share(){
        Item i=playlist.get(index);Intent send=new Intent(Intent.ACTION_SEND).setType(i.type).putExtra(Intent.EXTRA_STREAM,i.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(ClipData.newRawUri(i.name,i.uri));host.startActivity(Intent.createChooser(send,i.name));
    }
    private void change(int step){index=(index+step+playlist.size())%playlist.size();display();}
    private static String clock(int ms){int s=ms/1000;return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
    private void release(){ready=false;timer.removeCallbacksAndMessages(null);if(player!=null){player.release();player=null;}}
    private void tick(){
        timer.removeCallbacksAndMessages(null);if(!ready)return;
        int ms=player.getCurrentPosition();boolean playing=player.isPlaying();
        if(seek.getProgress()!=ms)seek.setProgress(ms);
        String time=clock(ms),glyph=playing?"Ⅱ":"▶";
        if(!time.contentEquals(elapsed.getText()))elapsed.setText(time);
        if(!glyph.contentEquals(play.getText()))play.setText(glyph);
        if(playing)timer.postDelayed(this::tick,1000);
    }
    private void display(){
        release();int token=++request;Item i=playlist.get(index);title.setText(i.name);
        position.setText(audio?tr("Music Player","Αναπαραγωγή μουσικής"):(index+1)+tr(" of "," από ")+playlist.size());
        art.setImageDrawable(null);
        if(audio){
            art.setImageDrawable(new android.graphics.drawable.ColorDrawable(0xff211a29));seek.setProgress(0);elapsed.setText("0:00");total.setText("0:00");
            try{player=new MediaPlayer();player.setDataSource(host,i.uri);player.setOnPreparedListener(p->{if(p!=player)return;ready=true;seek.setMax(p.getDuration());total.setText(clock(p.getDuration()));p.start();tick();});
                player.setOnCompletionListener(p->{if(index+1<playlist.size())change(1);else if(ready){p.seekTo(0);p.setOnSeekCompleteListener(done->{if(ready&&done==player)tick();});tick();}});
                player.setOnErrorListener((p,a,b)->{ready=false;title.setText(tr("Cannot play ","Αδυναμία αναπαραγωγής ")+i.name);return true;});player.prepareAsync();
            }catch(Exception e){title.setText(tr("Cannot play ","Αδυναμία αναπαραγωγής ")+i.name);}
        }
        images.execute(()->{
            Bitmap result=null;
            try{
                if(audio){
                    MediaMetadataRetriever meta=new MediaMetadataRetriever();
                    try{meta.setDataSource(host,i.uri);byte[] bytes=meta.getEmbeddedPicture();if(bytes!=null){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);sample(o);result=BitmapFactory.decodeByteArray(bytes,0,bytes.length,o);}}finally{meta.release();}
                }else if(Build.VERSION.SDK_INT>=28){
                    result=ImageDecoder.decodeBitmap(ImageDecoder.createSource(host.getContentResolver(),i.uri),(decoder,info,source)->{int max=Math.max(info.getSize().getWidth(),info.getSize().getHeight());decoder.setTargetSampleSize(Math.max(1,(max+2047)/2048));});
                }else{
                    BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
                    try(InputStream s=host.getContentResolver().openInputStream(i.uri)){BitmapFactory.decodeStream(s,null,o);}
                    sample(o);try(InputStream s=host.getContentResolver().openInputStream(i.uri)){result=BitmapFactory.decodeStream(s,null,o);}
                }
            }catch(Exception ignored){}
            Bitmap bitmap=result;host.runOnUiThread(()->{if(token!=request||!dialog.isShowing())return;if(bitmap!=null)art.setImageBitmap(bitmap);else if(audio)art.setImageResource(android.R.drawable.ic_media_play);else title.setText(tr("Cannot display ","Αδυναμία προβολής ")+i.name);});
        });
    }
    private static void sample(BitmapFactory.Options o){o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>2048)o.inSampleSize*=2;o.inJustDecodeBounds=false;}
    void close(){dialog.dismiss();}
}
