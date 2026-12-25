package dev.codexpocket;

import static dev.codexpocket.IosStyle.*;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.inputmethod.InputMethodManager;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PocketTerminal extends LinearLayout implements TerminalViewClient, TerminalSessionClient {
    private static final Pattern TERMINAL_URL = Pattern.compile("(?i)https?://[^\\s<>\"'`]+");

    interface Callbacks {
        void launchMenu();
        void startShell();
        void openTerminalUrl(String url);
        void onCodexStart();
        void onCodexEnd();
        void onAgentStart();
        void onAgentEnd();
        void onTerminalStateChanged();
        void onTerminalText(String transcript);
        void onTerminalError(String description);
    }

    private final TerminalView view;
    private final Callbacks callbacks;
    private final TextView ctrlKey;
    private final TextView altKey;
    private final TextView launch;
    private final TextView keysToggle;
    private final HorizontalScrollView extraKeys;
    private TerminalSession session;
    private boolean control;
    private boolean alt;
    private boolean codexRunning;
    private float fontSize = 13;

    PocketTerminal(Context context, Callbacks callbacks) {
        super(context);
        this.callbacks = callbacks;
        setOrientation(VERTICAL);
        setBackgroundColor(BACKGROUND);

        launch = action(context, "Open shell", "Open Bash", BLUE, () -> {
            if (isOpen()) callbacks.launchMenu();
            else callbacks.startShell();
        });
        keysToggle = action(context, "Keys", "Show or hide terminal keys", BLUE, this::toggleExtraKeys);
        keysToggle.setBackground(tap(context, ELEVATED, 10));
        TextView keyboardButton = action(context, "⌨", "Show keyboard", BLUE, this::keyboard);

        view = new TerminalView(context, null) {
            @Override public void updateSize() {
                try {
                    super.updateSize();
                } catch (RuntimeException | UnsatisfiedLinkError failure) {
                    post(() -> {
                        dispose();
                        callbacks.onTerminalError("Could not start the terminal: " + failure.getMessage());
                    });
                }
            }
        };
        view.setTerminalViewClient(this);
        view.setKeepScreenOn(false);
        view.setFocusable(true);
        view.setFocusableInTouchMode(true);
        view.setBackgroundColor(BACKGROUND);
        applyFont();
        addView(view, new LayoutParams(-1, 0, 1));

        extraKeys = new HorizontalScrollView(context);
        extraKeys.setHorizontalScrollBarEnabled(false);
        extraKeys.setFillViewport(true);
        extraKeys.setBackgroundColor(BACKGROUND);
        LinearLayout keys = new LinearLayout(context);
        keys.setGravity(Gravity.CENTER_VERTICAL);
        keys.setPadding(dp(context, 8), dp(context, 3), dp(context, 8), dp(context, 5));
        key(keys, "Paste", "Paste copied text into the terminal", this::paste);
        ctrlKey = key(keys, "Ctrl", "Control", this::toggleControl);
        altKey = key(keys, "Alt", "Alt", this::toggleAlt);
        scan(keys, "Esc", "Escape", KeyEvent.KEYCODE_ESCAPE);
        scan(keys, "Tab", "Tab", KeyEvent.KEYCODE_TAB);
        scan(keys, "←", "Left arrow", KeyEvent.KEYCODE_DPAD_LEFT);
        scan(keys, "↑", "Up arrow", KeyEvent.KEYCODE_DPAD_UP);
        scan(keys, "↓", "Down arrow", KeyEvent.KEYCODE_DPAD_DOWN);
        scan(keys, "→", "Right arrow", KeyEvent.KEYCODE_DPAD_RIGHT);
        scan(keys, "Home", "Home", KeyEvent.KEYCODE_MOVE_HOME);
        scan(keys, "End", "End", KeyEvent.KEYCODE_MOVE_END);
        scan(keys, "PgUp", "Page up", KeyEvent.KEYCODE_PAGE_UP);
        scan(keys, "PgDn", "Page down", KeyEvent.KEYCODE_PAGE_DOWN);
        extraKeys.addView(keys);
        boolean showKeys = context.getSharedPreferences("terminal_ui", Context.MODE_PRIVATE)
            .getBoolean("extra_keys_visible", true);
        extraKeys.setVisibility(showKeys ? VISIBLE : GONE);
        keysToggle.setSelected(showKeys);
        keysToggle.setBackground(tap(context, showKeys ? ELEVATED : BACKGROUND, 10));
        addView(extraKeys);

        LinearLayout controls = new LinearLayout(context);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(dp(context, 10), dp(context, 2), dp(context, 10), dp(context, 4));
        controls.setBackgroundColor(BACKGROUND);
        controls.addView(launch, new LayoutParams(-2, dp(context, 38)));
        controls.addView(new android.view.View(context), new LayoutParams(0, 1, 1));
        controls.addView(keysToggle, new LayoutParams(-2, dp(context, 38)));
        controls.addView(keyboardButton, new LayoutParams(dp(context, 48), dp(context, 38)));
        addView(controls);
    }

    private TextView key(LinearLayout keys, String label, String description, Runnable click) {
        TextView button = action(getContext(), label, description, TEXT, click);
        button.setTextSize(12);
        button.setMinWidth(dp(getContext(), 42));
        button.setBackground(tap(getContext(), ELEVATED, 10));
        LayoutParams params = new LayoutParams(-2, dp(getContext(), 36));
        params.rightMargin = dp(getContext(), 4);
        keys.addView(button, params);
        return button;
    }

    private void scan(LinearLayout keys, String label, String description, int code) {
        key(keys, label, description, () -> {
            if (!isOpen()) return;
            view.onKeyDown(code, new KeyEvent(KeyEvent.ACTION_DOWN, code));
            view.onKeyUp(code, new KeyEvent(KeyEvent.ACTION_UP, code));
        });
    }

    boolean isOpen() {
        return session != null && session.isRunning();
    }

    boolean isCodexRunning() {
        return codexRunning;
    }

    void attach(TerminalSession next) {
        dispose();
        session = next;
        view.attachSession(next);
        launch.setText("Agents");
        launch.setContentDescription("Interactive agent options");
    }

    void dispose() {
        TerminalSession old = session;
        session = null;
        codexRunning = false;
        if (old != null && old.getPid() > 0 && old.isRunning()) old.finishIfRunning();
        view.attachSession(null);
        launch.setText("Open shell");
        launch.setContentDescription("Open Bash");
        callbacks.onTerminalStateChanged();
    }

    void runLine(String command) {
        if (isOpen()) session.write(command + "\r");
    }

    void keyboard() {
        if (!isOpen()) {
            callbacks.startShell();
            return;
        }
        view.setFocusableInTouchMode(true);
        view.requestFocus();
        view.postDelayed(() -> {
            if (!isOpen() || !isShown()) return;
            InputMethodManager input = getContext().getSystemService(InputMethodManager.class);
            input.restartInput(view);
            input.showSoftInput(view, InputMethodManager.SHOW_FORCED);
        }, 120);
    }

    private void toggleControl() {
        control = !control;
        keyState(ctrlKey, control);
    }

    private void toggleAlt() {
        alt = !alt;
        keyState(altKey, alt);
    }

    private void toggleExtraKeys() {
        boolean visible = extraKeys.getVisibility() != VISIBLE;
        extraKeys.setVisibility(visible ? VISIBLE : GONE);
        keysToggle.setSelected(visible);
        keysToggle.setBackground(tap(getContext(), visible ? ELEVATED : BACKGROUND, 10));
        getContext().getSharedPreferences("terminal_ui", Context.MODE_PRIVATE).edit()
            .putBoolean("extra_keys_visible", visible).apply();
    }

    private void keyState(TextView key, boolean state) {
        key.setSelected(state);
        key.setBackground(tap(getContext(), state ? BUBBLE : ELEVATED, 8));
    }

    private void paste() {
        if (session != null) onPasteTextFromClipboard(session);
    }

    private void applyFont() {
        view.setTextSize(Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
            fontSize, getResources().getDisplayMetrics())));
    }

    @Override public float onScale(float scale) {
        if (scale < .92f || scale > 1.08f) {
            fontSize = Math.max(9, Math.min(23, fontSize * scale));
            applyFont();
            return 1f;
        }
        return scale;
    }

    @Override public void onSingleTapUp(MotionEvent e) {
        String url = terminalUrlAt(e);
        if (url != null) callbacks.openTerminalUrl(url);
        else keyboard();
    }

    private String terminalUrlAt(MotionEvent event) {
        TerminalEmulator emulator = view.mEmulator;
        if (emulator == null) return null;
        int[] cell = view.getColumnAndRow(event, true);
        int column = cell[0];
        int row = cell[1];
        TerminalBuffer screen = emulator.getScreen();
        int firstRow = -screen.getActiveTranscriptRows();
        int lastRow = emulator.mRows - 1;
        if (column < 0 || column >= emulator.mColumns || row < firstRow || row > lastRow) return null;

        int startRow = row;
        while (startRow > firstRow && screen.getLineWrap(startRow - 1)) startRow--;
        int endRow = row;
        while (endRow < lastRow && screen.getLineWrap(endRow)) endRow++;

        String line = screen.getSelectedText(0, startRow, emulator.mColumns, endRow, true, true);
        int offset = screen.getTextIndexAtColumn(row, column);
        if (row > startRow) {
            offset += screen.getSelectedText(0, startRow, emulator.mColumns, row - 1, true, true).length();
        }
        Matcher matcher = TERMINAL_URL.matcher(line);
        while (matcher.find()) {
            int end = trimUrlPunctuation(line, matcher.start(), matcher.end());
            if (offset >= matcher.start() && offset < end) return line.substring(matcher.start(), end);
        }
        return null;
    }

    private static int trimUrlPunctuation(String line, int start, int end) {
        while (end > start) {
            char last = line.charAt(end - 1);
            if (".,;:!?…".indexOf(last) >= 0) {
                end--;
                continue;
            }
            char opening = last == ')' ? '(' : last == ']' ? '[' : last == '}' ? '{' : 0;
            if (opening != 0 && count(line, start, end, last) > count(line, start, end, opening)) {
                end--;
                continue;
            }
            break;
        }
        return end;
    }

    private static int count(String text, int start, int end, char target) {
        int result = 0;
        for (int i = start; i < end; i++) if (text.charAt(i) == target) result++;
        return result;
    }
    @Override public boolean shouldBackButtonBeMappedToEscape() { return false; }
    @Override public boolean shouldEnforceCharBasedInput() { return true; }
    @Override public boolean shouldUseCtrlSpaceWorkaround() { return false; }
    @Override public boolean isTerminalViewSelected() { return isShown(); }
    @Override public void copyModeChanged(boolean copyMode) {}
    @Override public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession source) { return false; }
    @Override public boolean onKeyUp(int keyCode, KeyEvent e) { return false; }
    @Override public boolean onLongPress(MotionEvent event) { return false; }
    @Override public boolean readControlKey() {
        boolean pressed = control;
        if (pressed) toggleControl();
        return pressed;
    }
    @Override public boolean readAltKey() {
        boolean pressed = alt;
        if (pressed) toggleAlt();
        return pressed;
    }
    @Override public boolean readShiftKey() { return false; }
    @Override public boolean readFnKey() { return false; }
    @Override public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession source) { return false; }

    @Override public void onEmulatorSet() {
        if (session == null || session.getEmulator() == null) return;
        TerminalEmulator emulator = session.getEmulator();
        emulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_FOREGROUND] = TEXT;
        emulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND] = BACKGROUND;
        emulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] = BLUE;
    }

    void applyTheme() {
        setBackgroundColor(BACKGROUND);
        view.setBackgroundColor(BACKGROUND);
        extraKeys.setBackgroundColor(BACKGROUND);
        keysToggle.setBackground(tap(getContext(), extraKeys.getVisibility() == VISIBLE
            ? ELEVATED : BACKGROUND, 10));
        onEmulatorSet();
        view.onScreenUpdated();
    }

    @Override public void onTextChanged(TerminalSession source) {
        if (source != session) return;
        view.onScreenUpdated();
        TerminalEmulator emulator = source.getEmulator();
        if (emulator == null) return;
        String transcript = emulator.getScreen().getTranscriptTextWithFullLinesJoined();
        if (transcript.contains("accounts.google.com/o/oauth2/auth")) callbacks.onTerminalText(transcript);
    }

    @Override public void onTitleChanged(TerminalSession source) {
        if (source != session) return;
        String title = source.getTitle();
        if (LocalRuntime.AGENT_START.equals(title) && !codexRunning) {
            codexRunning = true;
            callbacks.onAgentStart();
        } else if (LocalRuntime.CODEX_START.equals(title)) {
            callbacks.onCodexStart();
        } else if (LocalRuntime.CODEX_END.equals(title)) {
            callbacks.onCodexEnd();
        } else if (LocalRuntime.AGENT_END.equals(title) && codexRunning) {
            codexRunning = false;
            callbacks.onAgentEnd();
            callbacks.onCodexEnd();
        }
    }

    @Override public void onSessionFinished(TerminalSession source) {
        if (source != session) return;
        launch.setText("Open shell");
        launch.setContentDescription("Open Bash");
        if (codexRunning) {
            codexRunning = false;
            callbacks.onAgentEnd();
            callbacks.onCodexEnd();
        }
        callbacks.onTerminalStateChanged();
    }

    @Override public void onCopyTextToClipboard(TerminalSession source, String text) {
        getContext().getSystemService(ClipboardManager.class)
            .setPrimaryClip(ClipData.newPlainText("Terminal selection", text));
    }

    @Override public void onPasteTextFromClipboard(TerminalSession source) {
        ClipData clip = getContext().getSystemService(ClipboardManager.class).getPrimaryClip();
        TerminalEmulator emulator = source.getEmulator();
        if (clip != null && clip.getItemCount() > 0 && emulator != null && isOpen()) {
            String text = clip.getItemAt(0).coerceToText(getContext()).toString();
            text = text.replaceAll("[\\r\\n]+$", "");
            if (!text.isEmpty()) emulator.paste(text);
        }
    }

    @Override public void onBell(TerminalSession source) {}
    @Override public void onColorsChanged(TerminalSession source) { view.invalidate(); }
    @Override public void onTerminalCursorStateChange(boolean state) { view.invalidate(); }
    @Override public Integer getTerminalCursorStyle() { return TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR; }

    @Override public void logError(String tag, String message) { Log.e(tag, message); }
    @Override public void logWarn(String tag, String message) { Log.w(tag, message); }
    @Override public void logInfo(String tag, String message) { Log.i(tag, message); }
    @Override public void logDebug(String tag, String message) { Log.d(tag, message); }
    @Override public void logVerbose(String tag, String message) { Log.v(tag, message); }
    @Override public void logStackTraceWithMessage(String tag, String message, Exception error) { Log.e(tag, message, error); }
    @Override public void logStackTrace(String tag, Exception error) { Log.e(tag, error.getMessage(), error); }
}
