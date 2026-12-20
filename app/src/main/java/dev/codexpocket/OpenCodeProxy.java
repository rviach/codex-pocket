package dev.codexpocket;

import android.content.Context;
import android.util.Log;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Enumeration;
import org.json.JSONObject;

/**
 * Small LAN/tailnet bridge to OpenCode's local background server so the official
 * OpenCode Android app can pair with and browse this phone's sessions.
 */
final class OpenCodeProxy {
    static final int PORT = 49375;
    private static final int DEFAULT_UPSTREAM_PORT = 49374;

    private static volatile boolean started;
    private static volatile File serviceFile;

    static synchronized void start(Context context) {
        if (started) return;
        started = true;
        final Context app = context.getApplicationContext();
        serviceFile = new File(app.getFilesDir(), "agents/home/.local/state/opencode/service.json");
        Thread thread = new Thread(() -> {
            try {
                ServerSocket socket = new ServerSocket();
                socket.setReuseAddress(true);
                socket.bind(new InetSocketAddress("0.0.0.0", PORT), 32);
                while (!socket.isClosed()) {
                    final Socket client = socket.accept();
                    Thread worker = new Thread(() -> handle(client), "opencode-proxy");
                    worker.setDaemon(true);
                    worker.start();
                }
            } catch (Exception error) {
                started = false;
                Log.w("PocketProxy", "OpenCode proxy stopped: " + error.getMessage());
            }
        }, "opencode-proxy-listen");
        thread.setDaemon(true);
        thread.start();
    }

    /** Stable address the official app can reach: Tailscale first, then Wi-Fi LAN. */
    static String publicBaseUrl(Context context) {
        String tailscale = null;
        String lan = null;
        String other = null;
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) continue;
                Enumeration<InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress() || address.isLinkLocalAddress()) continue;
                    String host = address.getHostAddress();
                    if (host == null || !host.matches("[0-9.]+")) continue;
                    String[] parts = host.split("\\.");
                    int first = Integer.parseInt(parts[0]);
                    int second = Integer.parseInt(parts[1]);
                    if (first == 100 && second >= 64 && second <= 127) {
                        if (tailscale == null) tailscale = host;
                    } else if ((first == 192 && second == 168) || first == 10 || (first == 172 && second >= 16 && second <= 31)) {
                        if (lan == null) lan = host;
                    } else if (!host.startsWith("169.254.")) {
                        if (other == null) other = host;
                    }
                }
            }
        } catch (Exception ignored) {}
        String host = tailscale != null ? tailscale : lan != null ? lan : other != null ? other : "127.0.0.1";
        return "http://" + host + ":" + PORT;
    }

    private static void handle(Socket client) {
        Socket upstream = null;
        try {
            client.setTcpNoDelay(true);
            upstream = new Socket();
            upstream.setTcpNoDelay(true);
            upstream.connect(new InetSocketAddress("127.0.0.1", upstreamPort()), 1500);
            final Socket target = upstream;
            Thread reverse = new Thread(() -> pipe(target, client), "opencode-proxy-back");
            reverse.setDaemon(true);
            reverse.start();
            pipe(client, target);
            try { reverse.join(800); } catch (InterruptedException ignored) {}
        } catch (Exception ignored) {
        } finally {
            if (upstream != null) try { upstream.close(); } catch (Exception ignored) {}
            try { client.close(); } catch (Exception ignored) {}
        }
    }

    private static void pipe(Socket from, Socket to) {
        try {
            InputStream input = from.getInputStream();
            OutputStream output = to.getOutputStream();
            byte[] buffer = new byte[16384];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
                output.flush();
            }
            try { to.shutdownOutput(); } catch (Exception ignored) {}
        } catch (Exception ignored) {
            try { from.close(); } catch (Exception closeError) {}
        }
    }

    private static int upstreamPort() {
        File file = serviceFile;
        if (file != null && file.isFile()) {
            try {
                String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
                String url = new JSONObject(text).optString("url", "");
                if (!url.isEmpty()) {
                    int port = new URL(url).getPort();
                    if (port > 0 && port < 65536) return port;
                }
            } catch (Exception ignored) {}
        }
        return DEFAULT_UPSTREAM_PORT;
    }
}
