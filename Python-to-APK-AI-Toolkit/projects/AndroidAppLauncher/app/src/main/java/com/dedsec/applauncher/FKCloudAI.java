package com.dedsec.applauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayDeque;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * FK optional conversational mode. Never a system command executor.
 * User-supplied API credentials are encrypted with the Android Keystore.
 * Conversation history is kept in process memory only, not on disk.
 * No user content or API key appears in logs or exported Launcher backups.
 */
final class FKCloudAI {
    private static final String PREFS="fk_ai_private";
    private static final String ALIAS="dedsec_fk_ai_aes_v1";
    private static final String ENDPOINT="https://api.openai.com/v1/responses";
    private static final int MAX_REPLY_BYTES=256*1024;
    static final String MODEL_ECONOMY="gpt-6-luna";
    static final String MODEL_BALANCED="gpt-6.2-sol";
    static final String MODEL_SMART="gpt-6.2-astra";
    static final String[] MODELS={MODEL_ECONOMY,MODEL_BALANCED,MODEL_SMART};
    private final Context app;
    private final ArrayDeque<String[]> exchanges=new ArrayDeque<>();
    private boolean inFlight=false;
    interface Callback { void result(String answer,String error); }

    FKCloudAI(Context context){app=context.getApplicationContext();}

    boolean configured(){return app.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        .contains("secret");}
    String model(){
        String saved=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
            .getString("model",MODEL_ECONOMY);
        for(String allowed:MODELS)if(allowed.equals(saved))return saved;
        return MODEL_ECONOMY;
    }
    void setModel(String requested){
        boolean valid=false;
        for(String allowed:MODELS)if(allowed.equals(requested))valid=true;
        if(!valid)throw new IllegalArgumentException("Unsupported FK AI model");
        app.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
            .edit().putString("model",requested).apply();
        resetConversation();
    }

