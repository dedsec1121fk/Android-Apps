package com.dedsec.applauncher;

import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.ColorFilter;

/** GPU-friendly tonal mapping of real app artwork, not just a background tint. */
final class LauncherIconArtwork {
    private LauncherIconArtwork(){}
    static int mode(int choice,int theme){
        if(choice>=1 && choice<=4)return choice;
        return Math.floorMod(theme,3)+1;
    }
    static ColorFilter filter(int mode,int accent,int foreground){
        if(mode==4)return null;
        int lo=mode==3?foreground:mode==1?0xFF080910:LauncherThemeIconGenerator.mix(0xFF080910,accent,.28f);
        int hi=mode==3?LauncherThemeIconGenerator.mix(0xFF090910,accent,.28f):
            mode==1?foreground:LauncherThemeIconGenerator.mix(accent,foreground,.48f);
        float[] m=new float[20];
        for(int row=0;row<3;row++){
            int shift=16-8*row;
            float low=(lo>>shift)&255,high=(hi>>shift)&255,d=(high-low)/255f;
            m[row*5]=.213f*d;m[row*5+1]=.715f*d;m[row*5+2]=.072f*d;
            m[row*5+4]=low;
        }
        m[18]=1;
        return new ColorMatrixColorFilter(m);
    }
}
