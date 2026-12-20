package dev.codexpocket;

import static dev.codexpocket.IosStyle.*;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ContentValues;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.pm.PackageInstaller;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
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
import android.util.Base64;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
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
    private static final int NOTIFICATION_PERMISSION = 16;
    private static int BG = BACKGROUND;
    private static int MUTED = SECONDARY;

    private static final int LOG_LIMIT = 85_000;
    private static final String LEGACY_PROJECT = "Мій проєкт";
    private static final Pattern DEVICE_CODE = Pattern.compile("(?<![A-Z0-9])[A-Z0-9]{4,5}-[A-Z0-9]{4,5}(?![A-Z0-9])");
    private static final Pattern DOWNLOAD_PROGRESS = Pattern.compile("Downloaded ([0-9]+) MiB(?: of ([0-9]+) MiB)?");

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final StringBuilder log = new StringBuilder();
    private LocalRuntime runtime;
    private OpenCodeSessions openCodeSessions;
    private SharedPreferences preferences;
    private File projects;
    private File project;
    private String thread = "";
    private String deviceCode = "";
    private File updateApk;
    private Uri cameraOutputUri;
    private String model = "";
    private String effort = "";
    private String appearanceMode = "system";
    private String agent = "Codex";
    private String agentModel = "";
    private String agentEffort = "";
    private final List<String> openCodeModels = new ArrayList<>();
    private final List<ModelChoice> modelCatalog = new ArrayList<>();
    private final List<Attachment> attachments = new ArrayList<>();
    private final List<Attachment> remoteAttachments = new ArrayList<>();
    private volatile boolean stopped;
    private boolean busy;
    private String activeAssistantLabel = "Codex";
    private String providerPageName = "";
    private String providerInstallProvider = "";
    private String providerInstallVersion = "";
    private String lastAntigravityAuthUrl = "";
    private String permissionProvider = "";
    private String permissionVersion = "";
    private boolean providerInstallPending;
    private boolean providerEventsRegistered;
    private boolean stoppable;
    private boolean terminal;
    private boolean usage;
    private boolean providersShowing;
    private boolean showToolActivity;
    private boolean menuShowing;
    private boolean menuMoreShowing;
    private boolean menuUpdatesShowing;
    private boolean pcSessionsShowing;
    private boolean pcSessionDetailShowing;
    private boolean startTerminalWhenIdle;
    private static final int OPENCODE_HISTORY_PAGE = 100;
    private List<OpenCodeSessions.Entry> openCodeHistory = new ArrayList<>();
    private String openCodeHistorySession = "";
    private int openCodeHistoryShown;
    private boolean renderingHistory;
    private long terminalCodexStarted;
    private String pcSessionsAddress = "";
    private String pcSessionsQuery = "";
    private String pcSessionsLastSearchQuery = "";
    private int pcSearchGeneration;
    private int pcSessionMatchIndex;
    private final Handler pcSearchHandler = new Handler(Looper.getMainLooper());
    private Runnable pcSearchRunnable;
    private List<RemotePcSession> pcSessions = new ArrayList<>();
    private List<RemotePcSession> pcSessionsLastSearchResults = new ArrayList<>();
    private List<RemotePcMessage> activePcMessages = new ArrayList<>();
    private final List<TextView> pcSessionMessageBodies = new ArrayList<>();
    private final List<View> pcSessionMessageRows = new ArrayList<>();
    private final List<int[]> pcSessionMatches = new ArrayList<>();

    private FrameLayout content;
    private FrameLayout rootLayer;
    private FrameLayout menuLayer;
    private FrameLayout providerLayer;
    private FrameLayout pcSessionsLayer;
    private LinearLayout menuDrawer;
    private LinearLayout mainPage;
    private View mainHeader;
    private ScrollView chatScroll;
    private LinearLayout chat;
    private LinearLayout usageContent;
    private LinearLayout empty;
    private LinearLayout composerPanel;
    private LinearLayout activityPanel;
    private LinearLayout attachmentStrip;
    private PocketTerminal terminalPane;
    private ImageView send;
    private TextView status;
    private TextView projectName;
    private TextView device;
    private ProgressBar spinner;
    private EditText editor;
    private TextView expandedAttachmentLabel;
    private LinearLayout remoteAttachmentStrip;
    private boolean remoteAttachmentPicker;
    private VoiceInputController voiceInput;
    private TextView providerStatus;
    private TextView providerConnectButton;
    private TextView pcSessionsState;
    private TextView pcSessionsSearchButton;
    private LinearLayout pcSessionsRows;
    private TextView pcSessionSearchCount;
    private ScrollView pcSessionScroll;
    private LinearLayout pcSessionMessagesContainer;
    private ProgressBar providerProgressBar;
    private final List<TextView> providerVersionActions = new ArrayList<>();
    private final List<String> providerVersionActionVersions = new ArrayList<>();
    private final List<View> providerVersionRows = new ArrayList<>();
    private final BroadcastReceiver providerInstallReceiver = new BroadcastReceiver() {
        @Override public void onReceive(android.content.Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            String provider = intent.getStringExtra(ProviderInstallService.EXTRA_PROVIDER);
            if (provider == null) return;
            if (ProviderInstallService.ACTION_PROGRESS.equals(action)) {
                String line = intent.getStringExtra(ProviderInstallService.EXTRA_LINE);
                if (line != null) {
                    appendLog(line + "\n");
                    updateProviderInstallProgress(provider, line);
                }
                return;
            }
            if (!ProviderInstallService.ACTION_FINISHED.equals(action)) return;
            boolean success = intent.getBooleanExtra(ProviderInstallService.EXTRA_SUCCESS, false);
            String version = intent.getStringExtra(ProviderInstallService.EXTRA_VERSION);
            String error = intent.getStringExtra(ProviderInstallService.EXTRA_ERROR);
            providerInstallPending = false;
            if (busy) finishWork();
            appendLog(success
                ? provider + " " + version + " installed.\n"
                : "! " + (error == null || error.isEmpty() ? "Provider installation failed." : error) + "\n");
            if (hasWindowFocus()) notice(success ? provider + " " + version + " is ready."
                : "Install failed. See Activity log.");
            if (providersShowing && providerPageName.equals(provider)) showProviderVersions(provider);
            else if (providersShowing) showProviderManager();
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        runtime = new LocalRuntime(this);
        openCodeSessions = new OpenCodeSessions(runtime.agentHome());
        preferences = getPreferences(MODE_PRIVATE);
        appearanceMode = preferences.getString("appearance", "system");
        IosStyle.useDarkPalette(appearanceIsDark(appearanceMode));
        BG = BACKGROUND;
        MUTED = SECONDARY;
        voiceInput = new VoiceInputController(this, preferences, this::notice);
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
        mainPage = page;
        page.setBackgroundColor(BG);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        applyWindowAppearance();
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        rootLayer = new FrameLayout(this) {
            private float touchX;
            private float touchY;
            private boolean swipeArmed;
            private boolean swipeCaptured;

            @Override public boolean onInterceptTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    touchX = event.getX();
                    touchY = event.getY();
                    swipeArmed = true;
                    swipeCaptured = false;
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && swipeCaptured) {
                    return true;
                } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && swipeArmed) {
                    float dx = event.getX() - touchX;
                    float dy = event.getY() - touchY;
                    if (Math.abs(dx) > dp(56) && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                        boolean handled = false;
                        if (providersShowing && dx > 0) {
                            if (providerPageName.isEmpty()) hideProviderManager();
                            else showProviderManager();
                            handled = true;
                        } else if (menuShowing && dx < 0) {
                            hideMainMenu();
                            handled = true;
                        } else if (menuShowing && menuMoreShowing && dx > 0) {
                            showMainMenu();
                            handled = true;
                        } else if (menuShowing && menuUpdatesShowing && dx > 0) {
                            showMoreMenu();
                            handled = true;
                        } else if (pcSessionsShowing && dx > 0) {
                            backPcSessions();
                            handled = true;
                        } else if (!menuShowing && !providersShowing && !pcSessionsShowing && dx > 0) {
                            showMainMenu();
                            handled = true;
                        }
                        if (handled) {
                            swipeCaptured = true;
                            return true;
                        }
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
        providerLayer = new FrameLayout(this);
        providerLayer.setVisibility(View.GONE);
        rootLayer.addView(providerLayer, new FrameLayout.LayoutParams(-1, -1));
        pcSessionsLayer = new FrameLayout(this);
        pcSessionsLayer.setVisibility(View.GONE);
        rootLayer.addView(pcSessionsLayer, new FrameLayout.LayoutParams(-1, -1));
        setContentView(rootLayer);
        page.requestFocus();
        buildHeader(page);
        buildContent(page);
        buildComposer(page);
        showMode(false, false);
        openProject(project);
        if (getIntent().getBooleanExtra(ProviderInstallService.EXTRA_OPEN_PROVIDERS, false)) {
            showProviderManager();
        }
        if (getIntent().getBooleanExtra("open_usage", false)) {
            rootLayer.post(this::openUsageWhenIdle);
        }
        if (getIntent().getBooleanExtra("open_sessions", false)) {
            rootLayer.post(this::openSessionsWhenIdle);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.getBooleanExtra(ProviderInstallService.EXTRA_OPEN_PROVIDERS, false)) {
            if (!providersShowing || !providerPageName.isEmpty()) showProviderManager();
        }
    }

    private boolean appearanceIsDark(String mode) {
        return Appearance.isDark(this, mode);
    }

    private String appearanceLabel() {
        if ("light".equals(appearanceMode)) return "Light";
        if ("dark".equals(appearanceMode)) return "Dark";
        return "System";
    }

    private void applyWindowAppearance() {
        Appearance.applyWindow(this, BG, appearanceIsDark(appearanceMode));
    }

    private void changeAppearance(String mode) {
        if (mode.equals(appearanceMode)) {
            showMoreMenu();
            return;
        }
        int[] oldPalette = IosStyle.snapshot();
        appearanceMode = mode;
        preferences.edit().putString("appearance", mode).apply();
        IosStyle.useDarkPalette(appearanceIsDark(mode));
        int[] newPalette = IosStyle.snapshot();
        BG = BACKGROUND;
        MUTED = SECONDARY;
        if (rootLayer != null) {
            rootLayer.animate().cancel();
            rootLayer.setAlpha(.94f);
            Appearance.recolor(rootLayer, oldPalette, newPalette);
            if (terminalPane != null) terminalPane.applyTheme();
            rootLayer.animate().alpha(1f).setDuration(170).start();
        }
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG));
        applyWindowAppearance();
        showMoreMenu();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter();
        filter.addAction(ProviderInstallService.ACTION_PROGRESS);
        filter.addAction(ProviderInstallService.ACTION_FINISHED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(providerInstallReceiver, filter, RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(providerInstallReceiver, filter);
        }
        providerEventsRegistered = true;
        if (!providerInstallPending && ProviderInstallService.isRunning()) {
            providerInstallProvider = ProviderInstallService.currentProvider();
            providerInstallVersion = ProviderInstallService.currentVersion();
            providerInstallPending = true;
            beginProviderInstallUi(providerInstallProvider, providerInstallVersion);
            updateProviderInstallProgress(providerInstallProvider, ProviderInstallService.currentLine());
        }
        if (providerInstallPending && !ProviderInstallService.isRunning(providerInstallProvider)) {
            reconcileProviderInstall();
        }
    }

    @Override protected void onStop() {
        voiceInput.finish(true);
        if (providerEventsRegistered) {
            unregisterReceiver(providerInstallReceiver);
            providerEventsRegistered = false;
        }
        super.onStop();
    }

    private void reconcileProviderInstall() {
        String provider = providerInstallProvider;
        String version = providerInstallVersion;
        providerInstallPending = false;
        if (busy) finishWork();
        boolean installed = !provider.isEmpty()
            && runtime.installedProviderVersion(provider).equals(version);
        if (hasWindowFocus()) notice(installed ? provider + " " + version + " is ready."
            : "Install failed. See Activity log.");
        if (providersShowing && providerPageName.equals(provider)) showProviderVersions(provider);
        else if (providersShowing) showProviderManager();
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == VoiceInputController.MICROPHONE_PERMISSION) {
            voiceInput.onPermissionResult(grantResults);
            return;
        }
        if (requestCode != NOTIFICATION_PERMISSION) return;
        String provider = permissionProvider;
        String version = permissionVersion;
        permissionProvider = "";
        permissionVersion = "";
        if (provider.isEmpty() || version.isEmpty()) return;
        if (grantResults.length == 0 || grantResults[0] != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notice("Allow notifications to see download progress.");
        }
        startProviderInstall(provider, version);
    }

    private void buildHeader(LinearLayout page) {
        LinearLayout header = row();
        mainHeader = header;
        header.setPadding(dp(16), 0, dp(16), 0);
        header.setBackgroundColor(BG);
        projectName = text("", 17, TEXT, true);
        projectName.setSingleLine(true);
        projectName.setGravity(Gravity.CENTER);
        projectName.setEllipsize(TextUtils.TruncateAt.END);
        projectName.setOnClickListener(view -> chooseProject());
        projectName.setFocusable(true);
        projectName.setContentDescription("Current project folder. Tap to switch folders.");
        header.addView(projectName, new LinearLayout.LayoutParams(0, dp(56), 1));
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
        headline.setGravity(Gravity.CENTER);
        empty.addView(headline, new LinearLayout.LayoutParams(-1, -2));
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
            @Override public void openTerminalUrl(String url) { openTerminalUrlInBrowser(url); }
            @Override public void onCodexStart() {
                terminalCodexStarted = System.currentTimeMillis();
                idleStatus();
                updateSend();
            }
            @Override public void onCodexEnd() { syncTerminalHistory(); }
            @Override public void onAgentStart() { idleStatus(); updateSend(); updateKeepAlive(); }
            @Override public void onAgentEnd() { updateSend(); updateKeepAlive(); }
            @Override public void onTerminalStateChanged() { updateKeepAlive(); }
            @Override public void onTerminalText(String transcript) {
                runOnUiThread(() -> openAntigravityAuthUrl(transcript));
            }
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

        editor = new EditText(this);
        configureComposerInput(editor);
        ComposerControls controls = buildComposerRow(editor, this::showComposerOptions,
            this::showExpandedComposer, this::submitOrStop);
        send = controls.send;
        composerPanel.addView(controls.row);
        page.addView(composerPanel);
    }

    private void configureComposerInput(EditText input) {
        input.setBackground(null);
        input.setPadding(dp(5), dp(8), dp(4), dp(8));
        input.setTextColor(TEXT);
        input.setHintTextColor(MUTED);
        input.setHint("Message");
        input.setTextSize(16);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
            | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setMaxLines(4);
        input.setMinHeight(dp(40));
    }

    private ComposerControls buildComposerRow(EditText input, Runnable addAction,
        Runnable expandAction, Runnable sendAction) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(5), dp(4), dp(4), dp(4));
        row.setBackground(panel(SURFACE, 25, SEPARATOR));
        ImageView attach = iconButton(R.drawable.ic_plus, "Composer options", 0x00000000,
            BLUE, addAction);
        row.addView(attach, size(40, 40));
        row.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView[] microphoneRef = new ImageView[1];
        ImageView microphone = iconButton(R.drawable.ic_mic, "Voice input", 0x00000000,
            BLUE, () -> voiceInput.toggle(input, microphoneRef[0]));
        microphoneRef[0] = microphone;
        microphone.setOnLongClickListener(view -> {
            voiceInput.chooseLanguage();
            return true;
        });
        row.addView(microphone, size(40, 40));
        ImageView expand = iconButton(R.drawable.ic_expand, "Expand message composer", 0x00000000,
            MUTED, expandAction);
        expand.setVisibility(View.GONE);
        row.addView(expand, size(40, 40));
        ImageView submit = iconButton(R.drawable.ic_send, "Send message", BUBBLE, TEXT, sendAction);
        row.addView(submit, size(40, 40));
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                int lines = s == null || s.length() == 0 ? 0 : s.toString().split("\\n", -1).length;
                expand.setVisibility(s != null && (s.length() >= 140 || lines >= 3)
                    ? View.VISIBLE : View.GONE);
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        return new ComposerControls(row, submit);
    }

    private void showExpandedComposer() {
        showExpandedComposer(editor, this::showComposerOptions, this::submitOrStop, attachments);
    }

    private void showExpandedComposer(EditText target, Runnable addAction,
        Runnable sendAction, List<Attachment> selectedAttachments) {
        if (voiceInput.isActiveFor(target)) voiceInput.finish(true);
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
            target.setText(expandedText.getText());
            dialog.dismiss();
            target.setSelection(target.length());
        }), size(64, 48));
        surface.addView(header);

        expandedText.setText(target.getText());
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
            BLUE, addAction);
        footer.addView(attach, size(40, 40));
        ImageView[] microphoneRef = new ImageView[1];
        ImageView microphone = iconButton(R.drawable.ic_mic, "Voice input", 0x00000000,
            BLUE, () -> voiceInput.toggle(expandedText, microphoneRef[0]));
        microphoneRef[0] = microphone;
        microphone.setOnLongClickListener(view -> {
            voiceInput.chooseLanguage();
            return true;
        });
        footer.addView(microphone, size(40, 40));
        expandedAttachmentLabel = text("", 12, MUTED, false);
        expandedAttachmentLabel.setGravity(Gravity.CENTER_VERTICAL);
        footer.addView(expandedAttachmentLabel, new LinearLayout.LayoutParams(0, dp(42), 1));
        expandedAttachmentLabel.setText(selectedAttachments.isEmpty()
            ? "" : selectedAttachments.size() + " attached");
        ImageView sendNow = iconButton(R.drawable.ic_send, "Send message", BUBBLE, TEXT, () -> {
            target.setText(expandedText.getText());
            dialog.dismiss();
            sendAction.run();
        });
        footer.addView(sendNow, size(40, 40));
        surface.addView(footer);

        dialog.setContentView(surface);
        dialog.setOnDismissListener(ignored -> {
            if (voiceInput.isActiveFor(expandedText)) voiceInput.finish(true);
            expandedAttachmentLabel = null;
        });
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
        mainHeader.setVisibility(terminal ? View.GONE : View.VISIBLE);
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

    private void openUsageWhenIdle() {
        if (isFinishing() || isDestroyed()) return;
        if (busy || terminalPane.isCodexRunning()) {
            rootLayer.postDelayed(this::openUsageWhenIdle, 400);
            return;
        }
        showUsagePanel();
    }

    private void showUsagePanel() {
        usage = true;
        terminal = false;
        mainHeader.setVisibility(View.VISIBLE);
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
        if (voiceInput.isActiveFor(editor)) voiceInput.finish(true);
        if (terminalPane.isCodexRunning()) return;
        String input = editor.getText().toString().trim();
        if (input.isEmpty() && attachments.isEmpty()) return;
        if (!runtime.providerInstalled(agent)) {
            notice("Download " + agent + " from AI providers first.");
            showProviderManager();
            return;
        }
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
        String status = "";
        if (agentTool) {
            JSONObject input = item.optJSONObject("input");
            JSONObject state = item.optJSONObject("state");
            if (input == null && state != null) input = state.optJSONObject("input");
            status = state == null ? "" : state.optString("status", "");
            title = prettyToolName(item.optString("name", "tool"));
            detail = toolSummary(input, status);
        } else if (kind.equals("commandExecution")) {
            title = "Terminal command";
            detail = payload.optString("command", "");
        } else if (kind.equals("mcpToolCall")) {
            title = payload.optString("server", "Tool") + ": " + payload.optString("tool", "call");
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
        card.setBackground(panel(SURFACE, 14, 0));
        LinearLayout headingRow = row();
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        headingRow.addView(text("◆  " + title, 13, BLUE, true),
            new LinearLayout.LayoutParams(0, -2, 1));
        if (!status.isEmpty()) {
            String normalized = status.toLowerCase(java.util.Locale.ROOT);
            int statusColor = normalized.equals("error") || normalized.equals("failed")
                ? 0xFFFF6B6B : normalized.equals("running") ? BLUE : MUTED;
            headingRow.addView(text(status, 11, statusColor, true));
        }
        card.addView(headingRow);
        if (!detail.isEmpty()) {
            String summaryText = detail.replace('\n', ' ');
            TextView summary = text(summaryText.length() > 180 ? summaryText.substring(0, 177) + "…" : summaryText,
                12, MUTED, false);
            summary.setMaxLines(2);
            summary.setEllipsize(TextUtils.TruncateAt.END);
            summary.setPadding(dp(18), dp(4), dp(4), 0);
            card.addView(summary);
        }
        card.setOnClickListener(view -> showToolDetails(title, item));
        card.setFocusable(true);
        group.addView(card, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        chat.addView(group, params);
        if (!renderingHistory && !terminal && !usage) chatScroll.post(() -> chatScroll.smoothScrollTo(0, chat.getHeight()));
    }

    private static String prettyToolName(String name) {
        String key = name == null ? "" : name.toLowerCase(java.util.Locale.ROOT);
        switch (key) {
            case "shell":
            case "bash":
            case "terminal":
            case "execute":
                return "Terminal command";
            case "read":
            case "read_file":
                return "Read file";
            case "write":
            case "write_file":
                return "Write file";
            case "edit":
            case "edit_file":
            case "apply_patch":
            case "patch":
                return "Edit file";
            case "grep":
            case "search":
                return "Search";
            case "glob":
            case "find":
            case "list":
            case "ls":
                return "Find files";
            case "webfetch":
            case "web_fetch":
            case "fetch":
                return "Fetch page";
            case "websearch":
            case "web_search":
                return "Web search";
            case "task":
            case "agent":
            case "subagent":
                return "Subagent";
            case "todowrite":
            case "todo_write":
                return "Update todo list";
            case "todoread":
            case "todo_read":
                return "Read todo list";
            case "question":
                return "Question";
            default:
                if (key.isEmpty()) return "Tool";
                return Character.toUpperCase(key.charAt(0)) + key.substring(1).replace('_', ' ');
        }
    }

    private static String toolSummary(JSONObject input, String fallback) {
        if (input != null) {
            String command = input.optString("command", "");
            if (!command.isEmpty()) return command;
            for (String key : new String[]{"filePath", "file_path", "path", "file", "url", "pattern",
                "query", "description", "prompt"}) {
                String value = input.optString(key, "");
                if (!value.isEmpty()) return value;
            }
            return input.toString();
        }
        return fallback == null || fallback.isEmpty() ? "Tool activity" : fallback;
    }

    private void showToolDetails(String title, JSONObject item) {
        IosSheet sheet = new IosSheet(this, title);
        JSONObject payload = item.optJSONObject("payload");
        if (payload == null) payload = item;
        StringBuilder details = new StringBuilder();
        if (payload != null) {
            if (payload.optString("type").equals("agentTool")) {
                details.append(payload.optString("name", "Tool"));
                JSONObject input = payload.optJSONObject("input");
                JSONObject state = payload.optJSONObject("state");
                if (input == null && state != null) input = state.optJSONObject("input");
                if (state != null && !state.isNull("status")) {
                    details.append("\n\nStatus: ").append(state.optString("status"));
                }
                if (input != null) {
                    String command = input.optString("command");
                    details.append("\n\n").append(command.isEmpty() ? input.toString() : command);
                }
                if (state != null) {
                    JSONArray content = state.optJSONArray("content");
                    if (content != null) for (int i = 0; i < content.length(); i++) {
                        JSONObject block = content.optJSONObject(i);
                        if (block != null) {
                            String text = block.optString("text");
                            if (!text.isEmpty()) details.append("\n\n").append(text);
                        }
                    }
                    JSONObject metadata = state.optJSONObject("metadata");
                    if (metadata != null && metadata.has("exit")) {
                        details.append("\n\nExit code: ").append(metadata.optInt("exit"));
                    }
                }
            } else {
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
        if (!renderingHistory && chat.getChildCount() > 120) chat.removeViewAt(1);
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
            List<File> photoFiles = new ArrayList<>();
            for (Attachment attachment : attachments) {
                if (attachment.image && attachment.file.isFile()) photoFiles.add(attachment.file);
            }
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
                int photoIndex = photoFiles.indexOf(attachment.file);
                image.setOnClickListener(view -> PhotoViewerDialog.show(this, photoFiles, photoIndex));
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
        return PhotoViewerDialog.decode(file, maxSide);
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
                updateKeepAlive();
                terminalPane.keyboard();
            };
        });
    }

    private void showTerminalOptions() {
        if (terminalPane.isCodexRunning() || busy) {
            notice("Another task is still running — wait for it to finish.");
            return;
        }
        IosSheet sheet = new IosSheet(this, "Terminal");
        sheet.row("Open Codex", null, false, () -> launchInteractive("Codex", false));
        sheet.row("Open with --yolo", null, false, () -> launchInteractive("Codex", true));
        sheet.row("Open Claude Code", null, false, () -> launchInteractive("Claude Code", false));
        sheet.row("Open OpenCode", null, false, () -> launchInteractive("OpenCode", false));
        sheet.row("Open Antigravity", null, false, () -> launchInteractive("Antigravity", false));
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
            if (!runtime.providerInstalled(provider)) {
                notice("Download " + provider + " from AI providers first.");
                showProviderManager();
                return;
            }
            command = provider.equals("Claude Code") ? "claude"
                : provider.equals("Antigravity") ? "agy" : "opencode";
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
        if (!runtime.providerInstalled(agent)) {
            showProviderManager();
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
            return agent + ", " + (agentModel.isEmpty() ? "Default model" : agentModel)
                + (agent.equals("Claude Code") ? ", " + (agentEffort.isEmpty() ? "Default effort" : agentEffort) : "");
        }
        String modelName = model.isEmpty() ? "Automatic" : model;
        for (ModelChoice choice : modelCatalog) if (choice.id.equals(model)) modelName = choice.name;
        return modelName + ", " + (effort.isEmpty() ? "Default effort" : effort);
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
            if (!runtime.providerInstalled("OpenCode")) {
                sheet.note("Install OpenCode before loading its model list.");
                sheet.row("AI providers", null, false, this::showProviderManager);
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
            notice("Another task is still running — wait for it to finish.");
            return;
        }
        if (!runtime.providerInstalled(value)) {
            notice("Download " + value + " from AI providers first.");
            showProviderManager();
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
        return agentSessionKey(agent);
    }

    private String agentSessionKey(String name) {
        return "agent_session:" + name.replace(' ', '_') + ":" + project.getName();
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
        if (agent.equals("OpenCode") && openCodeSessions != null) {
            String sessionId = preferences.getString(agentSessionKey("OpenCode"), "");
            if (!sessionId.isEmpty()) {
                List<OpenCodeSessions.Entry> entries = openCodeSessions.entries(sessionId);
                if (!entries.isEmpty()) {
                    showOpenCodeHistory(sessionId, entries, true);
                    return;
                }
            }
        }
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

    private void showOpenCodeHistory(String sessionId, List<OpenCodeSessions.Entry> entries,
                                     boolean scrollToBottom) {
        openCodeHistorySession = sessionId;
        openCodeHistory = entries == null ? new ArrayList<>() : entries;
        openCodeHistoryShown = Math.min(OPENCODE_HISTORY_PAGE, openCodeHistory.size());
        renderOpenCodeHistoryPage(scrollToBottom);
    }

    private void renderOpenCodeHistoryPage(boolean scrollToBottom) {
        clearConversation();
        appendLog("[opencode session " + openCodeHistorySession + "]\n");
        int total = openCodeHistory.size();
        if (total == 0) return;
        empty.setVisibility(View.GONE);
        int start = Math.max(0, total - openCodeHistoryShown);
        renderingHistory = true;
        try {
            if (start > 0) addLoadEarlierRow(start);
            for (int i = start; i < total; i++) renderOpenCodeEntry(openCodeHistory.get(i));
        } finally {
            renderingHistory = false;
        }
        chatScroll.post(() -> chatScroll.scrollTo(0, scrollToBottom ? chat.getHeight() : 0));
    }

    private void addLoadEarlierRow(int remaining) {
        LinearLayout group = row();
        group.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView load = text("Load earlier (" + remaining + " more)", 13, BLUE, true);
        load.setPadding(dp(14), dp(10), dp(14), dp(10));
        load.setBackground(panel(SURFACE, 14, 0));
        load.setOnClickListener(view -> {
            openCodeHistoryShown = Math.min(openCodeHistory.size(),
                openCodeHistoryShown + OPENCODE_HISTORY_PAGE);
            renderOpenCodeHistoryPage(false);
        });
        group.addView(load);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        chat.addView(group, params);
    }

    private void renderOpenCodeEntry(OpenCodeSessions.Entry entry) {
        if (entry.kind == OpenCodeSessions.Entry.USER) {
            message(true, entry.text, false, new ArrayList<>());
            appendLog("\n> " + entry.text + "\n");
        } else if (entry.kind == OpenCodeSessions.Entry.ASSISTANT) {
            message(false, entry.text, false, new ArrayList<>());
            appendLog("\nOpenCode: " + entry.text + "\n");
        } else if (entry.kind == OpenCodeSessions.Entry.THINKING) {
            if (showToolActivity) addThinking(entry.text);
        } else if (entry.kind == OpenCodeSessions.Entry.TOOL) {
            if (!showToolActivity) return;
            try {
                JSONObject item = new JSONObject().put("type", "agentTool")
                    .put("name", entry.toolName)
                    .put("input", entry.toolInput == null ? JSONObject.NULL : entry.toolInput)
                    .put("state", entry.toolState == null ? JSONObject.NULL : entry.toolState);
                addToolActivity(item);
            } catch (Exception ignored) {}
        }
    }

    private void addThinking(String value) {
        if (!showToolActivity || value == null || value.trim().isEmpty()) return;
        LinearLayout group = row();
        group.setGravity(Gravity.START);
        LinearLayout card = column();
        card.setPadding(dp(12), dp(9), dp(12), dp(9));
        card.setBackground(panel(SURFACE, 14, 0));
        TextView heading = text("◇  Thinking", 13, MUTED, true);
        card.addView(heading);
        String compact = value.replace('\n', ' ').trim();
        TextView preview = text(compact.length() > 220 ? compact.substring(0, 217) + "…" : compact,
            12, MUTED, false);
        preview.setMaxLines(3);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setPadding(dp(18), dp(4), 0, 0);
        card.addView(preview);
        card.setOnClickListener(view -> {
            IosSheet sheet = new IosSheet(this, "Thinking");
            sheet.note(value);
            sheet.show();
        });
        card.setFocusable(true);
        group.addView(card, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(6);
        chat.addView(group, params);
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
        projectName.setText(projectTitle(project));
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
        openCodeHistory = new ArrayList<>();
        openCodeHistorySession = "";
        openCodeHistoryShown = 0;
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
        if (agent.equals("OpenCode")) {
            showOpenCodeSessions();
            return;
        }
        if (!agent.equals("Codex")) {
            IosSheet history = new IosSheet(this, "Chats");
            history.row("OpenCode sessions", null, false, this::showOpenCodeSessions);
            history.row("PC sessions", null, false, this::openPcSessions);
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
                sheet.row("OpenCode sessions", null, false, this::showOpenCodeSessions);
                sheet.row("PC sessions", null, false, this::openPcSessions);
                sheet.row("Search this chat", null, false, () -> searchChatHistory(false));
                sheet.row("Search all chats", null, false, () -> searchChatHistory(true));
                sheet.row("New chat", null, false, this::newChat);
                if (sessions.isEmpty()) sheet.note("No saved chats");
                for (int i = 0; i < sessions.size(); i++) {
                    SessionHistory.Session item = sessions.get(i);
                    sheet.providerRow(R.drawable.ic_openai_provider, labels.get(i), chatDate(item.updated()),
                        item.id.equals(thread), () -> run("Opening chat…", false, () -> {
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

    private void openSessionsWhenIdle() {
        if (isFinishing() || isDestroyed()) return;
        if (busy || terminalPane.isCodexRunning()) {
            rootLayer.postDelayed(this::openSessionsWhenIdle, 400);
            return;
        }
        showOpenCodeSessions();
    }

    private void showOpenCodeSessions() {
        if (busy) {
            notice("Wait for the current task to finish.");
            return;
        }
        run("Loading OpenCode sessions…", false, () -> {
            List<OpenCodeSessions.Session> sessions = openCodeSessions.list();
            return () -> {
                String selected = preferences.getString(agentSessionKey("OpenCode"), "");
                IosSheet sheet = new IosSheet(this, "OpenCode sessions");
                sheet.row("New chat", "Start a new OpenCode session", false, this::startNewOpenCodeChat);
                if (sessions.isEmpty()) sheet.note("No OpenCode sessions found yet.");
                for (OpenCodeSessions.Session item : sessions) {
                    String title = item.title.isEmpty() ? "Untitled session" : item.title.replace('\n', ' ');
                    if (title.length() > 64) title = title.substring(0, 61) + "…";
                    String detail = chatDate(item.updated)
                        + (item.messages > 0 ? " · " + item.messages + " messages" : "");
                    sheet.providerRow(R.drawable.ic_opencode_provider, title, detail,
                        item.id.equals(selected), () -> openOpenCodeSession(item));
                }
                sheet.row("PC sessions", null, false, this::openPcSessions);
                sheet.row("Search chats", null, false, () -> searchChatHistory(true));
                sheet.show();
            };
        });
    }

    private void openOpenCodeSession(OpenCodeSessions.Session item) {
        if (busy) {
            notice("Wait for the current task to finish.");
            return;
        }
        run("Opening OpenCode session…", false, () -> {
            List<OpenCodeSessions.Entry> entries = openCodeSessions.entries(item.id);
            return () -> {
                if (!agent.equals("OpenCode")) {
                    agent = "OpenCode";
                    preferences.edit().putString("agent", agent).apply();
                    agentModel = preferences.getString("agent_model:" + agent, "");
                    agentEffort = preferences.getString("agent_effort:" + agent, "");
                }
                preferences.edit().putString(agentSessionKey("OpenCode"), item.id).apply();
                showOpenCodeHistory(item.id, entries, true);
                showMode(false, true);
                updateSend();
            };
        });
    }

    private void openPcSessions() {
        if (busy) {
            notice("Wait for the current task to finish.");
            return;
        }
        pcSessionsShowing = true;
        pcSessionDetailShowing = false;
        pcSessionsAddress = preferences.getString("pc_sessions_address", "");
        mainPage.setVisibility(View.GONE);
        menuShowing = false;
        menuLayer.setVisibility(View.GONE);
        if (providersShowing) hideProviderManager();
        pcSessionsLayer.setVisibility(View.VISIBLE);
        if (pcSessionsAddress.isEmpty()) showPcSessionsAddress("");
        else loadPcSessions(pcSessionsAddress);
    }

    private void showPcSessionsAddress(String current) {
        pcSessionsShowing = true;
        pcSessionDetailShowing = false;
        LinearLayout page = buildPcSessionsPage("PC sessions", this::backPcSessions, null);
        page.setPadding(dp(18), dp(8), dp(18), dp(14));
        EditText address = new EditText(this);
        address.setSingleLine(true);
        address.setTextColor(TEXT);
        address.setHintTextColor(MUTED);
        address.setHint("https://pc.tailnet.ts.net");
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setText(current);
        address.setTextSize(15);
        address.setPadding(dp(14), dp(12), dp(14), dp(12));
        address.setBackground(panel(SURFACE, 12, SEPARATOR));
        LinearLayout.LayoutParams addressParams = new LinearLayout.LayoutParams(-1, -2);
        addressParams.topMargin = dp(22);
        page.addView(address, addressParams);
        TextView connect = button("Connect", "Connect to PC sessions", SURFACE, BLUE, () -> {
            String value = normalizePcSessionsAddress(address.getText().toString());
            if (value.isEmpty()) {
                notice("Enter the HTTPS address from Tailscale Serve.");
                return;
            }
            preferences.edit().putString("pc_sessions_address", value).apply();
            if (!value.equals(pcSessionsAddress)) {
                pcSessionsQuery = "";
                pcSessionsLastSearchQuery = "";
                pcSessionsLastSearchResults = new ArrayList<>();
                pcSessions = new ArrayList<>();
            }
            pcSessionsAddress = value;
            loadPcSessions(value);
        });
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(-1, dp(48));
        connectParams.topMargin = dp(12);
        page.addView(connect, connectParams);
    }

    private LinearLayout buildPcSessionsPage(String title, Runnable back, Runnable action) {
        pcSessionsLayer.removeAllViews();
        LinearLayout page = column();
        page.setBackgroundColor(BG);
        page.setPadding(dp(14), dp(8), dp(14), dp(10));
        FrameLayout header = new FrameLayout(this);
        TextView heading = text(title, 20, TEXT, true);
        heading.setSingleLine(true);
        heading.setEllipsize(TextUtils.TruncateAt.END);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(dp(52), 0, dp(action == null ? 52 : 76), 0);
        header.addView(heading, new FrameLayout.LayoutParams(-1, dp(54)));
        ImageView backButton = iconButton(R.drawable.ic_back, "Back", 0x00000000, MUTED, back);
        header.addView(backButton, new FrameLayout.LayoutParams(dp(48), dp(48),
            Gravity.START | Gravity.CENTER_VERTICAL));
        if (action != null) {
            TextView actionButton = text("Refresh", 14, BLUE, true);
            actionButton.setGravity(Gravity.CENTER);
            actionButton.setBackground(tap(this, 0x00000000, 12));
            actionButton.setOnClickListener(view -> action.run());
            actionButton.setContentDescription("Refresh sessions");
            header.addView(actionButton, new FrameLayout.LayoutParams(dp(64), dp(48),
                Gravity.END | Gravity.CENTER_VERTICAL));
        }
        page.addView(header);
        pcSessionsLayer.addView(page, new FrameLayout.LayoutParams(-1, -1));
        return page;
    }

    private void backPcSessions() {
        if (!pcSessionsShowing) return;
        if (pcSessionDetailShowing) {
            clearRemoteAttachments();
            remoteAttachmentStrip = null;
            showPcSessionList(pcSessionsAddress, pcSessions);
            return;
        }
        clearRemoteAttachments();
        pcSearchGeneration++;
        if (pcSearchRunnable != null) pcSearchHandler.removeCallbacks(pcSearchRunnable);
        pcSessionsShowing = false;
        pcSessionDetailShowing = false;
        pcSessionsLayer.removeAllViews();
        pcSessionsLayer.setVisibility(View.GONE);
        mainPage.setVisibility(View.VISIBLE);
    }

    private String normalizePcSessionsAddress(String value) {
        if (value == null) return "";
        String address = value.trim();
        while (address.endsWith("/")) address = address.substring(0, address.length() - 1);
        try {
            URI uri = new URI(address);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null
                || !host.toLowerCase(java.util.Locale.ROOT).endsWith(".ts.net")
                || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null
                || (uri.getPath() != null && !uri.getPath().isEmpty() && !uri.getPath().equals("/"))) return "";
            return address;
        } catch (Exception ignored) {
            return "";
        }
    }

    private void loadPcSessions(String address) {
        pcSessionsAddress = address;
        showPcSessionList(address, pcSessions);
        if (pcSessionsState != null) pcSessionsState.setText("Loading sessions…");
        if (pcSessionsSearchButton != null) {
            pcSessionsSearchButton.setEnabled(false);
            pcSessionsSearchButton.setAlpha(.5f);
        }
        run("Loading PC sessions…", false, () -> {
            try {
                JSONObject response = pcSessionsRequest(address + "/api/sessions");
                List<RemotePcSession> sessions = parseRemotePcSessions(response.optJSONArray("sessions"));
                return () -> {
                    pcSessions = sessions;
                    showPcSessionList(address, sessions);
                };
            } catch (Exception error) {
                return () -> {
                    notice("Could not connect to the PC.");
                    showPcSessionsAddress(address);
                };
            }
        });
    }

    private List<RemotePcSession> parseRemotePcSessions(JSONArray rows) {
        List<RemotePcSession> sessions = new ArrayList<>();
        for (int index = 0; rows != null && index < rows.length(); index++) {
            JSONObject row = rows.optJSONObject(index);
            if (row == null) continue;
            String id = row.optString("id", "");
            if (!validRemotePcSessionId(id)) continue;
            sessions.add(new RemotePcSession(id, row.optString("title", "Untitled chat"),
                row.optString("project", "Project"), row.optLong("updated", 0),
                row.optString("provider", "Codex"), row.optString("snippet", "")));
        }
        return sessions;
    }

    private boolean validRemotePcSessionId(String id) {
        if (SessionHistory.validId(id)) return true;
        return id != null && id.startsWith("claude-") && SessionHistory.validId(id.substring(7));
    }

    private void showPcSessionList(String address, List<RemotePcSession> sessions) {
        pcSessionsShowing = true;
        pcSessionDetailShowing = false;
        pcSessionsAddress = address;
        LinearLayout page = buildPcSessionsPage("PC sessions", this::backPcSessions,
            () -> loadPcSessions(address));
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setTextColor(TEXT);
        search.setHintTextColor(MUTED);
        search.setHint("Search all sessions");
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        search.setBackground(panel(SURFACE, 14, 0));
        search.setText(pcSessionsQuery);
        LinearLayout searchBar = row();
        searchBar.addView(search, new LinearLayout.LayoutParams(0, dp(46), 1));
        TextView searchAction = text("Search", 14, BLUE, true);
        searchAction.setGravity(Gravity.CENTER);
        searchAction.setBackground(tap(this, 0x00000000, 12));
        searchAction.setOnClickListener(view -> schedulePcSessionSearch(pcSessionsQuery));
        searchBar.addView(searchAction, size(64, 46));
        pcSessionsSearchButton = searchAction;
        search.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                schedulePcSessionSearch(pcSessionsQuery);
                ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .hideSoftInputFromWindow(search.getWindowToken(), 0);
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(46));
        searchParams.topMargin = dp(5);
        page.addView(searchBar, searchParams);
        pcSessionsState = text("", 14, MUTED, false);
        pcSessionsState.setGravity(Gravity.CENTER);
        page.addView(pcSessionsState, new LinearLayout.LayoutParams(-1, dp(34)));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        pcSessionsRows = column();
        pcSessionsRows.setPadding(0, dp(4), 0, dp(18));
        scroll.addView(pcSessionsRows, new ScrollView.LayoutParams(-1, -2));
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView changePc = text("Change PC", 14, BLUE, true);
        changePc.setGravity(Gravity.CENTER);
        changePc.setBackground(tap(this, 0x00000000, 12));
        changePc.setOnClickListener(view -> showPcSessionsAddress(address));
        page.addView(changePc, new LinearLayout.LayoutParams(-1, dp(42)));
        if (pcSessionsQuery.isEmpty()) renderPcSessionRows(sessions, "");
        else if (pcSessionsQuery.equals(pcSessionsLastSearchQuery))
            renderPcSessionRows(pcSessionsLastSearchResults, pcSessionsQuery);
        else filterPcSessionList(pcSessionsQuery);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                pcSessionsQuery = value.toString();
                filterPcSessionList(pcSessionsQuery);
            }
            @Override public void afterTextChanged(Editable value) {}
        });
    }

    private void filterPcSessionList(String query) {
        pcSearchGeneration++;
        if (pcSearchRunnable != null) pcSearchHandler.removeCallbacks(pcSearchRunnable);
        if (pcSessionsSearchButton != null) {
            pcSessionsSearchButton.setEnabled(true);
            pcSessionsSearchButton.setAlpha(1f);
        }
        String needle = query.trim().toLowerCase(java.util.Locale.ROOT);
        if (needle.isEmpty()) {
            pcSessionsState.setText("");
            renderPcSessionRows(pcSessions, "");
        } else if (query.trim().equals(pcSessionsLastSearchQuery)) {
            pcSessionsState.setText("");
            renderPcSessionRows(pcSessionsLastSearchResults, query.trim());
        } else {
            List<RemotePcSession> matches = new ArrayList<>();
            for (RemotePcSession session : pcSessions) {
                if (session.title.toLowerCase(java.util.Locale.ROOT).contains(needle)
                    || session.project.toLowerCase(java.util.Locale.ROOT).contains(needle)) matches.add(session);
            }
            renderPcSessionRows(matches, query);
        }
    }

    private void schedulePcSessionSearch(String query) {
        pcSearchGeneration++;
        int generation = pcSearchGeneration;
        if (pcSearchRunnable != null) pcSearchHandler.removeCallbacks(pcSearchRunnable);
        String needle = query.trim();
        if (needle.isEmpty()) {
            pcSessionsState.setText("");
            renderPcSessionRows(pcSessions, "");
            return;
        }
        if (needle.length() < 2) {
            pcSessionsState.setText("Type at least 2 characters");
            filterPcSessionList(needle);
            return;
        }
        pcSessionsState.setText("Searching…");
        pcSessionsRows.removeAllViews();
        pcSessionsSearchButton.setEnabled(false);
        pcSessionsSearchButton.setAlpha(.5f);
        pcSearchRunnable = () -> worker.submit(() -> {
            try {
                String encoded = URLEncoder.encode(needle, "UTF-8");
                List<RemotePcSession> results;
                try {
                    JSONObject response = pcSessionsRequest(pcSessionsAddress + "/api/search?q=" + encoded);
                    results = parseRemotePcSessions(response.optJSONArray("hits"));
                } catch (IOException unavailable) {
                    if (unavailable.getMessage() == null || !unavailable.getMessage().contains("HTTP 404"))
                        throw unavailable;
                    results = searchRemotePcSessions(needle);
                }
                List<RemotePcSession> foundSessions = results;
                onUi(() -> {
                    if (generation != pcSearchGeneration || !pcSessionsShowing || pcSessionDetailShowing) return;
                    pcSessionsLastSearchQuery = needle;
                    pcSessionsLastSearchResults = foundSessions;
                    pcSessionsSearchButton.setEnabled(true);
                    pcSessionsSearchButton.setAlpha(1f);
                    renderPcSessionRows(foundSessions, needle);
                });
            } catch (Exception error) {
                onUi(() -> {
                    if (generation != pcSearchGeneration || !pcSessionsShowing || pcSessionDetailShowing) return;
                    pcSessionsState.setText("Search unavailable");
                    pcSessionsRows.removeAllViews();
                    pcSessionsSearchButton.setEnabled(true);
                    pcSessionsSearchButton.setAlpha(1f);
                });
            }
        });
        pcSearchHandler.postDelayed(pcSearchRunnable, 350);
    }

    private List<RemotePcSession> searchRemotePcSessions(String query) {
        List<RemotePcSession> results = new ArrayList<>();
        String needle = query.toLowerCase(java.util.Locale.ROOT);
        for (RemotePcSession session : pcSessions) {
            String snippet = "";
            if (session.title.toLowerCase(java.util.Locale.ROOT).contains(needle)) snippet = session.title;
            else if (session.project.toLowerCase(java.util.Locale.ROOT).contains(needle)) snippet = session.project;
            else {
                try {
                    JSONObject response = pcSessionsRequest(pcSessionsAddress + "/api/sessions/" + session.id);
                    JSONArray messages = response.optJSONArray("messages");
                    for (int index = 0; messages != null && index < messages.length(); index++) {
                        JSONObject message = messages.optJSONObject(index);
                        if (message == null) continue;
                        String value = message.optString("text", "");
                        int match = value.toLowerCase(java.util.Locale.ROOT).indexOf(needle);
                        if (match < 0) continue;
                        int start = Math.max(0, match - 70);
                        int end = Math.min(value.length(), match + query.length() + 110);
                        snippet = (start == 0 ? "" : "…") + value.substring(start, end)
                            + (end < value.length() ? "…" : "");
                        break;
                    }
                } catch (Exception ignored) {}
            }
            if (!snippet.isEmpty()) {
                results.add(new RemotePcSession(session.id, session.title, session.project,
                    session.updated, session.provider, snippet));
            }
        }
        return results;
    }

    private void renderPcSessionRows(List<RemotePcSession> sessions, String query) {
        if (pcSessionsRows == null) return;
        pcSessionsRows.removeAllViews();
        if (sessions.isEmpty()) {
            String trimmed = query.trim();
            if (trimmed.isEmpty()) pcSessionsState.setText("No saved sessions on this PC");
            else if (trimmed.equals(pcSessionsLastSearchQuery)) pcSessionsState.setText("No matching sessions");
            else if (trimmed.length() < 2) pcSessionsState.setText("Type at least 2 characters");
            else pcSessionsState.setText("Press Search to look inside messages");
            return;
        }
        pcSessionsState.setText("");
        for (int index = 0; index < sessions.size(); index++) {
            RemotePcSession session = sessions.get(index);
            LinearLayout item = row();
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(10), dp(11), dp(10), dp(11));
            item.setMinimumHeight(dp(session.snippet.isEmpty() ? 76 : 92));
            item.setBackground(tap(this, 0x00000000, 12));
            ImageView mark = new ImageView(this);
            mark.setImageResource(remoteProviderIcon(session.provider));
            mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            mark.setContentDescription(session.provider);
            LinearLayout.LayoutParams markParams = size(36, 36);
            markParams.rightMargin = dp(12);
            item.addView(mark, markParams);
            LinearLayout labels = column();
            TextView title = text(session.title, 16, TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title);
            TextView detail = text(session.provider + "  " + session.project + "  " + chatDate(session.updated),
                12, MUTED, false);
            detail.setSingleLine(true);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            detail.setPadding(0, dp(4), 0, 0);
            labels.addView(detail);
            if (!session.snippet.isEmpty()) {
                TextView snippet = text(session.snippet, 13, MUTED, false);
                snippet.setMaxLines(2);
                snippet.setEllipsize(TextUtils.TruncateAt.END);
                snippet.setPadding(0, dp(5), 0, 0);
                labels.addView(snippet);
            }
            item.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
            item.setOnClickListener(view -> showRemotePcSession(pcSessionsAddress, session, query));
            item.setFocusable(true);
            pcSessionsRows.addView(item, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private int providerIconFor(String name) {
        if (name == null) return R.drawable.ic_pocket_agents;
        if (name.equals("Codex")) return R.drawable.ic_openai_provider;
        if (name.equals("Claude Code")) return R.drawable.ic_claude_provider;
        if (name.equals("Antigravity")) return R.drawable.ic_antigravity_provider;
        if (name.equals("OpenCode")) return R.drawable.ic_opencode_provider;
        return R.drawable.ic_pocket_agents;
    }

    private int remoteProviderIcon(String provider) {
        if (provider.equalsIgnoreCase("Claude Code")) return R.drawable.ic_claude_provider;
        if (provider.equalsIgnoreCase("OpenCode")) return R.drawable.ic_opencode_provider;
        return R.drawable.ic_openai_provider;
    }

    private void showRemotePcSession(String address, RemotePcSession session, String searchQuery) {
        pcSearchGeneration++;
        if (pcSearchRunnable != null) pcSearchHandler.removeCallbacks(pcSearchRunnable);
        run("Loading PC chat…", false, () -> {
            try {
                JSONObject response = pcSessionsRequest(address + "/api/sessions/" + session.id);
                JSONArray rows = response.optJSONArray("messages");
                List<RemotePcMessage> messages = new ArrayList<>();
                for (int index = 0; rows != null && index < rows.length(); index++) {
                    JSONObject row = rows.optJSONObject(index);
                    if (row == null) continue;
                    String value = row.optString("text", "");
                    if (!value.isEmpty()) messages.add(new RemotePcMessage(row.optBoolean("user"), value));
                }
                return () -> showRemotePcSessionPage(address, session, messages, searchQuery);
            } catch (Exception error) {
                return () -> notice("Could not open this PC session.");
            }
        });
    }

    private void showRemotePcSessionPage(String address, RemotePcSession session,
        List<RemotePcMessage> messages, String searchQuery) {
        pcSessionsShowing = true;
        pcSessionDetailShowing = true;
        pcSessionsAddress = address;
        activePcMessages = messages;
        LinearLayout page = buildPcSessionsPage(session.title,
            () -> showPcSessionList(address, pcSessions), null);
        page.setPadding(dp(12), dp(8), dp(12), dp(8));

        LinearLayout identity = row();
        identity.setGravity(Gravity.CENTER);
        ImageView providerIcon = new ImageView(this);
        providerIcon.setImageResource(remoteProviderIcon(session.provider));
        providerIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        providerIcon.setContentDescription(session.provider);
        identity.addView(providerIcon, size(22, 22));
        TextView providerName = text(session.provider + "  " + session.project, 13, MUTED, false);
        providerName.setPadding(dp(8), 0, 0, 0);
        providerName.setSingleLine(true);
        providerName.setEllipsize(TextUtils.TruncateAt.END);
        identity.addView(providerName);
        page.addView(identity, size(-1, 27));

        LinearLayout findBar = row();
        EditText find = new EditText(this);
        find.setSingleLine(true);
        find.setTextSize(14);
        find.setTextColor(TEXT);
        find.setHintTextColor(MUTED);
        find.setHint("Search in session");
        find.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        find.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        find.setPadding(dp(12), dp(8), dp(8), dp(8));
        find.setBackground(panel(SURFACE, 12, 0));
        find.setText(searchQuery);
        findBar.addView(find, new LinearLayout.LayoutParams(0, dp(42), 1));
        pcSessionSearchCount = text("", 12, MUTED, false);
        pcSessionSearchCount.setGravity(Gravity.CENTER);
        findBar.addView(pcSessionSearchCount, size(48, 42));
        TextView previous = text("↑", 20, BLUE, true);
        previous.setGravity(Gravity.CENTER);
        previous.setBackground(tap(this, 0x00000000, 12));
        previous.setContentDescription("Previous match");
        previous.setOnClickListener(view -> movePcSessionMatch(-1));
        findBar.addView(previous, size(36, 42));
        TextView next = text("↓", 20, BLUE, true);
        next.setGravity(Gravity.CENTER);
        next.setBackground(tap(this, 0x00000000, 12));
        next.setContentDescription("Next match");
        next.setOnClickListener(view -> movePcSessionMatch(1));
        findBar.addView(next, size(36, 42));
        LinearLayout.LayoutParams findParams = new LinearLayout.LayoutParams(-1, -2);
        findParams.topMargin = dp(7);
        page.addView(findBar, findParams);

        pcSessionScroll = new ScrollView(this);
        pcSessionScroll.setFillViewport(false);
        pcSessionScroll.setVerticalScrollBarEnabled(false);
        pcSessionMessagesContainer = column();
        pcSessionMessagesContainer.setPadding(dp(4), dp(12), dp(4), dp(16));
        pcSessionScroll.addView(pcSessionMessagesContainer, new ScrollView.LayoutParams(-1, -2));
        page.addView(pcSessionScroll, new LinearLayout.LayoutParams(-1, 0, 1));

        android.widget.HorizontalScrollView remoteAttachmentScroll = new android.widget.HorizontalScrollView(this);
        remoteAttachmentScroll.setHorizontalScrollBarEnabled(false);
        remoteAttachmentStrip = row();
        remoteAttachmentScroll.addView(remoteAttachmentStrip,
            new android.widget.HorizontalScrollView.LayoutParams(-1, -2));
        refreshRemoteAttachments();
        page.addView(remoteAttachmentScroll);

        EditText messageInput = new EditText(this);
        configureComposerInput(messageInput);
        messageInput.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEND);
        ImageView[] remoteSendRef = new ImageView[1];
        Runnable sendRemote = () -> sendRemotePcMessage(address, session, searchQuery,
            messageInput, remoteSendRef[0]);
        Runnable expandRemote = () -> showExpandedComposer(messageInput,
            this::showRemoteComposerOptions, sendRemote, remoteAttachments);
        ComposerControls controls = buildComposerRow(messageInput, this::showRemoteComposerOptions,
            expandRemote, sendRemote);
        remoteSendRef[0] = controls.send;
        controls.send.setContentDescription("Send message to PC session");
        LinearLayout.LayoutParams composerParams = new LinearLayout.LayoutParams(-1, -2);
        composerParams.topMargin = dp(7);
        page.addView(controls.row, composerParams);
        messageInput.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                sendRemote.run();
                return true;
            }
            return false;
        });

        pcSessionMessageBodies.clear();
        pcSessionMessageRows.clear();
        pcSessionMatches.clear();
        for (RemotePcMessage message : messages) addRemotePcMessage(message, session.provider);
        if (messages.isEmpty()) {
            TextView empty = text("No messages in this session", 14, MUTED, false);
            empty.setGravity(Gravity.CENTER);
            pcSessionMessagesContainer.addView(empty, new LinearLayout.LayoutParams(-1, dp(72)));
        }
        find.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                pcSessionMatchIndex = 0;
                updatePcSessionFind(value.toString(), true);
            }
            @Override public void afterTextChanged(Editable value) {}
        });
        if (searchQuery == null || searchQuery.trim().isEmpty()) {
            pcSessionScroll.post(() -> pcSessionScroll.fullScroll(View.FOCUS_DOWN));
        } else {
            updatePcSessionFind(searchQuery, true);
        }
    }

    private void sendRemotePcMessage(String address, RemotePcSession session, String searchQuery,
        EditText input, View sendButton) {
        if (voiceInput.isActiveFor(input)) voiceInput.finish(true);
        String message = input.getText().toString().trim();
        if (message.isEmpty() && remoteAttachments.isEmpty()) return;
        if (busy) {
            notice("Wait for the current task to finish.");
            return;
        }
        List<Attachment> selected = new ArrayList<>(remoteAttachments);
        if (message.isEmpty()) {
            StringBuilder prompt = new StringBuilder("Please inspect the attached file(s):");
            for (Attachment attachment : selected) prompt.append("\n- ").append(attachment.name);
            message = prompt.toString();
        }
        final String prompt = message;
        input.setEnabled(false);
        if (sendButton != null) sendButton.setEnabled(false);
        run("Sending to PC…", false, () -> {
            try {
                JSONArray files = new JSONArray();
                long totalBytes = 0;
                for (Attachment attachment : selected) {
                    long size = attachment.file.length();
                    if (!attachment.file.isFile() || size <= 0 || size > 8L * 1024 * 1024) {
                        throw new IOException("Each attached file must be under 8 MiB.");
                    }
                    totalBytes += size;
                    if (totalBytes > 12L * 1024 * 1024) {
                        throw new IOException("Attachments must total less than 12 MiB.");
                    }
                    files.put(new JSONObject().put("name", attachment.name)
                        .put("image", attachment.image)
                        .put("data", Base64.encodeToString(Files.readAllBytes(attachment.file.toPath()), Base64.NO_WRAP)));
                }
                JSONObject payload = new JSONObject().put("text", prompt).put("attachments", files);
                JSONObject started = pcSessionsPost(address + "/api/sessions/" + session.id + "/messages", payload);
                String job = started.optString("job", "");
                if (job.isEmpty()) throw new IOException("The PC did not start the request.");
                JSONObject state = null;
                for (int attempt = 0; attempt < 900; attempt++) {
                    if (stopped || Thread.currentThread().isInterrupted()) throw new IOException("Request stopped.");
                    Thread.sleep(2000);
                    state = pcSessionsRequest(address + "/api/jobs/" + job);
                    String statusValue = state.optString("status", "");
                    if ("done".equals(statusValue)) break;
                    if ("failed".equals(statusValue)) {
                        throw new IOException(state.optString("error", "The agent could not finish the request."));
                    }
                }
                if (state == null || !"done".equals(state.optString("status"))) {
                    throw new IOException("The agent is still working. Reopen the session to see its latest reply.");
                }
                JSONObject response = pcSessionsRequest(address + "/api/sessions/" + session.id);
                JSONArray rows = response.optJSONArray("messages");
                List<RemotePcMessage> messages = new ArrayList<>();
                for (int index = 0; rows != null && index < rows.length(); index++) {
                    JSONObject row = rows.optJSONObject(index);
                    if (row == null) continue;
                    String value = row.optString("text", "");
                    if (!value.isEmpty()) messages.add(new RemotePcMessage(row.optBoolean("user"), value));
                }
                RemotePcSession updated = new RemotePcSession(session.id,
                    response.optString("title", session.title), response.optString("project", session.project),
                    response.optLong("updated", System.currentTimeMillis()),
                    response.optString("provider", session.provider), "");
                return () -> {
                    clearRemoteAttachments();
                    showRemotePcSessionPage(address, updated, messages, searchQuery);
                    notice("Reply received.");
                };
            } catch (Exception error) {
                return () -> {
                    input.setEnabled(true);
                    if (sendButton != null) sendButton.setEnabled(true);
                    notice("Could not send. " + error.getMessage());
                };
            }
        });
    }

    private void showRemoteComposerOptions() {
        IosSheet sheet = new IosSheet(this, "Add to message");
        sheet.iconRow(R.drawable.ic_camera, "Camera", null, () -> {
            remoteAttachmentPicker = true;
            takePhoto();
        });
        sheet.iconRow(R.drawable.ic_photo, "Photos", null, () -> {
            remoteAttachmentPicker = true;
            selectImages();
        });
        sheet.iconRow(R.drawable.ic_files, "Files", null, () -> {
            remoteAttachmentPicker = true;
            selectFiles();
        });
        sheet.show();
    }

    private void refreshRemoteAttachments() {
        if (remoteAttachmentStrip == null) return;
        remoteAttachmentStrip.removeAllViews();
        remoteAttachmentStrip.setVisibility(remoteAttachments.isEmpty() ? View.GONE : View.VISIBLE);
        if (expandedAttachmentLabel != null) {
            expandedAttachmentLabel.setText(remoteAttachments.isEmpty()
                ? "" : remoteAttachments.size() + " attached");
        }
        for (Attachment attachment : remoteAttachments) {
            TextView chip = button((attachment.image ? "▧ " : "▤ ") + attachment.name + "  ×",
                "Remove " + attachment.name, ELEVATED, TEXT, () -> {
                    remoteAttachments.remove(attachment);
                    try { Files.deleteIfExists(attachment.file.toPath()); } catch (IOException ignored) {}
                    refreshRemoteAttachments();
                });
            chip.setSingleLine(true);
            chip.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            chip.setTextSize(12);
            chip.setMaxWidth(dp(210));
            chip.setBackground(tap(this, ELEVATED, 14));
            LinearLayout.LayoutParams params = size(-2, 36);
            params.rightMargin = dp(6);
            remoteAttachmentStrip.addView(chip, params);
        }
    }

    private void clearRemoteAttachments() {
        for (Attachment attachment : remoteAttachments) {
            try { Files.deleteIfExists(attachment.file.toPath()); } catch (IOException ignored) {}
        }
        remoteAttachments.clear();
        refreshRemoteAttachments();
    }

    private void addRemotePcMessage(RemotePcMessage message, String provider) {
        LinearLayout group = row();
        group.setGravity(message.user ? Gravity.END : Gravity.START);
        LinearLayout stack = column();
        stack.setGravity(message.user ? Gravity.END : Gravity.START);
        TextView sender = text(message.user ? "You" : provider, 12, MUTED, true);
        sender.setPadding(dp(9), 0, dp(9), dp(5));
        stack.addView(sender, new LinearLayout.LayoutParams(-2, -2));
        TextView body = text("", 16, TEXT, false);
        body.setText(ChatText.format(message.text));
        body.setTextIsSelectable(true);
        body.setLineSpacing(dp(4), 1);
        int width = getResources().getDisplayMetrics().widthPixels;
        body.setMaxWidth((int) (width * (message.user ? .79f : .89f)));
        LinearLayout bubble = column();
        bubble.setPadding(dp(13), dp(9), dp(13), dp(9));
        bubble.setBackground(panel(message.user ? BUBBLE : SURFACE, 19, 0));
        bubble.addView(body, new LinearLayout.LayoutParams(-2, -2));
        stack.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(8);
        group.addView(stack, params);
        pcSessionMessagesContainer.addView(group, new LinearLayout.LayoutParams(-1, -2));
        pcSessionMessageBodies.add(body);
        pcSessionMessageRows.add(group);
    }

    private void updatePcSessionFind(String query, boolean scrollToMatch) {
        pcSessionMatches.clear();
        String needle = query.trim().toLowerCase(java.util.Locale.ROOT);
        for (int index = 0; index < activePcMessages.size(); index++) {
            CharSequence formatted = ChatText.format(activePcMessages.get(index).text);
            SpannableStringBuilder styled = new SpannableStringBuilder(formatted);
            String visible = styled.toString().toLowerCase(java.util.Locale.ROOT);
            int cursor = 0;
            while (!needle.isEmpty()) {
                int found = visible.indexOf(needle, cursor);
                if (found < 0) break;
                styled.setSpan(new BackgroundColorSpan(0xffffcf5b), found, found + needle.length(),
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                styled.setSpan(new ForegroundColorSpan(0xff171717), found, found + needle.length(),
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                pcSessionMatches.add(new int[]{index, found});
                cursor = found + Math.max(1, needle.length());
            }
            pcSessionMessageBodies.get(index).setText(styled);
        }
        if (needle.isEmpty()) {
            pcSessionSearchCount.setText("");
        } else if (pcSessionMatches.isEmpty()) {
            pcSessionSearchCount.setText("0");
        } else {
            pcSessionMatchIndex = Math.min(pcSessionMatchIndex, pcSessionMatches.size() - 1);
            pcSessionSearchCount.setText((pcSessionMatchIndex + 1) + "/" + pcSessionMatches.size());
            if (scrollToMatch) scrollToPcSessionMatch();
        }
    }

    private void movePcSessionMatch(int step) {
        if (pcSessionMatches.isEmpty()) return;
        pcSessionMatchIndex = (pcSessionMatchIndex + step + pcSessionMatches.size()) % pcSessionMatches.size();
        pcSessionSearchCount.setText((pcSessionMatchIndex + 1) + "/" + pcSessionMatches.size());
        scrollToPcSessionMatch();
    }

    private void scrollToPcSessionMatch() {
        if (pcSessionMatches.isEmpty()) return;
        int row = pcSessionMatches.get(pcSessionMatchIndex)[0];
        pcSessionScroll.post(() -> pcSessionScroll.smoothScrollTo(0, pcSessionMessageRows.get(row).getTop()));
    }

    private JSONObject pcSessionsRequest(String address) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod("GET");
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "Pocket-Agents-Android");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(25000);
        try {
            int code = connection.getResponseCode();
            InputStream input = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (input == null) throw new IOException("PC returned HTTP " + code);
            String body;
            try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (output.size() + count > 8 * 1024 * 1024) throw new IOException("PC session response is too large.");
                    output.write(buffer, 0, count);
                }
                body = output.toString("UTF-8");
            }
            if (code < 200 || code >= 300) throw new IOException("PC returned HTTP " + code);
            return new JSONObject(body);
        } finally {
            connection.disconnect();
        }
    }

    private JSONObject pcSessionsPost(String address, JSONObject payload) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod("POST");
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        connection.setRequestProperty("User-Agent", "Pocket-Agents-Android");
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(25000);
        connection.setDoOutput(true);
        byte[] request = payload.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (request.length > 18 * 1024 * 1024) throw new IOException("Message and attachments are too large.");
        connection.setFixedLengthStreamingMode(request.length);
        try {
            try (OutputStream output = connection.getOutputStream()) {
                output.write(request);
            }
            int code = connection.getResponseCode();
            InputStream input = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (input == null) throw new IOException("PC returned HTTP " + code);
            String body;
            try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[2048];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    if (output.size() + count > 64 * 1024) throw new IOException("PC response is too large.");
                    output.write(buffer, 0, count);
                }
                body = output.toString("UTF-8");
            }
            JSONObject result = new JSONObject(body);
            if (code < 200 || code >= 300) throw new IOException(result.optString("error", "PC returned HTTP " + code));
            return result;
        } finally {
            connection.disconnect();
        }
    }

    private static final class ComposerControls {
        final LinearLayout row;
        final ImageView send;

        ComposerControls(LinearLayout row, ImageView send) {
            this.row = row;
            this.send = send;
        }
    }

    private static final class RemotePcSession {
        final String id;
        final String title;
        final String project;
        final long updated;
        final String provider;
        final String snippet;

        RemotePcSession(String id, String title, String project, long updated, String provider, String snippet) {
            this.id = id;
            this.title = title;
            this.project = project;
            this.updated = updated;
            this.provider = provider;
            this.snippet = snippet;
        }
    }

    private static final class RemotePcMessage {
        final boolean user;
        final String text;

        RemotePcMessage(boolean user, String text) {
            this.user = user;
            this.text = text;
        }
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
        query.setBackground(panel(SURFACE, 12, 0));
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
                        results.providerRow(providerIconFor(hit.agent), savedTitle,
                            hit.agent + " · " + projectTitle(new File(hit.project)) + "\n" + preview,
                            false, () -> {
                                File target = new File(hit.project);
                                if (!target.equals(project)) openProject(target);
                                setAgent(hit.agent);
                                restoreAgentHistory();
                            });
                        continue;
                    }
                    results.providerRow(R.drawable.ic_openai_provider, hit.session.label(),
                        projectTitle(new File(hit.session.cwd)) + ", " + chatDate(hit.session.updated())
                            + "\n" + preview, false, () -> {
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
        renderMenu(false);
    }

    private void showMoreMenu() {
        renderMenu(true);
    }

    private void showUpdatesPage() {
        boolean alreadyShowing = menuShowing;
        menuShowing = true;
        menuMoreShowing = false;
        menuUpdatesShowing = true;
        menuLayer.removeAllViews();
        menuLayer.setBackgroundColor(BG);
        menuLayer.setOnClickListener(view -> hideMainMenu());
        menuDrawer = column();
        menuDrawer.setBackgroundColor(BG);
        menuDrawer.setPadding(dp(14), dp(8), dp(14), dp(8));
        menuDrawer.setOnClickListener(view -> {});
        menuLayer.addView(menuDrawer, new FrameLayout.LayoutParams(-1, -1, Gravity.START));

        FrameLayout top = new FrameLayout(this);
        TextView title = text("App & updates", 20, TEXT, true);
        title.setGravity(Gravity.CENTER);
        top.addView(title, new FrameLayout.LayoutParams(-1, dp(52)));
        ImageView back = iconButton(R.drawable.ic_back, "Back to More", BG, MUTED, this::showMoreMenu);
        top.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
        menuDrawer.addView(top);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout items = column();
        menuGroup(items);
        menuRow(items, R.drawable.ic_pocket_agents, "Pocket Agents", "v" + appVersion(), this::openReleases, false);
        menuRow(items, R.drawable.ic_folder, "GitHub repository", null, this::openRepository, false);
        menuRow(items, R.drawable.ic_update, "Check for updates", null, this::checkForUpdates, false);
        scroll.addView(items);
        menuDrawer.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        menuLayer.setVisibility(View.VISIBLE);
        if (!alreadyShowing) {
            menuLayer.setAlpha(0f);
            menuLayer.setTranslationX(-dp(22));
            menuLayer.animate().alpha(1f).translationX(0).setDuration(175)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private void renderMenu(boolean more) {
        boolean alreadyShowing = menuShowing;
        menuShowing = true;
        menuMoreShowing = more;
        menuUpdatesShowing = false;
        menuLayer.removeAllViews();
        menuLayer.setBackgroundColor(BG);
        menuLayer.setOnClickListener(view -> hideMainMenu());
        menuDrawer = column();
        menuDrawer.setBackgroundColor(BG);
        menuDrawer.setPadding(dp(14), dp(8), dp(14), dp(8));
        menuDrawer.setOnClickListener(view -> {});
        FrameLayout.LayoutParams drawerParams = new FrameLayout.LayoutParams(-1, -1, Gravity.START);
        menuLayer.addView(menuDrawer, drawerParams);

        FrameLayout top = new FrameLayout(this);
        TextView title = text(more ? "More" : "Pocket Agents", 20, TEXT, true);
        title.setGravity(Gravity.CENTER);
        top.addView(title, new FrameLayout.LayoutParams(-1, dp(52)));
        if (more) {
            ImageView back = iconButton(R.drawable.ic_back, "Back to main menu", BG, MUTED, this::showMainMenu);
            top.addView(back, new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.START | Gravity.CENTER_VERTICAL));
        }
        menuDrawer.addView(top);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout items = column();
        if (!more) {
            menuGroup(items);
            menuRow(items, R.drawable.ic_history, "Chats & history", null, this::chooseHistory);
            menuRow(items, R.drawable.ic_folder, "Projects", null, this::chooseProject);
            menuRow(items, R.drawable.ic_terminal, "Terminal", null, () -> showMode(true, true));
            menuRow(items, R.drawable.ic_model, "AI & account", null, this::showProviderManager);
            menuGroup(items);
            addOpenCodeSessionsMenu(items);
            menuGroup(items);
            menuRow(items, R.drawable.ic_menu, "More", null, this::showMoreMenu, false);
        } else {
            menuGroup(items);
            menuRow(items, R.drawable.ic_theme, "Appearance", appearanceLabel(), this::showAppearancePicker);
            menuRow(items, R.drawable.ic_tool, "Tool & thinking", null, this::toggleToolActivity);
            menuRow(items, R.drawable.ic_files, "Restore project from ZIP", null, this::selectImport);
            menuRow(items, R.drawable.ic_files, "Back up project", null, this::selectExport);
            menuRow(items, R.drawable.ic_update, "App & updates", null, this::showUpdatesPage, false);
            menuRow(items, R.drawable.ic_history, "Activity log", null, this::showLog);
        }
        scroll.addView(items);
        menuDrawer.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        menuLayer.setVisibility(View.VISIBLE);
        if (!alreadyShowing) {
            menuLayer.setAlpha(0f);
            menuLayer.setTranslationX(-dp(22));
            menuLayer.animate().alpha(1f).translationX(0).setDuration(175)
                .setInterpolator(new DecelerateInterpolator()).start();
        }
    }

    private void showAppearancePicker() {
        IosSheet sheet = new IosSheet(this, "Appearance");
        sheet.row("System", "Follow device setting", "system".equals(appearanceMode),
            () -> changeAppearance("system"));
        sheet.row("Light", null, "light".equals(appearanceMode), () -> changeAppearance("light"));
        sheet.row("Dark", null, "dark".equals(appearanceMode), () -> changeAppearance("dark"));
        sheet.show();
    }

    private void showProviderManager() {
        providersShowing = true;
        providerPageName = "";
        menuMoreShowing = false;
        menuUpdatesShowing = false;
        providerStatus = null;
        mainPage.setVisibility(View.GONE);
        menuShowing = false;
        menuLayer.setVisibility(View.GONE);
        providerLayer.setVisibility(View.VISIBLE);
        LinearLayout body = buildProviderPage("AI & account", this::hideProviderManager);
        body.setPadding(0, dp(10), 0, dp(26));
        body.addView(sectionLabel("Providers"));
        body.addView(providerCard("Codex", R.drawable.ic_openai_provider));
        body.addView(providerCard("Claude Code", R.drawable.ic_claude_provider));
        body.addView(providerCard("OpenCode", R.drawable.ic_opencode_provider));
        body.addView(providerCard("Antigravity", R.drawable.ic_antigravity_provider));
        body.addView(sectionLabel("Account"));
        body.addView(accountActionCard(R.drawable.ic_usage, "Usage", () -> {
            hideProviderManager();
            showUsagePanel();
        }));
        body.addView(accountActionCard(R.drawable.ic_account, "Sign in to ChatGPT", () -> {
            hideProviderManager();
            account(true);
        }));
    }

    private LinearLayout buildProviderPage(String title, Runnable backAction) {
        providerLayer.removeAllViews();
        providerStatus = null;
        providerConnectButton = null;
        providerProgressBar = null;
        providerVersionActions.clear();
        providerVersionActionVersions.clear();
        providerVersionRows.clear();
        LinearLayout page = column();
        page.setBackgroundColor(BG);
        page.setPadding(dp(18), dp(8), dp(18), dp(12));
        FrameLayout header = new FrameLayout(this);
        TextView heading = text(title, 20, TEXT, true);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(dp(54), 0, dp(54), 0);
        header.addView(heading, new FrameLayout.LayoutParams(-1, dp(54)));
        ImageView back = iconButton(R.drawable.ic_back, "Back", BG, MUTED, backAction);
        FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(dp(48), dp(48),
            Gravity.START | Gravity.CENTER_VERTICAL);
        header.addView(back, backParams);
        page.addView(header);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body = column();
        body.setPadding(0, dp(14), 0, dp(26));
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        providerLayer.addView(page, new FrameLayout.LayoutParams(-1, -1));
        enter(page, 165);
        return body;
    }

    private TextView sectionLabel(String label) {
        TextView heading = text(label.toUpperCase(java.util.Locale.ROOT), 12, MUTED, true);
        heading.setLetterSpacing(0.08f);
        heading.setPadding(dp(6), dp(4), dp(6), dp(10));
        return heading;
    }

    private View providerCard(String provider, int icon) {
        LinearLayout card = row();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setMinimumHeight(dp(76));
        card.setBackground(tap(this, SURFACE, 18));
        ImageView mark = new ImageView(this);
        mark.setImageResource(icon);
        if (!provider.equals("Codex")) mark.setImageTintList(null);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams markParams = size(44, 44);
        markParams.rightMargin = dp(14);
        card.addView(mark, markParams);
        LinearLayout labels = column();
        labels.addView(text(providerTitle(provider), 17, TEXT, true));
        String installed = runtime.installedProviderVersion(provider);
        String state;
        int stateColor;
        if (ProviderInstallService.isRunning(provider)) {
            String line = ProviderInstallService.currentLine();
            Matcher progress = DOWNLOAD_PROGRESS.matcher(line == null ? "" : line);
            if (progress.find() && progress.group(2) != null) {
                int current = Integer.parseInt(progress.group(1));
                int total = Math.max(current, Integer.parseInt(progress.group(2)));
                state = (current * 100 / Math.max(1, total)) + "%";
            } else state = "…";
            stateColor = BLUE;
        } else {
            state = installed.isEmpty() ? "Get" : "v" + installed;
            stateColor = installed.isEmpty() ? BLUE : MUTED;
        }
        card.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        TextView badge = text(state, 11, stateColor, true);
        badge.setPadding(dp(9), dp(5), dp(9), dp(5));
        badge.setBackground(panel(ELEVATED, 12, 0));
        card.addView(badge, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(10);
        card.setOnClickListener(view -> showProviderVersions(provider));
        bodySetFocusable(card);
        card.setLayoutParams(cardParams);
        return card;
    }

    private View accountActionCard(int icon, String label, Runnable action) {
        LinearLayout card = row();
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(14), dp(10), dp(14), dp(10));
        card.setMinimumHeight(dp(64));
        card.setBackground(tap(this, SURFACE, 18));
        ImageView mark = new ImageView(this);
        mark.setImageResource(icon);
        mark.setImageTintList(ColorStateList.valueOf(BLUE));
        mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        LinearLayout.LayoutParams iconParams = size(28, 28);
        iconParams.rightMargin = dp(14);
        card.addView(mark, iconParams);
        card.addView(text(label, 16, TEXT, false), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        card.setLayoutParams(params);
        card.setOnClickListener(view -> action.run());
        bodySetFocusable(card);
        return card;
    }

    private static void bodySetFocusable(View view) {
        view.setFocusable(true);
        view.setClickable(true);
    }

    private String providerTitle(String provider) {
        return provider;
    }

    private String providerSourceUrl(String provider) {
        if (provider.equals("Codex")) return "https://packages.termux.dev/apt/termux-main/pool/main/c/codex/";
        if (provider.equals("Claude Code")) return "https://www.npmjs.com/package/@anthropic-ai/claude-code";
        if (provider.equals("Antigravity")) return "https://antigravity.google/product/antigravity-cli/";
        return "https://www.npmjs.com/package/opencode-ai";
    }

    private void showProviderVersions(String provider) {
        if (busy || terminalPane.isCodexRunning()) {
            notice(providerInstallPending ? "Download continues in notifications." : "Another task is still running — wait for it to finish.");
            return;
        }
        providersShowing = true;
        providerPageName = provider;
        mainPage.setVisibility(View.GONE);
        menuLayer.setVisibility(View.GONE);
        providerLayer.setVisibility(View.VISIBLE);
        LinearLayout body = buildProviderPage(providerTitle(provider), this::showProviderManager);
        addProviderHero(body, provider);
        TextView loading = text("Loading available versions…", 14, MUTED, false);
        loading.setGravity(Gravity.CENTER);
        loading.setPadding(0, dp(20), 0, dp(20));
        providerStatus = loading;
        body.addView(loading);
        run("Loading " + provider + " versions…", false, () -> {
            List<String> versions;
            String error = null;
            try { versions = runtime.providerVersions(provider); }
            catch (Exception failure) {
                versions = new ArrayList<>();
                error = failure.getMessage();
                String installed = runtime.installedProviderVersion(provider);
                if (!installed.isEmpty()) versions.add(installed);
            }
            List<String> results = versions;
            String message = error;
            return () -> {
                if (providersShowing && providerPageName.equals(provider)) {
                    renderProviderVersions(provider, results, message);
                }
            };
        });
    }

    private void addProviderHero(LinearLayout body, String provider) {
        int icon = provider.equals("Codex") ? R.drawable.ic_openai_provider
            : provider.equals("Claude Code") ? R.drawable.ic_claude_provider
            : provider.equals("Antigravity") ? R.drawable.ic_antigravity_provider : R.drawable.ic_opencode_provider;
        ImageView mark = new ImageView(this);
        mark.setImageResource(icon);
        mark.setImageTintList(null);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams params = size(58, 58);
        params.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(mark, params);
        TextView link = text("Package source", 13, BLUE, true);
        link.setGravity(Gravity.CENTER);
        link.setPadding(0, dp(6), 0, dp(14));
        link.setOnClickListener(view -> openProviderSource(provider));
        body.addView(link);
    }

    private void openProviderSource(String provider) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(providerSourceUrl(provider)))); }
        catch (android.content.ActivityNotFoundException error) { notice("Could not open the package source."); }
    }

    private void showProviderDownloadLog() {
        IosSheet sheet = new IosSheet(this, "Download log");
        String content = ProviderInstallService.readDownloadLog(this).trim();
        sheet.note(content.isEmpty() ? "No provider downloads yet." : content);
        sheet.show();
    }

    private void renderProviderVersions(String provider, List<String> versions, String error) {
        if (!providersShowing || !providerPageName.equals(provider)) return;
        LinearLayout body = buildProviderPage(providerTitle(provider), this::showProviderManager);
        addProviderHero(body, provider);
        String installed = runtime.installedProviderVersion(provider);
        TextView status = text(error == null
            ? (installed.isEmpty() ? "Not installed" : "Installed v" + installed)
            : "Versions unavailable", 15, installed.isEmpty() ? MUTED : BLUE, true);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(2), 0, dp(14));
        providerStatus = status;
        body.addView(status);
        ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgressTintList(ColorStateList.valueOf(BLUE));
        progress.setIndeterminateTintList(ColorStateList.valueOf(BLUE));
        progress.setVisibility(View.GONE);
        providerProgressBar = progress;
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(4));
        progressParams.leftMargin = dp(24);
        progressParams.rightMargin = dp(24);
        progressParams.bottomMargin = dp(14);
        body.addView(progress, progressParams);
        boolean canInstall = !installed.isEmpty() || !versions.isEmpty();
        String connectLabel = installed.isEmpty() ? (canInstall ? "Install latest" : "Retry") : "Sign in";
        TextView connect = button(connectLabel,
            installed.isEmpty() ? (canInstall ? "Install latest version" : "Retry loading versions") : "Sign in to " + provider,
            SURFACE, BLUE, () -> {
                if (!canInstall) showProviderVersions(provider);
                else connectProvider(provider, versions);
            });
        LinearLayout.LayoutParams connectParams = new LinearLayout.LayoutParams(-1, dp(50));
        connectParams.bottomMargin = dp(8);
        body.addView(connect, connectParams);
        providerConnectButton = connect;

        TextView downloadLog = button("Download log", "View provider download log", BG, MUTED,
            this::showProviderDownloadLog);
        LinearLayout.LayoutParams logParams = new LinearLayout.LayoutParams(-2, dp(38));
        logParams.gravity = Gravity.END;
        logParams.bottomMargin = dp(6);
        body.addView(downloadLog, logParams);

        LinearLayout versionHeader = row();
        versionHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView versionTitle = text("Versions", 20, TEXT, true);
        versionHeader.addView(versionTitle, new LinearLayout.LayoutParams(0, dp(42), 1));
        TextView refresh = button("Refresh", "Refresh provider versions", BG, BLUE,
            () -> showProviderVersions(provider));
        versionHeader.addView(refresh, size(-2, dp(42)));
        body.addView(versionHeader);
        if (error != null) {
            TextView retryNote = text("Couldn't load versions. Check your connection.", 13, MUTED, false);
            retryNote.setPadding(0, dp(10), 0, dp(4));
            body.addView(retryNote);
        }
        if (versions.isEmpty()) {
            TextView none = text("No versions found", 14, MUTED, false);
            none.setPadding(0, dp(12), 0, dp(12));
            body.addView(none);
        } else {
            for (int index = 0; index < versions.size(); index++) {
                String version = versions.get(index);
                body.addView(providerVersionRow(provider, version, index == 0, version.equals(installed)));
            }
        }
        if (!installed.isEmpty()) {
            TextView remove = button("Remove provider", "Remove downloaded provider files", BG, MUTED,
                () -> removeProvider(provider));
            LinearLayout.LayoutParams removeParams = new LinearLayout.LayoutParams(-1, dp(48));
            removeParams.topMargin = dp(14);
            body.addView(remove, removeParams);
        }
        if (ProviderInstallService.isRunning(provider)) {
            String activeVersion = ProviderInstallService.currentVersion();
            providerInstallProvider = provider;
            providerInstallVersion = activeVersion;
            providerInstallPending = true;
            beginProviderInstallUi(provider, activeVersion);
            updateProviderInstallProgress(provider, ProviderInstallService.currentLine());
        }
    }

    private View providerVersionRow(String provider, String version, boolean latest, boolean installed) {
        LinearLayout row = row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(10), dp(12), dp(10));
        row.setBackground(tap(this, SURFACE, 14));
        LinearLayout labels = column();
        labels.addView(text("v" + version, 15, TEXT, true));
        String detail = installed ? "Installed" : latest ? "Latest available" : "Available version";
        TextView description = text(detail, 12, MUTED, false);
        description.setPadding(0, dp(4), 0, 0);
        labels.addView(description);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        TextView action = text(installed ? "Current" : "Install", 13, installed ? MUTED : BLUE, true);
        action.setGravity(Gravity.CENTER);
        row.addView(action, size(64, 40));
        providerVersionActions.add(action);
        providerVersionActionVersions.add(version);
        providerVersionRows.add(row);
        if (!installed) row.setOnClickListener(view -> installProvider(provider, version));
        bodySetFocusable(row);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(6);
        row.setLayoutParams(params);
        return row;
    }

    private void connectProvider(String provider, List<String> versions) {
        if (!runtime.providerInstalled(provider)) {
            if (!versions.isEmpty()) installProvider(provider, versions.get(0));
            else showProviderVersions(provider);
            return;
        }
        if (provider.equals("Codex")) account(true);
        else {
            hideProviderManager();
            String command = provider.equals("Claude Code") ? "claude"
                : provider.equals("Antigravity") ? "agy" : "opencode auth login";
            openAgentInTerminal(command);
        }
    }

    private void hideProviderManager() {
        if (!providersShowing) return;
        providersShowing = false;
        providerPageName = "";
        providerStatus = null;
        providerConnectButton = null;
        providerProgressBar = null;
        providerVersionActions.clear();
        providerVersionActionVersions.clear();
        providerVersionRows.clear();
        providerLayer.setVisibility(View.GONE);
        providerLayer.removeAllViews();
        mainPage.setVisibility(View.VISIBLE);
    }

    private void installProvider(String provider, String version) {
        if (busy || terminalPane.isCodexRunning()) {
            notice("Another task is still running — wait for it to finish.");
            return;
        }
        if (version.equals(runtime.installedProviderVersion(provider))) {
            notice(provider + " " + version + " is already active.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            permissionProvider = provider;
            permissionVersion = version;
            requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, NOTIFICATION_PERMISSION);
            return;
        }
        startProviderInstall(provider, version);
    }

    private void startProviderInstall(String provider, String version) {
        providerInstallProvider = provider;
        providerInstallVersion = version;
        providerInstallPending = true;
        beginProviderInstallUi(provider, version);
        if (ProviderInstallService.isRunning(provider)) {
            updateProviderInstallProgress(provider, ProviderInstallService.currentLine());
            return;
        }
        Intent intent = new Intent(this, ProviderInstallService.class)
            .setAction(ProviderInstallService.ACTION_INSTALL)
            .putExtra(ProviderInstallService.EXTRA_PROVIDER, provider)
            .putExtra(ProviderInstallService.EXTRA_VERSION, version);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent);
            else startService(intent);
        } catch (RuntimeException error) {
            providerInstallPending = false;
            finishWork();
            notice("Could not start the download service.");
        }
    }

    private void beginProviderInstallUi(String provider, String version) {
        if (!busy) {
            busy = true;
            stopped = false;
            stoppable = false;
            activityPanel.setVisibility(View.VISIBLE);
            spinner.setVisibility(View.VISIBLE);
            status.setText("Installing " + provider + " " + version);
            updateSend();
        }
        providerInstallStarted(provider, version);
    }

    private void providerInstallStarted(String provider, String version) {
        if (!providersShowing || !providerPageName.equals(provider)) return;
        if (providerStatus != null) {
            providerStatus.setText("Preparing " + providerTitle(provider) + " v" + version + "…");
            providerStatus.setTextColor(BLUE);
        }
        if (providerProgressBar != null) {
            providerProgressBar.setVisibility(View.VISIBLE);
            providerProgressBar.setIndeterminate(true);
        }
        if (providerConnectButton != null) {
            providerConnectButton.setText("Downloading…");
            providerConnectButton.setEnabled(false);
            providerConnectButton.setAlpha(.55f);
        }
        for (int index = 0; index < providerVersionActions.size(); index++) {
            TextView action = providerVersionActions.get(index);
            action.setText(providerVersionActionVersions.get(index).equals(version) ? "Downloading" : "Wait");
            action.setTextColor(MUTED);
            action.setEnabled(false);
        }
        for (View row : providerVersionRows) row.setEnabled(false);
    }

    private void updateProviderInstallProgress(String provider, String line) {
        if (!providersShowing || !providerPageName.equals(provider)) return;
        if (providerStatus == null || providerProgressBar == null) return;
        Matcher progress = DOWNLOAD_PROGRESS.matcher(line);
        if (progress.find()) {
            int downloaded = Integer.parseInt(progress.group(1));
            String totalText = progress.group(2);
            if (totalText != null) {
                int total = Math.max(downloaded, Integer.parseInt(totalText));
                providerProgressBar.setIndeterminate(false);
                providerProgressBar.setMax(Math.max(total, 1));
                providerProgressBar.setProgress(downloaded);
                int percent = downloaded * 100 / Math.max(total, 1);
                providerStatus.setText(providerTitle(provider) + " " + percent + "%  "
                    + downloaded + " / " + total + " MiB");
            } else {
                providerProgressBar.setIndeterminate(true);
                providerStatus.setText(providerTitle(provider) + " downloaded " + downloaded + " MiB");
            }
        } else {
            providerProgressBar.setIndeterminate(true);
            providerStatus.setText(line);
        }
    }

    private void removeProvider(String provider) {
        if (busy || terminalPane.isCodexRunning()) {
            notice("Another task is still running — wait for it to finish.");
            return;
        }
        run("Removing " + provider + "…", false, () -> {
            runtime.removeProvider(provider, line -> onUi(() -> {
                appendLog(line + "\n");
                if (providerStatus != null) providerStatus.setText(line);
            }));
            return () -> {
                notice(provider + " was removed. Your chats and sign-in data are unchanged.");
                if (providersShowing && providerPageName.equals(provider)) showProviderVersions(provider);
                else if (providersShowing) showProviderManager();
            };
        });
    }
    private void openAgentInTerminal(String command) {
        if (providersShowing) hideProviderManager();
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

    private void openTerminalUrlInBrowser(String address) {
        Uri uri = Uri.parse(address);
        String scheme = uri.getScheme();
        if (!("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
            || uri.getHost() == null || uri.getUserInfo() != null) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri));
        } catch (android.content.ActivityNotFoundException noBrowser) {
            notice("No browser app is available.");
        } catch (RuntimeException error) {
            notice("Could not open this link.");
        }
    }

    private void openAntigravityAuthUrl(String transcript) {
        String marker = "https://accounts.google.com/o/oauth2/auth?";
        int start = transcript.lastIndexOf(marker);
        if (start < 0) return;
        StringBuilder addressText = new StringBuilder();
        int end = start;
        while (end < transcript.length() && addressText.length() <= 4096) {
            char value = transcript.charAt(end);
            if (isOAuthUrlCharacter(value)) {
                addressText.append(value);
                end++;
            } else if (Character.isWhitespace(value)) {
                while (end < transcript.length() && Character.isWhitespace(transcript.charAt(end))) end++;
                if (end >= transcript.length() || !isOAuthUrlCharacter(transcript.charAt(end))) break;
            } else break;
        }
        String address = addressText.toString();
        if (address.length() > 4096 || address.equals(lastAntigravityAuthUrl)) return;
        try {
            Uri uri = Uri.parse(address);
            if (!"accounts.google.com".equalsIgnoreCase(uri.getHost())
                || !uri.getPath().startsWith("/o/oauth2/")
                || !"https://antigravity.google/oauth-callback".equals(uri.getQueryParameter("redirect_uri"))) return;
            if (uri.getQueryParameter("response_type") == null) {
                uri = uri.buildUpon().appendQueryParameter("response_type", "code").build();
            }
            if (uri.getQueryParameter("scope") == null) {
                uri = uri.buildUpon().appendQueryParameter("scope",
                    "openid https://www.googleapis.com/auth/cloud-platform "
                        + "https://www.googleapis.com/auth/userinfo.email "
                        + "https://www.googleapis.com/auth/userinfo.profile").build();
            }
            Intent browser = new Intent(Intent.ACTION_VIEW, uri).setPackage("com.android.chrome");
            try { startActivity(browser); }
            catch (android.content.ActivityNotFoundException noChrome) {
                startActivity(new Intent(Intent.ACTION_VIEW, uri));
            }
            lastAntigravityAuthUrl = address;
        } catch (RuntimeException error) {
            notice("Could not open Google sign-in.");
        }
    }

    private static boolean isOAuthUrlCharacter(char value) {
        return (value >= 'a' && value <= 'z') || (value >= 'A' && value <= 'Z')
            || (value >= '0' && value <= '9') || ":/?&=%._~+#-".indexOf(value) >= 0;
    }

    private void hideMainMenu() {
        if (!menuShowing) return;
        menuShowing = false;
        menuMoreShowing = false;
        menuUpdatesShowing = false;
        menuLayer.animate().alpha(0f).translationX(-dp(20)).setDuration(150)
            .setInterpolator(new DecelerateInterpolator()).withEndAction(() -> {
                menuLayer.setVisibility(View.GONE);
                menuLayer.setTranslationX(0);
            }).start();
    }

    private void menuGroup(LinearLayout items) {
        TextView gap = text("", 1, MUTED, false);
        items.addView(gap, size(-1, 8));
    }

    private void menuRow(LinearLayout parent, int icon, String label, String detail, Runnable action) {
        menuRow(parent, icon, label, detail, action, true);
    }

    private void menuRow(LinearLayout parent, int icon, String label, String detail, Runnable action, boolean dismiss) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        row.setMinimumHeight(dp(48));
        row.setBackground(tap(this, 0x00000000, 14));
        ImageView mark = new ImageView(this);
        mark.setImageResource(icon);
        boolean providerLogo = icon == R.drawable.ic_openai_provider || icon == R.drawable.ic_claude_provider
            || icon == R.drawable.ic_opencode_provider || icon == R.drawable.ic_antigravity_provider;
        if (providerLogo) {
            mark.setImageTintList(null);
            mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        } else {
            mark.setImageTintList(ColorStateList.valueOf(menuIconTint(icon)));
            mark.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        }
        row.addView(mark, size(24, 24));
        TextView title = text(label, 16, TEXT, false);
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
            if (dismiss) hideMainMenu();
            action.run();
        });
        row.setFocusable(true);
    }

    private int menuIconTint(int icon) {
        return BLUE;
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
        if (pcSessionsShowing) {
            backPcSessions();
            return;
        }
        if (providersShowing) {
            if (providerPageName.isEmpty()) hideProviderManager();
            else showProviderManager();
            return;
        }
        if (menuShowing) {
            if (menuUpdatesShowing) showMoreMenu();
            else if (menuMoreShowing) showMainMenu();
            else hideMainMenu();
            return;
        }
        super.onBackPressed();
    }

    private void addOpenCodeSessionsMenu(LinearLayout items) {
        TextView heading = text("OPENCODE SESSIONS", 12, MUTED, true);
        heading.setLetterSpacing(0.08f);
        heading.setPadding(dp(12), dp(4), dp(12), dp(6));
        items.addView(heading);
        menuRow(items, R.drawable.ic_plus, "New OpenCode chat", null, this::startNewOpenCodeChat);
        if (openCodeSessions == null) return;
        List<OpenCodeSessions.Session> sessions = openCodeSessions.list();
        if (sessions.isEmpty()) {
            TextView note = text("No OpenCode sessions yet.", 13, MUTED, false);
            note.setPadding(dp(12), dp(4), dp(12), dp(8));
            items.addView(note);
            return;
        }
        String selected = preferences.getString(agentSessionKey("OpenCode"), "");
        for (OpenCodeSessions.Session item : sessions) {
            String title = item.title.isEmpty() ? "Untitled session" : item.title.replace('\n', ' ');
            String detail = chatDate(item.updated)
                + (item.messages > 0 ? " · " + item.messages + " messages" : "");
            menuSessionRow(items, title, detail, item.id.equals(selected), () -> openOpenCodeSession(item));
        }
    }

    private void menuSessionRow(LinearLayout parent, String label, String detail, boolean selected,
                                Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(7), dp(12), dp(7));
        row.setMinimumHeight(dp(48));
        row.setBackground(tap(this, 0x00000000, 14));
        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.ic_opencode_provider);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        row.addView(mark, size(24, 24));
        LinearLayout labels = column();
        labels.setPadding(dp(13), 0, 0, 0);
        TextView title = text(label, 15, TEXT, false);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(title);
        TextView hint = text((selected ? "✓  " : "") + detail, 11, selected ? BLUE : MUTED, false);
        hint.setPadding(0, dp(2), 0, 0);
        labels.addView(hint);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(2);
        parent.addView(row, params);
        row.setOnClickListener(view -> {
            hideMainMenu();
            action.run();
        });
        row.setFocusable(true);
    }

    private void startNewOpenCodeChat() {
        if (!agent.equals("OpenCode")) {
            agent = "OpenCode";
            preferences.edit().putString("agent", agent).apply();
            agentModel = preferences.getString("agent_model:" + agent, "");
            agentEffort = preferences.getString("agent_effort:" + agent, "");
        }
        newChat();
    }

    private void toggleToolActivity() {
        showToolActivity = !showToolActivity;
        preferences.edit().putBoolean("show_tool_activity", showToolActivity).apply();
        notice(showToolActivity ? "Tools and thinking are shown in chat." : "Tools and thinking are hidden.");
    }

    private void loadUsageLimits() {
        if (busy) {
            renderUsage(null, "Wait for the current task to finish before refreshing usage.");
            return;
        }
        File cwd = project;
        run("Loading usage…", true, () -> {
            JSONObject combined = new JSONObject();
            try {
                combined.put("codex", runtime.rateLimits(cwd));
            } catch (Exception error) {
                combined.put("codexError", error.getMessage() == null ? "Codex usage is unavailable." : error.getMessage());
            }
            try {
                combined.put("opencode", runtime.opencodeUsage());
            } catch (Exception error) {
                combined.put("opencodeError", error.getMessage() == null ? "OpenCode usage is unavailable." : error.getMessage());
            }
            return () -> renderUsage(combined, null);
        });
    }

    private void renderUsage(JSONObject response, String error) {
        if (usageContent == null) return;
        usageContent.removeAllViews();
        usageContent.addView(text("Usage limits", 28, TEXT, true));
        TextView caption = text("Live usage from your connected accounts", 14, MUTED, false);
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
        addUsageHeading("Codex");
        String codexError = response.optString("codexError", "");
        JSONObject codex = response.optJSONObject("codex");
        if (!codexError.isEmpty()) addUsageNote(codexError);
        else if (codex == null) addUsageNote("Codex usage is unavailable.");
        else {
            JSONObject snapshot = codex.optJSONObject("rateLimits");
            if (snapshot == null) {
                JSONObject buckets = codex.optJSONObject("rateLimitsByLimitId");
                if (buckets != null) snapshot = buckets.optJSONObject("codex");
            }
            if (snapshot == null) addUsageNote("Codex usage limits are unavailable for this account.");
            else {
                String plan = snapshot.optString("planType", "");
                if (!plan.isEmpty() && !plan.equals("null")) addUsageNote("Plan: " + plan);
                addLimitWindow("Short window", snapshot.optJSONObject("primary"));
                addLimitWindow("Long window", snapshot.optJSONObject("secondary"));
                if (snapshot.optBoolean("spendControlReached")) addUsageNote("The account\'s usage limit has been reached.");
            }
        }
        addUsageHeading("OpenCode Go");
        String opencodeError = response.optString("opencodeError", "");
        JSONObject opencode = response.optJSONObject("opencode");
        if (!opencodeError.isEmpty()) addUsageNote(opencodeError);
        else if (opencode == null) addUsageNote("OpenCode usage is unavailable.");
        else {
            JSONObject usage = opencode.optJSONObject("usage");
            if (usage == null) addUsageNote("OpenCode usage limits are unavailable for this account.");
            else {
                addUsageWindow("5-hour window", usage.optJSONObject("rolling"));
                addUsageWindow("Weekly window", usage.optJSONObject("weekly"));
                addUsageWindow("Monthly window", usage.optJSONObject("monthly"));
            }
        }
    }

    private void addUsageHeading(String title) {
        TextView heading = text(title.toUpperCase(java.util.Locale.ROOT), 12, MUTED, true);
        heading.setLetterSpacing(0.08f);
        heading.setPadding(dp(4), dp(18), dp(4), dp(6));
        usageContent.addView(heading);
    }

    private void addUsageWindow(String title, JSONObject meter) {
        if (meter == null) return;
        LinearLayout card = column();
        card.setPadding(dp(16), dp(14), dp(16), dp(15));
        card.setBackground(panel(SURFACE, 19, 0));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(10);
        usageContent.addView(card, cardParams);
        int percent = meter.optInt("percent", -1);
        boolean limited = "rate-limited".equals(meter.optString("status", ""));
        int accent = limited ? 0xFFE5484D : BLUE;
        LinearLayout labels = row();
        labels.addView(text(title, 17, TEXT, true), new LinearLayout.LayoutParams(0, -2, 1));
        labels.addView(text(percent < 0 ? "—" : percent + "%", 17, accent, true));
        card.addView(labels);
        TextView state = text(limited ? "Limit reached" : "Available", 13, limited ? accent : MUTED, false);
        state.setPadding(0, dp(5), 0, dp(10));
        card.addView(state);
        if (percent >= 0) {
            ProgressBar progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
            progress.setMax(100);
            progress.setProgress(Math.min(100, Math.max(0, percent)));
            progress.setProgressTintList(ColorStateList.valueOf(accent));
            progress.setProgressBackgroundTintList(ColorStateList.valueOf(ELEVATED));
            card.addView(progress, new LinearLayout.LayoutParams(-1, dp(6)));
        }
        String resets = meter.optString("resetsAt", "");
        if (!resets.isEmpty()) {
            String label = "Resets " + resets;
            try {
                java.time.Instant instant = java.time.Instant.parse(resets);
                label = "Resets " + java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm", java.util.Locale.ENGLISH)
                    .format(instant.atZone(java.time.ZoneId.systemDefault()));
            } catch (Exception ignored) {}
            TextView resetLabel = text(label, 13, MUTED, false);
            resetLabel.setPadding(0, dp(9), 0, 0);
            card.addView(resetLabel);
        }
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

    private String appVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception ignored) { return "unknown"; }
    }

    private void openRepository() {
        openWebPage("https://github.com/rviach/codex-pocket");
    }

    private void openReleases() {
        openWebPage("https://github.com/rviach/codex-pocket/releases");
    }

    private void openWebPage(String address) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(address))); }
        catch (Exception ignored) { notice("Could not open the GitHub page."); }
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
                        if (candidate != null && ("Pocket-Agents.apk".equals(candidate.optString("name"))
                            || "Codex-Pocket.apk".equals(candidate.optString("name")))) apk = candidate;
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
                File destination = new File(getCacheDir(), "Pocket-Agents-update.apk");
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
            notice("Allow installs for Pocket Agents, then try again.");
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
        IosSheet sheet = new IosSheet(this, "Project folders");
        sheet.note("Projects are local folders. The agent reads and edits files in the selected folder.");
        sheet.row(projectTitle(project), null, true, () -> {});
        File[] found = projects.listFiles(File::isDirectory);
        if (found != null) {
            Arrays.sort(found, Comparator.comparing(File::getName));
            for (File file : found) {
                if (!file.equals(project)) sheet.row(projectTitle(file), null, false, () -> openProject(file));
            }
        }
        sheet.row("New project", null, false, this::newProject);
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
        if (!runtime.providerInstalled("Codex")) {
            notice("Install Codex from AI providers first.");
            showProviderManager();
            return;
        }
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
                remoteAttachmentPicker = false;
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
            remoteAttachmentPicker = false;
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

    private void addAttachment(Uri uri, List<Attachment> destinationList) throws IOException {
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
        File folder = destinationList == remoteAttachments
            ? new File(getCacheDir(), "pc-session-attachments")
            : new File(project, ".codex-pocket/attachments");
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
        destinationList.add(new Attachment(name, destination, image));
        if (destinationList == remoteAttachments) refreshRemoteAttachments();
        else refreshAttachments();
    }

    private void addCameraImage(Bitmap bitmap, List<Attachment> destinationList) throws IOException {
        File folder = destinationList == remoteAttachments
            ? new File(getCacheDir(), "pc-session-attachments")
            : new File(project, ".codex-pocket/attachments");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not store photo.");
        File destination = new File(folder, System.currentTimeMillis() + "-camera.jpg");
        try (FileOutputStream out = new FileOutputStream(destination)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out);
        }
        destinationList.add(new Attachment("Photo.jpg", destination, true));
        if (destinationList == remoteAttachments) refreshRemoteAttachments();
        else refreshAttachments();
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
        IosSheet sheet = new IosSheet(this, "Restore project from ZIP");
        sheet.note("Choose a project backup. It will be added to Projects as a new folder.");
        sheet.row("Choose ZIP", null, false, this::openImportPicker);
        sheet.show();
    }

    private void openImportPicker() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE), IMPORT);
    }

    private void selectExport() {
        IosSheet sheet = new IosSheet(this, "Back up project");
        sheet.note("Save a copy of this project's files as a ZIP.");
        sheet.row("Choose where to save", null, false, this::openExportPicker);
        sheet.show();
    }

    private void openExportPicker() {
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
            .setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_TITLE, project.getName() + ".zip"), EXPORT);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == INSTALL_PERMISSION) {
            if (Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls()) {
                installUpdate();
            } else {
                notice("Allow installs for Pocket Agents to update.");
            }
            return;
        }
        if (result != RESULT_OK) {
            if (request == TAKE_PHOTO && cameraOutputUri != null) getContentResolver().delete(cameraOutputUri, null, null);
            cameraOutputUri = null;
            if (request == TAKE_PHOTO || request == ATTACH_IMAGES || request == ATTACH_FILES) remoteAttachmentPicker = false;
            return;
        }
        if (request == TAKE_PHOTO) {
            if (cameraOutputUri != null) {
                try {
                    addAttachment(cameraOutputUri, remoteAttachmentPicker ? remoteAttachments : attachments);
                } catch (IOException error) {
                    notice("Could not save the photo.");
                } finally {
                    getContentResolver().delete(cameraOutputUri, null, null);
                    cameraOutputUri = null;
                    remoteAttachmentPicker = false;
                }
                return;
            }
            if (data == null) {
                remoteAttachmentPicker = false;
                return;
            }
            Object value = data.getExtras() == null ? null : data.getExtras().get("data");
            if (value instanceof Bitmap) {
                try {
                    addCameraImage((Bitmap) value, remoteAttachmentPicker ? remoteAttachments : attachments);
                } catch (IOException error) {
                    notice("Could not save the photo.");
                } finally {
                    remoteAttachmentPicker = false;
                }
            }
            return;
        }
        if (data == null) {
            if (request == ATTACH_IMAGES || request == ATTACH_FILES) remoteAttachmentPicker = false;
            return;
        }
        if (request == ATTACH_IMAGES || request == ATTACH_FILES) {
            List<Attachment> destinationList = remoteAttachmentPicker ? remoteAttachments : attachments;
            List<Uri> selected = new ArrayList<>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                    selected.add(data.getClipData().getItemAt(i).getUri());
                }
            } else if (data.getData() != null) selected.add(data.getData());
            for (Uri uri : selected) {
                try {
                    addAttachment(uri, destinationList);
                } catch (IOException error) {
                    notice("Could not attach a selected file.");
                }
            }
            remoteAttachmentPicker = false;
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
        updateKeepAlive();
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
        updateKeepAlive();
    }

    private void updateKeepAlive() {
        boolean terminalOpen = terminalPane != null && terminalPane.isOpen();
        if (busy || terminalOpen) {
            String label = busy && status != null && status.getText() != null
                ? status.getText().toString() : "Terminal session active";
            KeepAliveService.start(this, label);
        } else {
            KeepAliveService.stop(this);
        }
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
        voiceInput.finish(true);
        pcSearchGeneration++;
        if (pcSearchRunnable != null) pcSearchHandler.removeCallbacks(pcSearchRunnable);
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
        if (border != 0 && shape instanceof IosStyle.PaletteShape) {
            ((IosStyle.PaletteShape) shape).setPaletteStroke(1, border);
        }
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
