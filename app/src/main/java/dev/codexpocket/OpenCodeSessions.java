package dev.codexpocket;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Reads OpenCode sessions and messages from OpenCode's own SQLite database. */
final class OpenCodeSessions {
    private static final int MAX_ENTRIES = 200;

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

        private Entry(int kind, String text, String toolName, JSONObject toolInput, JSONObject toolState) {
            this.kind = kind;
            this.text = text == null ? "" : text;
            this.toolName = toolName == null ? "tool" : toolName;
            this.toolInput = toolInput;
            this.toolState = toolState;
        }

        static Entry text(int kind, String text) {
            return new Entry(kind, text, null, null, null);
        }

        static Entry tool(String name, JSONObject state) {
            JSONObject input = state == null ? null : state.optJSONObject("input");
            return new Entry(TOOL, "", name, input, state);
        }
    }

    private final File database;

    OpenCodeSessions(File agentHome) {
        database = new File(agentHome, ".local/share/opencode/opencode.db");
    }

    boolean available() {
        return database.isFile();
    }

    List<Session> list() {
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

    List<Entry> entries(String sessionId) {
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
        if (entries.size() > MAX_ENTRIES) {
            return new ArrayList<>(entries.subList(entries.size() - MAX_ENTRIES, entries.size()));
        }
        return entries;
    }
}
