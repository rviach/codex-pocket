package dev.codexpocket;

import android.content.Context;
import android.system.Os;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.GZIPInputStream;
import org.json.JSONObject;

/**
 * The first-agent runtime on this phone: Node.js for Android (from Termux packages) runs first-agent's bundled server,
 * which also serves its web UI on 127.0.0.1. Both come from APK assets (scripts/phone-host-runtime.py) and are
 * unpacked into files/phone-host when the APK carries a different version. Node is started through
 * /system/bin/linker64 because files in the app's data folder cannot be executed directly.
 */
final class PhoneHost {
    static final int PORT = 3001;
    static final String URL = "http://127.0.0.1:" + PORT + "/";

    private final Context context;
    private final File root;
    private final File node;
    private final File app;
    private final File log;

    PhoneHost(Context context) {
        this.context = context.getApplicationContext();
        root = new File(this.context.getFilesDir(), "phone-host");
        node = new File(root, "node");
        app = new File(root, "app");
        log = new File(root, "server.log");
    }

    File log() {
        return log;
    }

    /** True when this APK carries the first-agent server. */
    boolean bundled() {
        try { return manifest().has("firstAgent"); }
        catch (Exception ignored) { return false; }
    }

    String version() {
        try { return manifest().getJSONObject("firstAgent").optString("version", ""); }
        catch (Exception ignored) { return ""; }
    }

    private JSONObject manifest() throws Exception {
        try (InputStream input = context.getAssets().open("phone-host.json")) {
            return new JSONObject(new String(readAll(input), StandardCharsets.UTF_8));
        }
    }

    /** Unpacks Node and the server when they are missing or the APK brought other versions. */
    void ensureInstalled(Consumer<String> progress) throws Exception {
        JSONObject manifest = manifest();
        if (!manifest.has("firstAgent")) throw new IOException("This build does not include the first-agent server.");
        Files.createDirectories(root.toPath());
        unpackIfChanged("phone-node.tar.gz", manifest.getJSONObject("node").getString("sha256"), node, "", progress,
            "Preparing Node.js " + manifest.getJSONObject("node").optString("version") + "…");
        unpackIfChanged("first-agent-phone.tar.gz", manifest.getJSONObject("firstAgent").getString("sha256"), app,
            "first-agent-phone/", progress, "Preparing first-agent " + manifest.getJSONObject("firstAgent").optString("version") + "…");
        Files.createDirectories(new File(root, "data").toPath());
    }

