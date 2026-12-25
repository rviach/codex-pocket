package dev.codexpocket;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Loads OpenCode sessions and transcripts from its live server API, with a DB fallback. */
final class OpenCodeSessions {
    static final class Session {
        final String id;
        final String title;
        final long updated;
        final int messages;

        Session(String id, String title, long updated, int messages) {
            this.id = id;
            this.title = title == null ? "" : title;
            this.updated = updated;
            this.messages = messages;
        }
    }

    static final Pattern FILE_BLOCK = Pattern.compile("(?s)\\n*<file name=\"([^\"]+)\">.*?</file>\\s*");

    static final class Attachment {
        final String name;
        final String mime;
        final String data;

        Attachment(String name, String mime, String data) {
            this.name = name == null || name.isEmpty() ? "file" : name;
            this.mime = mime == null || mime.isEmpty() ? "application/octet-stream" : mime;
            this.data = data;
        }

        public boolean isImage() {
            return data != null && !data.isEmpty() && mime.toLowerCase(java.util.Locale.ROOT).startsWith("image/");
        }
    }

    static final class Model {
        final String id;
        final String name;
        final String provider;
        final List<String> variants;

        public Model(String id, String name, String provider, List<String> variants) {
            this.id = id;
            this.name = name == null || name.isEmpty() ? id : name;
            this.provider = provider == null ? "" : provider;
            this.variants = variants == null ? Collections.emptyList() : variants;
        }
    }

    static final class Entry {
        static final int USER = 1;
        static final int ASSISTANT = 2;
        static final int THINKING = 3;
        static final int TOOL = 4;

        final int kind;
        final String text;
        final String toolName;
        final JSONObject toolInput;
        final JSONObject toolState;
        final List<Attachment> attachments;

        private Entry(int kind, String text, String toolName, JSONObject toolInput, JSONObject toolState,
                      List<Attachment> attachments) {
            this.kind = kind;
            this.text = text == null ? "" : text;
            this.toolName = toolName == null ? "tool" : toolName;
            this.toolInput = toolInput;
            this.toolState = toolState;
            this.attachments = attachments == null ? Collections.emptyList() : attachments;
        }

        public static Entry text(int kind, String text) {
            return new Entry(kind, text, null, null, null, Collections.emptyList());
        }

        public static Entry user(String text, List<Attachment> attachments) {
            return new Entry(USER, text, null, null, null, attachments);
        }

        public static Entry assistant(String text) {
            return text(ASSISTANT, text);
        }

        public static Entry thinking(String text) {
            return text(THINKING, text);
        }

        public static Entry tool(String name, JSONObject state) {
            JSONObject input = state == null ? null : state.optJSONObject("input");
            return new Entry(TOOL, "", name, input, state, Collections.emptyList());
        }
    }

    static final class Page {
        final List<Entry> entries;
        final String nextCursor;

        Page(List<Entry> entries, String nextCursor) {
            this.entries = entries;
            this.nextCursor = nextCursor;
        }
    }

    private final File database;
    private final File serviceFile;

    OpenCodeSessions(File agentHome) {
        database = new File(agentHome, ".local/share/opencode/opencode.db");
        serviceFile = new File(agentHome, ".local/state/opencode/service.json");
    }

    boolean available() {
        return database.isFile();
    }

