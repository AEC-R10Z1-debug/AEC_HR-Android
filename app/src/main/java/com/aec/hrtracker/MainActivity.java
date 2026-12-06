package com.aec.hrtracker;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_BASE_PERMS = 201;
    private static final int REQ_BG_LOC = 202;

    private WebView webView;
    private OfflineQueue offlineQueue;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        offlineQueue = new OfflineQueue(getApplicationContext());

        webView = new WebView(this);
        setContentView(webView);

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setGeolocationEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidTracker");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                callback.invoke(origin, true, false);
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String host = uri.getHost() != null ? uri.getHost() : "";
                if (host.contains("aec-r10z1-debug.github.io")
                        || host.contains("script.google.com")
                        || host.contains("script.googleusercontent.com")) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {}
                return true;
            }

            @Override
            + "<button onclick=\"location.href='" + AppConfig.WEB_APP_URL + "'\" style='background:#0284c7;color:#fff;border:none;padding:12px 24px;border-radius:10px;font-size:16px;font-weight:bold;'>تلاش مجدد</button>"
                if (request.isForMainFrame()) {
                    String offlineHtml = "<!DOCTYPE html><html lang='fa' dir='rtl'><body style='font-family:sans-serif;text-align:center;padding:48px 20px;background:#f1f5f9;color:#0f172a;'>"
                            + "<h2>عدم دسترسی به اینترنت</h2>"
                            + "<p style='color:#475569;margin:14px 0 24px;'>لطفاً اینترنت گوشی را بررسی کنید. (ثبت موقعیت آفلاین همچنان در حافظه گوشی ذخیره می‌شود)</p>"
                            + "<button onclick="location.href='" + AppConfig.WEB_APP_URL + "'" style='background:#0284c7;color:#fff;border:none;padding:12px 24px;border-radius:10px;font-size:16px;font-weight:bold;'>تلاش مجدد</button>"
                            + "</body></html>";
                    view.loadDataWithBaseURL(null, offlineHtml, "text/html", "utf-8", null);
                }
            }
        });

        webView.loadUrl(AppConfig.WEB_APP_URL);
        ensureTrackingIfLoggedIn();
    }

    private void ensureTrackingIfLoggedIn() {
        SharedPreferences prefs = getSharedPreferences(AppConfig.PREFS_NAME, MODE_PRIVATE);
        if (prefs.getBoolean(AppConfig.KEY_TRACKING_ACTIVE, false) && hasFineLocation()) {
            startTrackingService(TrackingService.ACTION_START);
        }
    }

    private boolean hasFineLocation() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasBackgroundLocation() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return hasFineLocation();
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isBatteryOptimizationIgnored() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void startTrackingService(String action) {
        if (!hasFineLocation()) return;
        Intent svc = new Intent(this, TrackingService.class);
        svc.setAction(action);
        try {
            ContextCompat.startForegroundService(this, svc);
        } catch (Exception ignored) {}
    }

    private void runPermissionFlow() {
        List<String> needed = new ArrayList<>();
        if (!hasFineLocation()) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            needed.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        }
        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_BASE_PERMS);
            return;
        }

        // Step 2: Background location ("Allow all the time")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasBackgroundLocation()) {
            new AlertDialog.Builder(this)
                .setTitle("مجوز موقعیت مکانی ۲۴ ساعته")
                .setMessage("برای ثبت خودکار تردد و مسیرها حتی هنگام قفل بودن صفحه، در پنجره بعدی گزینه «همیشه مجاز باشد / Allow all the time» را انتخاب کنید.")
                .setPositiveButton("تنظیم مجوز", (d, w) ->
                    ActivityCompat.requestPermissions(
                        this,
                        new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION},
                        REQ_BG_LOC
                    )
                )
                .setNegativeButton("بعداً", null)
                .show();
            return;
        }

        // Step 3: Battery optimization exemption
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isBatteryOptimizationIgnored()) {
            try {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception e) {
                try {
                    startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                } catch (Exception ignored) {}
            }
            return;
        }

        ensureTrackingIfLoggedIn();
        Toast.makeText(this, "همه مجوزهای ردیابی ۲۴ ساعته فعال هستند", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BASE_PERMS && hasFineLocation()) {
            ensureTrackingIfLoggedIn();
            runPermissionFlow();
        } else if (requestCode == REQ_BG_LOC) {
            ensureTrackingIfLoggedIn();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !isBatteryOptimizationIgnored()) {
                runPermissionFlow();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }

    public class AndroidBridge {
        @JavascriptInterface
        public boolean isNativeApp() {
            return true;
        }

        @JavascriptInterface
        public void startTracking(String empCode, String empName) {
            SharedPreferences prefs = getSharedPreferences(AppConfig.PREFS_NAME, MODE_PRIVATE);
            prefs.edit()
                .putBoolean(AppConfig.KEY_TRACKING_ACTIVE, true)
                .putString(AppConfig.KEY_EMP_CODE, empCode != null ? empCode.trim() : "")
                .putString(AppConfig.KEY_EMP_NAME, empName != null ? empName.trim() : "")
                .apply();

            runOnUiThread(() -> {
                if (hasFineLocation()) {
                    startTrackingService(TrackingService.ACTION_START);
                    if (!hasBackgroundLocation() || !isBatteryOptimizationIgnored()) {
                        runPermissionFlow();
                    }
                } else {
                    runPermissionFlow();
                }
            });
        }

        @JavascriptInterface
        public void stopTracking() {
            getSharedPreferences(AppConfig.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(AppConfig.KEY_TRACKING_ACTIVE, false)
                .apply();
            Intent svc = new Intent(MainActivity.this, TrackingService.class);
            svc.setAction(TrackingService.ACTION_STOP);
            try {
                startService(svc);
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void requestAllPermissions() {
            runOnUiThread(MainActivity.this::runPermissionFlow);
        }

        @JavascriptInterface
        public void sendLocationNow() {
            runOnUiThread(() -> {
                if (hasFineLocation()) {
                    startTrackingService(TrackingService.ACTION_SYNC_NOW);
                } else {
                    runPermissionFlow();
                }
            });
        }

        @JavascriptInterface
        public String getTrackingStatus() {
            try {
                SharedPreferences prefs = getSharedPreferences(AppConfig.PREFS_NAME, MODE_PRIVATE);
                JSONObject obj = new JSONObject();
                obj.put("running", TrackingService.isRunning);
                obj.put("hasFine", hasFineLocation());
                obj.put("hasBackground", hasBackgroundLocation());
                obj.put("batteryIgnored", isBatteryOptimizationIgnored());
                obj.put("queuedCount", offlineQueue.count());
                obj.put("lastSentAt", prefs.getString(AppConfig.KEY_LAST_SENT_ISO, ""));
                return obj.toString();
            } catch (Exception e) {
                return "{}";
            }
        }
    }
}
