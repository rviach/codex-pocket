package dev.codexpocket;

import android.content.Context;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;

/** Loopback HTTP CONNECT bridge used by the bundled Android-native agent CLIs. */
final class LocalHttpProxy {
    private static final String TAG = "PocketProxy";
    private static volatile LocalHttpProxy shared;

    static String sharedAddress(Context context) {
        LocalHttpProxy proxy = shared;
        if (proxy != null) return proxy.address;
        synchronized (LocalHttpProxy.class) {
            if (shared == null) {
                try {
                    shared = new LocalHttpProxy();
                    Log.i(TAG, "Local HTTP bridge ready.");
                }
                catch (IOException error) {
                    Log.e(TAG, "Could not start local network bridge: " + error.getClass().getSimpleName());
                    return "";
                }
            }
            return shared.address;
        }
    }

    private final ServerSocket server;
    private final String address;

    private LocalHttpProxy() throws IOException {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 16);
        address = "http://127.0.0.1:" + server.getLocalPort();
        Thread accept = new Thread(() -> {
            while (!server.isClosed()) {
                try {
                    Socket client = server.accept();
                    Thread worker = new Thread(() -> handle(client), "pocket-http-proxy-client");
                    worker.setDaemon(true);
                    worker.start();
                } catch (IOException ignored) {
                    if (!server.isClosed()) try { Thread.sleep(100); }
                    catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return; }
                }
            }
        }, "pocket-http-proxy");
        accept.setDaemon(true);
        accept.start();
    }

    private void handle(Socket client) {
        String host = "";
        try (Socket local = client) {
            local.setSoTimeout(30000);
            InputStream input = local.getInputStream();
            ByteArrayOutputStream headerBytes = new ByteArrayOutputStream();
            int matched = 0;
            while (headerBytes.size() < 16384) {
                int next = input.read();
                if (next < 0) return;
                headerBytes.write(next);
                if ((matched == 0 || matched == 2) && next == '\r') matched++;
                else if ((matched == 1 || matched == 3) && next == '\n') {
                    matched++;
                    if (matched == 4) break;
                } else matched = next == '\r' ? 1 : 0;
            }
            if (matched != 4) { writeError(local, 431, "Request Header Fields Too Large"); return; }
            String header = headerBytes.toString("ISO-8859-1");
            String[] lines = header.split("\r\n");
            String[] request = lines[0].split(" ", 3);
            if (request.length < 3) { writeError(local, 400, "Bad Request"); return; }
            boolean tunnel = request[0].equalsIgnoreCase("CONNECT");
            int port;
            String firstLine;
            if (tunnel) {
                String target = request[1];
                int colon = target.lastIndexOf(':');
                if (colon < 1) { writeError(local, 400, "Bad CONNECT Target"); return; }
                host = target.substring(0, colon);
                port = Integer.parseInt(target.substring(colon + 1));
                firstLine = null;
            } else {
                URI uri = URI.create(request[1]);
                if (!"http".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
                    writeError(local, 400, "Expected HTTP or CONNECT"); return;
                }
                host = uri.getHost();
                port = uri.getPort() > 0 ? uri.getPort() : 80;
                String path = uri.getRawPath();
                firstLine = request[0] + " " + (path == null || path.isEmpty() ? "/" : path)
                    + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()) + " " + request[2] + "\r\n";
            }
            try (Socket remote = connect(host, port)) {
                if (isAuthHost(host)) Log.i(TAG, "Connected to auth.openai.com through Android network.");
                remote.setSoTimeout(0);
                local.setSoTimeout(0);
                OutputStream outbound = remote.getOutputStream();
                if (tunnel) {
                    local.getOutputStream().write("HTTP/1.1 200 Connection established\r\n\r\n"
                        .getBytes(StandardCharsets.ISO_8859_1));
                } else {
                    outbound.write(firstLine.getBytes(StandardCharsets.ISO_8859_1));
                    for (int index = 1; index < lines.length; index++) {
                        String line = lines[index];
                        if (line.isEmpty()) continue;
                        int separator = line.indexOf(':');
                        if (separator > 0 && (line.substring(0, separator).equalsIgnoreCase("proxy-connection")
                            || line.substring(0, separator).equalsIgnoreCase("proxy-authorization"))) continue;
                        if (separator > 0 && line.substring(0, separator).equalsIgnoreCase("connection")) {
                            line = "Connection: close";
                        }
                        outbound.write((line + "\r\n").getBytes(StandardCharsets.ISO_8859_1));
                    }
                    outbound.write("Connection: close\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                }
                relay(local, remote, isAuthHost(host));
            }
        } catch (Exception error) {
            if (isAuthHost(host)) {
                Log.e(TAG, "Connection to auth.openai.com failed: " + error.getClass().getSimpleName()
                    + (error.getMessage() == null ? "" : " (" + error.getMessage() + ")"));
            } else {
                Log.w(TAG, "Proxy connection failed: " + error.getClass().getSimpleName());
            }
            try { client.close(); } catch (IOException ignored) {}
        }
    }

    private Socket connect(String host, int port) throws IOException {
        InetAddress[] addresses = InetAddress.getAllByName(host);
        IOException last = null;
        for (InetAddress resolved : addresses) {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(resolved, port), 20000);
                return socket;
            } catch (IOException error) {
                last = error;
                try { socket.close(); } catch (IOException ignored) {}
            }
        }
        if (last != null) throw last;
        throw new IOException("Host resolved to no addresses");
    }

    private static boolean isAuthHost(String host) {
        return "auth.openai.com".equalsIgnoreCase(host);
    }

    private static void writeError(Socket client, int code, String message) throws IOException {
        byte[] body = (message + "\n").getBytes(StandardCharsets.UTF_8);
        client.getOutputStream().write(("HTTP/1.1 " + code + " " + message + "\r\n"
            + "Content-Length: " + body.length + "\r\nConnection: close\r\n\r\n")
            .getBytes(StandardCharsets.ISO_8859_1));
        client.getOutputStream().write(body);
    }

    private static void relay(Socket left, Socket right, boolean authHost) throws IOException {
        AtomicLong clientToServer = new AtomicLong();
        AtomicLong serverToClient = new AtomicLong();
        long started = android.os.SystemClock.elapsedRealtime();
        Thread forward = new Thread(() -> copy(left, right, "client-to-server", clientToServer, authHost),
            "pocket-http-proxy-upstream");
        Thread reverse = new Thread(() -> copy(right, left, "server-to-client", serverToClient, authHost),
            "pocket-http-proxy-downstream");
        forward.setDaemon(true);
        reverse.setDaemon(true);
        forward.start();
        reverse.start();
        try { forward.join(); reverse.join(); }
        catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        if (authHost) {
            Log.i(TAG, "Auth tunnel closed; sent=" + clientToServer.get() + "B received="
                + serverToClient.get() + "B duration="
                + (android.os.SystemClock.elapsedRealtime() - started) + "ms");
        }
    }

    private static void copy(Socket source, Socket target, String direction, AtomicLong transferred,
                             boolean authHost) {
        try {
            byte[] buffer = new byte[32768];
            InputStream input = source.getInputStream();
            OutputStream output = target.getOutputStream();
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
                transferred.addAndGet(count);
            }
            output.flush();
            target.shutdownOutput();
        } catch (IOException error) {
            if (authHost) {
                Log.w(TAG, "Auth tunnel " + direction + " ended: " + error.getClass().getSimpleName());
            }
        }
    }
}