    static JSONObject serviceInfo(File agentHome) {
        try {
            File file = new File(agentHome, ".local/state/opencode/service.json");
            if (!file.isFile()) return null;
            JSONObject service = SessionHistory.parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            if (service == null) return null;
            String url = service.optString("url", "");
            if (url.isEmpty()) return null;
            JSONObject info = new JSONObject();
            info.put("url", url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
            info.put("password", service.optString("password", ""));
            return info;
        } catch (Exception ignored) {
            return null;
        }
    }

    private JSONObject serviceInfo() {
        try {
            if (!serviceFile.isFile()) return null;
            JSONObject service = SessionHistory.parse(new String(Files.readAllBytes(serviceFile.toPath()), StandardCharsets.UTF_8));
            if (service == null) return null;
            String url = service.optString("url", "");
            if (url.isEmpty()) return null;
            JSONObject info = new JSONObject();
            info.put("url", url.endsWith("/") ? url.substring(0, url.length() - 1) : url);
            info.put("password", service.optString("password", ""));
            return info;
        } catch (Exception ignored) {
            return null;
        }
    }

    private JSONObject apiGet(JSONObject service, String path) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(service.optString("url") + path).openConnection();
        connection.setConnectTimeout(4000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("Accept", "application/json");
        String password = service.optString("password", "");
        if (!password.isEmpty()) {
            String token = Base64.encodeToString(("opencode:" + password).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
            connection.setRequestProperty("Authorization", "Basic " + token);
        }
        try {
            int code = connection.getResponseCode();
            if (code != 200) throw new IOException("OpenCode API returned HTTP " + code);
            StringBuilder body = new StringBuilder();
            try (InputStream input = connection.getInputStream();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line).append('\n');
            }
            return new JSONObject(body.toString());
        } finally {
            connection.disconnect();
        }
    }

    List<Session> list() {
        try {
            JSONObject service = serviceInfo();
            if (service != null) {
                JSONObject result = apiGet(service, "/api/session?limit=100&order=desc&parentID=null&archived=false");
                JSONArray data = result.optJSONArray("data");
                if (data != null) {
                    List<Session> sessions = new ArrayList<>();
                    for (int i = 0; i < data.length(); i++) {
                        JSONObject item = data.optJSONObject(i);
                        if (item == null) continue;
                        JSONObject time = item.optJSONObject("time");
                        sessions.add(new Session(item.optString("id"), item.optString("title"),
                            time == null ? 0 : time.optLong("updated", 0), 0));
                    }
                    return sessions;
                }
            }
        } catch (Exception ignored) {
        }
        List<Session> sessions = new ArrayList<>();
        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery("select s.id, s.title, s.time_updated,"
                + " (select count(*) from session_message m where m.session_id = s.id and m.type = 'user')"
                + " from session_v2 s where s.parent_id is null"
                + " and (s.time_archived is null or s.time_archived = 0)"
                + " order by s.time_updated desc limit 100", null);
            while (cursor.moveToNext()) {
                sessions.add(new Session(cursor.getString(0), cursor.isNull(1) ? "" : cursor.getString(1),
                    cursor.getLong(2), cursor.getInt(3)));
            }
            return sessions;
        } catch (Exception ignored) {
            // Fall through to the legacy table below.
        } finally {
            if (cursor != null) cursor.close();
            if (db != null) db.close();
        }
        try {
            db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery("select id, title, time_updated from session where parent_id is null"
                + " order by time_updated desc limit 100", null);
            while (cursor.moveToNext()) {
                sessions.add(new Session(cursor.getString(0), cursor.isNull(1) ? "" : cursor.getString(1),
                    cursor.getLong(2), 0));
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
            if (db != null) db.close();
        }
        return sessions;
    }

    Page transcriptPage(String sessionId, String cursor) {
        try {
            JSONObject service = serviceInfo();
            if (service != null) {
                String query = cursor == null || cursor.isEmpty()
                    ? "?order=desc&limit=80"
                    : "?limit=80&cursor=" + URLEncoder.encode(cursor, "UTF-8");
                JSONObject result = apiGet(service, "/api/session/" + sessionId + "/message" + query);
                JSONArray data = result.optJSONArray("data");
                if (data != null) {
                    List<Entry> page = new ArrayList<>();
                    for (int i = data.length() - 1; i >= 0; i--) {
                        appendMessageEntries(data.optJSONObject(i), page);
                    }
                    JSONObject cursorObject = result.optJSONObject("cursor");
                    String next = cursorObject == null || cursorObject.isNull("next")
                        ? null : cursorObject.optString("next", null);
                    if (next != null && next.isEmpty()) next = null;
                    return new Page(page, next);
                }
            }
        } catch (Exception ignored) {
        }
        return new Page(databaseEntries(sessionId), null);
    }

    private void appendMessageEntries(JSONObject message, List<Entry> entries) {
        if (message == null) return;
        String type = message.optString("type", "");
        if ("user".equals(type)) {
            String text = message.isNull("text") ? "" : message.optString("text", "");
            List<Attachment> attachments = new ArrayList<>();
            JSONArray files = message.optJSONArray("files");
            if (files != null) {
                for (int i = 0; i < files.length(); i++) {
                    JSONObject file = files.optJSONObject(i);
                    if (file == null) continue;
                    String name = file.optString("name", "file");
                    String mime = file.optString("mime", "application/octet-stream");
                    String data = file.isNull("data") ? null : file.optString("data", null);
                    attachments.add(new Attachment(name, mime, data));
                }
            }
            Matcher blocks = FILE_BLOCK.matcher(text);
            StringBuffer display = new StringBuffer();
            while (blocks.find()) {
                attachments.add(new Attachment(blocks.group(1), "text/plain", null));
                blocks.appendReplacement(display, "");
            }
            blocks.appendTail(display);
            String shown = display.toString().trim();
            if (!shown.isEmpty() || !attachments.isEmpty()) entries.add(Entry.user(shown, attachments));
            return;
        }
        if (!"assistant".equals(type)) return;
        JSONArray content = message.optJSONArray("content");
        if (content == null) return;
        for (int i = 0; i < content.length(); i++) {
            JSONObject part = content.optJSONObject(i);
            if (part == null) continue;
            String partType = part.optString("type", "");
            if ("text".equals(partType)) {
                String text = part.optString("text", "");
                if (!text.trim().isEmpty()) entries.add(Entry.text(Entry.ASSISTANT, text));
            } else if ("reasoning".equals(partType)) {
                String text = part.optString("text", "");
                if (!text.trim().isEmpty()) entries.add(Entry.text(Entry.THINKING, text));
            } else if ("tool".equals(partType)) {
                JSONObject state = part.optJSONObject("state");
                if (state == null) state = new JSONObject();
                entries.add(Entry.tool(part.optString("name", "tool"), state));
            }
        }
    }

    List<Model> models() {
        List<Model> models = new ArrayList<>();
        try {
            JSONObject service = serviceInfo();
            if (service == null) return models;
            JSONObject result = apiGet(service, "/api/model");
            JSONArray data = result.optJSONArray("data");
            if (data == null) return models;
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                String provider = item.optString("providerID", "");
                String modelID = item.optString("modelID", item.optString("id", ""));
                if (provider.isEmpty() || modelID.isEmpty()) continue;
                String id = provider + "/" + modelID;
                if (!seen.add(id)) continue;
                List<String> variants = new ArrayList<>();
                JSONArray vs = item.optJSONArray("variants");
                if (vs != null) {
                    for (int j = 0; j < vs.length(); j++) {
                        JSONObject variant = vs.optJSONObject(j);
                        String variantId = variant == null ? "" : variant.optString("id", "");
                        if (!variantId.isEmpty()) variants.add(variantId);
                    }
                }
                models.add(new Model(id, item.optString("name", modelID), provider, variants));
            }
        } catch (Exception ignored) {
        }
        return models;
    }