    private void unpackIfChanged(String asset, String sha256, File destination, String stripPrefix,
                                 Consumer<String> progress, String label) throws Exception {
        File marker = new File(destination, ".asset-sha256");
        if (marker.isFile() && new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8).trim().equals(sha256)) return;
        progress.accept(label);
        File stage = new File(root, destination.getName() + ".part");
        deleteTree(stage);
        Files.createDirectories(stage.toPath());
        try (InputStream input = new GZIPInputStream(new BufferedInputStream(context.getAssets().open(asset), 65536), 65536)) {
            untar(input, stage, stripPrefix);
        }
        Files.write(new File(stage, ".asset-sha256").toPath(), (sha256 + "\n").getBytes(StandardCharsets.UTF_8));
        deleteTree(destination);
        Files.move(stage.toPath(), destination.toPath());
    }

    /** Regular files and directories only, which is all the phone archives contain. */
    private static void untar(InputStream input, File destination, String stripPrefix) throws IOException {
        byte[] header = new byte[512];
        String longName = null;
        String base = destination.getCanonicalPath() + File.separator;
        while (true) {
            if (!readBlock(input, header)) return;
            boolean empty = true;
            for (byte value : header) if (value != 0) { empty = false; break; }
            if (empty) return;
            String name = longName != null ? longName : field(header, 0, 100);
            longName = null;
            String prefix = field(header, 345, 155);
            if (!prefix.isEmpty() && name.equals(field(header, 0, 100))) name = prefix + "/" + name;
            long size = Long.parseLong(field(header, 124, 12).trim().isEmpty() ? "0" : field(header, 124, 12).trim(), 8);
            int mode = Integer.parseInt(field(header, 100, 8).trim().isEmpty() ? "644" : field(header, 100, 8).trim(), 8);
            char type = (char) (header[156] == 0 ? '0' : header[156]);
            if (type == 'L') {
                longName = new String(readExact(input, size), StandardCharsets.UTF_8).replace("\0", "");
                skip(input, (512 - size % 512) % 512);
                continue;
            }
            if (name.startsWith("./")) name = name.substring(2);
            if (!stripPrefix.isEmpty()) {
                if (name.equals(stripPrefix.substring(0, stripPrefix.length() - 1))) name = "";
                else if (name.startsWith(stripPrefix)) name = name.substring(stripPrefix.length());
                else throw new IOException("Unexpected entry in phone archive: " + name);
            }
            File target = new File(destination, name);
            if (!name.isEmpty() && !target.getCanonicalPath().startsWith(base)) throw new IOException("Unsafe path in phone archive.");
            if (type == '5') {
                Files.createDirectories(target.toPath());
            } else if (type == '0' || type == '7') {
                Files.createDirectories(target.getParentFile().toPath());
                try (OutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[65536];
                    long remaining = size;
                    while (remaining > 0) {
                        int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                        if (count < 0) throw new IOException("Truncated phone archive.");
                        output.write(buffer, 0, count);
                        remaining -= count;
                    }
                }
                try { Os.chmod(target.getAbsolutePath(), (mode & 0100) != 0 ? 0700 : 0600); }
                catch (android.system.ErrnoException error) { throw new IOException("Could not set file mode.", error); }
                skip(input, (512 - size % 512) % 512);
                continue;
            } else {
                skip(input, size);
            }
            skip(input, (512 - size % 512) % 512);
        }
    }

    /** The node process with its environment; output goes to server.log. */
    ProcessBuilder command() throws Exception {
        LocalRuntime runtime = new LocalRuntime(context);
        File serverEntry = new File(app, "server/src/index.mjs");
        List<String> args = new ArrayList<>(Arrays.asList("/system/bin/linker64",
            new File(node, "bin/node").getAbsolutePath(), serverEntry.getAbsolutePath()));
        ProcessBuilder builder = new ProcessBuilder(args).directory(app).redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        env.putAll(runtime.phoneHostEnvironment());
        File data = new File(root, "data");
        File projects = new File(context.getFilesDir(), "projects");
        Files.createDirectories(projects.toPath());
        // node's own libraries first; the app's native libraries are needed by the proot wrapper Claude runs in.
        env.put("LD_LIBRARY_PATH", new File(node, "lib").getAbsolutePath() + File.pathSeparator
            + runtime.nativeLibraries().getAbsolutePath());
        env.put("PORT", String.valueOf(PORT));
        env.put("NODE_ENV", "production");
        env.put("FIRST_AGENT_HOST_ID", "phone");
        env.put("FIRST_AGENT_HOST_NAME", "Phone");
        env.put("FIRST_AGENT_WEB_DIST", new File(app, "web").getAbsolutePath());
        env.put("FIRST_AGENT_TASK_PROJECTS", projects.getAbsolutePath());
        env.put("FIRST_AGENT_TASKS_ROOT", new File(data, "tasks").getAbsolutePath());
        env.put("FIRST_AGENT_DATA_DIR", data.getAbsolutePath());
        env.put("FIRST_AGENT_FILE_ROOTS", projects.getAbsolutePath());
        env.put("FIRST_AGENT_DISABLE_BROWSER", "1");
        return builder;
    }

    /** True when the server answers its health check with JSON status "ok". */
    static boolean healthy() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(URL + "api/health").openConnection();
            connection.setConnectTimeout(1500);
            connection.setReadTimeout(1500);
            if (connection.getResponseCode() != 200) return false;
            try (InputStream input = connection.getInputStream()) {
                return "ok".equals(new JSONObject(new String(readAll(input), StandardCharsets.UTF_8)).optString("status"));
            }
        } catch (Exception ignored) {
            return false;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String field(byte[] header, int offset, int length) {
        int end = offset;
        while (end < offset + length && header[end] != 0) end++;
        return new String(header, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static boolean readBlock(InputStream input, byte[] block) throws IOException {
        int read = 0;
        while (read < block.length) {
            int count = input.read(block, read, block.length - read);
            if (count < 0) {
                if (read == 0) return false;
                throw new IOException("Truncated phone archive header.");
            }
            read += count;
        }
        return true;
    }

    private static byte[] readExact(InputStream input, long size) throws IOException {
        if (size > 1 << 20) throw new IOException("Phone archive name is too long.");
        byte[] data = new byte[(int) size];
        int read = 0;
        while (read < data.length) {
            int count = input.read(data, read, data.length - read);
            if (count < 0) throw new IOException("Truncated phone archive.");
            read += count;
        }
        return data;
    }

    private static void skip(InputStream input, long size) throws IOException {
        byte[] buffer = new byte[8192];
        while (size > 0) {
            int count = input.read(buffer, 0, (int) Math.min(buffer.length, size));
            if (count < 0) throw new IOException("Truncated phone archive.");
            size -= count;
        }
    }

    private static byte[] readAll(InputStream input) throws IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        return output.toByteArray();
    }

    static void deleteTree(File target) throws IOException {
        if (!target.exists() && !Files.isSymbolicLink(target.toPath())) return;
        if (target.isDirectory() && !Files.isSymbolicLink(target.toPath())) {
            File[] children = target.listFiles();
            if (children != null) for (File child : children) deleteTree(child);
        }
        Files.deleteIfExists(target.toPath());
    }

    static void appendLog(File log, String text) {
        try {
            if (log.length() > 1024 * 1024) {
                byte[] old = Files.readAllBytes(log.toPath());
                int start = old.length - 512 * 1024;
                Files.write(log.toPath(), Arrays.copyOfRange(old, Math.max(0, start), old.length));
            }
            try (OutputStream output = new FileOutputStream(log, true)) { output.write(text.getBytes(StandardCharsets.UTF_8)); }
        } catch (IOException ignored) {}
    }
}
