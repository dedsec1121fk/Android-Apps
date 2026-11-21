package com.dedsec.applauncher;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Opt-in, minimal accessibility companion for explicit Ghost-Mode user actions.
 * Does not inspect other apps, read the accessibility node tree, capture text,
 * perform automatic clicks, record gestures, or transmit any information.
 */
public final class GhostAssistService extends AccessibilityService {
    private static volatile GhostAssistService connected;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected=this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // Deliberately ignore events; we do not inspect other applications.
    }

    @Override public void onInterrupt() {}

    @Override public boolean onUnbind(android.content.Intent intent) {
        if(connected==this)connected=null;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if(connected==this)connected=null;
        super.onDestroy();
    }

    static boolean isConnected() { return connected!=null; }

    /** User-requested action that opens system Quick Settings; switches stay manual. */
    static boolean showQuickSettings() {
        GhostAssistService service=connected;
        return service!=null
            && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS);
    }
    /** Explicitly requested launcher gesture. No UI inspection or automation. */
    static boolean showNotifications() {
        GhostAssistService service=connected;
        return service!=null &&
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS);
    }

    /** API 28+: Android-owned screen lock, only on the user's gesture. */
    static boolean lockScreen() {
        GhostAssistService service=connected;
        return service!=null && android.os.Build.VERSION.SDK_INT>=28
            && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN);
    }
}
