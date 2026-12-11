package dev.codexpocket;

import static dev.codexpocket.IosStyle.*;

import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.pm.PackageInstaller;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.provider.OpenableColumns;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final int IMPORT = 10;
    private static final int EXPORT = 11;
    private static final int ATTACH_IMAGES = 12;
    private static final int ATTACH_FILES = 13;
    private static final int TAKE_PHOTO = 14;
    private static final int INSTALL_PERMISSION = 15;
    private static final int BG = BACKGROUND;
    private static final int MUTED = SECONDARY;

    private static final int LOG_LIMIT = 85_000;
    private static final String LEGACY_PROJECT = "Мій проєкт";
    private static final Pattern DEVICE_CODE = Pattern.compile("(?<![A-Z0-9])[A-Z0-9]{4,5}-[A-Z0-9]{4,5}(?![A-Z0-9])");

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final StringBuilder log = new StringBuilder();
    private LocalRuntime runtime;
    private SharedPreferences preferences;
    private File projects;
    private File project;
    private String thread = "";
    private String deviceCode = "";
    private File updateApk;
    private Uri cameraOutputUri;
    private String model = "";
    private String effort = "";
    private String agent = "Codex";
    private String agentModel = "";
    private String agentEffort = "";
    private final List<String> openCodeModels = new ArrayList<>();
    private final List<ModelChoice> modelCatalog = new ArrayList<>();
    private final List<Attachment> attachments = new ArrayList<>();
    private volatile boolean stopped;
    private boolean busy;
    private String activeAssistantLabel = "Codex";
    private boolean stoppable;
    private boolean terminal;
    private boolean usage;
    private boolean showToolActivity;
    private boolean menuShowing;
    private boolean startTerminalWhenIdle;
    private long terminalCodexStarted;

    private FrameLayout content;
    private FrameLayout rootLayer;
    private FrameLayout menuLayer;
    private ScrollView chatScroll;
    private LinearLayout chat;
    private LinearLayout usageContent;
    private LinearLayout empty;
    private LinearLayout composerPanel;
    private LinearLayout activityPanel;
    private LinearLayout attachmentStrip;
    private PocketTerminal terminalPane;
    private ImageView send;
    private ImageView expandComposer;
    private TextView status;
    private TextView projectName;
    private TextView device;
    private ProgressBar spinner;
    private EditText editor;
    private TextView expandedAttachmentLabel;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        runtime = new LocalRuntime(this);
        preferences = getPreferences(MODE_PRIVATE);
        model = preferences.getString("model", "");
        effort = preferences.getString("effort", "");
        agent = preferences.getString("agent", "Codex");
        agentModel = preferences.getString("agent_model:" + agent, "");
        agentEffort = preferences.getString("agent_effort:" + agent, "");
        showToolActivity = preferences.getBoolean("show_tool_activity", true);
        projects = new File(getFilesDir(), "projects");
        String initial = new File(projects, LEGACY_PROJECT).isDirectory() ? LEGACY_PROJECT : "My Project";
        project = new File(projects, preferences.getString("project", initial));
        LinearLayout page = column();
        page.setBackgroundColor(BG);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        rootLayer = new FrameLayout(this) {
            private float touchX;
            private float touchY;
            private boolean swipeArmed;
            private boolean swipeCaptured;

            private boolean beginsInChat(MotionEvent event) {
                if (chatScroll == null || chatScroll.getVisibility() != View.VISIBLE) return false;
                int[] position = new int[2];
                chatScroll.getLocationOnScreen(position);
                float x = event.getRawX();
                float y = event.getRawY();
                return x >= position[0] && x <= position[0] + chatScroll.getWidth()
                    && y >= position[1] && y <= position[1] + chatScroll.getHeight();
            }

            @Override public boolean onInterceptTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touchX = event.getX();
                    touchY = event.getY();
                    int[] position = new int[2];
                    getLocationOnScreen(position);
                    float screenX = event.getRawX();
                    boolean edge = menuShowing
                        ? screenX > position[0] + getWidth() - dp(28)
                        : screenX < position[0] + dp(28);
                    swipeArmed = menuShowing || edge || beginsInChat(event);
                    swipeCaptured = false;
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && swipeCaptured) {
                    return true;
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && swipeArmed) {
                    float dx = event.getX() - touchX;
                    float dy = event.getY() - touchY;
                    if (Math.abs(dx) > dp(76) && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                        if (!menuShowing && dx > 0) showMainMenu();
                        else if (menuShowing && dx < 0) hideMainMenu();
                        swipeCaptured = true;
                        return true;
                    }
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    swipeArmed = false;
                    swipeCaptured = false;
                }
                return false;
            }

            @Override public boolean onTouchEvent(MotionEvent event) {
                if (!swipeCaptured) return super.onTouchEvent(event);
                if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    swipeArmed = false;
                    swipeCaptured = false;
                }
                return true;
            }
        };
        rootLayer.setBackgroundColor(BG);
        rootLayer.setOnApplyWindowInsetsListener((view, insets) -> {
            int bottom = insets.getSystemWindowInsetBottom();
            if (Build.VERSION.SDK_INT >= 30) {
                bottom = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime()).bottom;
            }
            view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), bottom);
            return insets;
        });
        page.setFocusableInTouchMode(true);
        rootLayer.addView(page, new FrameLayout.LayoutParams(-1, -1));
        menuLayer = new FrameLayout(this);
        menuLayer.setVisibility(View.GONE);
        rootLayer.addView(menuLayer, new FrameLayout.LayoutParams(-1, -1));
        setContentView(rootLayer);
        page.requestFocus();
        buildHeader(page);
        buildContent(page);
        buildComposer(page);
        showMode(false, false);
        openProject(project);
    }

    private void buildHeader(LinearLayout page) {
        LinearLayout header = row();
        header.setPadding(dp(8), 0, dp(8), 0);
        header.setBackgroundColor(0x6622262d);
        header.setElevation(dp(4));
        ImageView menu = iconButton(R.drawable.ic_back, "Main menu", 0x00000000, BLUE, this::showMainMenu);
        header.addView(menu, size(44, 48));
        projectName = text("", 17, TEXT, true);
        projectName.setSingleLine(true);
        projectName.setGravity(Gravity.CENTER);
        projectName.setEllipsize(TextUtils.TruncateAt.END);
        projectName.setOnClickListener(view -> chooseProject());
        projectName.setFocusable(true);
        header.addView(projectName, new LinearLayout.LayoutParams(0, dp(56), 1));
        header.addView(new View(this), size(44, 48));
        page.addView(header);
    }

    private void buildContent(LinearLayout page) {
        content = new FrameLayout(this);
        page.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatScroll.setVerticalScrollBarEnabled(false);
        chat = column();
        chat.setPadding(dp(16), dp(12), dp(16), dp(12));
        chatScroll.addView(chat, new ScrollView.LayoutParams(-1, -2));
        content.addView(chatScroll, new FrameLayout.LayoutParams(-1, -1));
        empty = column();
        empty.setGravity(Gravity.CENTER);
        TextView headline = text("New chat", 29, TEXT, true);
        empty.addView(headline);
        TextView chip = button("Explore this project", "Explore the project", SURFACE, BLUE, () -> {
            if (busy) return;
            String draft = "Give me a short tour of this project and its main files.";
            editor.setText(draft);
            editor.setSelection(draft.length());
            editor.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
        });
        LinearLayout.LayoutParams suggestion = size(-2, 44);
        suggestion.topMargin = dp(14);
        empty.addView(chip, suggestion);
        chat.addView(empty, new LinearLayout.LayoutParams(-1, -1));

        terminalPane = new PocketTerminal(this, new PocketTerminal.Callbacks() {
            @Override public void launchMenu() { showTerminalOptions(); }
            @Override public void startShell() { ensureTerminal(); }
            @Override public void onCodexStart() {
                terminalCodexStarted = System.currentTimeMillis();
                idleStatus();
                updateSend();
            }
            @Override public void onCodexEnd() { syncTerminalHistory(); }
            @Override public void onAgentStart() { idleStatus(); updateSend(); }
            @Override public void onAgentEnd() { updateSend(); }
            @Override public void onTerminalError(String description) {
                appendLog(description + "\n");
                notice(description);
            }
        });
        content.addView(terminalPane, new FrameLayout.LayoutParams(-1, -1));

        ScrollView usageScroll = new ScrollView(this);
        usageScroll.setFillViewport(true);
        usageContent = column();
        usageContent.setPadding(dp(20), dp(18), dp(20), dp(24));
        usageScroll.addView(usageContent, new ScrollView.LayoutParams(-1, -2));
        usageScroll.setVisibility(View.GONE);
        content.addView(usageScroll, new FrameLayout.LayoutParams(-1, -1));
    }

    private void buildComposer(LinearLayout page) {
        composerPanel = column();
        composerPanel.setPadding(dp(8), 0, dp(8), dp(8));
        activityPanel = row();
        activityPanel.setVisibility(View.GONE);
        spinner = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        spinner.setIndeterminateTintList(ColorStateList.valueOf(BLUE));
        LinearLayout.LayoutParams spinnerParams = size(13, 13);
        spinnerParams.rightMargin = dp(7);
        activityPanel.addView(spinner, spinnerParams);
        status = text("", 12, MUTED, false);
        status.setSingleLine(true);
        status.setGravity(Gravity.CENTER_VERTICAL);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        activityPanel.addView(status, new LinearLayout.LayoutParams(0, dp(33), 1));
        device = button("Sign-in code", "Show sign-in code", SURFACE, BLUE, this::showDeviceCode);
        device.setVisibility(View.GONE);
        activityPanel.addView(device, size(120, 44));
        composerPanel.addView(activityPanel);

        attachmentStrip = row();
        attachmentStrip.setVisibility(View.GONE);
        android.widget.HorizontalScrollView attachmentScroll = new android.widget.HorizontalScrollView(this);
        attachmentScroll.setHorizontalScrollBarEnabled(false);
        attachmentScroll.addView(attachmentStrip, new android.widget.HorizontalScrollView.LayoutParams(-1, -2));
        composerPanel.addView(attachmentScroll);

        LinearLayout composer = row();
        composer.setPadding(dp(5), dp(4), dp(4), dp(4));
        composer.setBackground(panel(SURFACE, 25, SEPARATOR));
        editor = new EditText(this);
        editor.setBackground(null);
        editor.setPadding(dp(5), dp(8), dp(4), dp(8));
        editor.setTextColor(TEXT);
        editor.setHintTextColor(MUTED);
        editor.setHint("Message");
        editor.setTextSize(16);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        editor.setMaxLines(4);
        editor.setMinHeight(dp(40));
        ImageView attach = iconButton(R.drawable.ic_plus, "Composer options", 0x00000000,
            BLUE, this::showComposerOptions);
        composer.addView(attach, size(40, 40));
        composer.addView(editor, new LinearLayout.LayoutParams(0, -2, 1));
        expandComposer = iconButton(R.drawable.ic_expand, "Expand message composer", 0x00000000,
            MUTED, this::showExpandedComposer);
        expandComposer.setVisibility(View.GONE);
        composer.addView(expandComposer, size(40, 40));
        send = iconButton(R.drawable.ic_send, "Send message", BUBBLE, TEXT, this::submitOrStop);
        composer.addView(send, size(40, 40));
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                int lines = s == null || s.length() == 0 ? 0 : s.toString().split("\\n", -1).length;
                expandComposer.setVisibility(s != null && (s.length() >= 140 || lines >= 3)
                    ? View.VISIBLE : View.GONE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        composerPanel.addView(composer);
        page.addView(composerPanel);
    }

    private void showExpandedComposer() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout surface = column();
        surface.setPadding(dp(18), dp(18), dp(18), dp(14));
        surface.setBackgroundColor(BG);
        EditText expandedText = new EditText(this);
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(button("Cancel", "Close expanded composer", BG, MUTED, dialog::dismiss), size(72, 48));
        TextView title = text("Message", 18, TEXT, true);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        header.addView(button("Done", "Save expanded message", BG, BLUE, () -> {
            editor.setText(expandedText.getText());
            dialog.dismiss();
            editor.setSelection(editor.length());
        }), size(64, 48));
        surface.addView(header);

        expandedText.setText(editor.getText());
        expandedText.setTextColor(TEXT);
        expandedText.setHintTextColor(MUTED);
        expandedText.setHint("Write a detailed prompt…");
        expandedText.setTextSize(17);
        expandedText.setGravity(Gravity.TOP | Gravity.START);
        expandedText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        expandedText.setSingleLine(false);
        expandedText.setBackground(panel(SURFACE, 20, SEPARATOR));
        expandedText.setPadding(dp(16), dp(15), dp(16), dp(15));
        expandedText.setVerticalScrollBarEnabled(true);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(-1, 0, 1);
        textParams.topMargin = dp(10);
        textParams.bottomMargin = dp(12);
        surface.addView(expandedText, textParams);

        LinearLayout footer = row();
        ImageView attach = iconButton(R.drawable.ic_plus, "Composer options", 0x00000000,
            BLUE, this::showComposerOptions);
        footer.addView(attach, size(40, 40));
        expandedAttachmentLabel = text("", 12, MUTED, false);
        expandedAttachmentLabel.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(expandedAttachmentLabel, new LinearLayout.LayoutParams(0, dp(42), 1));
        updateExpandedAttachmentLabel();
        ImageView sendNow = iconButton(R.drawable.ic_send, "Send message", BUBBLE, TEXT, () -> {
            editor.setText(expandedText.getText());
            dialog.dismiss();
            submitOrStop();
        });
        footer.addView(sendNow, size(40, 40));
        surface.addView(footer);

        dialog.setContentView(surface);
        dialog.setOnDismissListener(ignored -> expandedAttachmentLabel = null);
        dialog.show();
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
            window.setLayout(-1, -1);
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            window.setStatusBarColor(BG);
            window.setNavigationBarColor(BG);
        }
        expandedText.requestFocus();
        expandedText.setSelection(expandedText.length());
        expandedText.post(() -> getSystemService(InputMethodManager.class)
            .showSoftInput(expandedText, InputMethodManager.SHOW_IMPLICIT));
    }

    private void showMode(boolean useTerminal, boolean animate) {
        if (!usage && terminal == useTerminal && animate) return;
        usage = false;
        terminal = useTerminal;
        chatScroll.setVisibility(terminal ? View.GONE : View.VISIBLE);
        terminalPane.setVisibility(terminal ? View.VISIBLE : View.GONE);
        ((View) usageContent.getParent()).setVisibility(View.GONE);
        composerPanel.setVisibility(terminal ? View.GONE : View.VISIBLE);
        enter(terminal ? terminalPane : chatScroll, animate ? 185 : 0);
        if (terminal) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(editor.getWindowToken(), 0);
            if (!terminalPane.isOpen()) ensureTerminal();
        } else {
            chatScroll.post(() -> chatScroll.scrollTo(0, chat.getHeight()));
            syncTerminalHistory();
        }
        idleStatus();
        updateSend();
    }

    private void showUsagePanel() {
        usage = true;
        terminal = false;
        chatScroll.setVisibility(View.GONE);
        terminalPane.setVisibility(View.GONE);
        ((View) usageContent.getParent()).setVisibility(View.VISIBLE);
        composerPanel.setVisibility(View.GONE);
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(editor.getWindowToken(), 0);
        renderUsage(null, null);
        loadUsageLimits();
    }

    private void idleStatus() {
        if (busy) return;
        activityPanel.setVisibility(View.GONE);
        spinner.setVisibility(View.GONE);
    }

    private void submitOrStop() {
        if (busy) {
            if (stoppable) stop();
            return;
        }
        if (terminalPane.isCodexRunning()) return;
        if (!agent.equals("Codex") && !runtime.agentToolsInstalled()) {
            notice("Install Claude Code and OpenCode from the main menu first.");
            showAgentTools();
            return;
        }
        String input = editor.getText().toString().trim();
        if (input.isEmpty() && attachments.isEmpty()) return;
        List<Attachment> selectedAttachments = new ArrayList<>(attachments);
        List<File> imageFiles = new ArrayList<>();
        List<File> otherFiles = new ArrayList<>();
        StringBuilder display = new StringBuilder(input);
        for (Attachment attachment : selectedAttachments) {
            if (display.length() > 0) display.append('\n');
            display.append("📎 ").append(attachment.name);
            (attachment.image ? imageFiles : otherFiles).add(attachment.file);
        }
        if (input.isEmpty()) input = "Please inspect the attached file(s).";
        final String prompt = input;
        String selectedAgent = agent;
        editor.setText("");
        attachments.clear();
        refreshAttachments();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(editor.getWindowToken(), 0);
        message(true, display.toString(), true, selectedAttachments);
        if (!selectedAgent.equals("Codex")) saveAgentMessage(true, display.toString(), selectedAttachments);
        appendLog("\n> " + prompt + "\n");
        File cwd = project;
        String session = agent.equals("Codex") ? thread : preferences.getString(agentSessionKey(), "");
        String selectedModel = agent.equals("Codex") ? model : agentModel;
        String selectedEffort = effort;
        String selectedAgentEffort = agentEffort;
        activeAssistantLabel = selectedAgent;
        Set<String> items = new HashSet<>();
        run("Working…", true, () -> {
            java.util.function.Consumer<String> receive = line -> {
                JSONObject event = SessionHistory.parse(line);
                onUi(() -> {
                    if (stopped) return;
                    if (event != null) handleEvent(event, items);
                    else if (!line.isEmpty()) appendLog(line + "\n");
                });
            };
            int exit = selectedAgent.equals("Codex")
                ? runtime.ask(cwd, session, selectedModel, selectedEffort, prompt, imageFiles, otherFiles, receive)
                : runtime.askAgent(selectedAgent, cwd, session, selectedModel, selectedAgentEffort, prompt,
                    mergeFiles(imageFiles, otherFiles), receive);
            if (exit == 0) return null;
            return () -> {
                appendLog("[exit " + exit + "]\n");
                notice("The request did not finish. See Activity log for details.");
            };
        });
    }

    private void handleEvent(JSONObject event, Set<String> items) {
        String type = event.optString("type");
        if (type.equals("agent.session")) {
            String id = event.optString("session_id");
            if (!id.isEmpty()) preferences.edit().putString(agentSessionKey(), id).apply();
            return;
        }
        if (type.equals("tool.activity")) {
            addToolActivity(event.optJSONObject("item"));
            return;
        }
        if (type.equals("thread.started")) {
            String id = event.optString("thread_id");
            if (SessionHistory.validId(id)) {
                setThread(id);
                appendLog("[session " + id + "]\n");
            }
            return;
        }
        if (type.equals("error") || type.equals("turn.failed")) {
            JSONObject error = event.optJSONObject("error");
            String detail = (error == null ? event : error).optString("message");
            if (!detail.isEmpty()) appendLog("! " + detail + "\n");
            return;
        }
        JSONObject item = event.optJSONObject("item");
        if (item == null) return;
        String kind = item.optString("type");
        if (kind.equals("command_execution")) {
            if (type.equals("item.started")) {
                status.setText("Running a command…");
                appendLog("$ " + item.optString("command") + "\n");
            } else if (type.equals("item.completed")) {
                String output = item.optString("aggregated_output");
                if (!output.isEmpty()) appendLog(output + "\n");
                if (!item.isNull("exit_code")) appendLog("[exit " + item.optInt("exit_code") + "]\n");
                status.setText("Working…");
            }
        } else if (type.equals("item.completed")) {
            if (kind.equals("agent_message") && items.add(item.optString("id"))) {
                String reply = item.optString("text");
                if (!reply.isEmpty()) {
                    message(false, reply, true);
                    appendLog("\n" + activeAssistantLabel + ": " + reply + "\n");
                    if (!activeAssistantLabel.equals("Codex")) saveAgentMessage(false, reply, new ArrayList<>());
                }
            } else if (kind.equals("file_change")) {
                JSONArray changes = item.optJSONArray("changes");
                for (int i = 0; changes != null && i < changes.length(); i++) {
                    JSONObject change = changes.optJSONObject(i);
                    if (change != null) appendLog("[" + change.optString("kind") + "] " + change.optString("path") + "\n");
                }
            } else if (kind.equals("error")) {
                appendLog("! " + item.optString("message") + "\n");
            }
        }
    }

    private void addToolActivity(JSONObject item) {
        if (!showToolActivity || item == null) return;
        JSONObject payload = item.optJSONObject("payload");
        boolean agentTool = payload == null && item.optString("type").equals("agentTool");
        if (payload == null && !agentTool) payload = item;
        String kind = agentTool ? "agentTool" : payload.optString("type");
        kind = kind.replace("command_execution", "commandExecution")
            .replace("file_change", "fileChange").replace("mcp_tool_call", "mcpToolCall");
        String title;
        String detail;
        if (agentTool) {
            title = item.optString("name", "Agent tool");
            JSONObject input = item.optJSONObject("input");
            JSONObject state = item.optJSONObject("state");
            detail = input != null ? input.toString() : state != null ? state.toString() : "Tool activity";
        } else if (kind.equals("commandExecution")) {
            title = "Terminal command";
            detail = payload.optString("command", "");
        } else if (kind.equals("mcpToolCall")) {
            title = payload.optString("server", "Tool") + " · " + payload.optString("tool", "call");
            detail = payload.optString("status", "");
        } else if (kind.equals("fileChange")) {
            JSONArray changes = payload.optJSONArray("changes");
            title = "Changed " + (changes == null ? 0 : changes.length()) + " files";
            detail = "View file changes";
        } else {
            title = kind.replaceAll("([a-z])([A-Z])", "$1 $2");
            detail = payload.optString("status", "Completed");
        }
        LinearLayout group = row();
        group.setGravity(Gravity.START);
        LinearLayout card = column();
        card.setPadding(dp(12), dp(9), dp(12), dp(9));
        card.setBackground(panel(0xff15171d, 14, 0));
        TextView heading = text("◆  " + title, 13, BLUE, true);
        card.addView(heading);
        if (!detail.isEmpty()) {
            TextView summary = text(detail.length() > 180 ? detail.substring(0, 177) + "…" : detail,
                12, MUTED, false);
            summary.setMaxLines(2);
            summary.setEllipsize(TextUtils.TruncateAt.END);
            summary.setPadding(dp(18), dp(4), 0, 0);
            card.addView(summary);
        }
        card.setOnClickListener(view -> showToolDetails(title, item));
        card.setFocusable(true);
        group.addView(card, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        chat.addView(group, params);
        if (!terminal && !usage) chatScroll.post(() -> chatScroll.smoothScrollTo(0, chat.getHeight()));
    }

    private void showToolDetails(String title, JSONObject item) {
        IosSheet sheet = new IosSheet(this, title);
        JSONObject payload = item.optJSONObject("payload");
        if (payload == null) payload = item;
        StringBuilder details = new StringBuilder();
        if (payload != null) {
            details.append(payload.optString("type").replaceAll("([a-z])([A-Z])", "$1 $2"));
            String command = payload.optString("command");
            if (!command.isEmpty()) details.append("\n\n").append(command);
            String output = payload.optString("aggregatedOutput");
            if (!output.isEmpty()) details.append("\n\n").append(output);
            String error = payload.optString("error");
            if (!error.isEmpty()) details.append("\n\n").append(error);
            JSONArray changes = payload.optJSONArray("changes");
            for (int i = 0; changes != null && i < changes.length(); i++) {
                JSONObject change = changes.optJSONObject(i);
                if (change != null) details.append("\n").append(change.optString("kind"))
                    .append("  ").append(change.optString("path"));
            }
        }
        sheet.note(details.toString());
        sheet.show();
    }

    private void message(boolean user, String value, boolean animate) {
        message(user, value, animate, java.util.Collections.emptyList());
    }

    private void message(boolean user, String value, boolean animate, List<Attachment> attachments) {
        if (value.isEmpty()) return;
        empty.setVisibility(View.GONE);
        if (chat.getChildCount() > 120) chat.removeViewAt(1);
        LinearLayout group = row();
        group.setGravity(user ? Gravity.END : Gravity.START);
        TextView body = text("", 16, TEXT, false);
        body.setText(user ? value : ChatText.format(value));
        body.setTextIsSelectable(true);
        body.setLineSpacing(dp(4), 1);
        int width = content.getWidth();
        if (width == 0) width = getResources().getDisplayMetrics().widthPixels;
        body.setMaxWidth((int) (width * (user ? .79f : .89f)));
        LinearLayout bubble = column();
        bubble.setPadding(dp(13), dp(9), dp(13), dp(9));
        bubble.setBackground(panel(user ? BUBBLE : SURFACE, 19, 0));
        bubble.addView(body, new LinearLayout.LayoutParams(-2, -2));
        if (user) {
            LinearLayout previews = row();
            for (Attachment attachment : attachments) {
                if (!attachment.image) continue;
                Bitmap preview = decodeImage(attachment.file, 360);
                if (preview == null) continue;
                ImageView image = new ImageView(this);
                image.setImageBitmap(preview);
                image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                image.setBackground(panel(ELEVATED, 13, 0));
                image.setClipToOutline(true);
                image.setContentDescription("View " + attachment.name);
                image.setOnClickListener(view -> showPhotoViewer(attachment.file, attachment.name));
                LinearLayout.LayoutParams imageParams = size(100, 100);
                imageParams.rightMargin = dp(7);
                previews.addView(image, imageParams);
            }
            if (previews.getChildCount() > 0) {
                LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, -2);
                previewParams.topMargin = dp(8);
                bubble.addView(previews, previewParams);
            }
        }
        group.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        chat.addView(group, params);
        if (animate && !terminal) {
            enter(group, 190);
            chatScroll.post(() -> chatScroll.smoothScrollTo(0, chat.getHeight()));
        }
    }

    private Bitmap decodeImage(File file, int maxSide) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > maxSide) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    private void showPhotoViewer(File file, String name) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(0xff000000);
        Bitmap bitmap = decodeImage(file, 2200);
        if (bitmap == null) {
            notice("Could not open this photo.");
            return;
        }
        ImageView image = new ImageView(this);
        image.setImageBitmap(bitmap);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.addView(image, new FrameLayout.LayoutParams(-1, -1));
        TextView close = button("×", "Close photo", 0x99000000, TEXT, dialog::dismiss);
        close.setTextSize(28);
        close.setBackground(tap(this, 0x99000000, 24));
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP | Gravity.END);
        closeParams.setMargins(0, dp(18), dp(14), 0);
        frame.addView(close, closeParams);
        TextView label = text(name, 14, TEXT, false);
        label.setBackground(panel(0x99000000, 15, 0));
        label.setPadding(dp(12), dp(9), dp(12), dp(9));
        FrameLayout.LayoutParams labelParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        labelParams.bottomMargin = dp(28);
        frame.addView(label, labelParams);
        dialog.setContentView(frame);
        dialog.show();
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xff000000));
            window.setLayout(-1, -1);
            window.setStatusBarColor(0xff000000);
            window.setNavigationBarColor(0xff000000);
        }
    }

    private void appendLog(String value) {
        log.append(value);
        if (log.length() > LOG_LIMIT) log.delete(0, log.length() - LOG_LIMIT);
    }

    private void enter(View view, int duration) {
        view.animate().cancel();
        view.setAlpha(duration > 0 ? .35f : 1f);
        view.setTranslationY(duration > 0 ? dp(7) : 0);
        if (duration > 0) view.animate().alpha(1f).translationY(0)
            .setDuration(duration).setInterpolator(new DecelerateInterpolator()).start();
    }

    private void ensureTerminal() {
        if (terminalPane.isOpen()) return;
        if (busy) {
            startTerminalWhenIdle = true;
            return;
        }
        startTerminalWhenIdle = false;
        File cwd = project;
        run("Opening terminal…", false, () -> {
            com.termux.terminal.TerminalSession session = runtime.terminal(cwd, terminalPane);
            return () -> {
                terminalPane.attach(session);
                terminalPane.keyboard();
            };
        });
    }

    private void showTerminalOptions() {
        if (terminalPane.isCodexRunning() || busy) {
            notice("Finish the active agent first.");
            return;
        }
        IosSheet sheet = new IosSheet(this, "Terminal");
        sheet.row("Open Codex", null, false, () -> launchInteractive("Codex", false));
        sheet.row("Open with --yolo", null, false, () -> launchInteractive("Codex", true));
        sheet.row("Open Claude Code", null, false, () -> launchInteractive("Claude Code", false));
        sheet.row("Open OpenCode", null, false, () -> launchInteractive("OpenCode", false));
        sheet.show();
    }

    private void launchInteractive(String provider, boolean yolo) {
        if (busy || !terminalPane.isOpen() || terminalPane.isCodexRunning()) return;
        String command;
        if (provider.equals("Codex")) {
            command = "codex --cd=" + shellQuote(project.getAbsolutePath());
            if (!model.isEmpty()) command += " --model=" + shellQuote(model);
            if (!effort.isEmpty()) command += " -c " + shellQuote("model_reasoning_effort=\"" + effort + "\"");
            if (yolo) command += " --yolo";
            if (!thread.isEmpty()) command += " resume " + shellQuote(thread);
        } else {
            if (!runtime.agentToolsInstalled()) {
                notice("Install Agent tools from the main menu first.");
                showAgentTools();
                return;
            }
            command = provider.equals("Claude Code") ? "claude" : "opencode";
            if (provider.equals(agent) && !agentModel.isEmpty()) command += " --model " + shellQuote(agentModel);
        }
        terminalPane.runLine(command);
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private void syncTerminalHistory() {
        if (busy || terminalPane.isCodexRunning() || terminalCodexStarted == 0) return;
        long opened = terminalCodexStarted;
        terminalCodexStarted = 0;
        File cwd = project;
        run("Updating chat…", false, () -> {
            List<SessionHistory.Session> sessions = SessionHistory.list(runtime.home(), cwd);
            if (sessions.isEmpty() || sessions.get(0).updated() + 1000 < opened) return null;
            SessionHistory.Session latest = sessions.get(0);
            List<SessionHistory.Message> messages = latest.messages();
            return () -> restore(latest.id, messages);
        });
    }

    private void showComposerOptions() {
        IosSheet sheet = new IosSheet(this, "Add");
        sheet.iconRow(R.drawable.ic_model, "Model & effort", currentModelSummary(), this::showModelSettings);
        sheet.iconRow(R.drawable.ic_camera, "Camera", null, this::takePhoto);
        sheet.iconRow(R.drawable.ic_photo, "Photos", null, this::selectImages);
        sheet.iconRow(R.drawable.ic_files, "Files", null, this::selectFiles);
        sheet.show();
    }

    private void showModelSettings() {
        if (busy || terminalPane.isCodexRunning()) {
            showModelSheet("Wait until the current task finishes.");
            return;
        }
        if (!agent.equals("Codex")) {
            showAgentModelSettings();
            return;
        }
        if (!modelCatalog.isEmpty()) {
            showModelSheet(null);
            return;
        }
        File cwd = project;
        run("Loading models…", true, () -> {
            List<ModelChoice> choices = new ArrayList<>();
            try {
                JSONArray entries = runtime.models(cwd);
                for (int index = 0; index < entries.length(); index++) {
                    JSONObject item = entries.optJSONObject(index);
                    if (item == null || item.optBoolean("hidden")) continue;
                    String id = item.optString("model", item.optString("id"));
                    if (id.isEmpty()) continue;
                    List<EffortChoice> efforts = new ArrayList<>();
                    JSONArray supported = item.optJSONArray("supportedReasoningEfforts");
                    for (int j = 0; supported != null && j < supported.length(); j++) {
                        JSONObject option = supported.optJSONObject(j);
                        if (option != null) {
                            String value = option.optString("reasoningEffort");
                            if (!value.isEmpty()) efforts.add(new EffortChoice(value,
                                option.optString("description", value)));
                        }
                    }
                    choices.add(new ModelChoice(id, item.optString("displayName", id),
                        item.optBoolean("isDefault"), item.optString("defaultReasoningEffort"), efforts));
                }
                return () -> {
                    modelCatalog.clear();
                    modelCatalog.addAll(choices);
                    showModelSheet(choices.isEmpty() ? "No models available." : null);
                };
            } catch (Exception error) {
                return () -> {
                    appendLog("! " + error.getMessage() + "\n");
                    showModelSheet("Sign in to load models.");
                };
            }
        });
    }

    private void showModelSheet(String note) {
        IosSheet sheet = new IosSheet(this, "Agent & model");
        sheet.note("AGENT");
        for (String choice : new String[]{"Codex", "Claude Code", "OpenCode"}) {
            sheet.row(choice, null, agent.equals(choice), () -> setAgent(choice));
        }
        sheet.note("MODEL");
        sheet.row("Automatic", null, model.isEmpty(), () -> setModel(""));
        for (ModelChoice choice : modelCatalog) {
            sheet.row(choice.name, choice.recommended ? "Default" : null, choice.id.equals(model),
                () -> setModel(choice.id));
        }
        sheet.note("EFFORT");
        sheet.row("Model default", null, effort.isEmpty(), () -> setEffort(""));
        ModelChoice selected = null;
        for (ModelChoice choice : modelCatalog) if (choice.id.equals(model)) selected = choice;
        if (selected != null) {
            for (EffortChoice option : selected.efforts) {
                sheet.row(option.value, option.description, option.value.equals(effort),
                    () -> setEffort(option.value));
            }
        } else {
            sheet.note("Choose a model to see its supported effort levels.");
        }
        if (note != null) sheet.note(note);
        if (modelCatalog.isEmpty() && !busy && !terminalPane.isCodexRunning()) {
            sheet.row("Retry", null, false, this::showModelSettings);
        } else if (!busy && !terminalPane.isCodexRunning()) {
            sheet.row("Refresh model list", null, false, () -> {
                modelCatalog.clear();
                showModelSettings();
            });
        }
        sheet.show();
    }

    private String currentModelSummary() {
        if (!agent.equals("Codex")) {
            return agent + " · " + (agentModel.isEmpty() ? "Default model" : agentModel)
                + (agent.equals("Claude Code") ? " · " + (agentEffort.isEmpty() ? "Default effort" : agentEffort) : "");
        }
        String modelName = model.isEmpty() ? "Automatic" : model;
        for (ModelChoice choice : modelCatalog) if (choice.id.equals(model)) modelName = choice.name;
        return modelName + " · " + (effort.isEmpty() ? "Default effort" : effort);
    }

    private void showAgentModelSettings() {
        IosSheet sheet = new IosSheet(this, "Agent & model");
        sheet.note("AGENT");
        for (String choice : new String[]{"Codex", "Claude Code", "OpenCode"}) {
            sheet.row(choice, null, agent.equals(choice), () -> setAgent(choice));
        }
        sheet.note("MODEL");
        if (agent.equals("Claude Code")) {
            for (String choice : new String[]{"Default", "Sonnet", "Opus", "Haiku"}) {
                String id = choice.equals("Default") ? "" : choice.toLowerCase(java.util.Locale.ROOT);
                sheet.row(choice, null, agentModel.equals(id), () -> setAgentModel(id));
            }
            sheet.note("EFFORT");
            for (String choice : new String[]{"Default", "Low", "Medium", "High", "Max"}) {
                String id = choice.equals("Default") ? "" : choice.toLowerCase(java.util.Locale.ROOT);
                sheet.row(choice, null, agentEffort.equals(id), () -> setAgentEffort(id));
            }
        } else if (agent.equals("OpenCode")) {
            if (!runtime.agentToolsInstalled()) {
                sheet.note("Install Agent tools before loading OpenCode models.");
                sheet.row("Install Agent tools", null, false, this::showAgentTools);
            } else if (openCodeModels.isEmpty()) {
                sheet.row("Load model list", null, false, () -> loadOpenCodeModels());
            } else {
                sheet.row("Default", null, agentModel.isEmpty(), () -> setAgentModel(""));
                for (String choice : openCodeModels) {
                    sheet.row(choice, null, agentModel.equals(choice), () -> setAgentModel(choice));
                }
                sheet.row("Refresh model list", null, false, () -> {
                    openCodeModels.clear();
                    loadOpenCodeModels();
                });
            }
        }
        sheet.show();
    }

    private void loadOpenCodeModels() {
        File cwd = project;
        run("Loading OpenCode models…", false, () -> {
            List<String> choices = runtime.agentModels(cwd);
            return () -> {
                openCodeModels.clear();
                openCodeModels.addAll(choices);
                showAgentModelSettings();
            };
        });
    }

    private void setAgent(String value) {
        if (busy || terminalPane.isCodexRunning()) {
            notice("Finish the active agent first.");
            return;
        }
        agent = value;
        preferences.edit().putString("agent", value).apply();
        agentModel = preferences.getString("agent_model:" + agent, "");
        agentEffort = preferences.getString("agent_effort:" + agent, "");
        if (agent.equals("Codex")) {
            openProject(project);
            return;
        }
        restoreAgentHistory();
        showModelSettings();
    }

    private void setAgentModel(String value) {
        if (busy || terminalPane.isCodexRunning()) return;
        agentModel = value;
        preferences.edit().putString("agent_model:" + agent, value).apply();
    }

    private void setAgentEffort(String value) {
        if (busy || terminalPane.isCodexRunning()) return;
        agentEffort = value;
        preferences.edit().putString("agent_effort:" + agent, value).apply();
    }

    private String agentSessionKey() {
        return "agent_session:" + agent.replace(' ', '_') + ":" + project.getName();
    }

    private File agentHistoryFile() {
        String key = agent.replaceAll("[^A-Za-z0-9_-]", "_") + "-" +
            Integer.toHexString(project.getAbsolutePath().hashCode());
        return new File(new File(runtime.home(), ".pocket-agent-chats"), key + ".jsonl");
    }

    private void saveAgentMessage(boolean user, String value, List<Attachment> files) {
        try {
            File history = agentHistoryFile();
            Files.createDirectories(history.getParentFile().toPath());
            JSONObject entry = new JSONObject().put("user", user).put("text", value)
                .put("agent", agent).put("project", project.getAbsolutePath());
            JSONArray paths = new JSONArray();
            for (Attachment attachment : files) paths.put(attachment.file.getAbsolutePath());
            entry.put("files", paths);
            Files.write(history.toPath(), (entry.toString() + "\n").getBytes(java.nio.charset.StandardCharsets.UTF_8),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception error) {
            appendLog("Could not save chat history: " + error.getMessage() + "\n");
        }
    }

    private void restoreAgentHistory() {
        clearConversation();
        File history = agentHistoryFile();
        if (!history.isFile()) return;
        try {
            for (String line : Files.readAllLines(history.toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
                JSONObject entry = SessionHistory.parse(line);
                if (entry == null) continue;
                boolean user = entry.optBoolean("user");
                String value = entry.optString("text");
                List<Attachment> files = new ArrayList<>();
                JSONArray paths = entry.optJSONArray("files");
                for (int i = 0; paths != null && i < paths.length(); i++) {
                    File file = new File(paths.optString(i));
                    if (file.isFile()) files.add(new Attachment(file.getName(), file,
                        file.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(png|jpe?g|gif|webp|heic)$")));
                }
                message(user, value, false, files);
                appendLog((user ? "\n> " : "\n" + agent + ": ") + value + "\n");
            }
            chatScroll.post(() -> chatScroll.scrollTo(0, chat.getHeight()));
        } catch (IOException error) {
            appendLog("Could not restore chat history: " + error.getMessage() + "\n");
        }
    }

    private static List<File> mergeFiles(List<File> first, List<File> second) {
        List<File> merged = new ArrayList<>(first);
        merged.addAll(second);
        return merged;
    }

    private void setModel(String id) {
        model = id;
        effort = "";
        for (ModelChoice choice : modelCatalog) {
            if (choice.id.equals(id)) effort = choice.defaultEffort;
        }
        preferences.edit().putString("effort", effort).apply();
        preferences.edit().putString("model", id).apply();
    }

    private void setEffort(String value) {
        effort = value;
        preferences.edit().putString("effort", value).apply();
    }

    private static final class ModelChoice {
        final String id;
        final String name;
        final boolean recommended;
        final String defaultEffort;
        final List<EffortChoice> efforts;

        ModelChoice(String id, String name, boolean recommended, String defaultEffort, List<EffortChoice> efforts) {
            this.id = id;
            this.name = name;
            this.recommended = recommended;
            this.defaultEffort = defaultEffort;
            this.efforts = efforts;
        }
    }

    private static final class EffortChoice {
        final String value;
        final String description;
        EffortChoice(String value, String description) {
            this.value = value;
            this.description = description;
        }
    }

    private void openProject(File next) {
        if (busy) return;
        terminalPane.dispose();
        project = next;
        preferences.edit().putString("project", project.getName()).apply();
        projectName.setText(projectTitle(project) + "  ▾");
        thread = "";
        terminalCodexStarted = 0;
        editor.setText("");
        idleStatus();
        clearConversation();
        if (!agent.equals("Codex")) {
            restoreAgentHistory();
            if (terminal) ensureTerminal();
            return;
        }
        String desired = preferences.getString(threadKey(), null);
        if (terminal) startTerminalWhenIdle = true;
        if ("".equals(desired)) {
            if (terminal) ensureTerminal();
            return;
        }
        run("Loading conversation…", false, () -> {
            List<SessionHistory.Session> sessions = SessionHistory.list(runtime.home(), next);
            for (SessionHistory.Session candidate : sessions) {
                if (desired == null || desired.equals(candidate.id)) {
                    List<SessionHistory.Message> messages = candidate.messages();
                    return () -> restore(candidate.id, messages);
                }
            }
            if (desired != null && SessionHistory.validId(desired)) return () -> setThread(desired);
            return null;
        });
    }

    private void restore(String id, List<SessionHistory.Message> messages) {
        clearConversation();
        setThread(id);
        appendLog("[session " + id + "]\n");
        for (SessionHistory.Message entry : messages) {
            List<Attachment> images = new ArrayList<>();
            for (String path : entry.images) {
                File file = new File(path);
                if (file.isFile()) images.add(new Attachment(file.getName(), file, true));
            }
            message(entry.user, entry.text, false, images);
            appendLog("\n" + (entry.user ? "> " : "Codex: ") + entry.text + "\n");
        }
        chatScroll.post(() -> chatScroll.scrollTo(0, chat.getHeight()));
    }

    private void clearConversation() {
        if (chat.getChildCount() > 1) chat.removeViews(1, chat.getChildCount() - 1);
        empty.setVisibility(View.VISIBLE);
        log.setLength(0);

    }

    private void newChat() {
        if (busy) {
            notice("Wait for the current response to finish first.");
            return;
        }
        if (agent.equals("Codex")) setThread("");
        else {
            preferences.edit().remove(agentSessionKey()).apply();
            try { Files.deleteIfExists(agentHistoryFile().toPath()); } catch (IOException ignored) {}
        }
        clearConversation();
        showMode(false, false);
    }

    private void setThread(String id) {
        thread = id;
        preferences.edit().putString(threadKey(), id).apply();
        if (!busy) idleStatus();
    }

    private String threadKey() {
        return "thread:" + project.getName();
    }

    private void chooseHistory() {
        if (busy) {
            notice("Wait for the current response to finish first.");
            return;
        }
        if (!agent.equals("Codex")) {
            IosSheet history = new IosSheet(this, "Chats");
            history.row("Search this chat", null, false, () -> searchChatHistory(false));
            history.row("Search all chats", null, false, () -> searchChatHistory(true));
            history.row("Current " + agent + " chat", null, true, this::restoreAgentHistory);
            history.row("New chat", null, false, this::newChat);
            history.show();
            return;
        }
        File cwd = project;
        run("Loading chats…", false, () -> {
            List<SessionHistory.Session> sessions = SessionHistory.list(runtime.home(), cwd);
            List<String> labels = new ArrayList<>();
            for (SessionHistory.Session item : sessions) labels.add(item.label());
            return () -> {
                IosSheet sheet = new IosSheet(this, "Chats");
                sheet.row("Search this chat", null, false, () -> searchChatHistory(false));
                sheet.row("Search all chats", null, false, () -> searchChatHistory(true));
                sheet.row("New chat", null, false, this::newChat);
                if (sessions.isEmpty()) sheet.note("No saved chats");
                for (int i = 0; i < sessions.size(); i++) {
                    SessionHistory.Session item = sessions.get(i);
                    sheet.row(labels.get(i), chatDate(item.updated()), item.id.equals(thread),
                        () -> run("Opening chat…", false, () -> {
                            List<SessionHistory.Message> messages = item.messages();
                            return () -> {
                                restore(item.id, messages);
                                showMode(false, true);
                            };
                        }));
                }
                sheet.show();
            };
        });
    }

    private void searchChatHistory(boolean global) {
        IosSheet sheet = new IosSheet(this, global ? "Search all chats" : "Search this chat");
        EditText query = new EditText(this);
        query.setSingleLine(true);
        query.setTextColor(TEXT);
        query.setHintTextColor(MUTED);
        query.setHint("Search messages");
        query.setTextSize(16);
        query.setPadding(dp(14), dp(12), dp(14), dp(12));
        query.setBackground(panel(0xff202127, 12, 0));
        sheet.add(query);
        sheet.row("Search", null, false, () -> runChatSearch(query.getText().toString(), global));
        sheet.show();
        query.post(() -> {
            query.requestFocus();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                .showSoftInput(query, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private void runChatSearch(String rawQuery, boolean global) {
        String needle = rawQuery == null ? "" : rawQuery.trim().toLowerCase(java.util.Locale.ROOT);
        if (needle.isEmpty()) { notice("Enter a search phrase."); return; }
        run("Searching chats…", false, () -> {
            List<SessionHistory.Session> sessions;
            if (global) sessions = SessionHistory.listAll(runtime.home());
            else sessions = agent.equals("Codex")
                ? SessionHistory.list(runtime.home(), project) : new ArrayList<>();
            List<ChatSearchHit> hits = new ArrayList<>();
            for (SessionHistory.Session session : sessions) {
                String snippet = null;
                for (SessionHistory.Message message : session.messages()) {
                    if (message.text.toLowerCase(java.util.Locale.ROOT).contains(needle)) {
                        snippet = message.text.replace('\n', ' ').trim();
                        break;
                    }
                }
                if (snippet != null) hits.add(new ChatSearchHit(session, snippet));
                if (hits.size() >= 100) break;
            }
            File agentChats = new File(runtime.home(), ".pocket-agent-chats");
            if (global || !agent.equals("Codex")) {
                File[] files = global ? agentChats.listFiles((dir, name) -> name.endsWith(".jsonl"))
                    : new File[] { agentHistoryFile() };
                if (files != null) for (File file : files) {
                    if (!file.isFile()) continue;
                    String chatAgent = agent;
                    String chatProject = project.getAbsolutePath();
                    for (String line : Files.readAllLines(file.toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
                        JSONObject entry = SessionHistory.parse(line);
                        if (entry == null) continue;
                        chatAgent = entry.optString("agent", chatAgent);
                        chatProject = entry.optString("project", chatProject);
                        String text = entry.optString("text");
                        if (!text.toLowerCase(java.util.Locale.ROOT).contains(needle)) continue;
                        hits.add(new ChatSearchHit(file, chatAgent, chatProject, text));
                        break;
                    }
                    if (hits.size() >= 100) break;
                }
            }
            return () -> {
                IosSheet results = new IosSheet(this, "Search results");
                if (hits.isEmpty()) results.note("No matching messages.");
                for (ChatSearchHit hit : hits) {
                    String preview = hit.snippet.length() > 130 ? hit.snippet.substring(0, 127) + "…" : hit.snippet;
                    if (hit.session == null) {
                        String title = hit.snippet.replace('\n', ' ');
                        if (title.length() > 48) title = title.substring(0, 45) + "…";
                        String savedTitle = title;
                        results.row(savedTitle, hit.agent + " · " + projectTitle(new File(hit.project)) + "\n" + preview,
                            false, () -> {
                                File target = new File(hit.project);
                                if (!target.equals(project)) openProject(target);
                                setAgent(hit.agent);
                                restoreAgentHistory();
                            });
                        continue;
                    }
                    results.row(hit.session.label(), projectTitle(new File(hit.session.cwd)) + " · "
                        + chatDate(hit.session.updated()) + "\n" + preview, false, () -> {
                            File target = new File(hit.session.cwd);
                            if (!target.equals(project)) {
                                preferences.edit().putString("project", target.getName())
                                    .putString("thread:" + target.getName(), hit.session.id).putString("agent", "Codex").apply();
                                agent = "Codex";
                                openProject(target);
                                return;
                            }
                            agent = "Codex";
                            setThread(hit.session.id);
                            run("Opening chat…", false, () -> {
                                List<SessionHistory.Message> messages = hit.session.messages();
                                return () -> { restore(hit.session.id, messages); showMode(false, true); };
                            });
                        });
                }
                results.show();
            };
        });
    }

    private static final class ChatSearchHit {
        final SessionHistory.Session session;
        final File historyFile;
        final String agent;
        final String project;
        final String snippet;
        ChatSearchHit(SessionHistory.Session session, String snippet) {
            this.session = session;
            this.historyFile = null;
            this.agent = "Codex";
            this.project = session.cwd;
            this.snippet = snippet;
        }
        ChatSearchHit(File historyFile, String agent, String project, String snippet) {
            this.session = null;
            this.historyFile = historyFile;
            this.agent = agent;
            this.project = project;
            this.snippet = snippet;
        }
    }

    private String chatDate(long time) {
        return new java.text.SimpleDateFormat("MMM d, HH:mm", java.util.Locale.ENGLISH)
            .format(new java.util.Date(time));
    }

    private void showMainMenu() {
        if (menuShowing) return;
        menuShowing = true;
        menuLayer.removeAllViews();
        LinearLayout menu = column();
        menu.setBackgroundColor(BG);
        menu.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout top = row();
        TextView close = button("×", "Close menu", BG, MUTED, this::hideMainMenu);
        close.setTextSize(28);
        top.addView(close, size(44, 52));
        TextView title = text("Codex Pocket", 20, TEXT, true);
        title.setGravity(Gravity.CENTER);
        top.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1));
        top.addView(new View(this), size(44, 52));
        menu.addView(top);

        TextView activeProject = text(projectTitle(project), 25, TEXT, true);
        activeProject.setPadding(dp(8), dp(16), dp(8), dp(2));
        menu.addView(activeProject);
        TextView projectHint = text("Local folder used by the agent", 13, MUTED, false);
        projectHint.setPadding(dp(8), 0, dp(8), dp(16));
        menu.addView(projectHint);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout items = column();
        menuGroup(items);
        menuRow(items, R.drawable.ic_history, "Chats", null, this::chooseHistory);
        menuRow(items, R.drawable.ic_folder, "Projects", null, this::chooseProject);
        menuRow(items, R.drawable.ic_plus, "New project", null, this::newProject);
        menuGroup(items);
        menuRow(items, R.drawable.ic_chat, "Chat", null, () -> showMode(false, true));
        menuRow(items, R.drawable.ic_terminal, "Terminal", null, () -> showMode(true, true));
        menuRow(items, R.drawable.ic_usage, "Usage limits", null, this::showUsagePanel);
        menuGroup(items);
        menuRow(items, R.drawable.ic_tool, "Tool activity", showToolActivity ? "Shown" : "Hidden",
            this::toggleToolActivity);
        menuRow(items, R.drawable.ic_tool, "Claude Code & OpenCode",
            runtime.agentToolsInstalled() ? "Installed" : "Optional install", this::showAgentTools);
        menuRow(items, R.drawable.ic_files, "Import project ZIP", "Open an existing project folder", this::selectImport);
        menuRow(items, R.drawable.ic_files, "Export project ZIP", null, this::selectExport);
        menuRow(items, R.drawable.ic_update, "Check for updates", null, this::checkForUpdates);
        menuRow(items, R.drawable.ic_account, "ChatGPT sign-in", null, () -> account(true));
        menuRow(items, R.drawable.ic_history, "Activity log", null, this::showLog);
        scroll.addView(items);
        menu.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        menuLayer.addView(menu, new FrameLayout.LayoutParams(-1, -1));
        menuLayer.setVisibility(View.VISIBLE);
        menuLayer.setAlpha(0f);
        menuLayer.setTranslationX(-dp(28));
        menuLayer.animate().alpha(1f).translationX(0).setDuration(190)
            .setInterpolator(new DecelerateInterpolator()).start();
    }

    private void showAgentTools() {
        IosSheet sheet = new IosSheet(this, "Claude Code & OpenCode");
        if (runtime.agentToolsInstalled()) {
            sheet.note("Use the terminal to sign in once. Both agents are also available in Chat.");
            sheet.row("Open Claude Code", "Sign in or start a CLI session", false,
                () -> openAgentInTerminal("claude"));
            sheet.row("Open OpenCode", "Run opencode auth login", false,
                () -> openAgentInTerminal("opencode auth login"));
            sheet.note("Commands available in Terminal: claude · opencode");
        } else {
            sheet.note("Installs a small Alpine Linux environment and both arm64 agent CLIs. Download may be around 450 MB; allow about 500 MB of storage.");
            sheet.row("Install Agent tools", "Claude Code + OpenCode", false, this::installAgentTools);
        }
        sheet.show();
    }

    private void installAgentTools() {
        run("Installing agent tools…", false, () -> {
            runtime.installAgentTools(line -> onUi(() -> appendLog(line + "\n")));
            return () -> {
                notice("Claude Code and OpenCode are installed. Sign in from Terminal, then choose either agent in Chat.");
                showAgentTools();
            };
        });
    }

    private void openAgentInTerminal(String command) {
        showMode(true, true);
        terminalPane.postDelayed(new Runnable() {
            int attempts;
            @Override public void run() {
                if (terminalPane.isOpen()) terminalPane.runLine(command);
                else if (++attempts < 30) terminalPane.postDelayed(this, 250);
                else notice("Could not open the terminal.");
            }
        }, 250);
    }

    private void hideMainMenu() {
        if (!menuShowing) return;
        menuShowing = false;
        menuLayer.animate().alpha(0f).translationX(-dp(20)).setDuration(150)
            .setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
                menuLayer.setVisibility(View.GONE);
                menuLayer.setTranslationX(0);
            }).start();
    }

    private void menuGroup(LinearLayout items) {
        TextView gap = text("", 1, MUTED, false);
        items.addView(gap, size(-1, 12));
    }

    private void menuRow(LinearLayout parent, int icon, String label, String detail, Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(9), dp(14), dp(9));
        row.setMinimumHeight(dp(50));
        row.setBackground(tap(this, 0xff1c1c1e, 14));
        ImageView mark = new ImageView(this);
        mark.setImageResource(icon);
        mark.setImageTintList(ColorStateList.valueOf(BLUE));
        mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        row.addView(mark, size(22, 22));
        TextView title = text(label, 15, TEXT, false);
        title.setPadding(dp(13), 0, 0, 0);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        if (detail != null && !detail.isEmpty()) {
            TextView hint = text(detail, 12, MUTED, false);
            row.addView(hint, new LinearLayout.LayoutParams(-2, -2));
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(4);
        parent.addView(row, params);
        row.setOnClickListener(view -> {
            hideMainMenu();
            action.run();
        });
        row.setFocusable(true);
    }

    private void newProject() {
        if (busy || terminalPane.isCodexRunning()) {
            notice("Finish the current task first.");
            return;
        }
        File next;
        int index = 1;
        do {
            next = new File(projects, "Project " + index++);
        } while (next.exists());
        if (!next.mkdirs()) {
            notice("Could not create the project folder.");
            return;
        }
        openProject(next);
    }

    @Override public void onBackPressed() {
        if (menuShowing) {
            hideMainMenu();
            return;
        }
        super.onBackPressed();
    }

    private void toggleToolActivity() {
        showToolActivity = !showToolActivity;
        preferences.edit().putBoolean("show_tool_activity", showToolActivity).apply();
        notice(showToolActivity ? "Tool activity is shown in chat." : "Tool activity is hidden.");
    }

    private void loadUsageLimits() {
        if (busy) {
            renderUsage(null, "Wait for the current Codex response to finish before refreshing usage.");
            return;
        }
        File cwd = project;
        run("Loading usage…", true, () -> {
            try {
                JSONObject snapshot = runtime.rateLimits(cwd);
                return () -> renderUsage(snapshot, null);
            } catch (Exception error) {
                return () -> renderUsage(null, "Could not load usage limits. Check your sign-in and try again.");
            }
        });
    }

    private void renderUsage(JSONObject response, String error) {
        if (usageContent == null) return;
        usageContent.removeAllViews();
        usageContent.addView(text("Usage limits", 28, TEXT, true));
        TextView caption = text("Live usage from your Codex account", 14, MUTED, false);
        caption.setPadding(0, dp(5), 0, dp(12));
        usageContent.addView(caption);
        TextView refresh = button("Refresh", "Refresh usage limits", SURFACE, BLUE, this::loadUsageLimits);
        usageContent.addView(refresh, size(-2, 42));
        if (error != null) {
            addUsageNote(error);
            return;
        }
        if (response == null) {
            addUsageNote("Loading your current limits…");
            return;
        }
        JSONObject snapshot = response.optJSONObject("rateLimits");
        if (snapshot == null) {
            JSONObject buckets = response.optJSONObject("rateLimitsByLimitId");
            if (buckets != null) snapshot = buckets.optJSONObject("codex");
        }
        if (snapshot == null) {
            addUsageNote("Usage limits are unavailable for this account.");
            return;
        }
        String plan = snapshot.optString("planType", "");
        if (!plan.isEmpty() && !plan.equals("null")) addUsageNote("Plan · " + plan);
        addLimitWindow("Short window", snapshot.optJSONObject("primary"));
        addLimitWindow("Long window", snapshot.optJSONObject("secondary"));
        if (snapshot.optBoolean("spendControlReached")) addUsageNote("The account's usage limit has been reached.");
    }

    private void addUsageNote(String value) {
        TextView note = text(value, 14, MUTED, false);
        note.setPadding(dp(4), dp(14), dp(4), dp(14));
        usageContent.addView(note);
    }

    private void addLimitWindow(String title, JSONObject window) {
        if (window == null) return;
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(15));
        card.setBackground(panel(SURFACE, 19, 0));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(12);
        usageContent.addView(card, cardParams);
        int minutes = window.optInt("windowDurationMins", 0);
        String period = minutes >= 1440 ? (minutes / 1440) + " day window"
            : minutes >= 60 ? (minutes / 60) + " hour window" : minutes + " minute window";
        int used = window.optInt("usedPercent", -1);
        LinearLayout labels = row();
        labels.addView(text(title, 17, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        labels.addView(text(used < 0 ? "—" : used + "%", 17, BLUE, true));
        card.addView(labels);
        TextView periodLabel = text(period, 13, MUTED, false);
        periodLabel.setPadding(0, dp(5), 0, dp(10));
        card.addView(periodLabel);
        if (used >= 0) {
            ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            progress.setMax(100);
            progress.setProgress(Math.min(100, used));
            progress.setProgressTintList(ColorStateList.valueOf(BLUE));
            progress.setProgressBackgroundTintList(ColorStateList.valueOf(ELEVATED));
            card.addView(progress, new LinearLayout.LayoutParams(-1, dp(6)));
        }
        long reset = window.optLong("resetsAt", 0);
        if (reset > 0) {
            TextView resetLabel = text("Resets " + new java.text.SimpleDateFormat("MMM d, HH:mm",
                java.util.Locale.ENGLISH).format(new java.util.Date(reset * 1000L)), 13, MUTED, false);
            resetLabel.setPadding(0, dp(9), 0, 0);
            card.addView(resetLabel);
        }
    }

    private void ifIdle(Runnable task) {
        if (busy || terminalPane.isCodexRunning()) notice("Finish the current operation first.");
        else task.run();
    }

    private void showLog() {
        IosSheet sheet = new IosSheet(this, "Activity log");
        sheet.row("Copy log", null, false, () -> copy("Activity log", log.toString()));
        sheet.note(log.length() == 0 ? "No activity yet" : log.toString());
        sheet.show();
    }

    private void checkForUpdates() {
        run("Checking for updates…", false, () -> {
            HttpURLConnection connection = (HttpURLConnection) new URL(
                "https://api.github.com/repos/rviach/codex-pocket/releases?per_page=20").openConnection();
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "Codex-Pocket-Android");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(20000);
            try {
                if (connection.getResponseCode() != 200) throw new IOException("GitHub release check failed (" + connection.getResponseCode() + ").");
                StringBuilder body = new StringBuilder();
                try (InputStream input = connection.getInputStream()) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = input.read(buffer)) != -1) body.append(new String(buffer, 0, count, java.nio.charset.StandardCharsets.UTF_8));
                }
                JSONArray releases = new JSONArray(body.toString());
                JSONObject latest = null;
                String installed = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
                for (int i = 0; i < releases.length(); i++) {
                    JSONObject release = releases.optJSONObject(i);
                    if (release == null || release.optBoolean("draft") || release.optBoolean("prerelease")) continue;
                    String tag = release.optString("tag_name").replaceFirst("^[vV]", "");
                    if (compareVersions(tag, installed) <= 0) continue;
                    JSONArray assets = release.optJSONArray("assets");
                    JSONObject apk = null;
                    for (int j = 0; assets != null && j < assets.length(); j++) {
                        JSONObject candidate = assets.optJSONObject(j);
                        if (candidate != null && "Codex-Pocket.apk".equals(candidate.optString("name"))) apk = candidate;
                    }
                    if (apk != null) {
                        latest = new JSONObject(release.toString());
                        latest.put("apk_url", apk.optString("browser_download_url"));
                        latest.put("apk_digest", apk.optString("digest"));
                        break;
                    }
                }
                if (latest == null) return () -> notice("You're up to date.");
                JSONObject release = latest;
                String url = release.getString("apk_url");
                String digest = release.optString("apk_digest");
                File destination = new File(getCacheDir(), "Codex-Pocket-update.apk");
                downloadUpdate(url, destination, digest);
                return () -> {
                    updateApk = destination;
                    IosSheet sheet = new IosSheet(this, "Update ready");
                    sheet.note(release.optString("tag_name") + " is ready to install.");
                    sheet.row("Install update", null, false, this::installUpdate);
                    sheet.row("View release notes", null, false, () -> {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(release.optString("html_url")))); }
                        catch (Exception ignored) { notice("Could not open the release page."); }
                    });
                    sheet.show();
                };
            } finally {
                connection.disconnect();
            }
        });
    }

    private void downloadUpdate(String url, File destination, String expectedDigest) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestProperty("User-Agent", "Codex-Pocket-Android");
        connection.setConnectTimeout(15000);
        connection.setReadTimeout(60000);
        try {
            if (connection.getResponseCode() != 200) throw new IOException("Could not download the update.");
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = connection.getInputStream();
                 OutputStream output = new FileOutputStream(destination)) {
                byte[] buffer = new byte[32 * 1024];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    digest.update(buffer, 0, count);
                    output.write(buffer, 0, count);
                }
            }
            if (destination.length() < 1024 * 1024) throw new IOException("Downloaded APK is incomplete.");
            if (expectedDigest.startsWith("sha256:")) {
                StringBuilder actual = new StringBuilder();
                for (byte value : digest.digest()) actual.append(String.format(java.util.Locale.ROOT, "%02x", value & 0xff));
                if (!expectedDigest.substring(7).equalsIgnoreCase(actual.toString())) {
                    destination.delete();
                    throw new IOException("Update checksum verification failed.");
                }
            } else {
                destination.delete();
                throw new IOException("This release has no SHA-256 checksum.");
            }
        } finally {
            connection.disconnect();
        }
    }

    private static int compareVersions(String left, String right) {
        String[] a = left.split("[.-]");
        String[] b = right.split("[.-]");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? numberPrefix(a[i]) : 0;
            int y = i < b.length ? numberPrefix(b[i]) : 0;
            if (x != y) return Integer.compare(x, y);
        }
        return 0;
    }

    private static int numberPrefix(String value) {
        Matcher matcher = Pattern.compile("^\\d+").matcher(value);
        return matcher.find() ? Integer.parseInt(matcher.group()) : 0;
    }

    private void installUpdate() {
        if (updateApk == null || !updateApk.isFile()) {
            notice("Download the update first.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            Intent settings = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + getPackageName()));
            startActivityForResult(settings, INSTALL_PERMISSION);
            notice("Allow installs for Codex Pocket, then choose Install update again.");
            return;
        }
        try {
            PackageInstaller installer = getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(getPackageName());
            params.setSize(updateApk.length());
            int sessionId = installer.createSession(params);
            try (PackageInstaller.Session session = installer.openSession(sessionId)) {
                try (InputStream input = Files.newInputStream(updateApk.toPath());
                     OutputStream output = session.openWrite("codex-pocket.apk", 0, updateApk.length())) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                    session.fsync(output);
                }
                Intent callback = new Intent(this, UpdateInstallReceiver.class);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                PendingIntent pending = PendingIntent.getBroadcast(this, sessionId, callback, flags);
                session.commit(pending.getIntentSender());
            }
            notice("Confirm the Android install prompt to finish updating.");
        } catch (Exception error) {
            appendLog("Update install failed: " + error.getMessage() + "\n");
            notice("Could not start installation. See Activity log.");
        }
    }

    private void chooseProject() {
        if (busy) {
            notice("Wait for the current response to finish first.");
            return;
        }
        if (terminalPane.isCodexRunning()) {
            notice("Finish the active terminal session before switching projects.");
            return;
        }
        IosSheet sheet = new IosSheet(this, "Projects");
        sheet.note("A project is a local folder. The agent can read and edit its files.");
        sheet.row(projectTitle(project), null, true, () -> {});
        File[] found = projects.listFiles(File::isDirectory);
        if (found != null) {
            Arrays.sort(found, Comparator.comparing(File::getName));
            for (File file : found) {
                if (!file.equals(project)) sheet.row(projectTitle(file), null, false, () -> openProject(file));
            }
        }
        sheet.row("New blank project", null, false, this::newProject);
        sheet.row("Import project ZIP", "Open an existing project folder", false, this::selectImport);
        sheet.show();
    }

    private static String projectTitle(File file) {
        String name = file.getName();
        if (name.equals(LEGACY_PROJECT)) return "My Project";
        if (name.startsWith("Проєкт-")) name = "Project-" + name.substring("Проєкт-".length());
        if (name.startsWith("Project-")) {
            String tail = name.substring(8);
            return "Project " + tail.substring(0, Math.min(6, tail.length()));
        }
        return name;
    }

    private void account(boolean signIn) {
        File cwd = project;
        if (signIn) deviceCode = "";
        appendLog(signIn ? "\n[ChatGPT sign-in]\n" : "\n[Sign-in status]\n");
        run(signIn ? "Requesting a sign-in code…" : "Checking sign-in…", true, () -> {
            int exit = runtime.codex(cwd, null, line -> onUi(() -> {
                if (stopped) return;
                Matcher matcher = DEVICE_CODE.matcher(line);
                if (signIn && deviceCode.isEmpty() && matcher.find()) {
                    deviceCode = matcher.group();
                    device.setVisibility(View.VISIBLE);
                    status.setText("Waiting for ChatGPT sign-in…");
                    showDeviceCode();
                }
                appendLog(signIn && !deviceCode.isEmpty() ? line.replace(deviceCode, "[sign-in code]") + "\n" : line + "\n");
            }), "login", signIn ? "--device-auth" : "status");
            return () -> notice(exit == 0 ? "Signed in to ChatGPT." : "Sign-in unavailable. See Activity log for details.");
        });
    }

    private void showDeviceCode() {
        if (deviceCode.isEmpty() || !busy) return;
        IosSheet sheet = new IosSheet(this, "Sign in to ChatGPT");
        sheet.note(deviceCode);
        sheet.row("Copy code", null, false, () -> copy("ChatGPT code", deviceCode));
        sheet.row("Open browser", null, false, () -> {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://auth.openai.com/codex/device"));
            try {
                startActivity(intent);
            } catch (android.content.ActivityNotFoundException error) {
                notice("Open auth.openai.com/codex/device in a browser.");
            }
        });
        sheet.show();
    }

    private void copy(String label, String value) {
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText(label, value));
        if (Build.VERSION.SDK_INT < 33) notice("Copied.");
    }

    private void takePhoto() {
        try {
            Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            if (intent.resolveActivity(getPackageManager()) == null) {
                notice("No camera app is available.");
                return;
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, "Codex-Pocket-" + System.currentTimeMillis() + ".jpg");
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            cameraOutputUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (cameraOutputUri != null) {
                intent.putExtra(MediaStore.EXTRA_OUTPUT, cameraOutputUri);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                intent.setClipData(ClipData.newRawUri("Camera output", cameraOutputUri));
            }
            startActivityForResult(intent, TAKE_PHOTO);
        } catch (Exception error) {
            if (cameraOutputUri != null) getContentResolver().delete(cameraOutputUri, null, null);
            cameraOutputUri = null;
            notice("Could not open the camera.");
        }
    }

    private void selectImages() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), ATTACH_IMAGES);
    }

    private void selectFiles() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), ATTACH_FILES);
    }

    private void addAttachment(Uri uri) throws IOException {
        String name = "attachment";
        String mime = getContentResolver().getType(uri);
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) name = cursor.getString(column);
            }
        }
        if (name == null || name.trim().isEmpty()) name = "attachment";
        String safeName = name.replaceAll("[^A-Za-z0-9._-]", "_");
        File folder = new File(project, ".codex-pocket/attachments");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not store attachment.");
        File destination = new File(folder, System.currentTimeMillis() + "-" + safeName);
        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = Files.newOutputStream(destination.toPath())) {
            if (in == null) throw new IOException("Could not read " + name);
            byte[] buffer = new byte[32 * 1024];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        }
        if (destination.length() == 0) {
            Files.deleteIfExists(destination.toPath());
            throw new IOException("The selected attachment was empty.");
        }
        boolean image = mime != null && mime.startsWith("image/");
        attachments.add(new Attachment(name, destination, image));
        refreshAttachments();
    }

    private void addCameraImage(Bitmap bitmap) throws IOException {
        File folder = new File(project, ".codex-pocket/attachments");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not store photo.");
        File destination = new File(folder, System.currentTimeMillis() + "-camera.jpg");
        try (FileOutputStream out = new FileOutputStream(destination)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
        }
        attachments.add(new Attachment("Photo.jpg", destination, true));
        refreshAttachments();
    }

    private void refreshAttachments() {
        if (attachmentStrip == null) return;
        attachmentStrip.removeAllViews();
        attachmentStrip.setVisibility(attachments.isEmpty() ? View.GONE : View.VISIBLE);
        for (int i = 0; i < attachments.size(); i++) {
            final int index = i;
            Attachment item = attachments.get(i);
            TextView chip = button((item.image ? "▧ " : "▤ ") + item.name + "  ×",
                "Remove " + item.name, ELEVATED, TEXT, () -> {
                    attachments.remove(index);
                    refreshAttachments();
                });
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            chip.setTextSize(12);
            chip.setMaxWidth(dp(210));
            chip.setBackground(tap(this, ELEVATED, 14));
            LinearLayout.LayoutParams params = size(-2, 36);
            params.rightMargin = dp(6);
            attachmentStrip.addView(chip, params);
        }
        updateExpandedAttachmentLabel();
    }

    private void updateExpandedAttachmentLabel() {
        if (expandedAttachmentLabel != null) {
            expandedAttachmentLabel.setText(attachments.isEmpty() ? "" : attachments.size() + " attached");
        }
    }

    private static final class Attachment {
        final String name;
        final File file;
        final boolean image;
        Attachment(String name, File file, boolean image) {
            this.name = name;
            this.file = file;
            this.image = image;
        }
    }

    private void selectImport() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), IMPORT);
    }

    private void selectExport() {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE, "codex-project.zip"), EXPORT);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == INSTALL_PERMISSION) {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                installUpdate();
            } else {
                notice("Allow installs for Codex Pocket to update.");
            }
            return;
        }
        if (result != RESULT_OK) {
            if (request == TAKE_PHOTO && cameraOutputUri != null) getContentResolver().delete(cameraOutputUri, null, null);
            cameraOutputUri = null;
            return;
        }
        if (request == TAKE_PHOTO) {
            if (cameraOutputUri != null) {
                try {
                    addAttachment(cameraOutputUri);
                } catch (IOException error) {
                    notice("Could not save the photo.");
                } finally {
                    getContentResolver().delete(cameraOutputUri, null, null);
                    cameraOutputUri = null;
                }
                return;
            }
            if (data == null) return;
            Object value = data.getExtras() == null ? null : data.getExtras().get("data");
            if (value instanceof Bitmap) {
                try {
                    addCameraImage((Bitmap) value);
                } catch (IOException error) {
                    notice("Could not save the photo.");
                }
            }
            return;
        }
        if (data == null) return;
        if (request == ATTACH_IMAGES || request == ATTACH_FILES) {
            List<Uri> selected = new ArrayList<>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                    selected.add(data.getClipData().getItemAt(i).getUri());
                }
            } else if (data.getData() != null) selected.add(data.getData());
            for (Uri uri : selected) {
                try {
                    addAttachment(uri);
                } catch (IOException error) {
                    notice("Could not attach a selected file.");
                }
            }
            return;
        }
        if (data.getData() == null) return;
        Uri uri = data.getData();
        if (request == IMPORT) {
            run("Importing project…", false, () -> {
                Files.createDirectories(projects.toPath());
                try (InputStream source = getContentResolver().openInputStream(uri)) {
                    if (source == null) throw new IOException("Could not open the ZIP.");
                    File imported = ProjectArchive.read(source, projects.toPath()).toFile();
                    return () -> openProject(imported);
                }
            });
        } else if (request == EXPORT) {
            File current = project;
            run("Exporting project…", false, () -> {
                Files.createDirectories(current.toPath());
                try (OutputStream destination = getContentResolver().openOutputStream(uri, "wt")) {
                    if (destination == null) throw new IOException("Could not save the ZIP.");
                    ProjectArchive.write(current.toPath(), destination);
                }
                return () -> notice("Project ZIP saved.");
            });
        }
    }

    private void run(String label, boolean canStop, Work work) {
        if (busy) return;
        busy = true;
        stopped = false;
        stoppable = canStop;
        runtime.allowProcess();
        activityPanel.setVisibility(View.VISIBLE);
        spinner.setVisibility(View.VISIBLE);
        status.setText(label);
        updateSend();
        worker.submit(() -> {
            Runnable result = null;
            try {
                if (!stopped) result = work.run();
            } catch (Exception error) {
                result = () -> {
                    appendLog("! " + error.getMessage() + "\n");
                    notice("Could not finish. See Activity log for details.");
                };
            }
            Runnable completion = result;
            onUi(() -> {
                boolean cancelled = stopped;
                finishWork();
                if (!cancelled && completion != null) completion.run();
                if (startTerminalWhenIdle && terminal && !busy) ensureTerminal();
                syncTerminalHistory();
            });
        });
    }

    private void finishWork() {
        busy = false;
        stoppable = false;
        device.setVisibility(View.GONE);
        spinner.setVisibility(View.GONE);
        activityPanel.setVisibility(View.GONE);
        idleStatus();
        updateSend();
    }

    private void stop() {
        stopped = true;
        runtime.stop();
        stoppable = false;
        device.setVisibility(View.GONE);
        status.setText("Stopping…");
        appendLog("[stopped]\n");
        updateSend();
    }

    private void updateSend() {
        send.setImageResource(busy && stoppable ? R.drawable.ic_stop : R.drawable.ic_send);
        send.setContentDescription(busy && stoppable ? "Stop" : "Send message");
        send.setEnabled(busy ? stoppable : !terminalPane.isCodexRunning());
        send.setAlpha(send.isEnabled() ? 1f : .40f);
    }

    @Override protected void onDestroy() {
        stopped = true;
        runtime.stop();
        terminalPane.dispose();
        worker.shutdownNow();
        super.onDestroy();
    }

    private void onUi(Runnable action) {
        runOnUiThread(() -> {
            if (!isDestroyed() && !isFinishing()) action.run();
        });
    }

    private void notice(String value) {
        Toast.makeText(this, value, Toast.LENGTH_LONG).show();
    }

    private GradientDrawable panel(int color, int radius, int border) {
        GradientDrawable shape = IosStyle.panel(this, color, radius);
        if (border != 0) shape.setStroke(1, border);
        return shape;
    }

    private TextView button(String label, String description, int color, int ink, Runnable click) {
        TextView view = IosStyle.action(this, label, description, ink, click);
        view.setBackground(tap(this, color, 12));
        return view;
    }

    private ImageView iconButton(int icon, String description, int color, int tint, Runnable click) {
        ImageView view = new ImageView(this);
        view.setImageResource(icon);
        view.setImageTintList(ColorStateList.valueOf(tint));
        view.setScaleType(ImageView.ScaleType.CENTER);
        view.setPadding(dp(9), dp(9), dp(9), dp(9));
        view.setBackground(tap(this, color, 20));
        view.setContentDescription(description);
        view.setOnClickListener(ignored -> click.run());
        view.setFocusable(true);
        return view;
    }

    private TextView text(String label, int size, int color, boolean emphasized) {
        return IosStyle.text(this, label, size, color, emphasized);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        return column;
    }

    private LinearLayout.LayoutParams size(int width, int height) {
        return new LinearLayout.LayoutParams(width < 0 ? width : dp(width), height < 0 ? height : dp(height));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private interface Work {
        Runnable run() throws Exception;
    }
}
