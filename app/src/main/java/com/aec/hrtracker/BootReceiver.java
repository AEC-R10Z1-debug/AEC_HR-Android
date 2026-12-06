package com.aec.hrtracker;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import androidx.core.content.ContextCompat;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        SharedPreferences prefs = context.getSharedPreferences(AppConfig.PREFS_NAME, Context.MODE_PRIVATE);
        boolean active = prefs.getBoolean(AppConfig.KEY_TRACKING_ACTIVE, false);
        String empCode = prefs.getString(AppConfig.KEY_EMP_CODE, "");

        boolean hasLoc = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;

        if (active && !empCode.isEmpty() && hasLoc) {
            Intent svc = new Intent(context, TrackingService.class);
            svc.setAction(TrackingService.ACTION_START);
            try {
                ContextCompat.startForegroundService(context, svc);
            } catch (Exception ignored) {}
        }
    }
}
