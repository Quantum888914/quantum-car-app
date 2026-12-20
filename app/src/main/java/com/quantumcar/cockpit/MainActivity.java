package com.quantumcar.cockpit;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;

public class MainActivity extends Activity {

    // ---- Car settings (must match main.py on the Pico) ----
    private static final String CAR_SSID = "QUANTUM-CAR";
    private static final String CAR_PASS = "12345678";
    private static final String CAR_URL  = "http://192.168.4.1/";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private ConnectivityManager cm;
    private ConnectivityManager.NetworkCallback callback;
    private WebView web;
    private TextView status;
    private boolean requesting = false;
    private boolean connected = false;
    private boolean pageError = false;

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#0D1117"));

        web = new WebView(this);
        web.setBackgroundColor(Color.parseColor("#0D1117"));
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.setLongClickable(false);
        web.setHapticFeedbackEnabled(false);
        web.setOnLongClickListener(v -> true);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setMediaPlaybackRequiresUserGesture(false);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) {
                pageError = false;
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (!pageError) status.setVisibility(View.GONE);
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame()) {
                    pageError = true;
                    showStatus("Can't reach the car yet. Retrying...");
                    ui.postDelayed(() -> { if (connected) web.loadUrl(CAR_URL); }, 1500);
                }
            }
        });

        status = new TextView(this);
        status.setTextColor(Color.parseColor("#D6ECFF"));
        status.setTextSize(18);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setGravity(Gravity.CENTER);
        status.setBackgroundColor(Color.parseColor("#0D1117"));
        status.setPadding(48, 48, 48, 48);
        status.setOnClickListener(v -> { if (!requesting) restartConnection(); });

        root.addView(web, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(status, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        connectToCar();
    }

    private void showStatus(String msg) {
        ui.post(() -> {
            status.setText(msg);
            status.setVisibility(View.VISIBLE);
        });
    }

    private void connectToCar() {
        if (requesting) return;
        requesting = true;
        showStatus("Connecting to " + CAR_SSID + "...\n\nIf Android asks, tap CONNECT.");

        WifiNetworkSpecifier specifier = new WifiNetworkSpecifier.Builder()
                .setSsid(CAR_SSID)
                .setWpa2Passphrase(CAR_PASS)
                .build();

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build();

        callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                // Send ALL of this app's traffic through the car's Wi-Fi (it has no internet).
                cm.bindProcessToNetwork(network);
                connected = true;
                ui.post(() -> {
                    pageError = false;
                    web.loadUrl(CAR_URL);
                });
            }

            @Override
            public void onUnavailable() {
                requesting = false;
                connected = false;
                showStatus("Could not join " + CAR_SSID + ".\n\nCheck the car is powered on,\nthen tap here to try again.");
            }

            @Override
            public void onLost(Network network) {
                connected = false;
                cm.bindProcessToNetwork(null);
                showStatus("Lost the car's Wi-Fi. Reconnecting...");
                ui.postDelayed(() -> restartConnection(), 2000);
            }
        };

        try {
            cm.requestNetwork(request, callback, 60000);
        } catch (Exception e) {
            requesting = false;
            showStatus("Wi-Fi request failed.\n\nTap here to try again.");
        }
    }

    private void releaseConnection() {
        try {
            if (callback != null) cm.unregisterNetworkCallback(callback);
        } catch (Exception ignored) { }
        callback = null;
        try {
            cm.bindProcessToNetwork(null);
        } catch (Exception ignored) { }
        requesting = false;
        connected = false;
    }

    private void restartConnection() {
        releaseConnection();
        connectToCar();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!connected && !requesting) connectToCar();
    }

    @Override
    protected void onDestroy() {
        releaseConnection();
        if (web != null) web.destroy();
        super.onDestroy();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideBars();
    }

    @SuppressWarnings("deprecation")
    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
}
