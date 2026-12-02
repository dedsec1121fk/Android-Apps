package com.dedsec.applauncher;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * Opt-in, minimal accessibility companion for explicit Ghost-Mode user actions.
 * Only an explicitly started GhostQuickPrivacy session reads the visible
 * Android SystemUI Quick Settings tile states. No app inspection, text capture,
 * permission approvals or network transmission. Only a recognized SystemUI
 * tile pager can receive a bounded scrolling gesture.
 */
public final class GhostAssistService extends AccessibilityService {
    private static volatile GhostAssistService connected;
    private GhostQuickPrivacy operation;

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        connected=this;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // Deliberately ignore events; we do not inspect other applications.
    }

    @Override public void onInterrupt() {
        // Android requested accessibility feedback to stop. Ghost has no speech
        // or haptics, and the foreground ON/OFF operation owns its own timeout.
    }

    @Override public boolean onUnbind(android.content.Intent intent) {
        if(operation!=null)operation.cancel();
        if(connected==this)connected=null;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if(operation!=null)operation.cancel();
        if(connected==this)connected=null;
        super.onDestroy();
    }

    static boolean isConnected() { return connected!=null; }

    static boolean runQuick(boolean on,java.util.Set<String> keys,GhostQuickPrivacy.Callback callback){
        GhostAssistService service=connected;
        if(service==null||service.operation!=null)return false;
        // Interactive windows are requested only for this explicit operation.
        // Production traversal rejects all non-SystemUI roots.
        android.accessibilityservice.AccessibilityServiceInfo info=service.getServiceInfo();
        if(info==null)return false;
        final int previousFlags=info.flags;
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        service.setServiceInfo(info);
        service.operation=new GhostQuickPrivacy(service,on,keys,result->{
            service.operation=null;
            if(android.os.Build.VERSION.SDK_INT>=31&&(result.endsWith("_READBACK")||result.startsWith("PARTIAL:"))){
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE);
            }
            android.accessibilityservice.AccessibilityServiceInfo restore=service.getServiceInfo();
            if(restore!=null){restore.flags=previousFlags;service.setServiceInfo(restore);}
            callback.done(result);
        });
        service.operation.start();
        return true;
    }
    static void cancelQuick(){
        GhostAssistService service=connected;
        if(service!=null&&service.operation!=null)service.operation.cancel();
    }

    /** User-requested action that opens system Quick Settings. */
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