    private SecretKey key() throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        KeyStore.Entry entry=store.getEntry(ALIAS,null);
        if(entry instanceof KeyStore.SecretKeyEntry)
            return ((KeyStore.SecretKeyEntry)entry).getSecretKey();
        KeyGenerator generator=KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build());
        return generator.generateKey();
    }

    void saveKey(String raw) throws Exception {
        String input=raw==null?"":raw.trim();
        if(input.length()<20 || input.length()>240 || input.contains("\n"))
            throw new IllegalArgumentException("Enter a valid API key");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key());
        byte[] ciphertext=cipher.doFinal(input.getBytes(StandardCharsets.UTF_8));
        SharedPreferences p=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(!p.edit().putString("secret",Base64.encodeToString(ciphertext,Base64.NO_WRAP))
            .putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
            .commit())
            throw new IllegalStateException("Couldn't securely save API settings");
        exchanges.clear();
    }

    private String readKey() throws Exception {
        SharedPreferences p=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        String raw=p.getString("secret",null),iv=p.getString("iv",null);
        if(raw==null||iv==null)throw new IllegalStateException("No API key configured");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(
            128,Base64.decode(iv,Base64.DEFAULT)));
        return new String(cipher.doFinal(Base64.decode(raw,Base64.DEFAULT)),
            StandardCharsets.UTF_8);
    }

    void clear(){
        app.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().clear().apply();
        exchanges.clear();
    }
    void resetConversation(){exchanges.clear();}

    synchronized boolean busy(){return inFlight;}

    void ask(String query,boolean greek,Callback cb){
        String prompt=query==null?"":query.trim();
        if(prompt.isEmpty()||prompt.length()>8000){
            cb.result(null,"Please keep the question under 8,000 characters.");
            return;
        }
        synchronized(this){
            if(inFlight){cb.result(null,"FK is already answering.");return;}
            inFlight=true;
        }
        // Only explicitly submitted text is sent. Never contacts, photos, mic
        // recordings, device identifiers, other-app state or access tokens.
        new Thread(()->{
            String answer=null,error=null;
            try {
                JSONObject body=new JSONObject();
                String selected=model();
                body.put("model",selected);
                body.put("store",false);
                body.put("max_output_tokens",selected.equals(MODEL_ECONOMY)?1800:selected.equals(MODEL_SMART)?10000:5000);
                if(!selected.equals(MODEL_ECONOMY)){
                    body.put("reasoning",new JSONObject().put("effort",
                        selected.equals(MODEL_SMART)?"high":"medium"));
                }
                body.put("instructions",greek?
                    "Είσαι ο FK, βοηθός του DedSec Launcher. Απάντησε φιλικά, ακριβώς και σύντομα στα Ελληνικά. "+
                    "Μπορείς να συζητάς αλλά δεν μπορείς να εκτελείς ενέργειες στο τηλέφωνο. "+
                    "Μην ισχυρίζεσαι ότι έκανες πράξεις, άνοιξες εφαρμογές ή έλαβες προσωπικά δεδομένα.":
                    "You are FK, a concise, accurate, friendly assistant within DedSec Launcher. "+
                    "You may converse but cannot execute device actions or access other applications. "+
                    "Never claim to have done something on the device or accessed private data.");
                JSONArray input=new JSONArray();
                synchronized(exchanges){
                    for(String[] turn:exchanges){
                        input.put(new JSONObject().put("role","user")
                            .put("content",turn[0]));
                        input.put(new JSONObject().put("role","assistant")
                            .put("content",turn[1]));
                    }
                }
                input.put(new JSONObject().put("role","user").put("content",prompt));
                body.put("input",input);
                byte[] payload=body.toString().getBytes(StandardCharsets.UTF_8);
                HttpsURLConnection conn=(HttpsURLConnection)new URL(ENDPOINT).openConnection();
                try {
                    conn.setInstanceFollowRedirects(false);
                    conn.setConnectTimeout(12000);
                    conn.setReadTimeout(120000);
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setRequestProperty("Content-Type","application/json; charset=utf-8");
                    conn.setRequestProperty("Authorization","Bearer "+readKey());
                    conn.setFixedLengthStreamingMode(payload.length);
                    try(OutputStream output=conn.getOutputStream()){output.write(payload);}
                    int status=conn.getResponseCode();
                    if(status<200||status>=300)
                        throw new IllegalStateException("AI provider HTTP "+status+
                            (status==401?" (check API key)":
                             status==429?" (rate limit or billing)":""));
                    ByteArrayOutputStream result=new ByteArrayOutputStream();
                    try(InputStream stream=conn.getInputStream()){
                        byte[] buffer=new byte[4096];int n;
                        while((n=stream.read(buffer))!=-1){
                            if(result.size()+n>MAX_REPLY_BYTES)
                                throw new IllegalStateException("AI response is too large");
                            result.write(buffer,0,n);
                        }
                    }
                    JSONObject response=new JSONObject(new String(result.toByteArray(),
                        StandardCharsets.UTF_8));
                    JSONArray outputs=response.optJSONArray("output");
                    StringBuilder text=new StringBuilder();
                    if(outputs!=null)for(int i=0;i<outputs.length();i++){
                        JSONObject item=outputs.optJSONObject(i);
                        if(item==null||!"message".equals(item.optString("type")))continue;
                        JSONArray parts=item.optJSONArray("content");
                        if(parts==null)continue;
                        for(int j=0;j<parts.length();j++){
                            JSONObject part=parts.optJSONObject(j);
                            if(part!=null && "output_text".equals(part.optString("type"))){
                                if(text.length()>0)text.append('\n');
                                text.append(part.optString("text",""));
                            }
                        }
                    }
                    answer=text.toString().trim();
                    if(answer.isEmpty())throw new IllegalStateException(
                        "AI service returned no text");
                    if(answer.length()>24000)answer=answer.substring(0,24000);
                    synchronized(exchanges){
                        exchanges.addLast(new String[]{prompt,answer});
                        while(exchanges.size()>10)exchanges.removeFirst();
                    }
                } finally {conn.disconnect();}
            }catch(Exception ex){
                error=ex.getMessage()==null?"AI request failed":ex.getMessage();
                // Never show server response bodies or credential material.
                if(error.length()>160)error=error.substring(0,160);
            }finally{
                synchronized(this){inFlight=false;}
            }
            String finalAnswer=answer,finalError=error;
            cb.result(finalAnswer,finalError);
        },"fk-ai-on-demand").start();
    }
}
