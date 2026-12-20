package dev.codexpocket;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;

/** Reads OpenCode sessions and messages from OpenCode's own SQLite database. */
final class OpenCodeSessions {
    private static final int MAX_MESSAGES = 120;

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

    List<SessionHistory.Message> messages(String sessionId) {
        List<SessionHistory.Message> messages = new ArrayList<>();
        SQLiteDatabase db = null;
        Cursor cursor = null;
        try {
            db = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY);
            cursor = db.rawQuery("select m.id, m.type, m.data, p.ordinal, p.data"
                + " from session_message m"
                + " left join session_part p on p.message_id = m.id and p.type = 'text'"
                + " where m.session_id = ? and m.type in ('user', 'assistant')"
                + " order by m.seq asc, p.ordinal asc", new String[]{sessionId});
            String currentId = null;
            boolean currentUser = false;
            StringBuilder currentText = new StringBuilder();
            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String type = cursor.getString(1);
                String data = cursor.isNull(2) ? "" : cursor.getString(2);
                String partData = cursor.isNull(4) ? null : cursor.getString(4);
                if (!id.equals(currentId)) {
                    addMessage(messages, currentId, currentUser, currentText);
                    currentId = id;
                    currentUser = "user".equals(type);
                    currentText.setLength(0);
                    if (currentUser) {
                        JSONObject row = SessionHistory.parse(data);
                        if (row != null) currentText.append(row.optString("text"));
                    }
                }
                if (!currentUser && partData != null) {
                    JSONObject part = SessionHistory.parse(partData);
                    if (part != null) {
                        String text = part.optString("text");
                        if (!text.isEmpty()) {
                            if (currentText.length() > 0) currentText.append('\n');
                            currentText.append(text);
                        }
                    }
                }
            }
            addMessage(messages, currentId, currentUser, currentText);
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
            if (db != null) db.close();
        }
        if (messages.size() > MAX_MESSAGES) {
            return new ArrayList<>(messages.subList(messages.size() - MAX_MESSAGES, messages.size()));
        }
        return messages;
    }

    private static void addMessage(List<SessionHistory.Message> messages, String id, boolean user,
                                   StringBuilder text) {
        if (id == null) return;
        String value = text.toString().trim();
        if (value.isEmpty()) return;
        messages.add(new SessionHistory.Message(user, value));
    }
}
