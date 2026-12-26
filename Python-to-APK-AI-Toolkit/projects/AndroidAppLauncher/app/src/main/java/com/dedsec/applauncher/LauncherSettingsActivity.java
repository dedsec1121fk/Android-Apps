package com.dedsec.applauncher;

/** Independent Settings icon. Never forward an external intent's data or extras. */
public final class LauncherSettingsActivity extends android.app.Activity {
    @Override public void onCreate(android.os.Bundle state){
        super.onCreate(state);
        startActivity(new android.content.Intent(this,HomeActivity.class)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("fk_launcher_settings",true));
        finish();
    }
}
