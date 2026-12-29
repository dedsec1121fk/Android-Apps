package com.dedsec.terminal;

import android.location.*;
import android.net.wifi.*;
import android.nfc.*;
import android.nfc.tech.Ndef;
import android.os.*;
import android.telephony.*;
import android.widget.Toast;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;
import static android.Manifest.permission.*;
import static com.dedsec.terminal.DeviceApi.require;

/** One interactive request at a time. Never start a background listener or an active radio scan. */
final class NearbyApi {
    private final DeviceApi device;
    private final TerminalActivity activity;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private volatile CompletableFuture<Boolean> grant;
    private volatile CompletableFuture<?> pending;
    private Runnable cleanup;

    NearbyApi(DeviceApi d,TerminalActivity a){device=d;activity=a;}

    boolean permission(int code){
        if(code!=782)return false;
        CompletableFuture<Boolean> g=grant;
        if(g!=null)g.complete(activity.checkSelfPermission(ACCESS_COARSE_LOCATION)==0 ||
                             activity.checkSelfPermission(ACCESS_FINE_LOCATION)==0);
        return true;
    }
    void stop(){
        if(pending!=null)pending.cancel(false);
        if(cleanup!=null){
            try{cleanup.run();}catch(RuntimeException ignored){}
            cleanup=null;
        }
    }
    void close(){
        if(grant!=null)grant.cancel(false);
        stop();
    }
    private void allow(boolean precise)throws Exception{
        if(activity.checkSelfPermission(ACCESS_FINE_LOCATION)==0 ||
           (!precise&&activity.checkSelfPermission(ACCESS_COARSE_LOCATION)==0))return;
        CompletableFuture<Boolean> g=new CompletableFuture<>();
        device.foreground(()->{
            grant=g;
            activity.requestPermissions(new String[]{ACCESS_FINE_LOCATION,ACCESS_COARSE_LOCATION},782);
            return null;
        });
        try{if(!g.get(20,TimeUnit.SECONDS))throw new SecurityException();}
        finally{g.cancel(false);grant=null;}
        Thread.sleep(350);
        if(precise&&activity.checkSelfPermission(ACCESS_FINE_LOCATION)!=0)throw new SecurityException();
    }
    private <T>T waitFor(CompletableFuture<T> request)throws Exception{
        try{
            T answer=request.get(28,TimeUnit.SECONDS);
            return device.foreground(()->answer);
        }finally{
            request.cancel(false);
            ui.post(()->{if(pending==request){stop();pending=null;}});
        }
    }
    private String location(List<String> args)throws Exception{
        String provider="gps",mode="once";
        require(args.size()%2==0);
        for(int i=0;i<args.size();i+=2){
            switch(args.get(i)){
                case "-p":provider=args.get(i+1);break;
                case "-r":mode=args.get(i+1);break;
                default:throw new IllegalArgumentException();
            }
        }
        require(Arrays.asList("gps","network","passive").contains(provider));
        require(mode.equals("once")||mode.equals("last"));
        device.confirm("termux-location",device.t("Give this command one location reading?","Να δοθεί στην εντολή μία μέτρηση τοποθεσίας;")+"\n"+provider+" · "+mode);
        allow(provider.equals("gps"));
        LocationManager manager=activity.getSystemService(LocationManager.class);
        final String source=provider;
        Location point;
        if(mode.equals("last"))point=device.foreground(()->manager.getLastKnownLocation(source));
        else{
            CompletableFuture<Location> result=new CompletableFuture<>();
            LocationListener listener=new LocationListener(){
                public void onLocationChanged(Location location){result.complete(location);}
                public void onProviderDisabled(String provider){result.cancel(false);}
                public void onProviderEnabled(String provider){}
                public void onStatusChanged(String provider,int status,Bundle extras){}
            };
            device.foreground(()->{
                if(!manager.isProviderEnabled(source))throw new IOException();
                manager.requestSingleUpdate(source,listener,Looper.getMainLooper());
                pending=result;
                cleanup=()->manager.removeUpdates(listener);
                Toast.makeText(activity,device.t("Waiting for location…","Αναμονή τοποθεσίας…"),Toast.LENGTH_SHORT).show();
                return null;
            });
            point=waitFor(result);
        }
        if(point==null)throw new IOException();
        JSONObject out=new JSONObject().put("latitude",point.getLatitude()).put("longitude",point.getLongitude())
            .put("altitude",point.getAltitude()).put("accuracy",point.getAccuracy())
            .put("bearing",point.getBearing()).put("speed",point.getSpeed()).put("provider",point.getProvider())
            .put("elapsedMs",Math.max(0,(SystemClock.elapsedRealtimeNanos()-point.getElapsedRealtimeNanos())/1000000));
        if(point.hasVerticalAccuracy())out.put("vertical_accuracy",point.getVerticalAccuracyMeters());
        return out.toString();
    }
    private String signals(boolean wifi)throws Exception{
        device.confirm(wifi?"termux-wifi-scaninfo":"termux-telephony-cellinfo",wifi?
            device.t("Share Android’s saved list of nearby Wi-Fi names and signal levels with this command? This can reveal your location.",
                     "Να δοθούν στην εντολή τα ονόματα των κοντινών δικτύων Wi-Fi και η ισχύς σήματος από το Android; Μπορεί να αποκαλυφθεί η τοποθεσία σου."):
            device.t("Share mobile signal readings with this command? Android requires precise location permission.",
                     "Να δοθούν στην εντολή οι μετρήσεις σήματος κινητής; Το Android απαιτεί άδεια ακριβούς τοποθεσίας."));
        allow(true);
        device.foreground(()->true);
        JSONArray out=new JSONArray();
        if(wifi){
            WifiManager manager=activity.getApplicationContext().getSystemService(WifiManager.class);
            for(ScanResult s:manager.getScanResults()){
                out.put(new JSONObject().put("ssid",s.SSID).put("rssi",s.level)
                    .put("frequency_mhz",s.frequency).put("timestamp",s.timestamp)
                    .put("center_frequency_mhz",s.centerFreq0));
            }
        }else{
            List<CellInfo> cells=activity.getSystemService(TelephonyManager.class).getAllCellInfo();
            if(cells!=null)for(CellInfo cell:cells){
                CellSignalStrength signal;
                String type;
                if(cell instanceof CellInfoLte){type="lte";signal=((CellInfoLte)cell).getCellSignalStrength();}
                else if(cell instanceof CellInfoGsm){type="gsm";signal=((CellInfoGsm)cell).getCellSignalStrength();}
                else if(cell instanceof CellInfoWcdma){type="wcdma";signal=((CellInfoWcdma)cell).getCellSignalStrength();}
                else if(cell instanceof CellInfoCdma){type="cdma";signal=((CellInfoCdma)cell).getCellSignalStrength();}
                else if(Build.VERSION.SDK_INT>=29&&cell instanceof CellInfoNr){type="nr";signal=((CellInfoNr)cell).getCellSignalStrength();}
                else continue;
                out.put(new JSONObject().put("type",type).put("registered",cell.isRegistered())
                    .put("asu",signal.getAsuLevel()).put("level",signal.getLevel()).put("dbm",signal.getDbm()));
            }
        }
        return device.foreground(out::toString);
    }
    private static String text(NdefRecord r){
        byte[] bytes=r.getPayload();
        if(r.getTnf()==NdefRecord.TNF_WELL_KNOWN&&Arrays.equals(r.getType(),NdefRecord.RTD_TEXT)&&bytes.length>0){
            int offset=1+(bytes[0]&63);
            if(offset<=bytes.length)return new String(bytes,offset,bytes.length-offset,
                (bytes[0]&128)==0?StandardCharsets.UTF_8:StandardCharsets.UTF_16);
        }
        return r.toUri()==null?new String(bytes,StandardCharsets.UTF_8):r.toUri().toString();
    }
    private static String readTag(Tag tag,boolean full)throws Exception{
        JSONObject out=new JSONObject().put("nfcPresent",true).put("nfcActive",true);
        Ndef data=Ndef.get(tag);
        if(data==null)throw new IOException();
        NdefMessage msg=data.getCachedNdefMessage();
        JSONArray records=new JSONArray();
        if(msg!=null)for(NdefRecord r:msg.getRecords()){
            JSONObject record=new JSONObject().put(full?"payload":"Payload",text(r));
            if(full)record.put("type",new String(r.getType(),StandardCharsets.UTF_8)).put("tnf",r.getTnf())
                .put("mime",r.toMimeType()).put("URI",r.toUri()==null?null:r.toUri().toString());
            records.put(record);
        }
        if(full)out.put("techList",new JSONArray(Arrays.asList(tag.getTechList())))
            .put("typeTag",data.getType()).put("maxSize",data.getMaxSize());
        return out.put(full?"record":"Record",records).toString();
    }
    private String nfc(List<String> args)throws Exception{
        boolean full=args.equals(Arrays.asList("-r","full"));
        require(full||args.equals(Arrays.asList("-r","short"))||args.equals(Collections.singletonList("-r")));
        NfcAdapter adapter=NfcAdapter.getDefaultAdapter(activity);
        if(adapter==null||!adapter.isEnabled())return new JSONObject().put("nfcPresent",adapter!=null).put("nfcActive",false).toString();
        device.confirm("termux-nfc",device.t("Read one NDEF tag and share its contents with this command?","Να διαβαστεί μία ετικέτα NDEF και να δοθεί το περιεχόμενό της στην εντολή;"));
        CompletableFuture<String> result=new CompletableFuture<>();
        device.foreground(()->{
            adapter.enableReaderMode(activity,tag->{
                if(result.isDone())return;
                try{result.complete(readTag(tag,full));}catch(Exception e){result.completeExceptionally(e);}
            },NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NFC_B|NfcAdapter.FLAG_READER_NFC_F|NfcAdapter.FLAG_READER_NFC_V,null);
            pending=result;
            cleanup=()->adapter.disableReaderMode(activity);
            Toast.makeText(activity,device.t("Hold an NFC tag near the phone","Πλησίασε την ετικέτα NFC στο κινητό"),Toast.LENGTH_LONG).show();
            return null;
        });
        return waitFor(result);
    }
    String run(String name,List<String> args)throws Exception{
        if(name.equals("termux-location"))return location(args);
        if(name.equals("termux-nfc"))return nfc(args);
        require(args.isEmpty());
        return signals(name.equals("termux-wifi-scaninfo"));
    }
}
