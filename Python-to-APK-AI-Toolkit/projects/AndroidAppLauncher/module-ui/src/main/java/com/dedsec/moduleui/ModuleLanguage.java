package com.dedsec.moduleui;

import android.content.Context;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import java.util.Locale;

/** Embedded tools read the launcher setting. Standalone tools follow Android. */
public final class ModuleLanguage {
    private ModuleLanguage() {}

    public static String current(Context context) {
        String authority = context.getPackageName() + ".language";
        if (context.getPackageManager().resolveContentProvider(authority, 0) == null) {
            return context.getResources().getConfiguration().getLocales().get(0).getLanguage();
        }
        Bundle value = context.getContentResolver().call(
            Uri.parse("content://" + authority), "language", null, null);
        return value != null && "el".equals(value.getString("language")) ? "el" : "en";
    }

    public static Context wrap(Context context) {
        String language = current(context);
        Configuration configuration = context.getResources().getConfiguration();
        if (language.equals(configuration.getLocales().get(0).getLanguage())) return context;
        Configuration localized = new Configuration(configuration);
        localized.setLocale(Locale.forLanguageTag(language));
        return context.createConfigurationContext(localized);
    }
}
