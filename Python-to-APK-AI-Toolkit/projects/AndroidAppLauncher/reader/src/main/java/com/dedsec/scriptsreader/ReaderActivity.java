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
        reader.getSettings().setBlockNetworkLoads(true);
        reader.setWebViewClient(new WebViewClient());
        setContentView(reader);
        if (state == null || reader.restoreState(state) == null)
            reader.loadUrl("file:///android_asset/reader/index.html");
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
