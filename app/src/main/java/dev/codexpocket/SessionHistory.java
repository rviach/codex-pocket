package dev.codexpocket;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class SessionHistory {
    private static final int MAX_MESSAGES = 120;
    private static final Pattern ID = Pattern.compile(
        "[0-9a-fA-F]{8}-(?:[0-9a-fA-F]{4}-){3}[0-9a-fA-F]{12}");
    private static final Pattern CONTEXT = Pattern.compile(
        "^<environment_context(?:\\s[^>]*)?>.*?</environment_context>\\s*", Pattern.DOTALL);

    static final class Message {
        final boolean user;
        final String text;
        final List<String> images;

        Message(boolean user, String text) {
            this(user, text, new ArrayList<>());
        }

        Message(boolean user, String text, List<String> images) {
            this.user = user;
            this.text = text;
            this.images = images;
        }
    }

    static final class Session {
        final String id;
        final String cwd;
        private final Path file;

        Session(String id, String cwd, Path file) {
            this.id = id;
            this.cwd = cwd;
            this.file = file;
        }

        List<Message> messages() throws IOException {
            Deque<Message> events = new ArrayDeque<>();
            Deque<Message> responses = new ArrayDeque<>();
            try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                String line;
                while ((line = reader.readLine()) != null) {
                    JSONObject row = parse(line);
                    if (row == null) continue;
                    JSONObject data = row.optJSONObject("payload");
                    if (data == null) continue;
                    String rowType = row.optString("type");
                    String type = data.optString("type");
                    if (rowType.equals("event_msg") && (type.equals("user_message") || type.equals("agent_message"))) {
                        add(events, type.equals("user_message"), data.optString("message"));
                    } else if (rowType.equals("response_item") && type.equals("message")) {
                        String role = data.optString("role");
                        if (role.equals("user") || role.equals("assistant")) {
                            boolean user = role.equals("user");
                            String text = responseText(data.optJSONArray("content"));
                            List<String> images = user ? responseImages(data.optJSONArray("content")) : new ArrayList<>();
                            add(responses, user, text, images);
                        }
                    }
                }
            }
            if (events.isEmpty()) return new ArrayList<>(responses);
            if (responses.isEmpty()) return new ArrayList<>(events);
            List<Message> merged = new ArrayList<>();
            Iterator<Message> responseMessages = responses.iterator();
            for (Message event : events) {
                List<String> images = event.images;
                if (event.user) {
                    while (responseMessages.hasNext()) {
                        Message response = responseMessages.next();
                        if (response.user) {
                            images = response.images;
                            break;
                        }
                    }
                }
                merged.add(new Message(event.user, event.text, images));
            }
            return merged;
        }

        String label() {
            try {
                for (Message message : messages()) {
                    if (message.user) {
                        String title = message.text.replace('\n', ' ');
                        return title.length() <= 72 ? title : title.substring(0, 69) + "…";
                    }
                }
            } catch (IOException ignored) {
                // A removed history entry can no longer be previewed.
            }
            return "Untitled chat";
        }

        long updated() {
            return file.toFile().lastModified();
        }
    }

    static List<Session> list(File home, File project) throws IOException {
        File cwd = project.getCanonicalFile();
        List<Session> sessions = new ArrayList<>();
        for (Session session : listAll(home)) {
            try {
                if (new File(session.cwd).getCanonicalFile().equals(cwd)) sessions.add(session);
            } catch (IOException ignored) {}
            if (sessions.size() >= 50) break;
        }
        return sessions;
    }

    static List<Session> listAll(File home) throws IOException {
        Path root = new File(home, ".codex/sessions").toPath();
        List<Session> sessions = new ArrayList<>();
        if (!Files.isDirectory(root)) return sessions;
        try (Stream<Path> paths = Files.walk(root, 5)) {
            Iterator<Path> files = paths.filter(path -> Files.isRegularFile(path)
                && path.getFileName().toString().endsWith(".jsonl"))
                .sorted(Comparator.comparingLong((Path path) -> path.toFile().lastModified()).reversed())
                .iterator();
            while (files.hasNext() && sessions.size() < 1000) {
                Path file = files.next();
                try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                    JSONObject first = parse(reader.readLine());
                    if (first == null || !first.optString("type").equals("session_meta")) continue;
                    JSONObject meta = first.optJSONObject("payload");
                    if (meta == null) continue;
                    String id = meta.optString("id");
                    String path = meta.optString("cwd");
                    if (validId(id) && !path.isEmpty()) {
                        sessions.add(new Session(id, path, file));
                    }
                } catch (IOException ignored) {
                    // A rollout can disappear between enumeration and opening.
                }
            }
        }
        return sessions;
    }

    static boolean validId(String value) {
        return ID.matcher(value).matches();
    }

    static JSONObject parse(String value) {
        if (value == null || !value.startsWith("{")) return null;
        try {
            return new JSONObject(value);
        } catch (JSONException ignored) {
            return null;
        }
    }

    private static void add(Deque<Message> messages, boolean user, String text) {
        add(messages, user, text, new ArrayList<>());
    }

    private static void add(Deque<Message> messages, boolean user, String text, List<String> images) {
        if (user) text = CONTEXT.matcher(text.trim()).replaceFirst("").trim();
        if (text.isEmpty()) return;
        if (messages.size() == MAX_MESSAGES) messages.removeFirst();
        messages.addLast(new Message(user, text, images));
    }

    private static String responseText(JSONArray content) {
        if (content == null) return "";
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < content.length(); index++) {
            JSONObject part = content.optJSONObject(index);
            if (part != null) text.append(part.optString("text"));
        }
        return text.toString();
    }

    private static List<String> responseImages(JSONArray content) {
        List<String> images = new ArrayList<>();
        if (content == null) return images;
        for (int i = 0; i < content.length(); i++) {
            JSONObject part = content.optJSONObject(i);
            if (part == null) continue;
            String type = part.optString("type").toLowerCase(java.util.Locale.ROOT);
            if (!type.contains("image")) continue;
            String path = part.optString("path");
            if (path.isEmpty()) path = part.optString("image_url");
            if (path.startsWith("file://")) path = path.substring("file://".length());
            if (!path.isEmpty() && !path.startsWith("data:")) images.add(path);
        }
        return images;
    }
}
