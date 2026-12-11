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
import org.json.JSONArray;
import org.json.JSONObject;

final class LocalRuntime {
    static final String CODEX_START = "pocket-codex-start";
    static final String CODEX_END = "pocket-codex-end";
    private static final Pattern ANSI = Pattern.compile("\\x1B\\[[0-?]*[ -/]*[@-~]");

    private final Context context;
    private final File home;
    private final File bin;
    private final File cert;
    private final File libraries;
    private final File terminfo;
    private volatile boolean cancelled;
    private volatile Process active;

    LocalRuntime(Context context) {
        this.context = context.getApplicationContext();
        File files = context.getFilesDir();
        home = new File(files, "home");
        bin = new File(files, "bin");
        cert = new File(files, "cert.pem");
        terminfo = new File(files, "terminfo");
        libraries = new File(context.getApplicationInfo().nativeLibraryDir);
    }

    File home() {
        return home;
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
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"0.5.1\"}}}");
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
                    String kind = payload == null ? "" : payload.optString("type");
                    if (!kind.isEmpty() && !kind.equals("agentMessage") && !kind.equals("userMessage")
                        && !kind.equals("reasoning")) {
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
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"0.5.1\"}}}");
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
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"0.5.1\"}}}");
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
            + "  builtin printf '\\033]0;" + CODEX_START + "\\007'\n"
            + "  command codex -c 'cli_auth_credentials_store=\"file\"' \"$@\"\n"
            + "  local result=$?\n"
            + "  builtin printf '\\033]0;" + CODEX_END + "\\007'\n"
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
        Files.createDirectories(bin.toPath());
        link("codex", "libpocketcodex.so");
        link("bash", "libpocketbash.so");
        link("rg", "libpocketrg.so");
        copyAsset("cert.pem", cert);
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
