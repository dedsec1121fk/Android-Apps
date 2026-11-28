package com.dedsec.applauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import io.github.muntashirakon.adb.AbsAdbConnectionManager;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.android.AdbMdns;

/**
 * Explicitly paired, loopback-only ADB privacy controls. No shell UI, exported
 * receiver, remote host field, command strings from users or background daemon.
 * LibADB Android 3.1.1: Muntashir Al-Islam, Apache-2.0.
 */
final class GhostLocalPrivacy {
    private static final String HOST="127.0.0.1";
    private static final String KEY_ALIAS="dedsec_ghost_adb_wrap_v1";
    private static final String SNAP="ghost_local_privacy_snapshot_v1";
    private static final String PREF="ghost_local_privacy_setup";
    private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
    private static final ScheduledExecutorService DEADLINE=Executors.newSingleThreadScheduledExecutor();
    private final Context context;
    GhostLocalPrivacy(Context context){this.context=context.getApplicationContext();}
    private SharedPreferences setup(){return context.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
    private SharedPreferences snapshot(){return context.getSharedPreferences(SNAP,Context.MODE_PRIVATE);}
    boolean configured(){return setup().getInt("port",0)>0||setup().getBoolean("paired_before",false);}
    boolean pairedBefore(){return configured();}
    int port(){return setup().getInt("port",0);}
    boolean hasChanges(){return !snapshot().getAll().isEmpty();}
    interface Callback{void done(String result);}
    // Pair only from the explicit notification reply; reconnect and apply in the foreground.
    void submitPairOnly(String code,Callback callback){
        WORK.execute(()->{
            String result="PAIR_FAILED";
            try{
                if(Build.VERSION.SDK_INT<30||!code.matches("[0-9]{6}"))throw new IOException();
                int port=discoverLocalPort(AdbMdns.SERVICE_TYPE_TLS_PAIRING);
                try(Client client=new Client(context)){
                    if(!client.pair(HOST,port,code))throw new IOException("Pairing rejected");
                    if(!setup().edit().putBoolean("paired_before",true).remove("port").commit())throw new IOException();
                    result="PAIR_ONLY_OK";
                }
            }catch(Exception ignored){}
            callback.done(result);
        });
    }
    void submitPair(int pairPort,String code,int connectPort,Callback callback){
        WORK.execute(()->{
            try{
                if(Build.VERSION.SDK_INT<30)throw new IOException("Wireless debugging requires Android 11+");
                if((pairPort!=0&&(pairPort<1024||pairPort>65535))||(connectPort!=0&&(connectPort<1024||connectPort>65535))||!code.matches("[0-9]{6}"))
                    throw new IOException("Invalid pairing code or port");
                try(Client client=new Client(context)){
                    int port=pairPort;
                    if(port==0){try{port=discoverLocalPort(AdbMdns.SERVICE_TYPE_TLS_PAIRING);}catch(Exception unavailable){callback.done("PAIR_PORT_NOT_FOUND");return;}}
                    if(!client.pair(HOST,port,code))throw new IOException("Pairing rejected");
                    if(!setup().edit().putBoolean("paired_before",true).commit())throw new IOException("Cannot store pairing status");
                    try{connectCurrent(client,connectPort);requirePrimaryUser(client);}
                    catch(Exception connectFailure){callback.done("PAIRED_CONNECT_FAILED");return;}
                }
                // connectCurrent persists the actual validated connection port.
                callback.done("PAIRED");
            }catch(Exception e){callback.done("PAIR_FAILED");}
        });
    }
    void submitConnect(int connectPort,Callback callback){
        WORK.execute(()->{
            try{
                if(Build.VERSION.SDK_INT<30||(connectPort!=0&&(connectPort<1024||connectPort>65535)))throw new IOException();
                try(Client client=new Client(context)){
                    connectCurrent(client,connectPort);requirePrimaryUser(client);
                }
                // connectCurrent persists the actual validated connection port.
                callback.done("PAIRED");
            }catch(Exception e){callback.done("CONNECT_FAILED");}
        });
    }
    // Discover only the phone's TLS connection service. AdbMdns checks local
    // interface ownership; the resolved address is never used as a destination.
    // The actual connection always goes to the hard-coded loopback address.
    private int discoverLocalPort(String serviceType)throws Exception{
        CountDownLatch ready=new CountDownLatch(1);
        java.util.concurrent.atomic.AtomicInteger discovered=new java.util.concurrent.atomic.AtomicInteger(0);
        AdbMdns mdns=new AdbMdns(context,serviceType,(address,port)->{
            if(address==null||port<1024||port>65535)return;
            try{
                if(!address.isLoopbackAddress()&&java.net.NetworkInterface.getByInetAddress(address)==null)return;
                if(discovered.compareAndSet(0,port))ready.countDown();
            }catch(java.net.SocketException ignored){}
        });
        try{
            mdns.start();
            if(!ready.await(6,TimeUnit.SECONDS))throw new IOException("Local wireless debugging service not found");
            return discovered.get();
        }finally{try{mdns.stop();}catch(RuntimeException ignored){}}
    }
    private void connectCurrent(Client client,int hint)throws Exception{
        int used=hint;
        if(used==0)used=discoverLocalPort(AdbMdns.SERVICE_TYPE_TLS_CONNECT);
        try{connect(client,used);}
        catch(Exception first){
            client.disconnect();
            int current=discoverLocalPort(AdbMdns.SERVICE_TYPE_TLS_CONNECT);
            if(current==used)throw first;
            connect(client,current);used=current;
        }
        requirePrimaryUser(client);
        if(!setup().edit().putInt("port",used).putBoolean("paired_before",true).commit())
            throw new IOException("Cannot save validated connection");
    }
    // Restricted to a paired primary-user phone. No user input is appended to a shell command.
    private static void connect(Client client,int port)throws Exception{
        if(port<1024||port>65535||!client.connect(HOST,port))throw new IOException("Not connected");
        if(!"2000".equals(run(client,Operation.SHELL_UID,false).trim()))throw new IOException("Not Android shell");
    }
    private static void requirePrimaryUser(Client client)throws Exception{
        if(!"0".equals(run(client,Operation.CURRENT_USER,false).trim()))throw new IOException("Primary user only");
    }
    private enum Operation{
        SHELL_UID("id -u","id -u"),
        CURRENT_USER("am get-current-user","am get-current-user"),
        SENSOR_STATE("dumpsys sensor_privacy","dumpsys sensor_privacy"),
        CAMERA("cmd sensor_privacy enable 0 camera","cmd sensor_privacy disable 0 camera"),
        MICROPHONE("cmd sensor_privacy enable 0 microphone","cmd sensor_privacy disable 0 microphone"),
        LOCATION_STATE("cmd location is-location-enabled --user 0","cmd location is-location-enabled --user 0"),
        LOCATION("cmd location set-location-enabled true --user 0","cmd location set-location-enabled false --user 0");
        final String enabled,disabled;
        Operation(String enabled,String disabled){this.enabled=enabled;this.disabled=disabled;}
    }
    private static String run(Client client,Operation operation,boolean enabled)throws Exception{
        // The only allowed destinations are fixed commands in the enum.
        String cmd=enabled?operation.enabled:operation.disabled;
        try(AdbStream stream=client.openStream("shell:"+cmd+"; printf '\\nGHOST_EXIT=%s\\n' \"$?\"")){
            Future<?> limit=DEADLINE.schedule(()->{try{stream.close();}catch(Exception ignored){}},12,TimeUnit.SECONDS);
            try(InputStream input=stream.openInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buffer=new byte[4096];
                int count;
                while((count=input.read(buffer))!=-1){
                    if(count==0)continue;
                    if(bytes.size()+count>131072)throw new IOException("Output limit");
                    bytes.write(buffer,0,count);
                    // LibADB's peer-close handling can wait for another packet.
                    // Stop at our complete, newline-terminated exit marker.
                    String raw=new String(bytes.toByteArray(),StandardCharsets.UTF_8);
                    int marker=raw.lastIndexOf("\nGHOST_EXIT=");
                    int end=marker<0?-1:raw.indexOf('\n',marker+12);
                    if(end>=0){
                        if(!"0".equals(raw.substring(marker+12,end).trim()))throw new IOException("Command rejected");
                        return raw.substring(0,marker).trim();
                    }
                }
                throw new IOException("Command not confirmed");
            }finally{limit.cancel(false);}
        }
    }
    // Android 13 AOSP DualDumpOutputStream renders numeric sensor/type/state fields.
    // Refuse unknown OEM formats instead of guessing a state or silently clearing a block.
    static Boolean parseSensor(String dump,int wanted){
        if(!dump.contains("SENSOR PRIVACY MANAGER STATE")||
           !dump.contains("storage_implementation="))return null;
        int user=-1,sensor=-1,type=-1;
        boolean ambiguous=false,found=false,recognizedUser=false,recognizedSensor=false;
        Boolean result=null;
        for(String raw:dump.split("\\r?\\n")){
            String line=raw.trim();
            try{
                if(line.startsWith("user_id=")){user=Integer.parseInt(line.substring(8).trim());if(user==0)recognizedUser=true;sensor=-1;type=-1;}
                else if(line.startsWith("sensor=")){sensor=Integer.parseInt(line.substring(7).trim());if(user==0&&sensor==wanted)recognizedSensor=true;type=-1;}
                else if(line.startsWith("toggle_type="))type=Integer.parseInt(line.substring(12).trim());
                else if(line.startsWith("state_type=")&&user==0&&sensor==wanted){
                    int state=Integer.parseInt(line.substring(11).trim());
                    if(type!=1||state<1||state>2){ambiguous=true;continue;}
                    if(found&&result!=(state==1))return null;
                    found=true;result=state==1;
                }
            }catch(NumberFormatException invalid){return null;}
        }
        if(ambiguous||(recognizedSensor&&!found))return null;
        // AOSP stores only explicitly changed sensor states. A fresh device
        // can legitimately dump an empty, complete controller. The exact
        // AOSP default is unblocked; never apply that inference to OEM text.
        if(!recognizedUser&&!found&&dump.trim().matches("(?s)SENSOR PRIVACY MANAGER STATE \\(dumpsys sensor_privacy\\)\\s*\\{\\s*storage_implementation=com\\.android\\.server\\.sensorprivacy\\.SensorPrivacyStateControllerImpl\\s*\\}"))return Boolean.FALSE;
        // Only infer the AOSP default for a recognized primary-user state tree.
        // A vendor dump without a primary user cannot establish a restorable snapshot.
        return found?result:recognizedUser?Boolean.FALSE:null;
    }
    private Boolean state(Client client,String key)throws Exception{
        if("location".equals(key)){
            String state=run(client,Operation.LOCATION_STATE,false).trim();
            return "true".equals(state)?Boolean.TRUE:"false".equals(state)?Boolean.FALSE:null;
        }
        return parseSensor(run(client,Operation.SENSOR_STATE,false),"camera".equals(key)?2:1);
    }
    void submitVerify(Callback callback){
        WORK.execute(()->{
            ArrayList<String> results=new ArrayList<>();
            try(Client client=new Client(context)){
                connectCurrent(client,port());
                for(String key:new String[]{"camera","microphone"}){
                    try{
                        Boolean value=state(client,key);
                        results.add(key+(value==null?":UNKNOWN":value?":PROTECTED":":ACCESS_ALLOWED"));
                    }catch(Exception e){results.add(key+":FAILED");}
                }
            }catch(Exception e){results.add("CONNECTION_FAILED");}
            callback.done(String.join("\n",results));
        });
    }
    // PrivacyFlip (MIT, Doru Moraru) documents that a shell command may exit
    // successfully but leave sensor privacy unchanged while keyguard is locked.
    // Refuse a locked-device mutation rather than reporting an ignored change.
    private boolean locked(){
        android.app.KeyguardManager manager=context.getSystemService(android.app.KeyguardManager.class);
        return manager!=null&&manager.isDeviceLocked();
    }
    void submitApply(boolean on,boolean camera,boolean microphone,boolean location,Callback callback){
        WORK.execute(()->{
            ArrayList<String> results=new ArrayList<>();
            if(locked()){callback.done("DEVICE_LOCKED");return;}
            try(Client client=new Client(context)){
                connectCurrent(client,port());
                for(String key:new String[]{"camera","microphone","location"}){
                    boolean selected="camera".equals(key)?camera:"microphone".equals(key)?microphone:location;
                    if(on&&!selected||!on&&!snapshot().contains(key))continue;
                    try{
                        Boolean previous=state(client,key);
                        if(previous==null){results.add(key+":UNKNOWN");continue;}
                        boolean desired=on?!"location".equals(key):snapshot().getBoolean(key,false);
                        if(on&&previous==desired&&!snapshot().contains(key)){results.add(key+":UNCHANGED");continue;}
                        if(on&&!snapshot().contains(key)&&!snapshot().edit().putBoolean(key,previous).commit())
                            throw new IOException("Cannot save state");
                        Operation op="camera".equals(key)?Operation.CAMERA:"microphone".equals(key)?Operation.MICROPHONE:Operation.LOCATION;
                        if(locked()){results.add(key+":LOCKED");continue;}
                        if(previous!=desired)run(client,op,desired);
                        Boolean after=null;
                        for(int attempt=0;attempt<5;attempt++){
                            after=state(client,key);
                            if(after!=null&&after==desired)break;
                            Thread.sleep(300);
                        }
                        if(after==null||after!=desired){results.add(key+":UNVERIFIED");continue;}
                        if(!on&&!snapshot().edit().remove(key).commit())throw new IOException("Cannot clear snapshot");
                        results.add(key+(on?":PROTECTED":":RESTORED"));
                    }catch(Exception e){results.add(key+":FAILED");}
                }
            }catch(Exception e){results.add("CONNECTION_FAILED");}
            if(results.isEmpty())results.add("NO_CHANGES");
            callback.done(String.join("\n",results));
        });
    }
    private static final class Client extends AbsAdbConnectionManager {
        private final PrivateKey key;
        private final Certificate certificate;
        Client(Context context)throws Exception{
            KeyStore store=KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if(!store.containsAlias(KEY_ALIAS)){
                KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
                gen.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
                gen.generateKey();
            }
            SecretKey wrapping=(SecretKey)store.getKey(KEY_ALIAS,null);
            AtomicFile file=new AtomicFile(new File(context.getNoBackupFilesDir(),"ghost_adb_identity_v1"));
            if(file.getBaseFile().exists()){
                byte[] payload=file.readFully();
                if(payload.length<29||payload.length>16384)throw new IOException("Invalid identity");
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,wrapping,new GCMParameterSpec(128,payload,0,12));
                try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(cipher.doFinal(payload,12,payload.length-12)))){
                    int size=in.readInt();if(size<1||size>8192)throw new IOException("Invalid key size");
                    byte[] secret=new byte[size];in.readFully(secret);
                    key=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(secret));
                    Arrays.fill(secret,(byte)0);
                    certificate=CertificateFactory.getInstance("X.509").generateCertificate(in);
                }
            }else{
                KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(2048);
                java.security.KeyPair pair=gen.generateKeyPair();key=pair.getPrivate();
                long now=System.currentTimeMillis();X500Name name=new X500Name("CN=DedSec Ghost Mode");
                byte[] encoded=new JcaX509v3CertificateBuilder(name,new BigInteger(128,new SecureRandom()).add(BigInteger.ONE),
                    new Date(now-86400000L),new Date(now+10L*365*86400000L),name,pair.getPublic())
                    .build(new JcaContentSignerBuilder("SHA256withRSA").build(key)).getEncoded();
                certificate=CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(encoded));
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,wrapping);
                if(cipher.getIV().length!=12)throw new IOException("Unexpected IV");
                ByteArrayOutputStream plain=new ByteArrayOutputStream();
                try(DataOutputStream out=new DataOutputStream(plain)){
                    byte[] secret=key.getEncoded();out.writeInt(secret.length);out.write(secret);out.write(encoded);Arrays.fill(secret,(byte)0);
                }
                FileOutputStream out=file.startWrite();
                try{out.write(cipher.getIV());out.write(cipher.doFinal(plain.toByteArray()));file.finishWrite(out);}
                catch(Exception e){file.failWrite(out);throw e;}
            }
            setApi(Build.VERSION.SDK_INT);setHostAddress(HOST);setTimeout(10,TimeUnit.SECONDS);setThrowOnUnauthorised(true);
        }
        // The library caches its TLS context for this process. Keep the same identity usable on reconnect.
        @Override public void close() throws IOException {disconnect();}
        @Override protected PrivateKey getPrivateKey(){return key;}
        @Override protected Certificate getCertificate(){return certificate;}
        @Override protected String getDeviceName(){return "DedSec Ghost Mode";}
    }
}