    List<Entry> entries(String sessionId) {
        return transcriptPage(sessionId, null).entries;
    }

    private List<Entry> databaseEntries(String sessionId) {
        List<Entry> entries = new ArrayList<>();
        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery("select m.id, m.type, m.data, p.ordinal, p.type, p.data"
                + " from session_message m"
                + " left join session_part p on p.message_id = m.id"
                + " and p.type in ('text', 'reasoning', 'tool')"
                + " where m.session_id = ? and m.type in ('user', 'assistant')"
                + " order by m.seq asc, p.ordinal asc", new String[]{sessionId});
            String lastMessage = null;
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String type = cursor.getString(1);
                String data = cursor.isNull(2) ? "" : cursor.getString(2);
                String partType = cursor.isNull(4) ? null : cursor.getString(4);
                String partData = cursor.isNull(5) ? null : cursor.getString(5);
                if ("user".equals(type)) {
                    if (id.equals(lastMessage)) continue;
                    lastMessage = id;
                    JSONObject row = SessionHistory.parse(data);
                    String text = row == null ? "" : row.optString("text");
                    if (!text.trim().isEmpty()) entries.add(Entry.text(Entry.USER, text));
                    continue;
                }
                if (partType == null || partData == null) continue;
                JSONObject part = SessionHistory.parse(partData);
                if (part == null) continue;
                if ("text".equals(partType)) {
                    String text = part.optString("text");
                    if (!text.trim().isEmpty()) entries.add(Entry.text(Entry.ASSISTANT, text));
                } else if ("reasoning".equals(partType)) {
                    String text = part.optString("text");
                    if (!text.trim().isEmpty()) entries.add(Entry.text(Entry.THINKING, text));
                } else if ("tool".equals(partType)) {
                    String name = part.optString("name", "tool");
                    entries.add(Entry.tool(name, part.optJSONObject("state")));
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
            if (db != null) db.close();
        }
        return entries;
    }

