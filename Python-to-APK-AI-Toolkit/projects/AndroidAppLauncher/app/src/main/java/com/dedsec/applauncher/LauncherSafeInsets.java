package com.dedsec.applauncher;

import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;

/** Keep controls outside Android's enforced edge-to-edge system bars. */
final class LauncherSafeInsets {
    private LauncherSafeInsets(){}
    static void apply(View view){
        if(Build.VERSION.SDK_INT<35)return;
        final int l=view.getPaddingLeft(),t=view.getPaddingTop(),
            r=view.getPaddingRight(),b=view.getPaddingBottom();
        view.setOnApplyWindowInsetsListener((v,insets)->{
            Insets safe=insets.getInsets(WindowInsets.Type.systemBars()|
                WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(l+safe.left,t+safe.top,r+safe.right,b+safe.bottom);
            return WindowInsets.CONSUMED;
        });
        view.requestApplyInsets();
    }
}
