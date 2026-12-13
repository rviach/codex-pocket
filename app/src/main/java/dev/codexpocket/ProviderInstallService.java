package dev.codexpocket;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ProviderInstallService extends Service {
    static final String ACTION_INSTALL = "dev.codexpocket.action.INSTALL_PROVIDER";
    static final String ACTION_PROGRESS = "dev.codexpocket.action.PROVIDER_PROGRESS";
    static final String ACTION_FINISHED = "dev.codexpocket.action.PROVIDER_FINISHED";
    static final String EXTRA_PROVIDER = "provider";
    static final String EXTRA_VERSION = "version";
    static final String EXTRA_LINE = "line";
    static final String EXTRA_SUCCESS = "success";
    static final String EXTRA_ERROR = "error";
    static final String EXTRA_OPEN_PROVIDERS = "open_providers";

    private static final String CHANNEL_ID = "provider_downloads";
    private static final int NOTIFICATION_ID = 4102;
    private static final String LOG_FILE = "provider-downloads.log";
    private static final Object LOG_LOCK = new Object();
    private static final Pattern DOWNLOAD_PROGRESS =
        Pattern.compile("Downloaded ([0-9]+) MiB(?: of ([0-9]+) MiB)?");

    private static volatile boolean running;
    private static volatile String activeProvider = "";
    private static volatile String activeVersion = "";
    private static volatile String activeLine = "";

    private NotificationManager notifications;
    private PowerManager.WakeLock wakeLock;

    static boolean isRunning(String provider) {
        return running && activeProvider.equals(provider);
    }

    static boolean isRunning() {
        return running;
    }

    static String currentProvider() {
        return activeProvider;
    }

    static String currentVersion() {
        return activeVersion;
    }

    static String currentLine() {
        return activeLine;
    }

    static String readDownloadLog(android.content.Context context) {
        File file = new File(context.getFilesDir(), LOG_FILE);
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return "";
        }
    }

    private void appendDownloadLog(String provider, String version, String line) {
        File file = new File(getFilesDir(), LOG_FILE);
        String timestamp = new SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(new Date());
        String safeLine = line == null ? "" : line.replace('\n', ' ').trim();
        if (safeLine.length() > 2000) safeLine = safeLine.substring(0, 2000);
        byte[] entry = (timestamp + "  " + title(provider) + " v" + version + "  " + safeLine + "\n")
            .getBytes(StandardCharsets.UTF_8);
        synchronized (LOG_LOCK) {
            try {
                if (file.length() > 384 * 1024) {
                    byte[] old = Files.readAllBytes(file.toPath());
                    int start = Math.max(0, old.length - 256 * 1024);
                    while (start < old.length && old[start] != '\n') start++;
                    byte[] tail = java.util.Arrays.copyOfRange(old, Math.min(old.length, start + 1), old.length);
                    try (FileOutputStream output = new FileOutputStream(file, false)) {
                        output.write(tail);
                    }
                }
                try (FileOutputStream output = new FileOutputStream(file, true)) {
                    output.write(entry);
                }
            } catch (IOException ignored) {}
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        notifications = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL_ID,
                "Provider downloads", NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (running) return START_REDELIVER_INTENT;
        String provider = intent == null ? "" : intent.getStringExtra(EXTRA_PROVIDER);
        String version = intent == null ? "" : intent.getStringExtra(EXTRA_VERSION);
        if (provider == null || version == null || provider.isEmpty() || version.isEmpty()) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }

        activeProvider = provider;
        activeVersion = version;
        activeLine = "Starting";
        running = true;
        startInForeground(buildProgressNotification("Preparing " + title(provider) + " " + version, 0, 0, true));
        PowerManager power = getSystemService(PowerManager.class);
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, getPackageName() + ":provider-install");
        wakeLock.setReferenceCounted(false);
        wakeLock.acquire(6L * 60L * 60L * 1000L);
        new Thread(() -> installProvider(provider, version, startId), "provider-install").start();
        return START_REDELIVER_INTENT;
    }

    private void installProvider(String provider, String version, int startId) {
        try {
            LocalRuntime runtime = new LocalRuntime(this);
            runtime.installProvider(provider, version, line -> publishProgress(provider, version, line));
            finish(provider, version, true, null, startId);
        } catch (Exception error) {
            finish(provider, version, false, error.getMessage(), startId);
        }
    }

    private void publishProgress(String provider, String version, String line) {
        activeLine = line == null ? "Working" : line;
        appendDownloadLog(provider, version, activeLine);
        Matcher matcher = DOWNLOAD_PROGRESS.matcher(activeLine);
        int current = 0;
        int total = 0;
        boolean indeterminate = true;
        if (matcher.find()) {
            current = Integer.parseInt(matcher.group(1));
            if (matcher.group(2) != null) {
                total = Math.max(current, Integer.parseInt(matcher.group(2)));
                indeterminate = false;
            }
        }
        notifications.notify(NOTIFICATION_ID,
            buildProgressNotification(title(provider) + " " + version, current, total, indeterminate));
        sendBroadcast(new Intent(ACTION_PROGRESS).setPackage(getPackageName())
            .putExtra(EXTRA_PROVIDER, provider).putExtra(EXTRA_VERSION, version)
            .putExtra(EXTRA_LINE, activeLine));
    }

    private void finish(String provider, String version, boolean success, String error, int startId) {
        running = false;
        activeLine = success ? "Installed" : (error == null || error.isEmpty() ? "Install failed" : error);
        appendDownloadLog(provider, version, activeLine);
        notifications.notify(NOTIFICATION_ID, buildFinishedNotification(provider, version, success, activeLine));
        sendBroadcast(new Intent(ACTION_FINISHED).setPackage(getPackageName())
            .putExtra(EXTRA_PROVIDER, provider).putExtra(EXTRA_VERSION, version)
            .putExtra(EXTRA_SUCCESS, success).putExtra(EXTRA_ERROR, error == null ? "" : error));
        stopForeground(false);
        releaseWakeLock();
        stopSelf(startId);
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        wakeLock = null;
    }

    private void startInForeground(Notification notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private Notification buildProgressNotification(String title, int current, int total, boolean indeterminate) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_OPEN_PROVIDERS, true),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String line = activeLine == null || activeLine.isEmpty() ? "Downloading" : compact(activeLine);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(line)
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setColor(0xff409cff)
            .setProgress(total, current, indeterminate);
        return builder.build();
    }

    private Notification buildFinishedNotification(String provider, String version, boolean success, String detail) {
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_OPEN_PROVIDERS, true),
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String content = success ? title(provider) + " " + version + " is ready" : compact(detail);
        return new Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(success ? android.R.drawable.stat_sys_download_done : R.drawable.ic_notification)
            .setContentTitle(success ? "Provider installed" : "Install failed")
            .setContentText(content)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setColor(0xff409cff)
            .build();
    }

    private String compact(String value) {
        if (value == null || value.isEmpty()) return "Working";
        String line = value.replace('\n', ' ').trim();
        return line.length() > 96 ? line.substring(0, 93) + "…" : line;
    }

    private String title(String provider) {
        return provider.equals("Codex") ? "Codex" : provider;
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        releaseWakeLock();
        super.onDestroy();
    }
}
