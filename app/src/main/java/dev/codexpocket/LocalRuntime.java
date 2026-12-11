package dev.codexpocket;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import org.json.JSONArray;
import org.json.JSONObject;

final class LocalRuntime {
    static final String CODEX_START = "pocket-codex-start";
    static final String CODEX_END = "pocket-codex-end";
    static final String AGENT_START = "pocket-agent-start";
    static final String AGENT_END = "pocket-agent-end";
    private static final Pattern ANSI = Pattern.compile("\\x1B\\[[0-?]*[ -/]*[@-~]");

    private final Context context;
    private final File home;
    private final File bin;
    private final File cert;
    private final File libraries;
    private final File terminfo;
    private final File linuxRoot;
    private final File agentHome;
    private final File agentMarker;
    private volatile boolean cancelled;
    private volatile Process active;

    LocalRuntime(Context context) {
        this.context = context.getApplicationContext();
        File files = context.getFilesDir();
        home = new File(files, "home");
        bin = new File(files, "bin");
        cert = new File(files, "cert.pem");
        terminfo = new File(files, "terminfo");
        linuxRoot = new File(files, "agents/alpine");
        agentHome = new File(files, "agents/home");
        agentMarker = new File(linuxRoot, "var/lib/codex-pocket/agents-installed");
        libraries = new File(context.getApplicationInfo().nativeLibraryDir);
    }

    File home() {
        return home;
    }

