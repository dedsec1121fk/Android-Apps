package com.dedsec.applauncher;

import android.content.Context;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

/**
 * A single Chaquopy interpreter is shared by all eight source-integrated tools.
 * Guard initialization across service and Activity startup on different threads.
 */
public final class EmbeddedPythonRuntime {
    private EmbeddedPythonRuntime() {}

    public static synchronized void start(Context context) {
        if (!Python.isStarted()) {
            Python.start(new AndroidPlatform(context.getApplicationContext()));
        }
    }
}
