package com.dedsec.applauncher;

import java.io.*;
import java.security.MessageDigest;
import okhttp3.*;

final class FKModelDownload {
    static final String[] CHOICES={"SmolLM Instruct · 135M · Q8 · 167 MB","Qwen 2.5 Instruct · 0.5B · Q8 · 547 MB"};
    private static final String[] FILES={"SmolLM-135M-Instruct_multi-prefill-seq_q8_ekv1280.task","Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"};
    private static final String[] HASHES={"6987dce5ac4f71032b070cf13412a5de0e49c04d271a053fc7d9d59a0dc104e9","e608953f169aeb1bd7b9155fec2559825e08453fc209b84eda3a781ed0452fd2"};
    private final int index;
    private final Call call;
    private final MessageDigest hash;
    interface Progress {void update(long bytes);}
    private final Progress progress;
    private long next;
    FKModelDownload(int index,Progress progress){
        this.index=index;
        this.progress=progress;
        try{hash=MessageDigest.getInstance("SHA-256");}catch(Exception e){throw new IllegalStateException(e);}
        call=new OkHttpClient.Builder().followSslRedirects(false).readTimeout(60,java.util.concurrent.TimeUnit.SECONDS).build()
            .newCall(new Request.Builder().url("https://huggingface.co/diamondbelema/edu-hive-llm-models/resolve/main/"+FILES[index]).build());
    }
    void cancel(){call.cancel();}
    InputStream open() throws IOException{
        Response response=call.execute();
        if(!response.isSuccessful()||response.body()==null){response.close();throw new IOException("HTTP "+response.code());}
        return response.body().byteStream();
    }
    void record(byte[] data,int count,long total){
        hash.update(data,0,count);
        if(total>=next){next=total+2_000_000;progress.update(total);}
    }
    void verify() throws IOException{
        StringBuilder actual=new StringBuilder();
        for(byte b:hash.digest())actual.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        if(call.isCanceled()||!HASHES[index].equals(actual.toString()))throw new IOException("Download cancelled or SHA-256 mismatch");
    }
}
