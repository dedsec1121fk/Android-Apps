package com.dedsec.terminal;

import android.security.keystore.*;
import android.util.Base64;
import java.io.*;
import java.security.*;
import java.security.interfaces.*;
import java.security.spec.ECGenParameterSpec;
import java.util.*;
import java.nio.file.*;
import org.json.*;
import static com.dedsec.terminal.DeviceApi.require;

/** The CLI manages its own signing aliases. Only public key metadata leaves Android Keystore. */
final class KeyApi {
    private static final String PREFIX="dedsec.terminal.cli.";
    private static final String STORE="AndroidKeyStore";
    private final DeviceApi device;
    KeyApi(DeviceApi d){device=d;}

    private static KeyStore open()throws Exception{
        KeyStore db=KeyStore.getInstance(STORE);
        db.load(null);
        return db;
    }
    private static String alias(String value){
        require(value.matches("[a-zA-Z0-9._-]{1,72}"));
        return PREFIX+value;
    }
    private String list(KeyStore db,boolean details)throws Exception{
        JSONArray all=new JSONArray();
        for(String id:Collections.list(db.aliases())){
            if(!id.startsWith(PREFIX)||!db.isKeyEntry(id))continue;
            PublicKey pub=db.getCertificate(id).getPublicKey();
            String alg=pub.getAlgorithm();
            JSONObject item=new JSONObject().put("alias",id.substring(PREFIX.length())).put("algorithm",alg);
            if(details){
                KeyInfo k=KeyFactory.getInstance(alg,STORE).getKeySpec(db.getKey(id,null),KeyInfo.class);
                item.put("size",k.getKeySize()).put("inside_secure_hardware",k.isInsideSecureHardware())
                    .put("user_authentication",new JSONObject().put("required",k.isUserAuthenticationRequired())
                    .put("validity_duration_seconds",k.getUserAuthenticationValidityDurationSeconds()))
                    .put("public_key",Base64.encodeToString(pub.getEncoded(),Base64.NO_WRAP));
                if(pub instanceof RSAPublicKey){
                    RSAPublicKey key=(RSAPublicKey)pub;
                    item.put("modulus",key.getModulus().toString(16)).put("exponent",key.getPublicExponent().toString(16));
                }else if(pub instanceof ECPublicKey){
                    ECPublicKey key=(ECPublicKey)pub;
                    item.put("x",key.getW().getAffineX().toString(16)).put("y",key.getW().getAffineY().toString(16));
                }
            }
            all.put(item);
        }
        return all.toString();
    }
    String run(List<String> args)throws Exception{
        require(!args.isEmpty());
        KeyStore db=open();
        String action=args.get(0);
        if(action.equals("list")){
            require(args.size()==1||args.equals(Arrays.asList("list","-d")));
            return list(db,args.size()==2);
        }
        require(args.size()>=2&&args.size()%2==0);
        String label=args.get(1),id=alias(label);
        if(action.equals("delete")){
            require(args.size()==2&&db.containsAlias(id));
            device.confirm("termux-keystore",device.t("Permanently delete this signing key?","Οριστική διαγραφή του κλειδιού υπογραφής;")+"\n"+label);
            device.foreground(()->true);
            db.deleteEntry(id);
            return "";
        }
        require(action.equals("generate")&&!db.containsAlias(id));
        String alg="RSA";
        int size=0,validity=-1;
        for(int i=2;i<args.size();i+=2){
            String option=args.get(i),value=args.get(i+1);
            switch(option){
                case "-a":alg=value.toUpperCase(Locale.ROOT);break;
                case "-s":size=Integer.parseInt(value);require(size>0);break;
                case "-u":validity=Integer.parseInt(value);require(validity>0);break;
                default:throw new IllegalArgumentException();
            }
        }
        boolean rsa=alg.equals("RSA");
        require(rsa||alg.equals("EC"));
        if(size==0)size=rsa?2048:256;
        require(rsa?(size==2048||size==3072||size==4096):(size==256||size==384||size==521));
        KeyGenParameterSpec.Builder spec=new KeyGenParameterSpec.Builder(id,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
            .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512);
        if(rsa)spec.setKeySize(size).setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1);
        else spec.setAlgorithmParameterSpec(new ECGenParameterSpec("secp"+size+"r1"));
        if(validity>0)spec.setUserAuthenticationRequired(true).setUserAuthenticationValidityDurationSeconds(validity);
        device.confirm("termux-keystore",device.t("Create a signing key in Android Keystore?","Δημιουργία κλειδιού υπογραφής στο Android Keystore;")+
            "\n"+label+" · "+alg+" "+size+(validity>0?"\n"+device.t("Unlock window","Διάρκεια από ξεκλείδωμα")+" "+validity+" s":""));
        device.foreground(()->true);
        KeyPairGenerator generator=KeyPairGenerator.getInstance(alg,STORE);
        generator.initialize(spec.build());
        generator.generateKeyPair();
        return "";
    }
    private static byte[] read(InputStream in,int max)throws IOException{
        ByteArrayOutputStream data=new ByteArrayOutputStream();
        byte[] chunk=new byte[8192];
        for(int n;(n=in.read(chunk))!=-1;){
            if(data.size()+n>max)throw new IOException();
            data.write(chunk,0,n);
        }
        return data.toByteArray();
    }
    void stream(List<String> args,InputStream in,OutputStream out)throws Exception{
        boolean sign="sign".equals(args.get(0));
        require(sign?args.size()==3:args.size()==4&&"verify".equals(args.get(0)));
        String label=args.get(1),id=alias(label),algorithm=args.get(2);
        require(algorithm.matches("(?i)SHA(256|384|512)with(RSA|ECDSA)"));
        KeyStore db=open();
        require(db.containsAlias(id));
        byte[] data=read(in,4*1024*1024);
        Signature engine=Signature.getInstance(algorithm);
        if(sign){
            StringBuilder hash=new StringBuilder();
            for(byte b:MessageDigest.getInstance("SHA-256").digest(data))hash.append(String.format(Locale.ROOT,"%02x",b&255));
            device.confirm("termux-keystore",device.t("Sign this input? Only approve data you recognize.","Υπογραφή αυτών των δεδομένων; Έγκρινε μόνο δεδομένα που αναγνωρίζεις.")+
                "\n"+label+" · "+algorithm+"\n"+data.length+" bytes\nSHA-256\n"+hash);
            device.foreground(()->true);
            engine.initSign((PrivateKey)db.getKey(id,null));
            engine.update(data);
            byte[] signature=engine.sign();
            out.write(0);
            out.write(signature);
        }else{
            File source=device.workspaceFile(args.get(3),false);
            byte[] signature;
            try(InputStream f=Files.newInputStream(source.toPath(),LinkOption.NOFOLLOW_LINKS)){signature=read(f,1024);}
            engine.initVerify(db.getCertificate(id).getPublicKey());
            engine.update(data);
            boolean valid=engine.verify(signature);
            out.write(0);
            out.write((valid?"true\n":"false\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        out.flush();
    }
}