    static final class Credential {
        final String label;
        final String key;
        final int active;

        Credential(String label, String key, int active) {
            this.label = label == null ? "" : label;
            this.key = key == null ? "" : key;
            this.active = active;
        }
    }

    List<Credential> credentials() {
        List<Credential> result = new ArrayList<>();
        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            if (!database.isFile()) return result;
            db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery("select label, value, active from credential where integration_id = 'opencode'"
                + " order by active desc, time_updated desc", null);
            while (cursor.moveToNext()) {
                String label = cursor.isNull(0) ? "" : cursor.getString(0);
                JSONObject value = SessionHistory.parse(cursor.isNull(1) ? "" : cursor.getString(1));
                String key = value == null ? "" : value.optString("key", "");
                result.add(new Credential(label, key, cursor.getInt(2)));
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
            if (db != null) db.close();
        }
        return result;
    }

    void activateCredential(String key, String label) {
        if (key == null || key.trim().isEmpty()) return;
        SQLiteDatabase db = null;
        try {
            if (!database.isFile()) return;
            db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READWRITE);
            db.execSQL("update credential set active = 0 where integration_id = 'opencode'");
            String matchedId = null;
            try (Cursor cursor = db.rawQuery("select id, value from credential where integration_id = 'opencode'", null)) {
                while (cursor.moveToNext()) {
                    JSONObject value = SessionHistory.parse(cursor.isNull(1) ? "" : cursor.getString(1));
                    if (value != null && key.equals(value.optString("key", ""))) {
                        matchedId = cursor.getString(0);
                        break;
                    }
                }
            }
            long now = System.currentTimeMillis();
            if (matchedId != null) {
                db.execSQL("update credential set active = 1, time_updated = ? where id = ?", new Object[]{now, matchedId});
            } else {
                ContentValues values = new ContentValues();
                values.put("id", "cred_" + UUID.randomUUID().toString().replace("-", ""));
                values.put("integration_id", "opencode");
                values.put("label", label == null || label.trim().isEmpty() ? "OpenCode" : label.trim());
                values.put("value", new JSONObject().put("type", "key").put("key", key.trim()).toString());
                values.put("active", 1);
                values.put("time_created", now);
                values.put("time_updated", now);
                db.insert("credential", null, values);
            }
        } catch (Exception ignored) {
        } finally {
            if (db != null) db.close();
        }
    }
}
