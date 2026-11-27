package com.dedsec.applauncher;
import android.app.admin.DeviceAdminReceiver;
/** Explicitly enabled privacy policy receiver; no wipe, lock or password policies. */
public final class GhostAdminReceiver extends DeviceAdminReceiver {}
