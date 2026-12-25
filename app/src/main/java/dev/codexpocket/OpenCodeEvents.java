package dev.codexpocket;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Subscribes to the live OpenCode server event stream (token deltas, tools, titles). */
final class OpenCodeEvents {
    interface Listener {
        void onEvent(JSONObject event);
    }

    private final File agentHome;
    private final Listener listener;
    private volatile boolean running;
    private volatile HttpURLConnection connection;
    private Thread worker;

    OpenCodeEvents(File agentHome, Listener listener) {
        this.agentHome = agentHome;
        this.listener = listener;
    }

    void start() {
        if (running) return;
        running = true;
        worker = new Thread(this::loop, "opencode-events");
        worker.setDaemon(true);
        worker.start();
    }

    void stop() {
        running = false;
        HttpURLConnection active = connection;
        if (active != null) {
            try {
                active.disconnect();
            } catch (Exception ignored) {
            }
        }
        if (worker != null) worker.interrupt();
    }

    private void loop() {
        while (running) {
            HttpURLConnection active = null;
            try {
                JSONObject service = OpenCodeSessions.serviceInfo(agentHome);
                if (service == null) {
                    sleep(500);
                    continue;
                }
                active = (HttpURLConnection) new URL(service.optString("url") + "/api/event").openConnection();
                connection = active;
                active.setConnectTimeout(4000);
                active.setReadTimeout(0);
                active.setRequestProperty("Accept", "text/event-stream");
                active.setRequestProperty("Cache-Control", "no-cache");
                String password = service.optString("password", "");
                if (!password.isEmpty()) {
                    active.setRequestProperty("Authorization", "Basic "
                        + android.util.Base64.encodeToString(("opencode:" + password).getBytes(StandardCharsets.UTF_8),
                        android.util.Base64.NO_WRAP));
                }
                int code = active.getResponseCode();
                if (code != 200) throw new IOException("OpenCode events HTTP " + code);
                try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(active.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder data = new StringBuilder();
                    String line;
                    while (running && (line = reader.readLine()) != null) {
                        if (line.isEmpty()) {
                            if (data.length() > 0) {
                                JSONObject event = SessionHistory.parse(data.toString());
                                data.setLength(0);
                                if (event != null) {
                                    try {
                                        listener.onEvent(event);
                                    } catch (Exception ignored) {
                                    }
                                }
                            }
                            continue;
                        }
                        if (line.startsWith("data:")) {
                            String value = line.substring(5);
                            if (value.startsWith(" ")) value = value.substring(1);
                            if (data.length() > 0) data.append('\n');
                            data.append(value);
                        }
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (active != null) {
                    try {
                        active.disconnect();
                    } catch (Exception ignored) {
                    }
                }
                if (connection == active) connection = null;
            }
            if (running) sleep(800);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }
}