    boolean agentToolsInstalled() {
        return agentMarker.isFile()
            && Files.exists(new File(linuxRoot, "usr/bin/claude").toPath(), LinkOption.NOFOLLOW_LINKS)
            && Files.exists(new File(linuxRoot, "usr/bin/opencode").toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    void installAgentTools(Consumer<String> progress) throws Exception {
        if (agentToolsInstalled()) return;
        Files.createDirectories(agentHome.toPath());
        File archive = new File(context.getCacheDir(), "alpine-minirootfs-3.23.8-aarch64.tar.gz");
        downloadVerified("https://dl-cdn.alpinelinux.org/alpine/v3.23/releases/aarch64/alpine-minirootfs-3.23.8-aarch64.tar.gz",
            archive, "3f1bd6811370264cc363bb991ff15ac67621b239ea6e25ff2eb22af3d0641473", progress);
        if (!new File(linuxRoot, "sbin/apk").isFile()) {
            if (!linuxRoot.exists() && !linuxRoot.mkdirs()) throw new IOException("Could not create Linux runtime folder.");
            progress.accept("Preparing Alpine Linux…");
            unpackRootfs(archive, linuxRoot);
            File resolver = new File(linuxRoot, "etc/resolv.conf");
            Files.write(resolver.toPath(), (systemDns() + "\n").getBytes(StandardCharsets.UTF_8));
        }
        progress.accept("Installing Node.js and agent CLIs…");
        int code = runLinux(null, "/root", true,
            "apk update && apk add --no-cache bash nodejs npm ca-certificates git ripgrep libstdc++ libgcc && "
                + "npm install --global --omit=dev @anthropic-ai/claude-code@2.1.341 opencode-ai@1.19.6",
            progress);
        if (code != 0) throw new IOException("Agent runtime installation failed with exit code " + code + ".");
        Files.createDirectories(agentMarker.toPath().getParent());
        Files.write(agentMarker.toPath(), "Claude Code and OpenCode installed\n".getBytes(StandardCharsets.UTF_8));
        ensureAgentCommands();
    }

    int askAgent(String provider, File project, String session, String model, String effort, String prompt,
                 List<File> attachments, Consumer<String> event) throws Exception {
        prepare(project);
        if (!agentToolsInstalled()) throw new IOException("Install Claude Code and OpenCode from Agent tools first.");
        String id = session == null || session.isEmpty() ? UUID.randomUUID().toString() : session;
        List<String> args = prootArgs(project, "/workspace", false);
        String command;
        if (provider.equals("Claude Code")) {
            StringBuilder cli = new StringBuilder("claude --print --verbose --output-format stream-json --permission-mode bypassPermissions");
            if (session == null || session.isEmpty()) cli.append(" --session-id ").append(shellQuote(id));
            else cli.append(" --resume ").append(shellQuote(session));
            if (!model.isEmpty()) cli.append(" --model ").append(shellQuote(model));
            if (!effort.isEmpty()) cli.append(" --effort ").append(shellQuote(effort));
            cli.append(' ').append(shellQuote(withAttachmentPaths(project, prompt, attachments)));
            command = cli.toString();
        } else {
            StringBuilder cli = new StringBuilder("opencode run --format json --dir /workspace");
            if (session != null && !session.isEmpty()) cli.append(" --continue");
            if (!model.isEmpty()) cli.append(" --model ").append(shellQuote(model));
            cli.append(' ').append(shellQuote(withAttachmentPaths(project, prompt, attachments)));
            command = cli.toString();
        }
        args.add("/bin/sh"); args.add("-lc"); args.add(command);
        ProcessBuilder builder = new ProcessBuilder(args).directory(project).redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        configure(env);
        env.put("PROOT_LOADER", executable("libpocketprootloader.so"));
        env.put("PROOT_TMP_DIR", context.getCacheDir().getAbsolutePath());
        env.put("PROOT_NO_SECCOMP", "1");
        env.put("HOME", "/root");
        env.put("TMPDIR", "/tmp");
        env.put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        env.put("SSL_CERT_FILE", "/etc/ssl/cert.pem");
        Process process = builder.start();
        active = process;
        Handler timeout = new Handler(Looper.getMainLooper());
        Runnable limit = process::destroyForcibly;
        timeout.postDelayed(limit, 10 * 60_000L);
        StringBuilder answer = new StringBuilder();
        String sessionId = id;
        try (BufferedReader input = reader(process)) {
            String line;
            while (!cancelled && (line = input.readLine()) != null) {
                JSONObject item = SessionHistory.parse(line);
                if (item == null) { if (!line.trim().isEmpty()) event.accept(line); continue; }
                if (provider.equals("Claude Code")) {
                    if (item.has("session_id")) sessionId = item.optString("session_id", id);
                    if (item.optString("type").equals("assistant")) {
                        JSONObject message = item.optJSONObject("message");
                        JSONArray blocks = message == null ? null : message.optJSONArray("content");
                        for (int i = 0; blocks != null && i < blocks.length(); i++) {
                            JSONObject block = blocks.optJSONObject(i);
                            if (block == null || !block.optString("type").equals("tool_use")) continue;
                            event.accept(new JSONObject().put("type", "tool.activity").put("item",
                                new JSONObject().put("type", "agentTool").put("name", block.optString("name"))
                                    .put("input", block.optJSONObject("input"))).toString());
                        }
                    } else if (item.optString("type").equals("result")) {
                        String text = item.optString("result");
                        if (!text.isEmpty()) answer.append(text);
                    }
                } else {
                    String type = item.optString("type");
                    if (item.has("sessionID")) sessionId = item.optString("sessionID", sessionId);
                    JSONObject part = item.optJSONObject("part");
                    if (type.equals("text") && part != null) answer.append(part.optString("text"));
                    if (type.equals("tool_use") || (part != null && part.optString("type").equals("tool"))) {
                        event.accept(new JSONObject().put("type", "tool.activity").put("item",
                            new JSONObject().put("type", "agentTool").put("name", part == null ? type : part.optString("tool"))
                                .put("state", part == null ? new JSONObject() : part.optJSONObject("state"))).toString());
                    }
                }
                event.accept(new JSONObject().put("type", "agent.session").put("session_id", sessionId).toString());
            }
            if (cancelled) throw new IOException("Operation stopped.");
            int exit = process.waitFor();
            if (exit == 0 && answer.length() > 0) event.accept(new JSONObject().put("type", "item.completed")
                .put("item", new JSONObject().put("type", "agent_message").put("id", sessionId)
                    .put("text", answer.toString())).toString());
            return exit;
        } finally {
            timeout.removeCallbacks(limit);
            close(process);
        }
    }

    List<String> agentModels(File project) throws Exception {
        List<String> models = new ArrayList<>();
        int exit = runLinux(project, "/workspace", false, "opencode models", line -> {
            String value = line.trim();
            if (value.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.:/-]+")) models.add(value);
        });
        if (exit != 0) throw new IOException("Could not load OpenCode model list.");
        return models;
    }

    private String withAttachmentPaths(File project, String prompt, List<File> attachments) {
        if (attachments.isEmpty()) return prompt;
        StringBuilder value = new StringBuilder(prompt).append("\n\nAttached files in this project:");
        for (File file : attachments) value.append("\n- /workspace/")
            .append(project.toPath().relativize(file.toPath()).toString());
        return value.toString();
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private void downloadVerified(String address, File destination, String expected, Consumer<String> progress) throws Exception {
        if (destination.isFile() && expected.equals(sha256(destination))) return;
        progress.accept("Downloading the 4 MB Linux base…");
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(60000);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Could not download the Linux runtime.");
            File partial = new File(destination.getParentFile(), destination.getName() + ".part");
            try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(partial)) {
                byte[] bytes = new byte[32768];
                int count;
                while ((count = input.read(bytes)) != -1) output.write(bytes, 0, count);
            }
            if (!expected.equals(sha256(partial))) {
                Files.deleteIfExists(partial.toPath());
                throw new IOException("Linux runtime checksum did not match.");
            }
            Files.move(partial.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            connection.disconnect();
        }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = Files.newInputStream(file.toPath())) {
            byte[] bytes = new byte[32768];
            int count;
            while ((count = input.read(bytes)) != -1) digest.update(bytes, 0, count);
        }
        StringBuilder value = new StringBuilder();
        for (byte item : digest.digest()) value.append(String.format(java.util.Locale.ROOT, "%02x", item & 255));
        return value.toString();
    }

    private void unpackRootfs(File archive, File destination) throws Exception {
        try (InputStream raw = Files.newInputStream(archive.toPath()); GZIPInputStream gzip = new GZIPInputStream(raw)) {
            byte[] header = new byte[512];
            byte[] buffer = new byte[32768];
            while (readBlock(gzip, header)) {
                boolean empty = true;
                for (byte value : header) if (value != 0) { empty = false; break; }
                if (empty) break;
                String name = tarString(header, 0, 100);
                String prefix = tarString(header, 345, 155);
                if (!prefix.isEmpty()) name = prefix + "/" + name;
                long length = tarNumber(header, 124, 12);
                int mode = (int) tarNumber(header, 100, 8);
                int type = header[156] & 255;
                String link = tarString(header, 157, 100);
                String clean = name;
                while (clean.startsWith("./")) clean = clean.substring(2);
                if (clean.isEmpty()) { skipTar(gzip, length); continue; }
                File target = new File(destination, clean);
                String base = destination.getCanonicalPath() + File.separator;
                if (!target.getCanonicalPath().startsWith(base)) throw new IOException("Unsafe path in Linux root archive.");
                File parent = target.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) throw new IOException("Could not extract Linux runtime.");
                if (type == '5') {
                    if (!target.isDirectory() && !target.mkdirs()) throw new IOException("Could not create Linux folder.");
                    skipTar(gzip, length);
                } else if (type == '2') {
                    skipTar(gzip, length);
                    if (!Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS)) Os.symlink(link, target.getAbsolutePath());
                } else if (type == '1') {
                    skipTar(gzip, length);
                    File source = new File(destination, link.replaceFirst("^\\./", ""));
                    if (source.exists() && !target.exists()) Os.link(source.getAbsolutePath(), target.getAbsolutePath());
                } else if (type == 0 || type == '0') {
                    try (OutputStream output = new BufferedOutputStream(new FileOutputStream(target))) {
                        long remaining = length;
                        while (remaining > 0) {
                            int count = gzip.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                            if (count < 0) throw new IOException("Truncated Linux root archive.");
                            output.write(buffer, 0, count);
                            remaining -= count;
                        }
                    }
                    Os.chmod(target.getAbsolutePath(), mode & 0777);
                    skipTar(gzip, (512 - (length % 512)) % 512);
                } else {
                    skipTar(gzip, length);
                }
            }
        }
    }

    private static boolean readBlock(InputStream input, byte[] buffer) throws IOException {
        int offset = 0;
        while (offset < buffer.length) {
            int count = input.read(buffer, offset, buffer.length - offset);
            if (count < 0) return offset == 0 ? false : throwTruncated();
            offset += count;
        }
        return true;
    }

    private static boolean throwTruncated() throws IOException { throw new IOException("Truncated Linux root archive header."); }

    private static void skipTar(InputStream input, long size) throws IOException {
        long remaining = size + (512 - (size % 512)) % 512;
        while (remaining > 0) {
            long count = input.skip(remaining);
            if (count == 0) { if (input.read() < 0) throw new IOException("Truncated Linux root archive."); count = 1; }
            remaining -= count;
        }
    }

    private static String tarString(byte[] data, int offset, int length) throws IOException {
        int end = offset;
        while (end < offset + length && data[end] != 0) end++;
        return new String(data, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static long tarNumber(byte[] data, int offset, int length) throws IOException {
        long value = 0;
        for (int i = offset; i < offset + length && data[i] != 0 && data[i] != ' '; i++) {
            if (data[i] < '0' || data[i] > '7') throw new IOException("Invalid Linux root archive number.");
            value = (value << 3) + data[i] - '0';
        }
        return value;
    }

    private String systemDns() {
        for (String property : new String[]{"net.dns1", "net.dns2"}) {
            try {
                Process getprop = new ProcessBuilder("/system/bin/getprop", property).start();
                byte[] result = new byte[128];
                int count = getprop.getInputStream().read(result);
                String value = count <= 0 ? "" : new String(result, 0, count, StandardCharsets.UTF_8).trim();
                getprop.waitFor();
                if (value.matches("[0-9a-fA-F:.]+")) return "nameserver " + value;
            } catch (Exception ignored) {}
        }
        return "nameserver 1.1.1.1\nnameserver 8.8.8.8";
    }

    private int runLinux(File project, String cwd, boolean root, String script, Consumer<String> output) throws Exception {
        Files.createDirectories(agentHome.toPath());
        ensureAgentCommands();
        List<String> args = prootArgs(project, cwd, root);
        args.add("/bin/sh"); args.add("-lc"); args.add(script);
        ProcessBuilder builder = new ProcessBuilder(args).redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        configure(env);
        env.put("PROOT_LOADER", executable("libpocketprootloader.so"));
        env.put("PROOT_TMP_DIR", context.getCacheDir().getAbsolutePath());
        env.put("PROOT_NO_SECCOMP", "1");
        env.put("HOME", "/root");
        env.put("TMPDIR", "/tmp");
        env.put("PATH", "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin");
        env.put("SSL_CERT_FILE", "/etc/ssl/cert.pem");
        Process process = builder.start();
        active = process;
        try (BufferedReader reader = reader(process)) {
            String line;
            while ((line = reader.readLine()) != null) output.accept(line);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
            active = null;
        }
        return process.waitFor();
    }

    private List<String> prootArgs(File project, String cwd, boolean root) {
        List<String> args = new ArrayList<>();
        args.add(executable("libpocketproot.so"));
        if (root) args.add("-0");
        args.add("-r"); args.add(linuxRoot.getAbsolutePath());
        args.add("-b"); args.add("/dev");
        args.add("-b"); args.add("/proc");
        args.add("-b"); args.add(agentHome.getAbsolutePath() + ":/root");
        if (project != null) { args.add("-b"); args.add(project.getAbsolutePath() + ":/workspace"); }
        args.add("-w"); args.add(cwd);
        return args;
    }

    private void ensureAgentCommands() throws IOException {
        File marker = new File(linuxRoot, "sbin/apk");
        if (!marker.isFile()) return;
        Files.createDirectories(bin.toPath());
        File claude = new File(bin, "claude");
        File opencode = new File(bin, "opencode");
        writeAgentWrapper(claude, "/usr/bin/claude");
        writeAgentWrapper(opencode, "/usr/bin/opencode");
    }

    private void writeAgentWrapper(File file, String command) throws IOException {
        String body = "#!/system/bin/sh\n"
            + "export PROOT_LOADER='" + executable("libpocketprootloader.so") + "'\n"
            + "export PROOT_TMP_DIR='" + context.getCacheDir().getAbsolutePath() + "'\n"
            + "export PROOT_NO_SECCOMP=1\n"
            + "export HOME=/root TMPDIR=/tmp PATH=/usr/local/bin:/usr/bin:/bin SSL_CERT_FILE=/etc/ssl/cert.pem\n"
            + "exec '" + executable("libpocketproot.so") + "' -r '" + linuxRoot.getAbsolutePath()
            + "' -b /dev -b /proc -b '" + agentHome.getAbsolutePath() + ":/root' -b \"$PWD:/workspace\" -w /workspace '"
            + command + "' \"$@\"\n";
        Files.write(file.toPath(), body.getBytes(StandardCharsets.UTF_8));
        try { Os.chmod(file.getAbsolutePath(), 0700); }
        catch (android.system.ErrnoException error) { throw new IOException("Could not prepare agent command.", error); }
    }

    int ask(File project, String thread, String model, String effort, String prompt,
            List<File> images, List<File> files, Consumer<String> line) throws Exception {
        Process process = openCodex(project, "app-server", "--listen", "stdio://");
        Handler timeout = new Handler(Looper.getMainLooper());
        Runnable limit = () -> process.destroyForcibly();
        timeout.postDelayed(limit, 10 * 60_000L);
        try (BufferedReader input = reader(process);
             BufferedWriter output = new BufferedWriter(new OutputStreamWriter(
                 process.getOutputStream(), StandardCharsets.UTF_8))) {
            send(output, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"0.5.3\"}}}");
            response(input, 1);
            send(output, "{\"jsonrpc\":\"2.0\",\"method\":\"initialized\"}");
            String threadId = thread;
            if (threadId.isEmpty()) {
                JSONObject params = new JSONObject();
                params.put("cwd", project.getAbsolutePath());
                params.put("approvalPolicy", "on-request");
                params.put("sandbox", "workspaceWrite");
                if (!model.isEmpty()) params.put("model", model);
                JSONObject started = rpc(input, output, 2, "thread/start", params);
                threadId = started.getJSONObject("thread").getString("id");
                line.accept(new JSONObject().put("type", "thread.started")
                    .put("thread_id", threadId).toString());
            } else {
                JSONObject params = new JSONObject().put("threadId", threadId)
                    .put("cwd", project.getAbsolutePath());
                if (!model.isEmpty()) params.put("model", model);
                rpc(input, output, 2, "thread/resume", params);
            }

            JSONArray content = new JSONArray();
            content.put(new JSONObject().put("type", "text").put("text", prompt));
            for (File image : images) content.put(new JSONObject().put("type", "localImage")
                .put("path", image.getAbsolutePath()));
            for (File file : files) content.put(new JSONObject().put("type", "text")
                .put("text", "Attached file available in the project workspace: " + file.getAbsolutePath()));
            JSONObject turn = new JSONObject().put("threadId", threadId).put("input", content)
                .put("cwd", project.getAbsolutePath());
            if (!model.isEmpty()) turn.put("model", model);
            if (!effort.isEmpty()) turn.put("effort", effort);
            rpc(input, output, 3, "turn/start", turn);

            Map<String, StringBuilder> messages = new HashMap<>();
            String lineValue;
            while (!cancelled && (lineValue = input.readLine()) != null) {
                JSONObject event = SessionHistory.parse(lineValue);
                if (event == null) continue;
                String method = event.optString("method");
                JSONObject params = event.optJSONObject("params");
                if (event.has("error")) {
                    JSONObject error = event.optJSONObject("error");
                    line.accept(new JSONObject().put("type", "turn.failed")
                        .put("error", error == null ? new JSONObject().put("message", "Codex request failed.") : error).toString());
                    return 1;
                }
                if (params == null) continue;
                if (method.equals("item/agentMessage/delta")) {
                    String id = params.optString("itemId", "message");
                    messages.computeIfAbsent(id, ignored -> new StringBuilder())
                        .append(params.optString("delta"));
                } else if (method.equals("item/completed")) {
                    JSONObject item = params.optJSONObject("item");
                    JSONObject payload = item == null ? null : item.optJSONObject("payload");
                    String kind = payload == null ? (item == null ? "" : item.optString("type")) : payload.optString("type");
                    if (!kind.isEmpty() && !kind.equals("agentMessage") && !kind.equals("userMessage")
                        && !kind.equals("reasoning") && !kind.equals("agent_message")
                        && !kind.equals("user_message")) {
                        line.accept(new JSONObject().put("type", "tool.activity")
                            .put("item", item).toString());
                    }
                } else if (method.equals("turn/failed")) {
                    JSONObject error = params.optJSONObject("error");
                    line.accept(new JSONObject().put("type", "turn.failed")
                        .put("error", error == null ? new JSONObject().put("message", "Turn failed.") : error).toString());
                    return 1;
                } else if (method.equals("turn/completed")) {
                    JSONObject completedTurn = params.optJSONObject("turn");
                    String turnStatus = completedTurn == null ? "completed" : completedTurn.optString("status", "completed");
                    if (!turnStatus.equals("completed")) {
                        JSONObject error = completedTurn == null ? null : completedTurn.optJSONObject("error");
                        line.accept(new JSONObject().put("type", "turn.failed").put("error",
                            error == null ? new JSONObject().put("message", "Turn " + turnStatus + ".") : error).toString());
                        return 1;
                    }
                    for (Map.Entry<String, StringBuilder> message : messages.entrySet()) {
                        line.accept(new JSONObject().put("type", "item.completed").put("item",
                            new JSONObject().put("type", "agent_message").put("id", message.getKey())
                                .put("text", message.getValue().toString())).toString());
                    }
                    return 0;
                }
            }
            if (cancelled) throw new IOException("Operation stopped.");
            throw new IOException("Codex closed the App Server connection before the turn finished.");
        } finally {
            timeout.removeCallbacks(limit);
            close(process);
        }
    }

    int codex(File project, String input, Consumer<String> line, String... args) throws Exception {
        Process process = openCodex(project, args);
        try {
            try (OutputStream stdin = process.getOutputStream()) {
                if (input != null) stdin.write(input.getBytes(StandardCharsets.UTF_8));
            }
            try (BufferedReader stdout = reader(process)) {
                String value;
                while ((value = stdout.readLine()) != null) line.accept(clean(value));
            }
            return process.waitFor();
        } finally {
            close(process);
        }
    }

    JSONArray models(File project) throws Exception {
        Process process = openCodex(project, "app-server", "--listen", "stdio://");
        Handler timeout = new Handler(Looper.getMainLooper());
        Runnable limit = () -> process.destroyForcibly();
        timeout.postDelayed(limit, 18_000);
        try (BufferedReader input = reader(process);
             BufferedWriter output = new BufferedWriter(new OutputStreamWriter(
                 process.getOutputStream(), StandardCharsets.UTF_8))) {
            send(output, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"0.5.3\"}}}");
            response(input, 1);
            send(output, "{\"jsonrpc\":\"2.0\",\"method\":\"initialized\"}");
            send(output, "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"model/list\","
                + "\"params\":{\"limit\":100,\"includeHidden\":false}}");
            return response(input, 2).getJSONArray("data");
        } finally {
            timeout.removeCallbacks(limit);
            close(process);
        }
    }

    JSONObject rateLimits(File project) throws Exception {
        Process process = openCodex(project, "app-server", "--listen", "stdio://");
        Handler timeout = new Handler(Looper.getMainLooper());
        Runnable limit = () -> process.destroyForcibly();
        timeout.postDelayed(limit, 18_000);
        try (BufferedReader input = reader(process);
             BufferedWriter output = new BufferedWriter(new OutputStreamWriter(
                 process.getOutputStream(), StandardCharsets.UTF_8))) {
            send(output, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"0.5.3\"}}}");
            response(input, 1);
            send(output, "{\"jsonrpc\":\"2.0\",\"method\":\"initialized\"}");
            return rpc(input, output, 2, "account/rateLimits/read", new JSONObject());
        } finally {
            timeout.removeCallbacks(limit);
            close(process);
        }
    }

    private static JSONObject rpc(BufferedReader input, BufferedWriter output, int id,
                                  String method, JSONObject params) throws Exception {
        send(output, new JSONObject().put("jsonrpc", "2.0").put("id", id)
            .put("method", method).put("params", params).toString());
        return response(input, id);
    }

    private static void send(BufferedWriter output, String json) throws IOException {
        output.write(json);
        output.newLine();
        output.flush();
    }

    private static JSONObject response(BufferedReader input, int id) throws Exception {
        String line;
        while ((line = input.readLine()) != null) {
            JSONObject event = SessionHistory.parse(line);
            if (event == null || event.optInt("id", -1) != id || event.has("method")) continue;
            JSONObject error = event.optJSONObject("error");
            if (error != null) throw new IOException(error.optString("message", "Request failed."));
            return event.getJSONObject("result");
        }
        throw new IOException("Codex did not return its model catalog.");
    }

    TerminalSession terminal(File project, TerminalSessionClient client) throws Exception {
        prepare(project);
        File rc = new File(home, ".pocket-terminalrc");
        String startup = "if [[ -f ~/.bashrc ]]; then source ~/.bashrc; fi\n"
            + "PS1='\\u:\\W\\$ '\n"
            + "codex() {\n"
            + "  builtin printf '\\033]0;" + AGENT_START + "\\007'\n"
            + "  builtin printf '\\033]0;" + CODEX_START + "\\007'\n"
            + "  command codex -c 'cli_auth_credentials_store=\"file\"' \"$@\"\n"
            + "  local result=$?\n"
            + "  builtin printf '\\033]0;" + CODEX_END + "\\007'\n"
            + "  builtin printf '\\033]0;" + AGENT_END + "\\007'\n"
            + "  return \"$result\"\n"
            + "}\n"
            + "claude() {\n"
            + "  builtin printf '\\033]0;" + AGENT_START + "\\007'\n"
            + "  command claude \"$@\"\n"
            + "  local result=$?\n"
            + "  builtin printf '\\033]0;" + AGENT_END + "\\007'\n"
            + "  return \"$result\"\n"
            + "}\n"
            + "opencode() {\n"
            + "  builtin printf '\\033]0;" + AGENT_START + "\\007'\n"
            + "  command opencode \"$@\"\n"
            + "  local result=$?\n"
            + "  builtin printf '\\033]0;" + AGENT_END + "\\007'\n"
            + "  return \"$result\"\n"
            + "}\n";
        Files.write(rc.toPath(), startup.getBytes(StandardCharsets.UTF_8));
        File type = new File(terminfo, "x/xterm-256color");
        Files.createDirectories(type.toPath().getParent());
        copyAsset("xterm-256color", type);
        Map<String, String> env = new HashMap<>(System.getenv());
        configure(env);
        env.remove("NO_COLOR");
        env.put("TERM", "xterm-256color");
        env.put("COLORTERM", "truecolor");
        env.put("TERMINFO", terminfo.getAbsolutePath());
        String[] entries = env.entrySet().stream().map(pair -> pair.getKey() + "=" + pair.getValue())
            .toArray(String[]::new);
        String shell = executable("libpocketbash.so");
        String[] args = {"bash", "--noprofile", "--rcfile", rc.getAbsolutePath(), "-i"};
        return new TerminalSession(shell, project.getAbsolutePath(), args, entries, 3000, client);
    }

    private Process openCodex(File project, String... args) throws Exception {
        prepare(project);
        if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException("Operation stopped.");
        List<String> command = new ArrayList<>(Arrays.asList(
            executable("libpocketcodex.so"), "-c", "cli_auth_credentials_store=\"file\""));
        command.addAll(Arrays.asList(args));
        ProcessBuilder builder = new ProcessBuilder(command).directory(project).redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        configure(env);
        env.put("TERM", "dumb");
        env.put("NO_COLOR", "1");
        Process process = builder.start();
        active = process;
        if (cancelled) process.destroyForcibly();
        return process;
    }

    private void configure(Map<String, String> env) {
        env.put("HOME", home.getAbsolutePath());
        env.put("TMPDIR", context.getCacheDir().getAbsolutePath());
        env.put("PATH", bin + ":/system/bin");
        env.put("SHELL", new File(bin, "bash").getAbsolutePath());
        env.put("LD_LIBRARY_PATH", libraries.getAbsolutePath());
        env.put("SSL_CERT_FILE", cert.getAbsolutePath());
        env.put("CODEX_CA_CERTIFICATE", cert.getAbsolutePath());
    }

    void allowProcess() {
        cancelled = false;
    }

    void stop() {
        cancelled = true;
        Process process = active;
        if (process != null) process.destroyForcibly();
    }

    private void close(Process process) {
        if (process.isAlive()) process.destroyForcibly();
        active = null;
    }

    private static BufferedReader reader(Process process) {
        return new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
    }

    private static String clean(String line) {
        return ANSI.matcher(line).replaceAll("");
    }

    private void prepare(File project) throws Exception {
        Files.createDirectories(project.toPath());
        Files.createDirectories(home.toPath());
        Files.createDirectories(agentHome.toPath());
        Files.createDirectories(bin.toPath());
        link("codex", "libpocketcodex.so");
        link("bash", "libpocketbash.so");
        link("rg", "libpocketrg.so");
        copyAsset("cert.pem", cert);
        ensureAgentCommands();
    }

    private void copyAsset(String name, File target) throws IOException {
        if (target.isFile()) return;
        try (InputStream asset = context.getAssets().open(name)) {
            Files.copy(asset, target.toPath());
        }
    }

    private String executable(String name) {
        return new File(libraries, name).getAbsolutePath();
    }

    private void link(String name, String library) throws Exception {
        File link = new File(bin, name);
        String target = executable(library);
        if (Files.isSymbolicLink(link.toPath())
            && Files.readSymbolicLink(link.toPath()).toString().equals(target)) return;
        if (Files.exists(link.toPath(), LinkOption.NOFOLLOW_LINKS)) Files.delete(link.toPath());
        Os.symlink(target, link.getAbsolutePath());
    }
}
