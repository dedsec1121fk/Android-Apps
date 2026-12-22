package com.dedsec.scriptsreader;

import android.app.Activity;
import android.os.Bundle;
import android.webkit.WebView;
import android.webkit.WebViewClient;

public final class ReaderActivity extends Activity {
    private WebView reader;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        reader = new WebView(this);
        reader.getSettings().setAllowContentAccess(false);
        reader.getSettings().setBuiltInZoomControls(true);
        reader.getSettings().setDisplayZoomControls(false);
        reader.getSettings().setTextZoom(Math.round(100*getResources().getConfiguration().fontScale));
        reader.getSettings().setJavaScriptEnabled(true);
        reader.getSettings().setBlockNetworkLoads(true);
        reader.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,android.webkit.WebResourceRequest request){
                android.net.Uri uri=request.getUrl();
                String path=uri.getPath();
                return !"file".equals(uri.getScheme())||!android.text.TextUtils.isEmpty(uri.getAuthority())
                    ||path==null||!path.matches("/android_asset/reader/(index|savior|s[0-9]+|guide-[0-9]+|lesson-[0-9]+)\\.html");
            }
        });
        setContentView(reader);
        if (state == null || reader.restoreState(state) == null)
            reader.loadUrl("file:///android_asset/reader/index.html");
    }

    @Override protected void onPause() {
        reader.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        reader.onResume();
    }

    @Override protected void onDestroy() {
        if (reader.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup) reader.getParent()).removeView(reader);
        reader.destroy();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        reader.saveState(state);
        super.onSaveInstanceState(state);
    }

    @Override public void onBackPressed() {
        if (reader.canGoBack()) reader.goBack();
        else super.onBackPressed();
    }
}
