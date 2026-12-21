package com.dedsec.applauncher;

import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Stateless bounded matching. No private content index or query history. */
final class UniversalSearchData {
    static final int LIMIT=20, QUERY_MAX=120, NOTES_MAX=1024*1024;
    private static final Pattern PAGE=Pattern.compile("[A-Za-z0-9_./-]{1,240}\\.html?");
    private static final Pattern MARKS=Pattern.compile("\\p{M}+");
    private static final Pattern SPACE=Pattern.compile("\\s+");
    static String normalize(String value){
        if(value==null)return "";
        String lower=value.toLowerCase(Locale.ROOT).trim();
        for(int i=0;i<lower.length();i++)if(lower.charAt(i)>127){
            return MARKS.matcher(java.text.Normalizer.normalize(lower,java.text.Normalizer.Form.NFD))
                .replaceAll("").replace('ς','σ');
        }
        return lower;
    }

    /** Normalize and split once per edit for the whole catalog. */
    static final class Query {
        final String normalized;
        private final String[] words;
        Query(String raw){
            normalized=normalize(raw);
            words=SPACE.split(normalized);
        }
        boolean contains(String text){
            if(normalized.isEmpty()||text==null)return false;
            String candidate=normalize(text);
            for(String word:words)if(!candidate.contains(word))return false;
            return true;
        }
        boolean universal(String text){
            return normalized.length()>=2&&normalized.length()<=QUERY_MAX&&contains(text);
        }
    }
    static boolean matches(String query,String text){
        return new Query(query).universal(text);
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
