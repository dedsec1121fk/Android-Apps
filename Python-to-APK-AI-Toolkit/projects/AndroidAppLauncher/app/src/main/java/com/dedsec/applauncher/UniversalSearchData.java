package com.dedsec.applauncher;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Stateless bounded matching. No private content index or query history. */
final class UniversalSearchData {
    static final int LIMIT=20, QUERY_MAX=120, NOTES_MAX=1024*1024;
    private static final Pattern PAGE=Pattern.compile("[A-Za-z0-9_./-]{1,240}\\.html?");
    static String normalize(String value){
        return value==null?"":java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();
    }
    static boolean matches(String query,String text){
        String q=normalize(query);
        if(q.length()<2||q.length()>QUERY_MAX)return false;
        String candidate=normalize(text);
        for(String word:q.split("\\s+"))if(!candidate.contains(word))return false;
        return true;
    }
    static boolean safePage(String path){
        if(path==null||!PAGE.matcher(path).matches()||path.startsWith("/"))return false;
        for(String piece:path.split("/",-1))if(piece.isEmpty()||piece.equals(".")||piece.equals(".."))return false;
        return true;
    }
    static boolean privateSearchAllowed(boolean optedIn,boolean deviceLocked,boolean appLocked,boolean hidden,boolean removed){
        return optedIn&&!deviceLocked&&!appLocked&&!hidden&&!removed;
    }
    static byte[] readBounded(InputStream input,int max)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buffer=new byte[4096];int n;
        while((n=input.read(buffer))!=-1){if(n>max-out.size())throw new IOException("Search source too large");out.write(buffer,0,n);}
        return out.toByteArray();
    }
}
