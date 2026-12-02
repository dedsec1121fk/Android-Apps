package com.dedsec.applauncher;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import java.security.SecureRandom;
import java.util.Locale;

/** Publishes Android-marked GPS fixes for a user-started developer test. */
public final class GhostMockLocationService extends Service {
    private static final String CHANNEL = "dedsec_mock_location";
    private static final String STOP = "stop";
    static final String PREF = "ghost_mock";
    static final String STATUS = "status";
    static final String ACTIVE = "active";
    static final String STARTING = "starting";
    static final String LOCATION_OFF = "location_off";
    static final String NEEDS_PERMISSION = "location_permission";
    static final String NEEDS_MOCK_APP = "mock_app";
    static final String FAILED = "failed";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::publishFix;
    private static String coordinates;
    private static boolean starting;
    private LocationManager manager;
    private boolean installed;
    private long firstFixNanos,lastVerifiedNanos;
    private double latitude;
    private double longitude;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(LauncherLanguage.wrap(base));
    }

    private String t(String en, String el) {
        return "el".equals(getResources().getConfiguration().getLocales().get(0).getLanguage()) ? el : en;
    }

    static boolean isStarting() {
        return starting;
    }

    static String activeCoordinates() {
        return coordinates;
    }

    static boolean mockAllowed(Context context) {
        AppOpsManager ops = context.getSystemService(AppOpsManager.class);
        return ops != null && ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION,
            android.os.Process.myUid(), context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    private String prerequisiteFailure() {
        if (!mockAllowed(this)) return NEEDS_MOCK_APP;
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) return NEEDS_PERMISSION;
        boolean locationOn = manager != null && (Build.VERSION.SDK_INT >= 28
            ? manager.isLocationEnabled()
            : android.provider.Settings.Secure.getInt(getContentResolver(),
                android.provider.Settings.Secure.LOCATION_MODE, 0) != 0);
        return locationOn ? null : LOCATION_OFF;
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        if (intent == null || STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (installed) return START_NOT_STICKY;

        try {
            starting = true;
            saveStatus(STARTING);
            startForeground(941, notification(t("Starting GPS test…", "Έναρξη δοκιμής GPS…")));
            manager = getSystemService(LocationManager.class);
            String failure = prerequisiteFailure();
            if (failure != null) {
                fail(failure);
                return START_NOT_STICKY;
            }
            android.content.SharedPreferences prefs=getSharedPreferences(PREF,MODE_PRIVATE);
            if(prefs.contains("latitude")&&prefs.contains("longitude")){
                latitude=Double.parseDouble(prefs.getString("latitude",""));
                longitude=Double.parseDouble(prefs.getString("longitude",""));
                if(!Double.isFinite(latitude)||Math.abs(latitude)>90||!Double.isFinite(longitude)||Math.abs(longitude)>180)
                    throw new IllegalArgumentException("Invalid test coordinates");
            }else{
                SecureRandom random = new SecureRandom();
                latitude = -60 + random.nextDouble() * 120;
                longitude = -180 + random.nextDouble() * 360;
            }
            manager.addTestProvider(LocationManager.GPS_PROVIDER,
                false, true, false, false, true, false, false,
                Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
            installed = true;
            manager.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true);
            publishFix();
        } catch (RuntimeException error) {
            fail(failureAfterException());
        }
        return START_NOT_STICKY;
    }

    private void publishFix() {
        try {
            String failure = prerequisiteFailure();
            if (failure != null) {
                fail(failure);
                return;
            }
            Location location = new Location(LocationManager.GPS_PROVIDER);
            location.setLatitude(latitude);
            location.setLongitude(longitude);
            location.setAltitude(0);
            location.setAccuracy(20);
            location.setTime(System.currentTimeMillis());
            location.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
            manager.setTestProviderLocation(LocationManager.GPS_PROVIDER, location);
            if (firstFixNanos == 0) firstFixNanos = location.getElapsedRealtimeNanos();
            Location readback = manager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            boolean verified = readback != null && readback.isFromMockProvider()
                && readback.getElapsedRealtimeNanos() >= firstFixNanos
                && location.getElapsedRealtimeNanos()-readback.getElapsedRealtimeNanos()<8_000_000_000L
                && Double.compare(readback.getLatitude(), latitude) == 0
                && Double.compare(readback.getLongitude(), longitude) == 0;
            if (verified) {
                String fix = String.format(Locale.ROOT, "%.5f, %.5f", latitude, longitude);
                lastVerifiedNanos=location.getElapsedRealtimeNanos();
                if(!fix.equals(coordinates))getSystemService(NotificationManager.class).notify(941, notification(fix));
                coordinates = fix;
                starting = false;
                saveStatus(ACTIVE);
            } else if (SystemClock.elapsedRealtimeNanos() - Math.max(firstFixNanos,lastVerifiedNanos) > 8_000_000_000L) {
                fail(FAILED);
                return;
            }
            handler.postDelayed(tick, 1000);
        } catch (RuntimeException error) {
            fail(failureAfterException());
        }
    }

    private String failureAfterException() {
        try {
            String failure = prerequisiteFailure();
            return failure == null ? FAILED : failure;
        } catch (RuntimeException ignored) {
            return FAILED;
        }
    }

    private Notification notification(String message) {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
            t("Mock GPS testing", "Δοκιμές εικονικού GPS"), NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 94,
            new Intent(this, GhostMockLocationService.class).setAction(STOP),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle(t("DedSec mock GPS test", "Δοκιμή εικονικού GPS DedSec"))
            .setContentText(message)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(null, t("Stop", "Διακοπή"), stop).build())
            .build();
    }

    private void saveStatus(String status) {
        getSharedPreferences(PREF, MODE_PRIVATE).edit().putString(STATUS, status).apply();
    }

    private void fail(String reason) {
        saveStatus(reason);
        stopSelf();
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (installed) {
            try {
                manager.removeTestProvider(LocationManager.GPS_PROVIDER);
            } catch (RuntimeException ignored) {
                // Android can revoke mock authorization and remove the provider first.
            }
        }
        coordinates = null;
        starting = false;
        String status = getSharedPreferences(PREF, MODE_PRIVATE).getString(STATUS, "");
        if (ACTIVE.equals(status) || STARTING.equals(status)) saveStatus("");
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
