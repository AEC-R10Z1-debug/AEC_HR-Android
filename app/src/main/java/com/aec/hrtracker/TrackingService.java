package com.aec.hrtracker;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class TrackingService extends Service implements LocationListener {
    public static final String ACTION_START = "com.aec.hrtracker.ACTION_START";
    public static final String ACTION_STOP = "com.aec.hrtracker.ACTION_STOP";
    public static final String ACTION_SYNC_NOW = "com.aec.hrtracker.ACTION_SYNC_NOW";

    private static final String CHANNEL_ID = "aec_tracking_channel";
    private static final int NOTIF_ID = 1042;

    // Smart 24/7 sampling thresholds
    private static final long MIN_MOVING_INTERVAL_MS = 3 * 60 * 1000L;      // 3 min when moving
    private static final float MIN_MOVING_DISTANCE_M = 80f;                 // 80 meters
    private static final long STATIONARY_HEARTBEAT_MS = 15 * 60 * 1000L;    // 15 min when stationary
    private static final long HANDLER_TICK_MS = 5 * 60 * 1000L;             // check every 5 min
    private static final float MAX_ACCEPTABLE_ACCURACY_M = 200f;

    public static volatile boolean isRunning = false;

    private LocationManager locationManager;
    private OfflineQueue offlineQueue;
    private ExecutorService networkExecutor;
    private Handler heartbeatHandler;

    private Location lastRecordedLocation = null;
    private long lastRecordedTimeMs = 0L;
    private long lastFlushAttemptMs = 0L;

    private final Runnable heartbeatTask = new Runnable() {
        @Override
        public void run() {
            Location best = getBestLastKnownLocation();
            if (best != null) {
                maybeRecordAndFlush(best, false);
            } else {
                triggerFlushIfNeeded(false);
            }
            if (heartbeatHandler != null) {
                heartbeatHandler.postDelayed(this, HANDLER_TICK_MS);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        offlineQueue = new OfflineQueue(getApplicationContext());
        networkExecutor = Executors.newSingleThreadExecutor();
        heartbeatHandler = new Handler(Looper.getMainLooper());
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = (intent != null && intent.getAction() != null) ? intent.getAction() : ACTION_START;

        if (ACTION_STOP.equals(action)) {
            isRunning = false;
            stopLocationUpdates();
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        SharedPreferences prefs = getSharedPreferences(AppConfig.PREFS_NAME, MODE_PRIVATE);
        boolean active = prefs.getBoolean(AppConfig.KEY_TRACKING_ACTIVE, false);
        String empCode = prefs.getString(AppConfig.KEY_EMP_CODE, "");

        if (!active || empCode.isEmpty() || !hasLocationPermission()) {
            isRunning = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        if (!startForegroundSafe()) {
            isRunning = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        isRunning = true;
        startLocationUpdates();

        heartbeatHandler.removeCallbacks(heartbeatTask);
        heartbeatHandler.postDelayed(heartbeatTask, HANDLER_TICK_MS);

        boolean forceNow = ACTION_SYNC_NOW.equals(action) || lastRecordedLocation == null;
        Location best = getBestLastKnownLocation();
        if (best != null) {
            maybeRecordAndFlush(best, forceNow);
        } else {
            triggerFlushIfNeeded(forceNow);
        }

        return START_STICKY;
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean startForegroundSafe() {
        try {
            Notification notif = buildNotification();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
            } else {
                startForeground(NOTIF_ID, notif);
            }
            return true;
        } catch (SecurityException se) {
            return false;
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID,
                "اطلاع‌رسانی سامانه AEC",
                NotificationManager.IMPORTANCE_LOW
            );
            ch.setDescription("دریافت آنی اطلاعیه‌ها و وضعیت درخواست‌های پرسنلی");
            ch.setShowBadge(false);
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, 0, openIntent, piFlags);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("سامانه خدمات پرسنلی AEC")
            .setContentText("متصل به سامانه خدمات و اطلاعیه‌های شرکت")
            .setSmallIcon(R.drawable.ic_stat_location)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build();
    }

    private void startLocationUpdates() {
        if (locationManager == null || !hasLocationPermission()) return;
        try {
            locationManager.removeUpdates(this);
            if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 60_000L, 40f, this, Looper.getMainLooper());
            }
            if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 120_0
