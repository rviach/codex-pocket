package dev.codexpocket;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Keeps the first-agent server running on the phone while the screen is off: a foreground service with a partial
 * wake lock that starts node and restarts it if it exits. Work queued in first-agent survives a restart, because the
 * server keeps its queue on disk.
 */
public final class PhoneHostService extends Service {
    static final String ACTION_START = "dev.codexpocket.action.PHONE_HOST_START";
    static final String ACTION_STOP = "dev.codexpocket.action.PHONE_HOST_STOP";
    private static final String CHANNEL_ID = "phone_host";
    private static final int NOTIFICATION_ID = 4103;

    private static volatile String status = "Stopped";
    private static volatile boolean running;

    private final Object lock = new Object();
    private volatile boolean stopping;
    private Process process;
    private Thread supervisor;
    private PowerManager.WakeLock wakeLock;
    private NotificationManager notifications;

    static String status() {
        return status;
    }

    static boolean isRunning() {
        return running;
    }

    static void start(Context context) {
        Intent intent = new Intent(context, PhoneHostService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
        else context.startService(intent);
    }

    @Override public void onCreate() {
        super.onCreate();
        notifications = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26) {
            notifications.createNotificationChannel(new NotificationChannel(CHANNEL_ID, "First Agent on this phone",
                NotificationManager.IMPORTANCE_LOW));
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification notification = notification("Starting…");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
        synchronized (lock) {
            if (supervisor == null || !supervisor.isAlive()) {
                stopping = false;
                running = true;
                if (wakeLock == null) {
                    PowerManager power = getSystemService(PowerManager.class);
                    wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketAgents:PhoneHost");
                    wakeLock.setReferenceCounted(false);
                }
                wakeLock.acquire();
                supervisor = new Thread(this::supervise, "phone-host-supervisor");
                supervisor.start();
            }
        }
        return START_STICKY;
    }

    private void supervise() {
        PhoneHost host = new PhoneHost(this);
        int failures = 0;
        try {
            host.ensureInstalled(this::update);
        } catch (Exception error) {
            fail(host, "Could not prepare first-agent: " + message(error));
            return;
        }
        while (!stopping) {
            long started = System.currentTimeMillis();
            Process current;
            try {
                ProcessBuilder builder = host.command();
                PhoneHost.appendLog(host.log(), stamp() + " starting first-agent " + host.version() + "\n");
                synchronized (lock) {
                    if (stopping) break;
                    current = builder.start();
                    process = current;
                }
            } catch (Exception error) {
                fail(host, "Could not start first-agent: " + message(error));
                return;
            }
            update("Running on 127.0.0.1:" + PhoneHost.PORT);
            try (InputStream output = current.getInputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = output.read(buffer)) != -1) {
                    PhoneHost.appendLog(host.log(), new String(buffer, 0, count, StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {}
            int code;
            try { code = current.waitFor(); }
            catch (InterruptedException interrupted) { break; }
            PhoneHost.appendLog(host.log(), stamp() + " first-agent exited with code " + code + "\n");
            if (stopping) break;
            failures = System.currentTimeMillis() - started > 60_000 ? 1 : failures + 1;
            long wait = Math.min(60_000, 2_000L * (1L << Math.min(5, failures - 1)));
            update("Restarting in " + (wait / 1000) + " s (exit code " + code + ")");
            try { Thread.sleep(wait); }
            catch (InterruptedException interrupted) { break; }
        }
    }

    private void fail(PhoneHost host, String text) {
        PhoneHost.appendLog(host.log(), stamp() + " " + text + "\n");
        update(text);
        running = false;
        releaseWakeLock();
    }

    private void update(String text) {
        status = text;
        notifications.notify(NOTIFICATION_ID, notification(text));
    }

    private Notification notification(String text) {
        Intent open = new Intent(this, FirstAgentActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
            new Intent(this, PhoneHostService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL_ID)
            : new Notification.Builder(this);
        return builder.setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("First Agent on this phone")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(content)
            .addAction(new Notification.Action.Builder(null, "Stop", stop).build())
            .build();
    }

    private void shutdown() {
        Process current;
        synchronized (lock) {
            stopping = true;
            current = process;
            process = null;
        }
        if (current != null) {
            current.destroy();
            try {
                if (!current.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) current.destroyForcibly();
            } catch (InterruptedException ignored) {
                current.destroyForcibly();
            }
        }
        if (supervisor != null) supervisor.interrupt();
        running = false;
        status = "Stopped";
        releaseWakeLock();
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
    }

    @Override public void onDestroy() {
        shutdown();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    private static String message(Exception error) {
        String text = error.getMessage();
        return text == null || text.isEmpty() ? error.getClass().getSimpleName() : text;
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date());
    }
}
