package dev.codexpocket;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * The first-agent UI for the runtime on this phone. Starts PhoneHostService, waits until the server answers on
 * 127.0.0.1 and shows the same web app the laptop and Azure serve. Works without a PC or server: only the model
 * providers need internet.
 */
public final class FirstAgentActivity extends Activity {
    private static final int FILE_CHOOSER = 7301;
    private static final int NOTIFICATION_PERMISSION = 7302;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView web;
    private TextView status;
    private ValueCallback<Uri[]> fileCallback;
    private boolean loaded;
    private volatile boolean destroyed;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FrameLayout layout = new FrameLayout(this);
        layout.setBackgroundColor(Color.rgb(18, 18, 18));
        web = new WebView(this);
        web.setVisibility(View.INVISIBLE);
        layout.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        status = new TextView(this);
        status.setTextColor(Color.rgb(200, 200, 200));
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setPadding(48, 48, 48, 48);
        layout.addView(status, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(layout);
        configureWebView();
        if (savedInstanceState != null) web.restoreState(savedInstanceState);

        PhoneHost host = new PhoneHost(this);
        if (!host.bundled()) {
            status.setText("This build does not include the first-agent server.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, NOTIFICATION_PERMISSION);
        }
        status.setText("Starting first-agent on this phone…");
        PhoneHostService.start(this);
        waitForServer(host);
    }

    private void configureWebView() {
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("127.0.0.1".equals(uri.getHost()) && uri.getPort() == PhoneHost.PORT) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                catch (Exception ignored) {}
                return true;
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                Intent intent = params.createIntent();
                if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                try {
                    startActivityForResult(intent, FILE_CHOOSER);
                } catch (Exception error) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });
    }

    private void waitForServer(PhoneHost host) {
        new Thread(() -> {
            long started = System.currentTimeMillis();
            while (!destroyed) {
                if (PhoneHost.healthy()) {
                    handler.post(this::showApp);
                    return;
                }
                String text = PhoneHostService.status();
                boolean slow = System.currentTimeMillis() - started > 45_000;
                String tail = slow || text.startsWith("Could not") ? "\n\n" + logTail(host) : "";
                handler.post(() -> { if (!loaded) status.setText("first-agent on this phone\n\n" + text + tail); });
                try { Thread.sleep(500); }
                catch (InterruptedException interrupted) { return; }
            }
        }, "phone-host-wait").start();
    }

    private static String logTail(PhoneHost host) {
        try {
            byte[] data = Files.readAllBytes(host.log().toPath());
            int start = Math.max(0, data.length - 1200);
            return new String(data, start, data.length - start, StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            return "";
        }
    }

    private void showApp() {
        if (loaded || destroyed) return;
        loaded = true;
        if (web.getUrl() == null) web.loadUrl(PhoneHost.URL);
        web.setVisibility(View.VISIBLE);
        status.setVisibility(View.GONE);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == FILE_CHOOSER) {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
                fileCallback = null;
            }
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override public void onBackPressed() {
        if (loaded && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override protected void onDestroy() {
        destroyed = true;
        web.destroy();
        super.onDestroy();
    }
}
