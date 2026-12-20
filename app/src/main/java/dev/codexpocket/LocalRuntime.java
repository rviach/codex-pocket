package dev.codexpocket;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.system.Os;
import android.util.Log;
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
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.RandomAccessFile;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import org.tukaani.xz.XZInputStream;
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
    private final File codexRoot;
    private final File antigravityRoot;
    private final File antigravityHome;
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
        codexRoot = new File(files, "codex");
        antigravityRoot = new File(files, "agents/antigravity");
        antigravityHome = new File(files, "agents/antigravity-home");
        libraries = new File(context.getApplicationInfo().nativeLibraryDir);
    }

    File home() {
        return home;
    }

    File agentHome() {
        return agentHome;
    }

    boolean providerInstalled(String provider) {
        return !installedProviderVersion(provider).isEmpty();
    }

    String installedProviderVersion(String provider) {
        try {
            if (provider.equals("Antigravity")) {
                File marker = new File(antigravityRoot, "current");
                String version = marker.isFile()
                    ? new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8).trim() : "";
                return !version.isEmpty() && new File(antigravityRoot, "versions/" + version + "/agy").isFile()
                    ? version : "";
            }
            File marker = provider.equals("Codex") ? new File(codexRoot, "current")
                : new File(linuxRoot, "var/lib/codex-pocket/" + providerKey(provider) + "-version");
            String version = marker.isFile()
                ? new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8).trim()
                : installedNpmVersion(provider);
            if (version.isEmpty()) return "";
            if (provider.equals("Codex")) {
                File directory = new File(codexRoot, "versions/" + version);
                return isElfExecutable(new File(directory, "codex"))
                    && new File(directory, "libcodexmodehost_.so").isFile()
                    ? version : "";
            }
            return providerBinary(provider).isFile() ? version : "";
        } catch (Exception ignored) { return ""; }
    }

    private String installedNpmVersion(String provider) throws Exception {
        if (!providerBinary(provider).isFile()) return "";
        File metadata = providerMetadata(provider);
        if (metadata == null || !metadata.isFile()) return "";
        String version = new JSONObject(new String(Files.readAllBytes(metadata.toPath()), StandardCharsets.UTF_8))
            .optString("version", "");
        if (!version.matches("[0-9A-Za-z.+_-]+")) return "";
        File marker = new File(linuxRoot, "var/lib/codex-pocket/" + providerKey(provider) + "-version");
        Files.createDirectories(marker.getParentFile().toPath());
        Files.write(marker.toPath(), (version + "\n").getBytes(StandardCharsets.UTF_8));
        return version;
    }

    private File providerBinary(String provider) {
        String command = provider.equals("Claude Code") ? "claude" : "opencode";
        for (String directory : new String[]{"usr/local/bin", "usr/bin", "bin"}) {
            File candidate = new File(linuxRoot, directory + "/" + command);
            if (candidate.isFile()) return candidate;
        }
        return new File(linuxRoot, "usr/local/bin/" + command);
    }

    private File providerMetadata(String provider) {
        String packagePath = provider.equals("Claude Code")
            ? "lib/node_modules/@anthropic-ai/claude-code/package.json"
            : "lib/node_modules/@opencode/cli/package.json";
        for (String prefix : new String[]{"usr/local", "usr"}) {
            File candidate = new File(linuxRoot, prefix + "/" + packagePath);
            if (candidate.isFile()) return candidate;
        }
        return null;
    }

    List<String> providerVersions(String provider) throws Exception {
        List<String> versions = new ArrayList<>();
        String installed = installedProviderVersion(provider);
        if (provider.equals("Codex")) {
            String latest = codexRelease().version;
            versions.add(latest);
            File directory = new File(codexRoot, "versions");
            File[] local = directory.listFiles(File::isDirectory);
            if (local != null) for (File version : local) {
                if (new File(version, "codex").isFile() && !versions.contains(version.getName())) versions.add(version.getName());
            }
            Collections.sort(versions, (left, right) -> compareVersions(right, left));
        } else if (provider.equals("Antigravity")) {
            String latest = antigravityRelease().version;
            versions.add(latest);
            File directory = new File(antigravityRoot, "versions");
            File[] local = directory.listFiles(File::isDirectory);
            if (local != null) for (File version : local) {
                if (new File(version, "agy").isFile() && !versions.contains(version.getName())) {
                    versions.add(version.getName());
                }
            }
            Collections.sort(versions, (left, right) -> compareVersions(right, left));
        } else {
            String packageName = provider.equals("Claude Code") ? "@anthropic-ai/claude-code" : "@opencode/cli";
            versions.addAll(npmVersions(packageName));
            if (versions.size() > 15) versions = new ArrayList<>(versions.subList(0, 15));
        }
        if (!installed.isEmpty() && !versions.contains(installed)) versions.add(installed);
        return versions;
    }

    void installProvider(String provider, String version, Consumer<String> progress) throws Exception {
        if (version == null || !version.matches("[0-9A-Za-z.+_-]+")) throw new IOException("Invalid provider version.");
        if (provider.equals("Codex")) {
            installCodex(version, progress);
            return;
        }
        if (provider.equals("Antigravity")) {
            installAntigravity(version, progress);
            return;
        }
        ensureLinuxBase(progress);
        String packageName = provider.equals("Claude Code") ? "@anthropic-ai/claude-code" : "opencode-ai";
        prepareAlpinePackages(progress);
        progress.accept("Installing " + provider + " " + version + "…");
        int code;
        String main = "file:///var/cache/pocket-packages/main";
        String community = "file:///var/cache/pocket-packages/community";
        String apkScript = "cp /etc/apk/repositories /tmp/pocket-apk-repositories && "
            + "printf '%s\\n' " + shellQuote(main) + " " + shellQuote(community)
            + " > /etc/apk/repositories && "
            + "trap 'cp /tmp/pocket-apk-repositories /etc/apk/repositories; rm -f /tmp/pocket-apk-repositories' EXIT && "
            + "chmod u+rwx /lib/apk/db /var/cache/apk && chmod u+rw /lib/apk/db/installed /lib/apk/db/triggers && "
            + "apk --no-network update && "
            + "apk --no-network add bash nodejs npm git git-init-template ripgrep libstdc++ libgcc";
        code = runLinux(null, "/root", true, apkScript, progress, false);
        if (code != 0) throw new IOException(provider + " installation failed with exit code " + code + ".");
        code = runLinux(null, "/root", true,
            "npm uninstall --global " + shellQuote(packageName) + " >/dev/null 2>&1 || true; "
                + "npm install --global --prefix /usr/local --omit=dev " + shellQuote(packageName + "@" + version), progress);
        if (code != 0) throw new IOException(provider + " installation failed with exit code " + code + ".");
        File marker = new File(linuxRoot, "var/lib/codex-pocket/" + providerKey(provider) + "-version");
        Files.createDirectories(marker.getParentFile().toPath());
        Files.write(marker.toPath(), (version + "\n").getBytes(StandardCharsets.UTF_8));
        ensureAgentCommands();
    }

    void removeProvider(String provider, Consumer<String> progress) throws Exception {
        if (provider.equals("Codex")) {
            String version = installedProviderVersion(provider);
            File active = new File(bin, "codex");
            Files.deleteIfExists(active.toPath());
            deleteTree(codexRoot);
            if (!version.isEmpty()) Files.deleteIfExists(new File(context.getCacheDir(), "codex-" + version + ".deb").toPath());
            return;
        }
        if (provider.equals("Antigravity")) {
            String version = installedProviderVersion(provider);
            deleteTree(new File(antigravityRoot, "versions"));
            Files.deleteIfExists(new File(antigravityRoot, "current").toPath());
            Files.deleteIfExists(new File(bin, "agy").toPath());
            if (!version.isEmpty()) Files.deleteIfExists(
                new File(context.getCacheDir(), "antigravity-cli-" + version + ".tar.gz").toPath());
            return;
        }
        if (!new File(linuxRoot, "sbin/apk").isFile()) return;
        String packageName = provider.equals("Claude Code") ? "@anthropic-ai/claude-code" : "opencode-ai";
        int code = runLinux(null, "/root", true,
            "npm uninstall --global " + shellQuote(packageName) + " && npm cache clean --force", progress);
        if (code != 0) throw new IOException("Could not remove " + provider + ".");
        Files.deleteIfExists(new File(linuxRoot, "var/lib/codex-pocket/" + providerKey(provider) + "-version").toPath());
    }

    private static String providerKey(String provider) {
        if (provider.equals("Claude Code")) return "claude";
        if (provider.equals("OpenCode")) return "opencode";
        if (provider.equals("Antigravity")) return "antigravity";
        return "codex";
    }

    private static final class AlpinePackage {
        final String name;
        final String version;
        final String architecture;
        final String dependencies;
        final String provides;
        final long size;
        final String repository;

        AlpinePackage(Map<String, String> fields, String repository) {
            name = fields.getOrDefault("P", "");
            version = fields.getOrDefault("V", "");
            architecture = fields.getOrDefault("A", "");
            dependencies = fields.getOrDefault("D", "");
            provides = fields.getOrDefault("p", "");
            long packageSize;
            try { packageSize = Long.parseLong(fields.getOrDefault("S", "0")); }
            catch (NumberFormatException ignored) { packageSize = 0; }
            size = packageSize;
            this.repository = repository;
        }

        String archiveName() { return name + "-" + version + ".apk"; }
    }

    private List<AlpinePackage> prepareAlpinePackages(Consumer<String> progress) throws Exception {
        File main = new File(linuxRoot, "var/cache/pocket-packages/main/aarch64");
        File community = new File(linuxRoot, "var/cache/pocket-packages/community/aarch64");
        Files.createDirectories(main.toPath());
        Files.createDirectories(community.toPath());
        File mainIndex = new File(main, "APKINDEX.tar.gz");
        File communityIndex = new File(community, "APKINDEX.tar.gz");
        downloadFile("https://dl-cdn.alpinelinux.org/alpine/v3.23/main/aarch64/APKINDEX.tar.gz",
            mainIndex, "Loading Alpine package list…", progress);
        downloadFile("https://dl-cdn.alpinelinux.org/alpine/v3.23/community/aarch64/APKINDEX.tar.gz",
            communityIndex, "Loading Alpine package list…", progress);
        List<AlpinePackage> available = new ArrayList<>();
        available.addAll(readAlpineIndex(mainIndex, "main"));
        available.addAll(readAlpineIndex(communityIndex, "community"));
        File installedDb = new File(linuxRoot, "lib/apk/db/installed");
        Map<String, Map<String, String>> installed = new HashMap<>();
        for (Map<String, String> record : parseAlpineFields(
                new String(Files.readAllBytes(installedDb.toPath()), StandardCharsets.UTF_8)).values()) {
            installed.put(record.getOrDefault("P", ""), record);
        }
        Map<String, AlpinePackage> selected = resolveAlpinePackages(available, installed,
            Arrays.asList("bash", "nodejs", "npm", "git", "git-init-template", "ripgrep", "libstdc++", "libgcc"));
        progress.accept("Preparing " + selected.size() + " Linux packages…");
        for (AlpinePackage item : selected.values()) {
            File repository = item.repository.equals("community") ? community : main;
            File archive = new File(repository, item.archiveName());
            if (!archive.isFile() || archive.length() != item.size) {
                downloadFile("https://dl-cdn.alpinelinux.org/alpine/v3.23/" + item.repository
                    + "/aarch64/" + item.archiveName(), archive,
                    "Downloading " + item.name + "…", progress);
            }
            if (!archive.isFile() || archive.length() != item.size) {
                Files.deleteIfExists(archive.toPath());
                throw new IOException("Alpine package size did not match for " + item.name + ".");
            }
        }
        return new ArrayList<>(selected.values());
    }

    private List<AlpinePackage> readAlpineIndex(File archive, String repository) throws Exception {
        byte[] index = null;
        try (InputStream raw = Files.newInputStream(archive.toPath()); GZIPInputStream gzip = new GZIPInputStream(raw)) {
            byte[] header = new byte[512];
            while (readBlock(gzip, header)) {
                boolean empty = true;
                for (byte value : header) if (value != 0) { empty = false; break; }
                if (empty) break;
                String name = tarString(header, 0, 100);
                long length = tarNumber(header, 124, 12);
                if (name.equals("APKINDEX")) {
                    if (length > 32 * 1024 * 1024) throw new IOException("Alpine package index is too large.");
                    ByteArrayOutputStream output = new ByteArrayOutputStream((int) length);
                    byte[] buffer = new byte[32768];
                    long remaining = length;
                    while (remaining > 0) {
                        int count = gzip.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                        if (count < 0) throw new IOException("Truncated Alpine package index.");
                        output.write(buffer, 0, count);
                        remaining -= count;
                    }
                    index = output.toByteArray();
                    break;
                }
                skipTar(gzip, length);
            }
        }
        if (index == null) throw new IOException("Alpine package index is missing.");
        String text = new String(index, StandardCharsets.UTF_8);
        List<AlpinePackage> packages = new ArrayList<>();
        for (Map<String, String> fields : parseAlpineFields(text).values()) {
            AlpinePackage item = new AlpinePackage(fields, repository);
            if ((!item.architecture.equals("aarch64") && !item.architecture.equals("noarch"))
                || item.name.isEmpty() || item.version.isEmpty()) continue;
            packages.add(item);
        }
        return packages;
    }

    private static Map<String, Map<String, String>> parseAlpineFields(String text) {
        Map<String, Map<String, String>> records = new LinkedHashMap<>();
        int index = 0;
        for (String block : text.split("\\n\\n")) {
            Map<String, String> fields = new HashMap<>();
            for (String line : block.split("\\n")) {
                int separator = line.indexOf(':');
                if (separator > 0) fields.put(line.substring(0, separator), line.substring(separator + 1));
            }
            String key = fields.getOrDefault("P", "");
            if (!key.isEmpty()) records.put(key + "#" + index++, fields);
        }
        return records;
    }

    private Map<String, AlpinePackage> resolveAlpinePackages(List<AlpinePackage> available,
            Map<String, Map<String, String>> installed, List<String> requested) throws IOException {
        Map<String, List<AlpinePackage>> byName = new HashMap<>();
        Map<String, List<AlpinePackage>> byProvide = new HashMap<>();
        for (AlpinePackage item : available) {
            byName.computeIfAbsent(item.name, ignored -> new ArrayList<>()).add(item);
            for (String provided : item.provides.split("\\s+")) {
                if (!provided.isEmpty()) byProvide.computeIfAbsent(alpineCapability(provided), ignored -> new ArrayList<>()).add(item);
            }
        }
        for (List<AlpinePackage> candidates : byName.values()) {
            Collections.sort(candidates, (left, right) -> compareVersions(right.version, left.version));
        }
        for (List<AlpinePackage> candidates : byProvide.values()) {
            Collections.sort(candidates, (left, right) -> compareVersions(right.version, left.version));
        }
        Map<String, AlpinePackage> selected = new LinkedHashMap<>();
        Set<String> unresolved = new LinkedHashSet<>();
        for (String name : requested) resolveAlpineDependency(name, "requested packages", byName, byProvide,
            installed, selected, unresolved);
        if (!unresolved.isEmpty()) throw new IOException("Alpine package dependencies are unavailable: " + unresolved);
        return selected;
    }

    private void resolveAlpineDependency(String dependency, String parent,
            Map<String, List<AlpinePackage>> byName, Map<String, List<AlpinePackage>> byProvide,
            Map<String, Map<String, String>> installed, Map<String, AlpinePackage> selected,
            Set<String> unresolved) {
        String value = dependency.trim();
        if (value.isEmpty() || value.startsWith("!") || value.startsWith("?")) return;
        String[] constraint = alpineConstraint(value);
        String name = constraint[0];
        if (installedSatisfies(name, constraint, installed)) return;
        AlpinePackage already = selected.get(name);
        if (already != null && alpinePackageSatisfies(already, name, constraint)) return;
        List<AlpinePackage> candidates = byName.get(name);
        if (candidates == null || candidates.isEmpty()) candidates = byProvide.get(name);
        AlpinePackage chosen = null;
        if (candidates != null) for (AlpinePackage candidate : candidates) {
            if (alpinePackageSatisfies(candidate, name, constraint)) { chosen = candidate; break; }
        }
        if (chosen == null) { unresolved.add(parent + " needs " + value); return; }
        if (selected.containsKey(chosen.name)) return;
        selected.put(chosen.name, chosen);
        for (String child : chosen.dependencies.split("\\s+")) {
            resolveAlpineDependency(child, chosen.name, byName, byProvide, installed, selected, unresolved);
        }
    }

    private static boolean installedSatisfies(String name, String[] constraint,
                                               Map<String, Map<String, String>> installed) {
        Map<String, String> direct = installed.get(name);
        if (direct != null && versionSatisfies(direct.getOrDefault("V", ""), constraint[1], constraint[2])) return true;
        for (Map<String, String> item : installed.values()) {
            for (String provided : item.getOrDefault("p", "").split("\\s+")) {
                if (!alpineCapability(provided).equals(name)) continue;
                String[] capability = provided.split("=", 2);
                String version = capability.length > 1 ? capability[1] : item.getOrDefault("V", "");
                if (versionSatisfies(version, constraint[1], constraint[2])) return true;
            }
        }
        return false;
    }

    private static boolean alpinePackageSatisfies(AlpinePackage item, String name, String[] constraint) {
        if (item.name.equals(name)) return versionSatisfies(item.version, constraint[1], constraint[2]);
        for (String provided : item.provides.split("\\s+")) {
            if (!alpineCapability(provided).equals(name)) continue;
            String[] capability = provided.split("=", 2);
            String version = capability.length > 1 ? capability[1] : item.version;
            if (versionSatisfies(version, constraint[1], constraint[2])) return true;
        }
        return false;
    }

    private static String alpineCapability(String provided) {
        int equal = provided.indexOf('=');
        return equal < 0 ? provided : provided.substring(0, equal);
    }

    private static String[] alpineConstraint(String value) {
        for (String operator : new String[]{">=", "<=", ">", "<", "="}) {
            int at = value.indexOf(operator);
            if (at > 0) return new String[]{value.substring(0, at), operator, value.substring(at + operator.length())};
        }
        return new String[]{value, "", ""};
    }

    private static boolean versionSatisfies(String version, String operator, String required) {
        if (operator == null || operator.isEmpty()) return true;
        int compared = compareVersions(version, required);
        if (operator.equals("=")) return compared == 0;
        if (operator.equals(">=")) return compared >= 0;
        if (operator.equals("<=")) return compared <= 0;
        if (operator.equals(">")) return compared > 0;
        if (operator.equals("<")) return compared < 0;
        return false;
    }


    private static final class AntigravityRelease {
        final String version;
        final String url;
        final String sha512;
        AntigravityRelease(String version, String url, String sha512) {
            this.version = version;
            this.url = url;
            this.sha512 = sha512;
        }
    }

    private AntigravityRelease antigravityRelease() throws Exception {
        JSONObject metadata = new JSONObject(readUrl(
            "https://antigravity-cli-auto-updater-974169037036.us-central1.run.app/manifests/android_arm64.json",
            false, 64 * 1024));
        String version = metadata.optString("version", "");
        String address = metadata.optString("url", "");
        String hash = metadata.optString("sha512", "").toLowerCase(java.util.Locale.ROOT);
        URL url = new URL(address);
        if (!version.matches("[0-9A-Za-z.+_-]+") || !"https".equals(url.getProtocol())
            || !"storage.googleapis.com".equalsIgnoreCase(url.getHost())
            || !url.getPath().startsWith("/antigravity-public/antigravity-cli/")
            || !hash.matches("[0-9a-f]{128}")) {
            throw new IOException("Antigravity returned invalid Android release metadata.");
        }
        return new AntigravityRelease(version, address, hash);
    }

    private void installAntigravity(String version, Consumer<String> progress) throws Exception {
        File destination = new File(antigravityRoot, "versions/" + version + "/agy");
        if (destination.isFile()) {
            Files.write(new File(antigravityRoot, "current").toPath(),
                (version + "\n").getBytes(StandardCharsets.UTF_8));
            prepareAntigravityLink(destination);
            return;
        }
        AntigravityRelease release = antigravityRelease();
        if (!release.version.equals(version)) {
            throw new IOException("Only the latest Antigravity CLI release and versions already installed are available.");
        }
        File archive = new File(context.getCacheDir(), "antigravity-cli-" + version + ".tar.gz");
        downloadVerified(release.url, archive, release.sha512, "SHA-512",
            "Downloading Antigravity CLI " + version + "…", progress);
        File stage = new File(antigravityRoot, "versions/" + version + ".part");
        deleteTree(stage);
        if (!stage.mkdirs()) throw new IOException("Could not create Antigravity install folder.");
        progress.accept("Extracting Antigravity CLI…");
        try {
            File executable = new File(stage, "agy");
            unpackAntigravity(archive, executable);
            if (!executable.isFile()) throw new IOException("Antigravity archive is missing its Android binary.");
            File versions = new File(antigravityRoot, "versions");
            Files.move(stage.toPath(), new File(versions, version).toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Files.createDirectories(antigravityHome.toPath());
            Files.write(new File(antigravityRoot, "current").toPath(),
                (version + "\n").getBytes(StandardCharsets.UTF_8));
            prepareAntigravityLink(new File(versions, version + "/agy"));
        } catch (Exception error) {
            deleteTree(stage);
            throw error;
        }
    }

    private void unpackAntigravity(File archive, File executable) throws Exception {
        boolean found = false;
        try (InputStream raw = Files.newInputStream(archive.toPath());
             GZIPInputStream gzip = new GZIPInputStream(raw)) {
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
                if ((name.equals("antigravity") || name.equals("./antigravity"))
                    && (type == 0 || type == '0')) {
                    try (OutputStream output = new BufferedOutputStream(new FileOutputStream(executable))) {
                        long remaining = length;
                        while (remaining > 0) {
                            int count = gzip.read(buffer, 0, (int) Math.min(buffer.length, remaining));
                            if (count < 0) throw new IOException("Truncated Antigravity archive.");
                            output.write(buffer, 0, count);
                            remaining -= count;
                        }
                    }
                    Os.chmod(executable.getAbsolutePath(), (mode & 0777) | 0100);
                    skipExact(gzip, (512 - (length % 512)) % 512);
                    found = true;
                } else {
                    skipTar(gzip, length);
                }
            }
        }
        if (!found) throw new IOException("Antigravity archive did not contain the expected binary.");
    }

    private void prepareAntigravityLink(File executable) throws IOException {
        Files.createDirectories(bin.toPath());
        Files.createDirectories(antigravityHome.toPath());
        File wrapper = new File(bin, "agy");
        File opener = new File(bin, "pocket-open-url");
        String openScript = "#!/system/bin/sh\n"
            + "exec /system/bin/am start -a android.intent.action.VIEW -d \"$1\"\n";
        Files.write(opener.toPath(), openScript.getBytes(StandardCharsets.UTF_8));
        try { Os.chmod(opener.getAbsolutePath(), 0700); }
        catch (android.system.ErrnoException error) { throw new IOException("Could not prepare browser launcher.", error); }
        String proxy = networkProxyAddress();
        String proxyEnvironment = proxy.isEmpty() ? "" : proxyExports(proxy);
        String body = "#!/system/bin/sh\n"
            + "export PROOT_LOADER='" + executable("libpocketprootloader.so") + "'\n"
            + "export PROOT_TMP_DIR='" + context.getCacheDir().getAbsolutePath() + "'\n"
            + "export PROOT_NO_SECCOMP=1\n"
            + "export HOME='" + antigravityHome.getAbsolutePath() + "' XDG_CONFIG_HOME='"
            + antigravityHome.getAbsolutePath() + "/.config' TMPDIR='" + context.getCacheDir().getAbsolutePath() + "'\n"
            + "export PATH='" + bin.getAbsolutePath() + ":/system/bin:/system/xbin:/usr/bin:/bin'\n"
            + "export SSL_CERT_FILE='" + cert.getAbsolutePath() + "' BROWSER='"
            + opener.getAbsolutePath() + "'\n"
            + proxyEnvironment
            + "exec '" + executable("libpocketproot.so") + "' -r / -b /dev -b /proc -w \"$PWD\" '"
            + executable.getAbsolutePath() + "' \"$@\"\n";
        Files.write(wrapper.toPath(), body.getBytes(StandardCharsets.UTF_8));
        try { Os.chmod(wrapper.getAbsolutePath(), 0700); }
        catch (android.system.ErrnoException error) { throw new IOException("Could not prepare Antigravity command.", error); }
    }

    private void ensureLinuxBase(Consumer<String> progress) throws Exception {
        Files.createDirectories(agentHome.toPath());
        File archive = new File(context.getCacheDir(), "alpine-minirootfs-3.23.8-aarch64.tar.gz");
        downloadVerified("https://dl-cdn.alpinelinux.org/alpine/v3.23/releases/aarch64/alpine-minirootfs-3.23.8-aarch64.tar.gz",
            archive, "3f1bd6811370264cc363bb991ff15ac67621b239ea6e25ff2eb22af3d0641473",
            "Downloading the 4 MB Linux base…", progress);
        File ready = new File(linuxRoot, ".pocket-rootfs-ready");
        if (!ready.isFile()) {
            File installedClaude = new File(linuxRoot, "var/lib/codex-pocket/claude-version");
            File installedOpenCode = new File(linuxRoot, "var/lib/codex-pocket/opencode-version");
            boolean legacyInstall = new File(linuxRoot, "sbin/apk").isFile()
                && (installedClaude.isFile() || installedOpenCode.isFile());
            if (legacyInstall) {
                File resolver = new File(linuxRoot, "etc/resolv.conf");
                Files.write(resolver.toPath(), (systemDns() + "\n").getBytes(StandardCharsets.UTF_8));
                Files.write(ready.toPath(), "3.23.8\n".getBytes(StandardCharsets.UTF_8));
                return;
            }
            deleteTree(linuxRoot);
            if (!linuxRoot.mkdirs()) throw new IOException("Could not create Linux runtime folder.");
            progress.accept("Preparing Alpine Linux…");
            try {
                unpackRootfs(archive, linuxRoot);
                Files.write(ready.toPath(), "3.23.8\n".getBytes(StandardCharsets.UTF_8));
            } catch (Exception error) {
                deleteTree(linuxRoot);
                throw error;
            }
        }
        File resolver = new File(linuxRoot, "etc/resolv.conf");
        Files.write(resolver.toPath(), (systemDns() + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static final class CodexRelease {
        final String version;
        final String filename;
        final String sha256;
        final long size;
        CodexRelease(String version, String filename, String sha256, long size) {
            this.version = version;
            this.filename = filename;
            this.sha256 = sha256;
            this.size = size;
        }
    }

    private CodexRelease codexRelease() throws Exception {
        String packages = readUrl("https://packages.termux.dev/apt/termux-main/dists/stable/main/binary-aarch64/Packages.gz",
            true, 4 * 1024 * 1024);
        for (String stanza : packages.split("\\n\\n")) {
            if (!stanza.startsWith("Package: codex\n")) continue;
            String version = packageField(stanza, "Version");
            String filename = packageField(stanza, "Filename");
            String hash = packageField(stanza, "SHA256");
            String size = packageField(stanza, "Size");
            if (!version.matches("[0-9A-Za-z.+_-]+") || !filename.startsWith("pool/main/c/codex/codex_")
                || filename.contains("..") || !hash.matches("[0-9a-fA-F]{64}")) {
                throw new IOException("The Codex package index returned invalid metadata.");
            }
            return new CodexRelease(version, filename, hash.toLowerCase(java.util.Locale.ROOT), Long.parseLong(size));
        }
        throw new IOException("Codex was not found in the Termux package index.");
    }

    private static String packageField(String stanza, String name) throws IOException {
        for (String line : stanza.split("\\n")) if (line.startsWith(name + ": ")) return line.substring(name.length() + 2).trim();
        throw new IOException("The Codex package index is missing " + name + ".");
    }

    private List<String> npmVersions(String packageName) throws Exception {
        String encoded = packageName.replace("/", "%2f");
        JSONObject metadata = new JSONObject(readUrl("https://registry.npmjs.org/" + encoded, false,
            20 * 1024 * 1024, "application/vnd.npm.install-v1+json"));
        JSONObject available = metadata.optJSONObject("versions");
        if (available == null) throw new IOException("The npm registry did not return provider versions.");
        List<String> versions = new ArrayList<>();
        JSONArray names = available.names();
        if (names != null) for (int i = 0; i < names.length(); i++) {
            String version = names.optString(i);
            if (version.matches("[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][0-9A-Za-z.-]+)?")) versions.add(version);
        }
        Collections.sort(versions, (left, right) -> compareVersions(right, left));
        JSONObject tags = metadata.optJSONObject("dist-tags");
        String latest = tags == null ? "" : tags.optString("latest", "");
        if (!latest.isEmpty() && versions.remove(latest)) versions.add(0, latest);
        return versions;
    }

    private static int compareVersions(String left, String right) {
        String[] a = left.split("[.+-]");
        String[] b = right.split("[.+-]");
        int count = Math.max(a.length, b.length);
        for (int i = 0; i < count; i++) {
            if (i >= a.length) return -1;
            if (i >= b.length) return 1;
            boolean digitsA = a[i].matches("[0-9]+");
            boolean digitsB = b[i].matches("[0-9]+");
            int order;
            if (digitsA && digitsB) {
                try { order = Long.compare(Long.parseLong(a[i]), Long.parseLong(b[i])); }
                catch (NumberFormatException error) { order = a[i].compareTo(b[i]); }
            } else order = a[i].compareToIgnoreCase(b[i]);
            if (order != 0) return order;
        }
        return 0;
    }

    private static String readUrl(String address, boolean gzip, int maxBytes) throws Exception {
        return readUrl(address, gzip, maxBytes, null);
    }

    private static String readUrl(String address, boolean gzip, int maxBytes, String accept) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(60000);
        connection.setRequestProperty("User-Agent", "Codex-Pocket-Android");
        connection.setRequestProperty("Accept-Encoding", "gzip");
        if (accept != null) connection.setRequestProperty("Accept", accept);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Could not load provider versions.");
            InputStream stream = connection.getInputStream();
            if (gzip || "gzip".equalsIgnoreCase(connection.getContentEncoding())) stream = new GZIPInputStream(stream);
            try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] bytes = new byte[32768];
                int count;
                while ((count = input.read(bytes)) != -1) {
                    if (output.size() + count > maxBytes) throw new IOException("Provider version list is too large.");
                    output.write(bytes, 0, count);
                }
                return output.toString("UTF-8");
            }
        } finally { connection.disconnect(); }
    }

    private void installCodex(String version, Consumer<String> progress) throws Exception {
        File selectedDirectory = new File(codexRoot, "versions/" + version);
        File selected = new File(selectedDirectory, "codex");
        if (isElfExecutable(selected) && new File(selectedDirectory, "libcodexmodehost_.so").isFile()) {
            Files.write(new File(codexRoot, "current").toPath(), (version + "\n").getBytes(StandardCharsets.UTF_8));
            prepareCodexLink(selected);
            return;
        }
        CodexRelease release = codexRelease();
        if (!release.version.equals(version)) throw new IOException("Only the latest Codex package and versions already installed are available.");
        File archive = new File(context.getCacheDir(), "codex-" + version + ".deb");
        downloadVerified("https://packages.termux.dev/apt/termux-main/" + release.filename, archive,
            release.sha256, "Downloading Codex " + version + " (" + (release.size / (1024 * 1024)) + " MiB)…", progress);
        File versions = new File(codexRoot, "versions");
        Files.createDirectories(versions.toPath());
        File stage = new File(versions, version + ".part");
        deleteTree(stage);
        if (!stage.mkdirs()) throw new IOException("Could not create Codex install folder.");
        progress.accept("Extracting Codex for Android…");
        try {
            unpackCodexDeb(archive, stage);
            File executable = new File(stage, "codex");
            File host = new File(stage, "libcodexmodehost_.so");
            if (!isElfExecutable(executable)) throw new IOException("The Codex package did not unpack a valid Android executable.");
            if (!host.isFile()) throw new IOException("The Codex package is missing its mode host.");
            Os.chmod(executable.getAbsolutePath(), 0700);
            Os.chmod(host.getAbsolutePath(), 0700);
            File destination = new File(versions, version);
            deleteTree(destination);
            Files.move(stage.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Files.write(new File(codexRoot, "current").toPath(), (version + "\n").getBytes(StandardCharsets.UTF_8));
            prepareCodexLink(new File(destination, "codex"));
            if (!isElfExecutable(new File(destination, "codex"))) {
                throw new IOException("Preparing the Codex launcher changed the installed executable.");
            }
        } catch (Exception error) {
            deleteTree(stage);
            throw error;
        }
    }

    private static boolean isElfExecutable(File file) {
        if (!file.isFile()) return false;
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            return input.read() == 0x7f && input.read() == 'E' && input.read() == 'L' && input.read() == 'F';
        } catch (IOException ignored) {
            return false;
        }
    }

    private void prepareCodexLink(File executable) throws Exception {
        Files.createDirectories(bin.toPath());
        File wrapper = new File(bin, "codex");
        if (wrapper.getCanonicalFile().equals(executable.getCanonicalFile())) {
            throw new IOException("The Codex launcher path conflicts with the installed executable.");
        }
        writeCodexWrapper(wrapper, executable);
    }

    private void unpackCodexDeb(File archive, File destination) throws Exception {
        RandomAccessFile file = new RandomAccessFile(archive, "r");
        byte[] magic = new byte[8];
        file.readFully(magic);
        if (!"!<arch>\n".equals(new String(magic, StandardCharsets.US_ASCII))) {
            file.close();
            throw new IOException("Invalid Codex package archive.");
        }
        InputStream data = null;
        long offset = 8;
        while (offset + 60 <= file.length()) {
            file.seek(offset);
            byte[] header = new byte[60];
            file.readFully(header);
            String name = new String(header, 0, 16, StandardCharsets.US_ASCII).trim().replaceAll("/$", "");
            String sizeText = new String(header, 48, 10, StandardCharsets.US_ASCII).trim();
            long size = Long.parseLong(sizeText);
            long body = offset + 60;
            if (name.equals("data.tar.xz")) {
                file.seek(body);
                data = new XZInputStream(new RandomAccessInputStream(file, size));
                break;
            }
            offset = body + size + (size & 1);
        }
        if (data == null) { file.close(); throw new IOException("Codex package does not contain data.tar.xz."); }
        try (InputStream tar = data) {
            byte[] header = new byte[512];
            while (readBlock(tar, header)) {
                boolean empty = true;
                for (byte value : header) if (value != 0) { empty = false; break; }
                if (empty) break;
                String name = tarString(header, 0, 100);
                String prefix = tarString(header, 345, 155);
                if (!prefix.isEmpty()) name = prefix + "/" + name;
                while (name.startsWith("./")) name = name.substring(2);
                long length = tarNumber(header, 124, 12);
                int mode = (int) tarNumber(header, 100, 8);
                int type = header[156] & 255;
                boolean codex = name.equals("data/data/com.termux/files/usr/bin/codex");
                boolean host = name.equals("data/data/com.termux/files/usr/bin/codex-code-mode-host");
                if ((type == 0 || type == '0') && (codex || host)) {
                    File target = new File(destination, codex ? "codex" : "libcodexmodehost_.so");
                    try (OutputStream output = new BufferedOutputStream(new FileOutputStream(target))) {
                        int replacements = copyPatched(tar, output, length, codex);
                        if (codex && replacements != 3) throw new IOException("Codex host references did not match the expected version.");
                    }
                    Os.chmod(target.getAbsolutePath(), mode & 0777);
                    skipExact(tar, (512 - (length % 512)) % 512);
                } else skipTar(tar, length);
            }
        }
    }

    private static int copyPatched(InputStream input, OutputStream output, long length, boolean codexExecutable) throws IOException {
        byte[][] oldValues = {
            "libssl.so.3\0".getBytes(StandardCharsets.US_ASCII),
            "libcrypto.so.3\0".getBytes(StandardCharsets.US_ASCII),
            "libreadline.so.8\0".getBytes(StandardCharsets.US_ASCII),
            "libncursesw.so.6\0".getBytes(StandardCharsets.US_ASCII),
            "codex-code-mode-host".getBytes(StandardCharsets.US_ASCII)
        };
        byte[][] newValues = {
            "libossl3.so\0".getBytes(StandardCharsets.US_ASCII),
            "libcrypto3x.so\0".getBytes(StandardCharsets.US_ASCII),
            "libreadline8x.so\0".getBytes(StandardCharsets.US_ASCII),
            "libncursesw6x.so\0".getBytes(StandardCharsets.US_ASCII),
            "libcodexmodehost_.so".getBytes(StandardCharsets.US_ASCII)
        };
        int maximum = 0;
        for (byte[] value : oldValues) maximum = Math.max(maximum, value.length);
        byte[] buffer = new byte[32768 + maximum];
        int carried = 0;
        long remaining = length;
        int hostReferences = 0;
        while (remaining > 0) {
            int wanted = (int) Math.min(32768, remaining);
            int count = input.read(buffer, carried, wanted);
            if (count < 0) throw new IOException("Truncated Codex package binary.");
            remaining -= count;
            int total = carried + count;
            int limit = remaining == 0 ? total : Math.max(0, total - maximum + 1);
            int position = 0;
            while (position < limit) {
                int match = -1;
                for (int i = 0; i < oldValues.length; i++) {
                    if (i == oldValues.length - 1 && !codexExecutable) continue;
                    byte[] old = oldValues[i];
                    if (position + old.length > total) continue;
                    boolean equal = true;
                    for (int j = 0; j < old.length; j++) if (buffer[position + j] != old[j]) { equal = false; break; }
                    if (equal) { match = i; break; }
                }
                if (match >= 0) {
                    byte[] replacement = newValues[match];
                    output.write(replacement);
                    if (match == oldValues.length - 1) hostReferences++;
                    position += oldValues[match].length;
                } else output.write(buffer[position++]);
            }
            carried = total - position;
            System.arraycopy(buffer, position, buffer, 0, carried);
        }
        if (carried > 0) output.write(buffer, 0, carried);
        return hostReferences;
    }

    private static final class RandomAccessInputStream extends InputStream {
        private final RandomAccessFile file;
        private long remaining;
        RandomAccessInputStream(RandomAccessFile file, long remaining) { this.file = file; this.remaining = remaining; }
        @Override public int read() throws IOException {
            if (remaining <= 0) return -1;
            int value = file.read();
            if (value >= 0) remaining--;
            return value;
        }
        @Override public int read(byte[] bytes, int offset, int length) throws IOException {
            if (remaining <= 0) return -1;
            int count = file.read(bytes, offset, (int) Math.min(length, remaining));
            if (count > 0) remaining -= count;
            return count;
        }
        @Override public void close() throws IOException { file.close(); }
    }

    private static void deleteTree(File target) throws IOException {
        if (!target.exists()) return;
        File[] children = target.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        if (!Files.deleteIfExists(target.toPath())) throw new IOException("Could not remove " + target.getName() + ".");
    }

    int askAgent(String provider, File project, String session, String model, String effort, String prompt,
                 List<File> attachments, Consumer<String> event) throws Exception {
        prepare(project);
        if (!providerInstalled(provider)) throw new IOException("Install " + provider + " from AI providers first.");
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
            StringBuilder cli = new StringBuilder("opencode run --format json");
            if (session != null && !session.isEmpty()) cli.append(" --session ").append(shellQuote(session));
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

    String openCodePairingLink(File project, String publicBaseUrl) throws Exception {
        if (publicBaseUrl == null || !publicBaseUrl.matches("https?://[A-Za-z0-9.:\\[\\]-]+")) {
            throw new IOException("Invalid viewer address.");
        }
        prepare(project);
        StringBuilder output = new StringBuilder();
        String script = "opencode service start >/dev/null 2>&1 || true; sleep 1; opencode pair --url "
            + shellQuote(publicBaseUrl);
        int exit = runLinux(project, "/workspace", false, script, line -> {
            synchronized (output) {
                if (output.length() < 32000) output.append(line).append('\n');
            }
        });
        Matcher matcher = Pattern.compile("https?://[^\\s<>\"']+/auth/connect/[A-Za-z0-9_-]+")
            .matcher(output.toString());
        if (matcher.find()) return matcher.group();
        throw new IOException(exit == 0
            ? "OpenCode did not return a pairing link."
            : "Could not create an OpenCode pairing link.");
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

    private void downloadVerified(String address, File destination, String expected, String label,
                                  Consumer<String> progress) throws Exception {
        downloadVerified(address, destination, expected, "SHA-256", label, progress);
    }

    private void downloadFile(String address, File destination, String label,
                              Consumer<String> progress) throws Exception {
        Files.createDirectories(destination.getParentFile().toPath());
        progress.accept(label);
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(120000);
        connection.setRequestProperty("User-Agent", "Pocket-Agents-Android");
        File partial = new File(destination.getParentFile(), destination.getName() + ".part");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Could not download an Alpine package.");
            try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(partial)) {
                byte[] buffer = new byte[32768];
                long downloaded = 0;
                long nextNotice = 16L * 1024 * 1024;
                long total = connection.getContentLengthLong();
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    downloaded += count;
                    if (downloaded > 256L * 1024 * 1024) throw new IOException("Alpine download exceeded 256 MiB.");
                    if (downloaded >= nextNotice) {
                        String suffix = total > 0 ? " of " + (total / (1024 * 1024)) + " MiB" : " MiB";
                        progress.accept("Downloaded " + (downloaded / (1024 * 1024)) + suffix + "…");
                        nextNotice += 16L * 1024 * 1024;
                    }
                }
            }
            Files.move(partial.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception error) {
            Files.deleteIfExists(partial.toPath());
            throw error;
        } finally {
            connection.disconnect();
        }
    }

    private void downloadVerified(String address, File destination, String expected, String algorithm,
                                  String label, Consumer<String> progress) throws Exception {
        if (destination.isFile() && expected.equals(digest(destination, algorithm))) return;
        progress.accept(label);
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(120000);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Could not download the Linux runtime.");
            File partial = new File(destination.getParentFile(), destination.getName() + ".part");
            try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(partial)) {
                byte[] bytes = new byte[32768];
                int count;
                long downloaded = 0;
                long nextNotice = 16L * 1024 * 1024;
                long total = connection.getContentLengthLong();
                while ((count = input.read(bytes)) != -1) {
                    output.write(bytes, 0, count);
                    downloaded += count;
                    if (downloaded >= nextNotice) {
                        String size = total > 0 ? " of " + (total / (1024 * 1024)) + " MiB" : "";
                        progress.accept("Downloaded " + (downloaded / (1024 * 1024)) + " MiB" + size + "…");
                        nextNotice += 16L * 1024 * 1024;
                    }
                }
            }
            if (!expected.equals(digest(partial, algorithm))) {
                Files.deleteIfExists(partial.toPath());
                throw new IOException("Downloaded provider checksum did not match.");
            }
            Files.move(partial.toPath(), destination.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception error) {
            Files.deleteIfExists(new File(destination.getParentFile(), destination.getName() + ".part").toPath());
            throw error;
        } finally {
            connection.disconnect();
        }
    }

    private static String sha256(File file) throws Exception {
        return digest(file, "SHA-256");
    }

    private static String digest(File file, String algorithm) throws Exception {
        MessageDigest digest = MessageDigest.getInstance(algorithm);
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
                    skipExact(gzip, (512 - (length % 512)) % 512);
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
        skipExact(input, size + (512 - (size % 512)) % 512);
    }

    private static void skipExact(InputStream input, long size) throws IOException {
        long remaining = size;
        while (remaining > 0) {
            long count = input.skip(remaining);
            if (count == 0) { if (input.read() < 0) throw new IOException("Truncated tar archive."); count = 1; }
            remaining -= count;
        }
    }

    private static String tarString(byte[] data, int offset, int length) throws IOException {
        int end = offset;
        while (end < offset + length && data[end] != 0) end++;
        return new String(data, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static long tarNumber(byte[] data, int offset, int length) throws IOException {
        if ((data[offset] & 0x80) != 0) {
            if ((data[offset] & 0x40) != 0) throw new IOException("Invalid negative tar archive number.");
            long value = data[offset] & 0x3f;
            for (int i = offset + 1; i < offset + length; i++) {
                int next = data[i] & 255;
                if (value > (Long.MAX_VALUE - next) / 256) throw new IOException("Tar archive number is too large.");
                value = (value << 8) | next;
            }
            return value;
        }
        long value = 0;
        for (int i = offset; i < offset + length && data[i] != 0 && data[i] != ' '; i++) {
            if (data[i] < '0' || data[i] > '7') throw new IOException("Invalid tar archive number.");
            value = (value << 3) + data[i] - '0';
        }
        return value;
    }

    private String systemDns() {
        try {
            ConnectivityManager connectivity = context.getSystemService(ConnectivityManager.class);
            Network network = connectivity == null ? null : connectivity.getActiveNetwork();
            LinkProperties links = network == null || connectivity == null
                ? null : connectivity.getLinkProperties(network);
            if (links != null && !links.getDnsServers().isEmpty()) {
                StringBuilder servers = new StringBuilder();
                for (java.net.InetAddress address : links.getDnsServers()) {
                    servers.append("nameserver ").append(address.getHostAddress()).append('\n');
                }
                return servers.toString().trim();
            }
        } catch (Exception ignored) {}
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
        return runLinux(project, cwd, root, script, output, true);
    }

    private int runLinux(File project, String cwd, boolean root, String script, Consumer<String> output,
                         boolean bindProc) throws Exception {
        Files.createDirectories(agentHome.toPath());
        ensureAgentCommands();
        List<String> args = prootArgs(project, cwd, root, bindProc);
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
        return prootArgs(project, cwd, root, true);
    }

    private List<String> prootArgs(File project, String cwd, boolean root, boolean bindProc) {
        List<String> args = new ArrayList<>();
        args.add(executable("libpocketproot.so"));
        if (root) args.add("-0");
        args.add("-r"); args.add(linuxRoot.getAbsolutePath());
        args.add("-b"); args.add("/dev");
        if (bindProc) { args.add("-b"); args.add("/proc"); }
        args.add("-b"); args.add(agentHome.getAbsolutePath() + ":/root");
        if (project != null) { args.add("-b"); args.add(project.getAbsolutePath() + ":/workspace"); }
        args.add("-w"); args.add(cwd);
        return args;
    }

    private void ensureAgentCommands() throws IOException {
        Files.createDirectories(bin.toPath());
        File agyCurrent = new File(antigravityRoot, "current");
        if (agyCurrent.isFile()) {
            String version = new String(Files.readAllBytes(agyCurrent.toPath()), StandardCharsets.UTF_8).trim();
            File executable = new File(antigravityRoot, "versions/" + version + "/agy");
            if (!version.isEmpty() && executable.isFile()) prepareAntigravityLink(executable);
        }
        File marker = new File(linuxRoot, "sbin/apk");
        if (!marker.isFile()) return;
        File claude = new File(bin, "claude");
        File opencode = new File(bin, "opencode");
        writeAgentWrapper(claude, providerBinary("Claude Code").getAbsolutePath().substring(linuxRoot.getAbsolutePath().length()));
        writeAgentWrapper(opencode, providerBinary("OpenCode").getAbsolutePath().substring(linuxRoot.getAbsolutePath().length()));
    }

    private void writeAgentWrapper(File file, String command) throws IOException {
        String proxyEnvironment = proxyExports(networkProxyAddress());
        String body = "#!/system/bin/sh\n"
            + "export PROOT_LOADER='" + executable("libpocketprootloader.so") + "'\n"
            + "export PROOT_TMP_DIR='" + context.getCacheDir().getAbsolutePath() + "'\n"
            + "export PROOT_NO_SECCOMP=1\n"
            + "export HOME=/root TMPDIR=/tmp PATH=/usr/local/bin:/usr/bin:/bin SSL_CERT_FILE=/etc/ssl/cert.pem\n"
            + proxyEnvironment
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
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"" + clientVersion() + "\"}}}");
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
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"" + clientVersion() + "\"}}}");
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

    JSONObject opencodeUsage() throws Exception {
        return opencodeUsage(null);
    }

    JSONObject opencodeUsage(String overrideKey) throws Exception {
        String key = overrideKey == null ? "" : overrideKey.trim();
        if (key.isEmpty()) {
            File database = new File(agentHome, ".local/share/opencode/opencode.db");
            if (!database.isFile()) throw new IOException("OpenCode is not signed in on this phone.");
            SQLiteDatabase sqlite = null;
            Cursor cursor = null;
            try {
                sqlite = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
                cursor = sqlite.rawQuery("select value from credential where integration_id = 'opencode' order by active desc, time_updated desc limit 1", null);
                if (cursor.moveToFirst()) {
                    JSONObject credential = new JSONObject(cursor.getString(0));
                    key = credential.optString("key", "");
                }
            } finally {
                if (cursor != null) cursor.close();
                if (sqlite != null) sqlite.close();
            }
        }
        if (key == null || key.isEmpty()) throw new IOException("OpenCode is not signed in on this phone.");
        HttpURLConnection connection = (HttpURLConnection) new URL("https://opencode.ai/inference/go/v1/usage").openConnection();
        connection.setRequestProperty("Authorization", "Bearer " + key);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "Pocket-Agents/" + clientVersion());
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(20000);
        try {
            int status = connection.getResponseCode();
            InputStream input = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            StringBuilder body = new StringBuilder();
            if (input != null) try (InputStream stream = input) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = stream.read(buffer)) != -1) body.append(new String(buffer, 0, count, StandardCharsets.UTF_8));
            }
            if (status != 200) throw new IOException(status == 401 || status == 403
                ? "OpenCode account is not active for Go." : "OpenCode usage request failed (" + status + ").");
            Log.i("PocketUsage", "OpenCode usage loaded");
            return new JSONObject(body.toString());
        } finally {
            connection.disconnect();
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
                + "\"params\":{\"clientInfo\":{\"name\":\"codex_pocket\",\"version\":\"" + clientVersion() + "\"}}}");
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
            + "  /system/bin/sh " + shellQuote(new File(bin, "codex").getAbsolutePath())
            + " -c 'cli_auth_credentials_store=\"file\"' \"$@\"\n"
            + "  local result=$?\n"
            + "  builtin printf '\\033]0;" + CODEX_END + "\\007'\n"
            + "  builtin printf '\\033]0;" + AGENT_END + "\\007'\n"
            + "  return \"$result\"\n"
            + "}\n"
            + "claude() {\n"
            + "  builtin printf '\\033]0;" + AGENT_START + "\\007'\n"
            + "  /system/bin/sh " + shellQuote(new File(bin, "claude").getAbsolutePath()) + " \"$@\"\n"
            + "  local result=$?\n"
            + "  builtin printf '\\033]0;" + AGENT_END + "\\007'\n"
            + "  return \"$result\"\n"
            + "}\n"
            + "opencode() {\n"
            + "  builtin printf '\\033]0;" + AGENT_START + "\\007'\n"
            + "  /system/bin/sh " + shellQuote(new File(bin, "opencode").getAbsolutePath()) + " \"$@\"\n"
            + "  local result=$?\n"
            + "  builtin printf '\\033]0;" + AGENT_END + "\\007'\n"
            + "  return \"$result\"\n"
            + "}\n"
            + "agy() {\n"
            + "  builtin printf '\\033]0;" + AGENT_START + "\\007'\n"
            + "  /system/bin/sh " + shellQuote(new File(bin, "agy").getAbsolutePath()) + " \"$@\"\n"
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
        Log.i("PocketAuth", "Terminal HTTPS proxy configured=" + env.containsKey("HTTPS_PROXY"));
        String[] entries = env.entrySet().stream().map(pair -> pair.getKey() + "=" + pair.getValue())
            .toArray(String[]::new);
        String shell = executable("libpocketbash.so");
        String[] args = {"bash", "--noprofile", "--rcfile", rc.getAbsolutePath(), "-i"};
        return new TerminalSession(shell, project.getAbsolutePath(), args, entries, 3000, client);
    }

    private Process openCodex(File project, String... args) throws Exception {
        prepare(project);
        if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException("Operation stopped.");
        String version = installedProviderVersion("Codex");
        if (version.isEmpty()) throw new IOException("Install Codex from AI providers first.");
        File directory = new File(codexRoot, "versions/" + version);
        List<String> command = new ArrayList<>(Arrays.asList(
            "/system/bin/linker64", new File(directory, "codex").getAbsolutePath(),
            "-c", "cli_auth_credentials_store=\"file\""));
        command.addAll(Arrays.asList(args));
        ProcessBuilder builder = new ProcessBuilder(command).directory(project).redirectErrorStream(true);
        Map<String, String> env = builder.environment();
        configure(env);
        env.put("TERM", "dumb");
        env.put("NO_COLOR", "1");
        Log.i("PocketAuth", "Codex HTTPS proxy configured=" + env.containsKey("HTTPS_PROXY"));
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
        String version = installedProviderVersion("Codex");
        String libraryPath = libraries.getAbsolutePath();
        if (!version.isEmpty()) libraryPath += File.pathSeparator + new File(codexRoot, "versions/" + version).getAbsolutePath();
        env.put("LD_LIBRARY_PATH", libraryPath);
        env.put("SSL_CERT_FILE", cert.getAbsolutePath());
        env.put("CODEX_CA_CERTIFICATE", cert.getAbsolutePath());
        String proxy = networkProxyAddress();
        if (!proxy.isEmpty()) {
            env.put("HTTP_PROXY", proxy);
            env.put("http_proxy", proxy);
            env.put("HTTPS_PROXY", proxy);
            env.put("https_proxy", proxy);
            env.put("ALL_PROXY", proxy);
            env.put("all_proxy", proxy);
            env.put("NO_PROXY", "localhost,127.0.0.1,::1");
            env.put("no_proxy", "localhost,127.0.0.1,::1");
        }
    }

    private String networkProxyAddress() {
        return LocalHttpProxy.sharedAddress(context);
    }

    private static String proxyExports(String proxy) {
        return proxy.isEmpty() ? "" : "export HTTP_PROXY='" + proxy + "' http_proxy='" + proxy
            + "' HTTPS_PROXY='" + proxy + "' https_proxy='" + proxy + "' ALL_PROXY='" + proxy
            + "' all_proxy='" + proxy + "' NO_PROXY='localhost,127.0.0.1,::1' no_proxy='localhost,127.0.0.1,::1'\n";
    }

    private String clientVersion() {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; }
        catch (Exception ignored) { return "0.7.0"; }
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
        String codexVersion = installedProviderVersion("Codex");
        File codexLink = new File(bin, "codex");
        if (!codexVersion.isEmpty()) writeCodexWrapper(codexLink,
            new File(codexRoot, "versions/" + codexVersion + "/codex"));
        else Files.deleteIfExists(codexLink.toPath());
        link("bash", "libpocketbash.so");
        link("rg", "libpocketrg.so");
        copyAsset("cert.pem", cert);
        ensureAgentCommands();
    }

    private void writeCodexWrapper(File wrapper, File codex) throws IOException {
        String proxyEnvironment = proxyExports(networkProxyAddress());
        String body = "#!/system/bin/sh\n"
            + "export HOME='" + home.getAbsolutePath() + "' TMPDIR='" + context.getCacheDir().getAbsolutePath() + "'\n"
            + "export LD_LIBRARY_PATH='" + libraries.getAbsolutePath() + File.pathSeparator + codex.getParent() + "'\n"
            + "export SSL_CERT_FILE='" + cert.getAbsolutePath() + "' CODEX_CA_CERTIFICATE='" + cert.getAbsolutePath() + "'\n"
            + proxyEnvironment
            + "exec /system/bin/linker64 '" + codex.getAbsolutePath() + "' \"$@\"\n";
        Files.write(wrapper.toPath(), body.getBytes(StandardCharsets.UTF_8));
        try { Os.chmod(wrapper.getAbsolutePath(), 0700); }
        catch (android.system.ErrnoException error) { throw new IOException("Could not prepare the Codex launcher.", error); }
    }

    private void copyAsset(String name, File target) throws IOException {
        File parent = target.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("Could not create asset folder.");
        }
        java.nio.file.Path temporary = Files.createTempFile(parent.toPath(), target.getName() + ".", ".tmp");
        try {
            try (InputStream asset = context.getAssets().open(name)) {
                Files.copy(asset, temporary, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            if (target.isFile() && sameContents(target, temporary.toFile())) return;
            try {
                Files.move(temporary, target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static boolean sameContents(File existing, File replacement) throws IOException {
        if (existing.length() != replacement.length()) return false;
        try (InputStream left = new java.io.BufferedInputStream(new java.io.FileInputStream(existing));
             InputStream right = new java.io.BufferedInputStream(new java.io.FileInputStream(replacement))) {
            byte[] leftBuffer = new byte[8192];
            byte[] rightBuffer = new byte[8192];
            while (true) {
                int leftCount = left.read(leftBuffer);
                int rightCount = right.read(rightBuffer);
                if (leftCount != rightCount) return false;
                if (leftCount < 0) return true;
                for (int i = 0; i < leftCount; i++) if (leftBuffer[i] != rightBuffer[i]) return false;
            }
        }
    }

    private String executable(String name) {
        return new File(libraries, name).getAbsolutePath();
    }

    private void link(String name, String library) throws Exception {
        linkTo(name, executable(library));
    }

    private void linkTo(String name, String target) throws Exception {
        File link = new File(bin, name);
        if (Files.isSymbolicLink(link.toPath())
            && Files.readSymbolicLink(link.toPath()).toString().equals(target)) return;
        if (Files.exists(link.toPath(), LinkOption.NOFOLLOW_LINKS)) Files.delete(link.toPath());
        Os.symlink(target, link.getAbsolutePath());
    }
}
