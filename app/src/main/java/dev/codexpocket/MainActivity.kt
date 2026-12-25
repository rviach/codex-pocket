@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.codexpocket

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import com.termux.terminal.TerminalSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class Screen { Chat, Projects, Terminal, Providers, Settings }

private data class ProviderInfo(val name: String, val icon: Int, val installable: Boolean = true)

private val PROVIDERS = listOf(
    ProviderInfo("Codex", R.drawable.ic_openai_provider),
    ProviderInfo("Claude Code", R.drawable.ic_claude_provider),
    ProviderInfo("OpenCode", R.drawable.ic_opencode_provider),
    ProviderInfo("Antigravity", R.drawable.ic_antigravity_provider),
    ProviderInfo("GitHub Copilot", R.drawable.ic_githubcopilot_provider, false),
    ProviderInfo("Grok", R.drawable.ic_grok_provider, false)
)

class MainActivity : ComponentActivity() {
    private lateinit var prefs: SharedPreferences

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getPreferences(Context.MODE_PRIVATE)
        window.statusBarColor = android.graphics.Color.parseColor("#0A0C12")
        window.navigationBarColor = android.graphics.Color.parseColor("#0A0C12")
        setContent { PocketTheme { PocketApp(this, prefs) } }
    }
}

private fun dateLabel(millis: Long): String =
    SimpleDateFormat("MMM d, HH:mm", Locale.ENGLISH).format(Date(millis))

private fun prettyTool(name: String?): String {
    val key = name?.lowercase(Locale.ROOT) ?: ""
    return when (key) {
        "shell", "bash", "terminal", "execute" -> "Terminal command"
        "read", "read_file" -> "Read file"
        "write", "write_file" -> "Write file"
        "edit", "edit_file", "apply_patch", "patch" -> "Edit file"
        "grep", "search" -> "Search"
        "glob", "find", "list", "ls" -> "Find files"
        "webfetch", "web_fetch", "fetch" -> "Fetch page"
        "websearch", "web_search" -> "Web search"
        "task", "agent", "subagent" -> "Subagent"
        "todowrite", "todo_write" -> "Update todo list"
        "todoread", "todo_read" -> "Read todo list"
        "question" -> "Question"
        "" -> "Tool"
        else -> key.replace('_', ' ').replaceFirstChar { it.uppercase() }
    }
}

private fun toolSummary(input: JSONObject?, state: JSONObject?): String {
    if (input != null) {
        val command = input.optString("command", "")
        if (command.isNotEmpty()) return command
        for (key in listOf("filePath", "file_path", "path", "file", "url", "pattern", "query", "description", "prompt")) {
            val value = input.optString(key, "")
            if (value.isNotEmpty()) return value
        }
        return input.toString()
    }
    val status = state?.optString("status", "") ?: ""
    return status.ifEmpty { "Tool activity" }
}

private fun toolDetails(entry: OpenCodeSessions.Entry): String {
    val sb = StringBuilder()
    val state = entry.toolState
    val input = entry.toolInput
    sb.append(prettyTool(entry.toolName))
    state?.optString("status", "")?.takeIf { it.isNotEmpty() }?.let { sb.append("\n\nStatus: ").append(it) }
    val command = input?.optString("command", "") ?: ""
    if (command.isNotEmpty()) sb.append("\n\n").append(command)
    else if (input != null) sb.append("\n\n").append(input.toString())
    val content = state?.optJSONArray("content")
    if (content != null) {
        for (i in 0 until content.length()) {
            val text = content.optJSONObject(i)?.optString("text", "") ?: ""
            if (text.isNotEmpty()) sb.append("\n\n").append(text)
        }
    }
    val meta = state?.optJSONObject("metadata")
    if (meta != null && meta.has("exit")) sb.append("\n\nExit code: ").append(meta.optInt("exit"))
    return sb.toString()
}

@Composable
private fun PocketApp(activity: MainActivity, prefs: SharedPreferences) {
    val context = LocalContext.current
    val runtime = remember { LocalRuntime(context.applicationContext) }
    val sessionsStore = remember { OpenCodeSessions(runtime.agentHome()) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)

    val projectsRoot = remember { File(context.filesDir, "projects").apply { mkdirs() } }
    var project by remember {
        val name = prefs.getString("project", "My Project") ?: "My Project"
        mutableStateOf(File(projectsRoot, name).also { it.mkdirs() })
    }
    var screen by remember { mutableStateOf(Screen.Chat) }
    var sessions by remember { mutableStateOf<List<OpenCodeSessions.Session>>(emptyList()) }
    var sessionId by remember { mutableStateOf(prefs.getString("agent_session:OpenCode:${project.name}", "") ?: "") }
    var entries by remember { mutableStateOf<List<OpenCodeSessions.Entry>>(emptyList()) }
    var olderCursor by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableIntStateOf(100) }
    var loadingHistory by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var pendingUser by remember { mutableStateOf<String?>(null) }
    var model by remember { mutableStateOf(prefs.getString("agent_model:OpenCode", "") ?: "") }
    var showTools by remember { mutableStateOf(prefs.getBoolean("show_tool_activity", true)) }
    var scrollTick by remember { mutableIntStateOf(0) }
    var newProjectName by remember { mutableStateOf<String?>(null) }
    var terminalCommand by remember { mutableStateOf<String?>(null) }
    val openCodeInstalled = remember { mutableStateOf(runtime.providerInstalled("OpenCode")) }

    fun refreshSessions() {
        scope.launch {
            sessions = withContext(Dispatchers.IO) { sessionsStore.list() }
            openCodeInstalled.value = runtime.providerInstalled("OpenCode")
        }
    }

    fun loadSession(id: String, scrollBottom: Boolean = true) {
        sessionId = id
        if (id.isNotEmpty()) prefs.edit().putString("agent_session:OpenCode:${project.name}", id).apply()
        loadingHistory = true
        scope.launch {
            val page = withContext(Dispatchers.IO) {
                if (id.isEmpty()) OpenCodeSessions.Page(emptyList(), null) else sessionsStore.transcriptPage(id, null)
            }
            if (sessionId == id) {
                entries = page.entries
                olderCursor = page.nextCursor
                shown = page.entries.size
            }
            loadingHistory = false
            if (scrollBottom) scrollTick++
        }
    }

    fun loadEarlier() {
        val sid = sessionId
        val cursor = olderCursor ?: return
        if (sid.isEmpty() || loadingHistory) return
        loadingHistory = true
        scope.launch {
            val page = withContext(Dispatchers.IO) { sessionsStore.transcriptPage(sid, cursor) }
            if (sessionId == sid) {
                if (page.entries.isNotEmpty()) {
                    entries = page.entries + entries
                    shown = entries.size
                }
                olderCursor = page.nextCursor
            }
            loadingHistory = false
        }
    }

    fun selectProject(next: File) {
        project = next
        prefs.edit().putString("project", next.name).apply()
        val saved = prefs.getString("agent_session:OpenCode:${next.name}", "") ?: ""
        entries = emptyList()
        sessionId = saved
        if (saved.isNotEmpty()) loadSession(saved) else refreshSessions()
        screen = Screen.Chat
    }

    fun startNewChat() {
        sessionId = ""
        prefs.edit().remove("agent_session:OpenCode:${project.name}").apply()
        entries = emptyList()
        olderCursor = null
        shown = 100
        pendingUser = null
        screen = Screen.Chat
    }

    fun sendPrompt(text: String, files: List<File> = emptyList()) {
        if ((text.isBlank() && files.isEmpty()) || busy) return
        if (!runtime.providerInstalled("OpenCode")) {
            Toast.makeText(context, "Install OpenCode in AI & account first.", Toast.LENGTH_LONG).show()
            screen = Screen.Providers
            return
        }
        val prompt = text.trim().ifEmpty { if (files.isNotEmpty()) "Please inspect the attached file(s)." else "" }
        busy = true
        status = "Starting OpenCode…"
        pendingUser = prompt
        val sendSession = sessionId
        scope.launch {
            var newSession = sendSession
            var error: String? = null
            withContext(Dispatchers.IO) {
                try {
                    val exit = runtime.askAgent(
                        "OpenCode", project, sendSession, model, "", prompt, files
                    ) { line ->
                        val event = SessionHistory.parse(line)
                        if (event != null) {
                            when (event.optString("type")) {
                                "agent.session" -> event.optString("session_id").takeIf { it.isNotEmpty() }?.let { newSession = it }
                                "tool.activity" -> {
                                    val name = event.optJSONObject("item")?.optString("name") ?: "tool"
                                    mainHandler.post { status = "Running ${prettyTool(name)}…" }
                                }
                                "item.completed" -> {
                                    val itemType = event.optJSONObject("item")?.optString("type")
                                    if (itemType == "agent_message") mainHandler.post { status = "Finishing…" }
                                }
                            }
                        }
                    }
                    if (exit != 0) error = "OpenCode exited with code $exit."
                } catch (e: Exception) {
                    error = e.message ?: "OpenCode failed."
                }
            }
            val sid = newSession.ifEmpty { sendSession }
            sessionId = sid
            if (sid.isNotEmpty()) prefs.edit().putString("agent_session:OpenCode:${project.name}", sid).apply()
            val page = withContext(Dispatchers.IO) {
                if (sid.isNotEmpty()) sessionsStore.transcriptPage(sid, null) else OpenCodeSessions.Page(emptyList(), null)
            }
            entries = page.entries
            olderCursor = page.nextCursor
            shown = page.entries.size
            pendingUser = null
            busy = false
            status = ""
            scrollTick++
            refreshSessions()
            error?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
        }
    }

    fun stopPrompt() {
        runtime.stop()
        status = "Stopping…"
    }

    LaunchedEffect(busy, screen) {
        if (busy || screen == Screen.Terminal) {
            KeepAliveService.start(context, if (busy) "OpenCode is working…" else "Terminal session active")
        } else {
            KeepAliveService.stop(context)
        }
    }

    LaunchedEffect(Unit) {
        projectsRoot.mkdirs()
        refreshSessions()
        val saved = prefs.getString("agent_session:OpenCode:${project.name}", "") ?: ""
        if (saved.isNotEmpty()) loadSession(saved) else refreshSessions()
    }

    BackHandler(enabled = screen != Screen.Chat) { screen = Screen.Chat }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(326.dp).fillMaxHeight(),
                drawerContainerColor = Surface1,
                drawerContentColor = TextPrimary
            ) {
                DrawerContent(
                    context = context,
                    runtime = runtime,
                    project = project,
                    screen = screen,
                    sessions = sessions,
                    selectedSession = sessionId,
                    onNewChat = {
                        startNewChat()
                        scope.launch { drawerState.close() }
                    },
                    onSession = { item ->
                        screen = Screen.Chat
                        loadSession(item.id)
                        scope.launch { drawerState.close() }
                    },
                    onScreen = {
                        screen = it
                        if (it == Screen.Providers) openCodeInstalled.value = runtime.providerInstalled("OpenCode")
                        scope.launch { drawerState.close() }
                    },
                    onRefresh = { refreshSessions() }
                )
            }
        }
    ) {
        Box(Modifier.fillMaxSize().background(Bg).systemBarsPadding().imePadding()) {
            when (screen) {
                Screen.Chat -> ChatScreen(
                    runtime = runtime,
                    project = project,
                    sessionsStore = sessionsStore,
                    sessionId = sessionId,
                    entries = entries,
                    shown = shown,
                    hasEarlier = olderCursor != null,
                    loadingHistory = loadingHistory,
                    busy = busy,
                    status = status,
                    pendingUser = pendingUser,
                    model = model,
                    showTools = showTools,
                    scrollTick = scrollTick,
                    openCodeInstalled = openCodeInstalled.value,
                    onMenu = { refreshSessions(); scope.launch { drawerState.open() } },
                    onProject = { screen = Screen.Projects },
                    onNewChat = { startNewChat() },
                    onSend = { text, files -> sendPrompt(text, files) },
                    onStop = { stopPrompt() },
                    onLoadEarlier = { loadEarlier() },
                    onModel = { model = it; prefs.edit().putString("agent_model:OpenCode", it).apply() },
                    onInstall = { screen = Screen.Providers }
                )
                Screen.Projects -> ProjectsScreen(
                    projectsRoot = projectsRoot,
                    selected = project,
                    onMenu = { scope.launch { drawerState.open() } },
                    onSelect = { selectProject(it) },
                    onCreate = { newProjectName = it }
                )
                Screen.Terminal -> TerminalScreen(
                    runtime = runtime,
                    project = project,
                    command = terminalCommand,
                    onCommandHandled = { terminalCommand = null },
                    onMenu = { scope.launch { drawerState.open() } }
                )
                Screen.Providers -> ProvidersScreen(
                    runtime = runtime,
                    project = project,
                    context = context,
                    prefs = prefs,
                    onMenu = { scope.launch { drawerState.open() } },
                    onOpenTerminal = { command ->
                        terminalCommand = command
                        screen = Screen.Terminal
                    }
                )
                Screen.Settings -> SettingsScreen(
                    showTools = showTools,
                    version = appVersion(context),
                    onShowTools = {
                        showTools = it
                        prefs.edit().putBoolean("show_tool_activity", it).apply()
                    },
                    onMenu = { scope.launch { drawerState.open() } }
                )
            }
        }
    }
}

private fun copyAttachment(context: Context, project: File, uri: Uri): File? {
    return try {
        val dir = File(project, ".pocket/attachments").apply { mkdirs() }
        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
        var name = "file"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        }
        var safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "file" }
        if (!safe.contains('.')) {
            if (mime == "image/png") safe += ".png"
            else if (mime == "image/jpeg" || mime == "image/jpg") safe += ".jpg"
            else if (mime == "image/webp") safe += ".webp"
        }
        val output = File(dir, UUID.randomUUID().toString().take(8) + "-" + safe)
        context.contentResolver.openInputStream(uri)?.use { input ->
            output.outputStream().use { stream -> input.copyTo(stream) }
        } ?: return null
        output
    } catch (e: Exception) {
        null
    }
}

private fun appVersion(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.9.0"
} catch (e: Exception) {
    "0.9.0"
}

private data class Account(
    val id: String,
    val provider: String,
    val label: String,
    val plan: String,
    val key: String,
    val active: Boolean
)

private fun readAccounts(prefs: SharedPreferences): MutableList<Account> {
    val result = mutableListOf<Account>()
    try {
        val array = JSONArray(prefs.getString("accounts_v1", "[]") ?: "[]")
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            result.add(
                Account(
                    id = o.optString("id", UUID.randomUUID().toString()),
                    provider = o.optString("provider", "OpenCode"),
                    label = o.optString("label", "Account"),
                    plan = o.optString("plan", ""),
                    key = o.optString("key", ""),
                    active = o.optBoolean("active", false)
                )
            )
        }
    } catch (e: Exception) {
    }
    return result
}

private fun writeAccounts(prefs: SharedPreferences, accounts: List<Account>) {
    val array = JSONArray()
    accounts.forEach { a ->
        array.put(
            JSONObject()
                .put("id", a.id)
                .put("provider", a.provider)
                .put("label", a.label)
                .put("plan", a.plan)
                .put("key", a.key)
                .put("active", a.active)
        )
    }
    prefs.edit().putString("accounts_v1", array.toString()).apply()
}

private fun loadProviderManifest(context: Context): Map<String, String> {
    val result = mutableMapOf<String, String>()
    fun parse(json: String) {
        try {
            val providers = JSONObject(json).optJSONObject("providers") ?: return
            val keys = providers.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val version = providers.optJSONObject(name)?.optString("version", "")?.trim() ?: ""
                if (version.isNotEmpty()) result[name] = version
            }
        } catch (e: Exception) {
        }
    }
    try {
        context.assets.open("providers.json").bufferedReader().use { parse(it.readText()) }
    } catch (e: Exception) {
    }
    try {
        val connection = java.net.URL("https://raw.githubusercontent.com/rviach/codex-pocket/main/providers.json")
            .openConnection() as java.net.HttpURLConnection
        connection.connectTimeout = 2500
        connection.readTimeout = 2500
        connection.setRequestProperty("User-Agent", "Pocket-Agents")
        connection.setRequestProperty("Cache-Control", "no-cache")
        if (connection.responseCode == 200) {
            connection.inputStream.bufferedReader().use { parse(it.readText()) }
        }
        connection.disconnect()
    } catch (e: Exception) {
    }
    return result
}

@Composable
private fun DrawerContent(
    context: Context,
    runtime: LocalRuntime,
    project: File,
    screen: Screen,
    sessions: List<OpenCodeSessions.Session>,
    selectedSession: String,
    onNewChat: () -> Unit,
    onSession: (OpenCodeSessions.Session) -> Unit,
    onScreen: (Screen) -> Unit,
    onRefresh: () -> Unit
) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 22.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.ic_pocket_agents),
                contentDescription = null,
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Pocket Agents", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                Text("v${appVersion(context)}, local agents", color = TextMuted, fontSize = 12.sp)
            }
        }
        DividerLine(Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(8.dp))
        DrawerRow(R.drawable.ic_chat, "Chat", screen == Screen.Chat) { onScreen(Screen.Chat) }
        DrawerRow(R.drawable.ic_folder, "Projects", screen == Screen.Projects) { onScreen(Screen.Projects) }
        DrawerRow(R.drawable.ic_terminal, "Terminal", screen == Screen.Terminal) { onScreen(Screen.Terminal) }
        DrawerRow(R.drawable.ic_model, "AI & account", screen == Screen.Providers) { onScreen(Screen.Providers) }
        DrawerRow(R.drawable.ic_tool, "Settings", screen == Screen.Settings) { onScreen(Screen.Settings) }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("OpenCode sessions", Modifier.padding(0.dp).weight(1f))
            IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                Icon(painterResource(R.drawable.ic_update), contentDescription = "Refresh sessions", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
        }
        DrawerRow(R.drawable.ic_plus, "New OpenCode chat", false) { onNewChat() }
        if (sessions.isEmpty()) {
            Text(
                "No OpenCode sessions yet.",
                color = TextMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
        }
        sessions.forEach { item ->
            SessionRow(item, item.id == selectedSession) { onSession(item) }
        }
        Spacer(Modifier.height(10.dp))
        DividerLine(Modifier.padding(horizontal = 16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.ic_folder), null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(project.name, color = TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DrawerRow(icon: Int, title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(title, color = if (selected) TextPrimary else TextPrimary.copy(alpha = .92f), fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun SessionRow(item: OpenCodeSessions.Session, selected: Boolean, onClick: () -> Unit) {
    val title = item.title.ifBlank { "Untitled session" }.replace('\n', ' ')
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) AccentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.drawable.ic_opencode_provider),
            contentDescription = null,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    if (selected) append("✓  ")
                    append(dateLabel(item.updated))
                    if (item.messages > 0) append("  ${item.messages} messages")
                },
                color = if (selected) Link else TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun TopBar(title: String, onMenu: () -> Unit, trailing: (@Composable RowScope.() -> Unit)? = null) {
    Box(modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp)) {
        IconButton(onClick = onMenu, modifier = Modifier.align(Alignment.CenterStart)) {
            Icon(painterResource(R.drawable.ic_menu), contentDescription = "Open menu", tint = TextPrimary)
        }
        Text(
            title,
            color = TextPrimary,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp)
        )
        if (trailing != null) {
            Row(
                modifier = Modifier.align(Alignment.CenterEnd).height(52.dp).padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing
            )
        }
    }
}

@Composable
private fun ChatScreen(
    runtime: LocalRuntime,
    project: File,
    sessionsStore: OpenCodeSessions,
    sessionId: String,
    entries: List<OpenCodeSessions.Entry>,
    shown: Int,
    hasEarlier: Boolean,
    loadingHistory: Boolean,
    busy: Boolean,
    status: String,
    pendingUser: String?,
    model: String,
    showTools: Boolean,
    scrollTick: Int,
    openCodeInstalled: Boolean,
    onMenu: () -> Unit,
    onProject: () -> Unit,
    onNewChat: () -> Unit,
    onSend: (String, List<File>) -> Unit,
    onStop: () -> Unit,
    onLoadEarlier: () -> Unit,
    onModel: (String) -> Unit,
    onInstall: () -> Unit
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    var draft by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<File>>(emptyList()) }
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val copied = uris.mapNotNull { copyAttachment(context, project, it) }
            if (copied.isNotEmpty()) attachments = attachments + copied
            if (copied.size < uris.size) Toast.makeText(context, "Could not attach some files.", Toast.LENGTH_SHORT).show()
        }
    }
    var detail by remember { mutableStateOf<Triple<String, String, String?>?>(null) }
    var showModels by remember { mutableStateOf(false) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsLoading by remember { mutableStateOf(false) }
    var modelsError by remember { mutableStateOf<String?>(null) }
    val total = entries.size
    val start = maxOf(0, total - shown)
    val rows = remember(entries, shown, showTools) {
        buildChatRows(entries.subList(start, total), showTools)
    }

    LaunchedEffect(scrollTick, pendingUser, busy, total) {
        if (total == 0 && pendingUser == null) return@LaunchedEffect
        delay(60)
        var attempts = 0
        while (attempts < 40) {
            val count = listState.layoutInfo.totalItemsCount
            if (count > 0) {
                listState.scrollToItem(count - 1)
                break
            }
            delay(40)
            attempts++
        }
    }

    LaunchedEffect(showModels) {
        if (showModels && models.isEmpty() && !modelsLoading) {
            modelsLoading = true
            modelsError = null
            try {
                models = withContext(Dispatchers.IO) { runtime.agentModels(project) }
            } catch (e: Exception) {
                modelsError = e.message ?: "Could not load models."
            }
            modelsLoading = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 4.dp)) {
            IconButton(onClick = onMenu, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(painterResource(R.drawable.ic_menu), contentDescription = "Open menu", tint = TextPrimary)
            }
            Row(
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).clickable(onClick = onProject).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(painterResource(R.drawable.ic_opencode_provider), null, modifier = Modifier.size(20.dp), contentScale = ContentScale.Fit)
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        project.name,
                        color = TextPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 200.dp)
                    )
                    Text(
                        if (sessionId.isEmpty()) "New OpenCode chat" else if (busy) "OpenCode working" else "OpenCode ready",
                        color = if (busy) Link else TextMuted,
                        fontSize = 11.sp
                    )
                }
            }
            IconButton(onClick = onNewChat, modifier = Modifier.align(Alignment.CenterEnd)) {
                Icon(painterResource(R.drawable.ic_plus), contentDescription = "New chat", tint = TextPrimary)
            }
        }
        DividerLine()

        if (!openCodeInstalled) {
            Column(
                modifier = Modifier.fillMaxSize().padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(painterResource(R.drawable.ic_opencode_provider), null, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(18.dp))
                Text("OpenCode isn’t installed", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Install OpenCode to chat with your local sessions.", color = TextSecondary, fontSize = 14.sp)
                Spacer(Modifier.height(18.dp))
                Button(onClick = onInstall) { Text("Open AI & account") }
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp)
        ) {
            if (total == 0 && pendingUser == null) {
                item {
                    EmptyChat(onNewChat)
                }
            }
            if (hasEarlier) {
                item(key = "earlier") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        OutlinedButton(onClick = onLoadEarlier, enabled = !loadingHistory) {
                            Text(if (loadingHistory) "Loading…" else "Load earlier", color = Link)
                        }
                    }
                }
            }
            itemsIndexed(
                items = rows,
                key = { index, _ -> "row-${start + index}" }
            ) { _, row ->
                when (row) {
                    is ChatRow.Single -> EntryItem(row.entry) { title, body ->
                        detail = Triple(title, body, row.entry.toolName)
                    }
                    is ChatRow.Steps -> StepGroupCard(row.entries) { title, body, toolName ->
                        detail = Triple(title, body, toolName)
                    }
                }
            }
            if (pendingUser != null) {
                item(key = "pending_user") { UserBubble(pendingUser) }
            }
            if (busy) {
                item(key = "working") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Accent)
                        Spacer(Modifier.width(10.dp))
                        Text(status.ifBlank { "OpenCode is working…" }, color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
        }

        Composer(
            draft = draft,
            onDraft = { draft = it },
            busy = busy,
            model = model,
            attachments = attachments,
            onAttach = { attachmentPicker.launch(arrayOf("*/*")) },
            onRemoveAttachment = { file -> attachments = attachments - file },
            onModelClick = { showModels = true },
            onSend = {
                val text = draft
                if (text.isNotBlank() || attachments.isNotEmpty()) {
                    val files = attachments
                    draft = ""
                    attachments = emptyList()
                    onSend(text, files)
                }
            },
            onStop = onStop
        )
    }

    detail?.let { (title, body, _) ->
        TextDialog(title = title, body = body, onDismiss = { detail = null })
    }
    if (showModels) {
        Dialog(onDismissRequest = { showModels = false }) {
            Surface(shape = RoundedCornerShape(22.dp), color = Surface1, modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("Model", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("Opencode model for new prompts", color = TextMuted, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    if (modelsLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Accent)
                            Spacer(Modifier.width(10.dp))
                            Text("Loading models…", color = TextSecondary, fontSize = 13.sp)
                        }
                    } else if (modelsError != null) {
                        Text(modelsError!!, color = Danger, fontSize = 13.sp)
                    } else {
                        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                            ModelRow("Default model", model.isEmpty()) { onModel(""); showModels = false }
                            models.forEach { m ->
                                ModelRow(m, model == m) { onModel(m); showModels = false }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { showModels = false }, modifier = Modifier.align(Alignment.End)) {
                        Text("Close", color = Link)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (selected) AccentSoft else Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextPrimary, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (selected) Text("✓", color = Link, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EmptyChat(onNewChat: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 52.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painterResource(R.drawable.ic_pocket_agents), null, modifier = Modifier.size(72.dp))
        Spacer(Modifier.height(16.dp))
        Text("Start a conversation", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("Use your local OpenCode sessions or begin a new one.", color = TextSecondary, fontSize = 14.sp)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("OpenCode", AccentSoft, Accent)
            Pill("Local PRoot", Surface2, TextSecondary)
        }
    }
}

private sealed class ChatRow {
    data class Single(val entry: OpenCodeSessions.Entry) : ChatRow()
    data class Steps(val entries: List<OpenCodeSessions.Entry>) : ChatRow()
}

private fun buildChatRows(source: List<OpenCodeSessions.Entry>, showTools: Boolean): List<ChatRow> {
    val rows = ArrayList<ChatRow>()
    val steps = ArrayList<OpenCodeSessions.Entry>()
    fun flushSteps() {
        if (steps.isNotEmpty()) {
            rows.add(ChatRow.Steps(steps.toList()))
            steps.clear()
        }
    }
    for (entry in source) {
        val isStep = entry.kind == OpenCodeSessions.Entry.THINKING || entry.kind == OpenCodeSessions.Entry.TOOL
        if (isStep) {
            if (showTools) steps.add(entry)
        } else {
            flushSteps()
            rows.add(ChatRow.Single(entry))
        }
    }
    flushSteps()
    return rows
}

@Composable
private fun EntryItem(entry: OpenCodeSessions.Entry, onDetail: (String, String) -> Unit) {
    when (entry.kind) {
        OpenCodeSessions.Entry.USER -> UserBubble(entry.text)
        OpenCodeSessions.Entry.ASSISTANT -> AssistantBubble(entry.text)
        OpenCodeSessions.Entry.THINKING -> ThinkingCard(entry.text) { onDetail("Thinking", entry.text) }
        OpenCodeSessions.Entry.TOOL -> ToolCard(entry) { onDetail(prettyTool(entry.toolName), toolDetails(entry)) }
    }
}

private fun isFailedTool(entry: OpenCodeSessions.Entry): Boolean {
    if (entry.kind != OpenCodeSessions.Entry.TOOL) return false
    val state = entry.toolState ?: return false
    val status = state.optString("status", "").lowercase(Locale.ROOT)
    if (status != "error" && status != "failed") return false
    val error = state.optJSONObject("error")
    return error?.optString("type", "") != "aborted"
}

private fun toolGroupLabel(entries: List<OpenCodeSessions.Entry>): String {
    val tools = entries.filter { it.kind == OpenCodeSessions.Entry.TOOL }
    val thoughts = entries.count { it.kind == OpenCodeSessions.Entry.THINKING }
    if (tools.isEmpty()) {
        return if (thoughts == 1) "Thought" else "$thoughts thoughts"
    }
    val edited = LinkedHashSet<String>()
    var unnamedEdits = 0
    var commands = 0
    var reads = 0
    var searches = 0
    var pages = 0
    var subagents = 0
    val used = LinkedHashSet<String>()
    for (entry in tools) {
        val name = entry.toolName.lowercase(Locale.ROOT)
        val input = entry.toolInput
        val path = input?.optString("filePath", "")?.takeIf { it.isNotEmpty() }
            ?: input?.optString("file_path", "")?.takeIf { it.isNotEmpty() }
            ?: input?.optString("path", "")?.takeIf { it.isNotEmpty() }
            ?: ""
        when (name) {
            "edit", "write", "patch", "apply_patch", "multiedit" -> {
                val file = path.substringAfterLast('/')
                if (file.isNotEmpty()) edited.add(file) else unnamedEdits++
            }
            "shell", "bash", "terminal", "execute" -> commands++
            "read", "read_file" -> reads++
            "glob", "find", "list", "ls", "grep", "search" -> searches++
            "webfetch", "web_fetch", "fetch" -> pages++
            "subagent", "task", "agent" -> subagents++
            else -> used.add(prettyTool(entry.toolName))
        }
    }
    val parts = ArrayList<String>()
    if (edited.isNotEmpty()) {
        parts.add("Edited " + if (edited.size > 2) "${edited.size} files" else edited.joinToString(", "))
    } else if (unnamedEdits > 0) {
        parts.add("Edited $unnamedEdits ${if (unnamedEdits == 1) "file" else "files"}")
    }
    if (commands > 0) parts.add("Ran $commands ${if (commands == 1) "command" else "commands"}")
    if (used.isNotEmpty()) parts.add("Used " + used.joinToString(", "))
    val explored = ArrayList<String>()
    if (reads > 0) explored.add("$reads ${if (reads == 1) "file" else "files"}")
    if (searches > 0) explored.add("$searches ${if (searches == 1) "search" else "searches"}")
    if (pages > 0) explored.add("$pages ${if (pages == 1) "page" else "pages"}")
    if (subagents > 0) explored.add("$subagents ${if (subagents == 1) "subagent" else "subagents"}")
    if (explored.isNotEmpty()) {
        parts.add((if (reads > 0) "Read " else "Explored ") + explored.joinToString(", "))
    }
    return if (parts.isEmpty()) {
        "Used ${tools.size} ${if (tools.size == 1) "tool" else "tools"}"
    } else parts.joinToString(" · ")
}

@Composable
private fun StepGroupCard(
    entries: List<OpenCodeSessions.Entry>,
    onDetail: (String, String, String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val label = remember(entries) { toolGroupLabel(entries) }
    val failed = remember(entries) { entries.count(::isFailedTool) }
    val loneThought = entries.singleOrNull()?.takeIf { it.kind == OpenCodeSessions.Entry.THINKING }
    val detailPreview = loneThought?.text?.replace('\n', ' ')?.trim()?.take(120).orEmpty()
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (detailPreview.isNotEmpty()) {
                Text(label, color = TextSecondary, fontSize = 12.sp, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                Text(
                    detailPreview,
                    color = TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else {
                Text(
                    label,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (failed > 0) {
                    Text(" · $failed failed", color = Danger, fontSize = 12.sp, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
            }
            Text(
                if (expanded) "⌄" else "›",
                color = TextMuted,
                fontSize = 16.sp,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Surface1.copy(alpha = .55f))
                    .padding(vertical = 3.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                entries.forEach { entry ->
                    if (entry.kind == OpenCodeSessions.Entry.THINKING) {
                        CompactThinkingRow(entry.text) { onDetail("Thinking", entry.text, null) }
                    } else {
                        CompactToolRow(entry) { onDetail(prettyTool(entry.toolName), toolDetails(entry), entry.toolName) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactThinkingRow(text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("◇", color = TextMuted, fontSize = 11.sp)
        Spacer(Modifier.width(8.dp))
        Text("Thinking", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(8.dp))
        Text(
            text.replace('\n', ' ').trim(),
            color = TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(6.dp))
        Text("›", color = TextMuted, fontSize = 15.sp)
    }
}

@Composable
private fun CompactToolRow(entry: OpenCodeSessions.Entry, onClick: () -> Unit) {
    val state = entry.toolState
    val status = state?.optString("status", "") ?: ""
    val summary = toolSummary(entry.toolInput, state).replace('\n', ' ')
    val statusColor = when (status.lowercase(Locale.ROOT)) {
        "error", "failed" -> Danger
        "running" -> Link
        else -> Mint
    }
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painterResource(R.drawable.ic_tool),
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(TextMuted)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            prettyTool(entry.toolName),
            color = TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
        if (summary.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Text(
                summary,
                color = TextMuted,
                fontSize = 11.sp,
                fontFamily = Mono,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (status.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Box(
                Modifier.size(6.dp).clip(CircleShape).background(statusColor)
            )
        }
        Spacer(Modifier.width(5.dp))
        Text("›", color = TextMuted, fontSize = 15.sp)
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = UserBubbleColor,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp),
            modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Text(
                text,
                color = TextPrimary,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun AssistantBubble(text: String) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp),
        modifier = Modifier.widthIn(max = 360.dp)
    ) {
        SelectionContainer {
            MarkdownContent(text, Modifier.padding(vertical = 3.dp))
        }
    }
}

private sealed class MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock()
    data class Code(val text: String) : MarkdownBlock()
    data class Heading(val text: String, val level: Int) : MarkdownBlock()
    data class Bullet(val text: String) : MarkdownBlock()
}

private fun parseMarkdown(text: String): List<MarkdownBlock> {
    val lines = text.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = StringBuilder()
    fun flush() {
        if (paragraph.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraph.toString().trim()))
            paragraph.setLength(0)
        }
    }
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            flush()
            i++
            val code = StringBuilder()
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            if (i < lines.size) i++
            if (code.isNotEmpty()) blocks.add(MarkdownBlock.Code(code.toString()))
            continue
        }
        if (trimmed.startsWith("#")) {
            val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 3)
            val content = trimmed.drop(level).trim()
            if (content.isNotEmpty()) {
                flush()
                blocks.add(MarkdownBlock.Heading(content, level))
            }
            i++
            continue
        }
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            flush()
            blocks.add(MarkdownBlock.Bullet(trimmed.substring(2).trim()))
            i++
            continue
        }
        if (trimmed.isEmpty()) {
            flush()
            i++
            continue
        }
        if (paragraph.isNotEmpty()) paragraph.append('\n')
        paragraph.append(line)
        i++
    }
    flush()
    return blocks
}

private fun inlineMarkdown(text: String): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i) {
                        withStyle(SpanStyle(fontFamily = Mono, color = TextPrimary, background = Surface3)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append('`')
                        i++
                    }
                }
                else -> {
                    append(text[i])
                    i++
                }
            }
        }
    }
}

@Composable
private fun MarkdownContent(text: String, modifier: Modifier = Modifier) {
    val blocks = remember(text) { parseMarkdown(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Code -> {
                    Box(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1C1C1C))
                            .border(1.dp, Stroke.copy(alpha = .85f), RoundedCornerShape(12.dp))
                    ) {
                        Text(
                            block.text,
                            color = Color(0xFFDDDDDD),
                            fontFamily = Mono,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(11.dp)
                        )
                    }
                }
                is MarkdownBlock.Heading -> Text(
                    inlineMarkdown(block.text),
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = when (block.level) {
                        1 -> 18.sp
                        2 -> 16.sp
                        else -> 15.sp
                    },
                    lineHeight = 22.sp
                )
                is MarkdownBlock.Bullet -> Row(Modifier.fillMaxWidth()) {
                    Text("•", color = Accent, fontSize = 15.sp, modifier = Modifier.padding(end = 7.dp))
                    Text(inlineMarkdown(block.text), color = TextPrimary, fontSize = 15.sp, lineHeight = 22.sp)
                }
                is MarkdownBlock.Paragraph -> Text(
                    inlineMarkdown(block.text),
                    color = TextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
            }
        }
    }
}

@Composable
private fun ThinkingCard(text: String, onClick: () -> Unit) {
    Surface(
        color = Surface1,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)
    ) {
        Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("◇", color = TextMuted, fontSize = 13.sp)
                Spacer(Modifier.width(6.dp))
                Text("Thinking", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text.replace('\n', ' ').trim(),
                color = TextMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ToolCard(entry: OpenCodeSessions.Entry, onClick: () -> Unit) {
    val state = entry.toolState
    val status = state?.optString("status", "") ?: ""
    val summary = toolSummary(entry.toolInput, state).replace('\n', ' ')
    val statusColor = when (status.lowercase(Locale.ROOT)) {
        "error", "failed" -> Danger
        "running" -> Link
        else -> Mint
    }
    Surface(
        color = Surface1,
        shape = RoundedCornerShape(15.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(start = 11.dp, end = 9.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(Surface2),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painterResource(R.drawable.ic_tool),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(TextSecondary)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(prettyTool(entry.toolName), color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (status.isNotEmpty()) {
                        Spacer(Modifier.width(7.dp))
                        Text(status, color = statusColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (summary.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        summary,
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontFamily = Mono,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Text("›", color = TextMuted, fontSize = 18.sp)
        }
    }
}

@Composable
private fun Composer(
    draft: String,
    onDraft: (String) -> Unit,
    busy: Boolean,
    model: String,
    attachments: List<File>,
    onAttach: () -> Unit,
    onRemoveAttachment: (File) -> Unit,
    onModelClick: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        if (attachments.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 4.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                attachments.forEach { file ->
                    Surface(shape = RoundedCornerShape(50), color = Surface2) {
                        Row(Modifier.padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(file.name.take(30), color = TextSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 170.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("×", color = TextMuted, fontSize = 15.sp, modifier = Modifier.clip(CircleShape).clickable { onRemoveAttachment(file) }.padding(horizontal = 6.dp))
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Surface2,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onModelClick)
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("◇", color = Mint, fontSize = 12.sp)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        model.ifEmpty { "Default model" },
                        color = TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 210.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("⌄", color = TextMuted, fontSize = 11.sp)
                }
            }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Surface1,
            border = androidx.compose.foundation.BorderStroke(1.dp, Stroke.copy(alpha = .9f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                IconButton(onClick = onAttach, modifier = Modifier.size(38.dp)) {
                    Icon(
                        painterResource(R.drawable.ic_files),
                        contentDescription = "Attach photos or files",
                        tint = TextSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(Modifier.width(2.dp))
                BasicTextField(
                    value = draft,
                    onValueChange = onDraft,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp, lineHeight = 21.sp, fontFamily = InterFont),
                    cursorBrush = SolidColor(Accent),
                    maxLines = 5,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                    decorationBox = { inner ->
                        Box {
                            if (draft.isEmpty()) {
                                Text("Message OpenCode…", color = TextMuted, fontSize = 15.sp, modifier = Modifier.padding(vertical = 0.dp))
                            }
                            inner()
                        }
                    }
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (busy) Surface3 else Accent)
                        .clickable { if (busy) onStop() else if (draft.isNotBlank() || attachments.isNotEmpty()) onSend() },
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) {
                        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(Danger))
                    } else {
                        Icon(
                            painterResource(R.drawable.ic_send),
                            contentDescription = "Send",
                            tint = Bg,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TextDialog(title: String, body: String, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = Surface1, modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text(title, color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                    Text(body, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = if (title == "Thinking") FontFamily.Default else Mono)
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close", color = Link) }
                }
            }
        }
    }
}

@Composable
private fun ProjectsScreen(
    projectsRoot: File,
    selected: File,
    onMenu: () -> Unit,
    onSelect: (File) -> Unit,
    onCreate: (String) -> Unit
) {
    var refresh by remember { mutableIntStateOf(0) }
    var newName by remember { mutableStateOf("") }
    val projects = remember(refresh) {
        projectsRoot.listFiles { f -> f.isDirectory }?.sortedBy { it.name.lowercase(Locale.ROOT) } ?: emptyList()
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Projects", onMenu)
        DividerLine()
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                RoundedPanel(Modifier.fillMaxWidth(), Surface1, true, 18.dp) {
                    Text("New project", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            value = newName,
                            onValueChange = { newName = it },
                            singleLine = true,
                            textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp, fontFamily = InterFont),
                            cursorBrush = SolidColor(Accent),
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(Surface2).padding(horizontal = 12.dp, vertical = 11.dp),
                            decorationBox = { inner ->
                                Box {
                                    if (newName.isEmpty()) Text("Project name", color = TextMuted, fontSize = 14.sp)
                                    inner()
                                }
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = {
                            val name = newName.trim()
                            if (name.isNotEmpty() && !name.contains('/') && !name.contains("..")) {
                                val dir = File(projectsRoot, name)
                                if (dir.mkdirs() || dir.isDirectory) {
                                    newName = ""
                                    refresh++
                                    onSelect(dir)
                                }
                            }
                        }) { Text("Create") }
                    }
                }
            }
            items(projects, key = { it.absolutePath }) { dir ->
                val active = dir.absolutePath == selected.absolutePath
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (active) AccentSoft else Surface1,
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (active) Accent.copy(alpha = .55f) else Stroke.copy(alpha = .7f)),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { onSelect(dir) }
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_folder), null, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(dir.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            val count = dir.listFiles()?.size ?: 0
                            Text("$count items", color = TextMuted, fontSize = 12.sp)
                        }
                        if (active) Pill("Current", Accent.copy(alpha = .2f), Accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalScreen(
    runtime: LocalRuntime,
    project: File,
    command: String?,
    onCommandHandled: () -> Unit,
    onMenu: () -> Unit
) {
    val context = LocalContext.current
    var pane by remember { mutableStateOf<PocketTerminal?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val callbacks = remember {
        object : PocketTerminal.Callbacks {
            override fun launchMenu() {}
            override fun startShell() {}
            override fun openTerminalUrl(url: String) {
                try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) {}
            }
            override fun onCodexStart() {}
            override fun onCodexEnd() {}
            override fun onAgentStart() {}
            override fun onAgentEnd() {}
            override fun onTerminalStateChanged() {}
            override fun onTerminalText(transcript: String) {}
            override fun onTerminalError(description: String) { error = description }
        }
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Terminal", onMenu)
        DividerLine()
        error?.let { Text(it, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(12.dp)) }
        Box(Modifier.fillMaxSize().background(Color(0xFF0D0F14))) {
            AndroidView(
                factory = { ctx -> PocketTerminal(ctx, callbacks).also { pane = it } },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
    LaunchedEffect(pane) {
        val p = pane ?: return@LaunchedEffect
        var created: TerminalSession? = null
        try {
            created = withContext(Dispatchers.IO) { runtime.terminal(project, p) }
            withContext(Dispatchers.Main.immediate) {
                if (!p.isOpen) {
                    p.attach(created!!)
                    created = null
                    p.keyboard()
                    if (!command.isNullOrBlank()) {
                        p.runLine(command)
                        onCommandHandled()
                    }
                }
            }
        } catch (e: CancellationException) {
            created?.let { session ->
                withContext(NonCancellable) {
                    runCatching { session.finishIfRunning() }
                }
            }
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Could not start terminal."
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            pane?.dispose()
        }
    }
}

@Composable
private fun ProvidersScreen(
    runtime: LocalRuntime,
    project: File,
    context: Context,
    prefs: SharedPreferences,
    onMenu: () -> Unit,
    onOpenTerminal: (String?) -> Unit
) {
    var refresh by remember { mutableIntStateOf(0) }
    var installed by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selected by remember { mutableStateOf<String?>(null) }
    var versions by remember { mutableStateOf<List<String>>(emptyList()) }
    var versionsLoading by remember { mutableStateOf(false) }
    var versionsError by remember { mutableStateOf<String?>(null) }
    var installingProvider by remember { mutableStateOf<String?>(null) }
    var installLine by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<String?>(null) }
    var manifest by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var manifestLoaded by remember { mutableStateOf(false) }
    var accounts by remember { mutableStateOf<List<Account>>(readAccounts(prefs)) }
    var showAddAccount by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<Account?>(null) }
    var showDownloadLog by remember { mutableStateOf(false) }
    val openCodeStore = remember { OpenCodeSessions(runtime.agentHome()) }
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    LaunchedEffect(refresh) {
        val loaded = withContext(Dispatchers.IO) {
            val installedNow = PROVIDERS.filter { it.installable }
                .associate { it.name to runtime.installedProviderVersion(it.name) }
            Pair(installedNow, loadProviderManifest(context))
        }
        installed = loaded.first
        manifest = loaded.second
        manifestLoaded = true
    }
    LaunchedEffect(Unit) {
        if (accounts.none { it.provider == "OpenCode" }) {
            val credentials = withContext(Dispatchers.IO) { openCodeStore.credentials() }
            if (credentials.isNotEmpty()) {
                val seeded = credentials.mapIndexed { index, credential ->
                    Account(
                        id = UUID.randomUUID().toString(),
                        provider = "OpenCode",
                        label = credential.label.ifBlank { "OpenCode ${index + 1}" },
                        plan = "",
                        key = credential.key,
                        active = credential.active == 1
                    )
                }.toMutableList()
                if (seeded.none { it.active }) seeded[0] = seeded[0].copy(active = true)
                accounts = seeded
                writeAccounts(prefs, seeded)
            }
        }
    }
    LaunchedEffect(selected, refresh, manifestLoaded) {
        val p = selected ?: return@LaunchedEffect
        val info = PROVIDERS.firstOrNull { it.name == p }
        if (info == null || !info.installable) {
            versions = emptyList()
            versionsLoading = false
            versionsError = null
            return@LaunchedEffect
        }
        val pinned = manifest[p]
        if (!pinned.isNullOrBlank()) {
            versions = listOf(pinned)
            versionsLoading = false
            versionsError = null
            return@LaunchedEffect
        }
        if (!manifestLoaded) return@LaunchedEffect
        versionsLoading = true
        versionsError = null
        try {
            versions = withContext(Dispatchers.IO) { runtime.providerVersions(p).take(1) }
        } catch (e: Exception) {
            versions = emptyList()
            versionsError = e.message ?: "Could not load versions."
        }
        versionsLoading = false
    }
    LaunchedEffect(installingProvider) {
        val p = installingProvider ?: return@LaunchedEffect
        var seenRunning = false
        var ticks = 0
        while (ticks < 1800) {
            delay(300)
            ticks++
            val line = ProviderInstallService.currentLine()
            if (line.isNotEmpty()) installLine = line
            val running = ProviderInstallService.isRunning(p)
            if (running) seenRunning = true
            if (seenRunning && !running) break
            if (!seenRunning && ticks >= 8) break
        }
        installLine = ""
        installingProvider = null
        refresh++
    }

    BackHandler(enabled = selected != null) { selected = null }

    if (selected == null) {
        Column(Modifier.fillMaxSize()) {
            TopBar("AI & account", onMenu, trailing = {
                IconButton(onClick = { refresh++ }) {
                    Icon(
                        painterResource(R.drawable.ic_refresh_clean),
                        contentDescription = "Refresh",
                        tint = TextSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }
            })
            DividerLine()
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp)) {
                PROVIDERS.forEach { info ->
                    val name = info.name
                    val icon = info.icon
                    val version = if (info.installable) installed[name] ?: "" else ""
                    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Surface1,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable {
                                selected = name
                            }
                        ) {
                            Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Surface2),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painterResource(icon), null,
                                        modifier = Modifier.size(30.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Text(name, color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                if (version.isNotEmpty()) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(Mint))
                                    Spacer(Modifier.width(10.dp))
                                }
                                Text("›", color = TextMuted, fontSize = 20.sp)
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val provider = selected!!
    val providerInfo = PROVIDERS.first { it.name == provider }
    val icon = providerInfo.icon
    val installedVersion = if (providerInfo.installable) installed[provider] ?: "" else ""
    if (!providerInfo.installable) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(provider, onBack = { selected = null })
            DividerLine()
            Column(
                Modifier.fillMaxSize().padding(horizontal = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(52.dp))
                Box(Modifier.size(92.dp).clip(RoundedCornerShape(26.dp)).background(Surface1), contentAlignment = Alignment.Center) {
                    Image(painterResource(icon), null, modifier = Modifier.size(54.dp), contentScale = ContentScale.Fit)
                }
                Spacer(Modifier.height(18.dp))
                Text(provider, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text("Coming soon", color = TextMuted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    "CLI install, sign-in and usage for ${provider} are not wired yet.",
                    color = TextMuted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(provider, onBack = { selected = null }, trailing = {
            IconButton(onClick = { refresh++ }) {
                Icon(
                    painterResource(R.drawable.ic_refresh_clean),
                    contentDescription = "Refresh",
                    tint = TextSecondary,
                    modifier = Modifier.size(21.dp)
                )
            }
        })
        DividerLine()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 14.dp)) {
            Image(
                painterResource(icon), null,
                modifier = Modifier.size(62.dp).align(Alignment.CenterHorizontally),
                contentScale = ContentScale.Fit
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (installedVersion.isEmpty()) "Not installed" else "Installed $installedVersion",
                color = if (installedVersion.isEmpty()) TextMuted else Mint,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(Modifier.height(14.dp))

            val latestVersion = versions.firstOrNull()
            val needsInstall = installedVersion.isEmpty()
            val needsUpdate = installedVersion.isNotEmpty() && latestVersion != null && latestVersion != installedVersion
            val busyAction = installingProvider != null || removing != null
            val primaryText = when {
                versionsLoading -> "Checking latest…"
                versionsError != null -> "Retry"
                needsInstall -> "Install latest"
                needsUpdate -> "Update latest"
                else -> "Sign in"
            }
            if (installingProvider == provider) {
                val match = Regex("Downloaded (\\d+) MiB(?: of (\\d+) MiB)?").find(installLine)
                val current = match?.groupValues?.get(1)?.toIntOrNull()
                val total = match?.groupValues?.get(2)?.toIntOrNull()
                Text(
                    installLine.ifBlank { "Installing…" },
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(8.dp))
                if (current != null && total != null && total > 0) {
                    LinearProgressIndicator(
                        progress = { (current.toFloat() / total).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                        color = Link,
                        trackColor = Surface3
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                        color = Link,
                        trackColor = Surface3
                    )
                }
            } else {
                Button(
                    onClick = {
                        when {
                            versionsError != null -> refresh++
                            versionsLoading || busyAction -> {}
                            needsInstall || needsUpdate -> latestVersion?.let {
                                launchProviderInstall(context, provider, it)
                                installingProvider = provider
                                installLine = "Preparing download…"
                            }
                            else -> onOpenTerminal(signInCommand(provider))
                        }
                    },
                    enabled = !busyAction && !versionsLoading,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Accent,
                        contentColor = Bg,
                        disabledContainerColor = Surface2,
                        disabledContentColor = TextMuted
                    )
                ) {
                    Text(primaryText, fontWeight = FontWeight.SemiBold)
                }
                if (versionsError != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        versionsError!!,
                        color = Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
                if (installedVersion.isNotEmpty() && needsUpdate && !busyAction) {
                    TextButton(
                        onClick = { onOpenTerminal(signInCommand(provider)) },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Sign in", color = Link, fontSize = 13.sp)
                    }
                }
            }
            if (removing == provider) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Removing provider files…",
                    color = TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
            val activeOpenCodeAccount = accounts.firstOrNull { it.provider == "OpenCode" && it.active }
                ?: accounts.firstOrNull { it.provider == "OpenCode" }
            if (provider == "OpenCode" && installedVersion.isNotEmpty()) {
                Spacer(Modifier.height(22.dp))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Accounts", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { editingAccount = null; showAddAccount = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text("+ Add", color = Link, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                val openCodeAccounts = accounts.filter { it.provider == "OpenCode" }
                openCodeAccounts.forEach { acc ->
                    val active = acc.id == activeOpenCodeAccount?.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Surface2 else Color.Transparent)
                            .clickable {
                                val updated = accounts.map {
                                    if (it.provider == "OpenCode") it.copy(active = it.id == acc.id) else it
                                }
                                accounts = updated
                                writeAccounts(prefs, updated)
                                if (acc.key.isNotBlank()) openCodeStore.activateCredential(acc.key, acc.label)
                                refresh++
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(acc.label, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(
                                acc.plan.ifBlank { "No plan" },
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        TextButton(
                            onClick = { editingAccount = acc; showAddAccount = true },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Text("Edit", color = TextMuted, fontSize = 12.sp)
                        }
                        if (active) Text("✓", color = Link, fontWeight = FontWeight.Bold)
                    }
                }
            }
            TextButton(
                onClick = { showDownloadLog = true },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Download log", color = TextMuted, fontSize = 12.sp)
            }
            if (installedVersion.isNotEmpty() && (provider == "Codex" || provider == "OpenCode")) {
                Spacer(Modifier.height(22.dp))
                Text("Usage", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 2.dp))
                Spacer(Modifier.height(4.dp))
                UsageSection(
                    runtime, project, provider, refresh,
                    opencodeKey = if (provider == "OpenCode") activeOpenCodeAccount?.key else null,
                    onOpenCodePlan = { detected ->
                        val current = activeOpenCodeAccount
                        if (current != null && current.plan.isBlank()) {
                            val updated = accounts.map {
                                if (it.id == current.id && it.plan.isBlank()) it.copy(plan = detected) else it
                            }
                            accounts = updated
                            writeAccounts(prefs, updated)
                        }
                    }
                )
            }
            if (installedVersion.isNotEmpty() && installingProvider == null) {
                Spacer(Modifier.height(18.dp))
                TextButton(
                    onClick = {
                        removing = provider
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { runtime.removeProvider(provider) { line -> mainHandler.post { } } }
                            } catch (e: Exception) {
                                mainHandler.post { }
                            }
                            removing = null
                            refresh++
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) { Text("Remove provider", color = Danger, fontSize = 12.sp) }
            }
        }
    }
    if (showAddAccount) {
        AccountDialog(
            initial = editingAccount,
            onDismiss = { showAddAccount = false; editingAccount = null },
            onSave = { label, plan, key ->
                val editing = editingAccount
                if (editing != null) {
                    val updated = accounts.map {
                        if (it.id == editing.id) it.copy(label = label, plan = plan, key = key) else it
                    }
                    accounts = updated
                    writeAccounts(prefs, updated)
                    val changed = updated.firstOrNull { it.id == editing.id }
                    if (changed != null && changed.active && changed.key.isNotBlank()) {
                        openCodeStore.activateCredential(changed.key, changed.label)
                    }
                } else {
                    val makeActive = accounts.none { it.provider == "OpenCode" && it.active }
                    val created = Account(
                        id = UUID.randomUUID().toString(),
                        provider = "OpenCode",
                        label = label.ifBlank { "OpenCode account" },
                        plan = plan,
                        key = key,
                        active = makeActive
                    )
                    val updated = (if (makeActive) accounts.map {
                        if (it.provider == "OpenCode") it.copy(active = false) else it
                    } else accounts) + created
                    accounts = updated
                    writeAccounts(prefs, updated)
                    if (created.active && created.key.isNotBlank()) {
                        openCodeStore.activateCredential(created.key, created.label)
                    }
                }
                showAddAccount = false
                editingAccount = null
                refresh++
            }
        )
    }
    if (showDownloadLog) {
        DownloadLogDialog(
            context = context,
            onDismiss = { showDownloadLog = false }
        )
    }
}

@Composable
private fun DownloadLogDialog(context: Context, onDismiss: () -> Unit) {
    val log = remember { ProviderInstallService.readDownloadLog(context).trim() }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = Surface1, modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text("Download log", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        log.ifEmpty { "No provider downloads yet." },
                        color = TextSecondary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        fontFamily = Mono
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close", color = Link) }
                }
            }
        }
    }
}

@Composable
private fun AccountDialog(
    initial: Account?,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit
) {
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var plan by remember { mutableStateOf(initial?.plan ?: "") }
    var key by remember { mutableStateOf(initial?.key ?: "") }
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(22.dp), color = Surface1, modifier = Modifier.fillMaxWidth().padding(18.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text(if (initial == null) "Add account" else "Edit account", color = TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(12.dp))
                AccountField(label, { label = it }, "Account name")
                Spacer(Modifier.height(8.dp))
                AccountField(plan, { plan = it }, "Plan / tariff (optional)")
                Spacer(Modifier.height(8.dp))
                AccountField(key, { key = it }, "API key for usage (optional)")
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = { onSave(label.trim(), plan.trim(), key.trim()) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Bg)
                    ) { Text("Save", fontWeight = FontWeight.SemiBold) }
                }
            }
        }
    }
}

@Composable
private fun AccountField(value: String, onValue: (String) -> Unit, placeholder: String) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        singleLine = true,
        textStyle = TextStyle(color = TextPrimary, fontSize = 14.sp, fontFamily = InterFont),
        cursorBrush = SolidColor(Link),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface2).padding(horizontal = 12.dp, vertical = 11.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, color = TextMuted, fontSize = 14.sp)
                inner()
            }
        }
    )
}

private fun launchProviderInstall(context: Context, provider: String, version: String) {
    val intent = Intent(context, ProviderInstallService::class.java)
        .setAction(ProviderInstallService.ACTION_INSTALL)
        .putExtra(ProviderInstallService.EXTRA_PROVIDER, provider)
        .putExtra(ProviderInstallService.EXTRA_VERSION, version)
    if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
}

private fun signInCommand(provider: String): String = when (provider) {
    "Codex" -> "codex login --device-auth"
    "Claude Code" -> "claude"
    "Antigravity" -> "agy"
    else -> "opencode auth login"
}

@Composable
private fun UsageSection(
    runtime: LocalRuntime,
    project: File,
    provider: String,
    refreshKey: Int,
    opencodeKey: String? = null,
    onOpenCodePlan: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var loading by remember(provider) { mutableStateOf(true) }
    var codex by remember(provider) { mutableStateOf<JSONObject?>(null) }
    var codexError by remember(provider) { mutableStateOf<String?>(null) }
    var opencode by remember(provider) { mutableStateOf<JSONObject?>(null) }
    var opencodeError by remember(provider) { mutableStateOf<String?>(null) }

    LaunchedEffect(provider, refreshKey, opencodeKey) {
        loading = true
        if (provider == "Codex") {
            codexError = null
            codex = withContext(Dispatchers.IO) {
                try { runtime.rateLimits(project) } catch (e: Exception) { codexError = e.message ?: "Codex usage is unavailable."; null }
            }
        } else {
            opencodeError = null
            opencode = withContext(Dispatchers.IO) {
                try { runtime.opencodeUsage(opencodeKey ?: "") } catch (e: Exception) { opencodeError = e.message ?: "OpenCode usage is unavailable."; null }
            }
            if (opencode?.optJSONObject("usage") != null) onOpenCodePlan("OpenCode Go")
        }
        loading = false
    }

    Column(modifier.fillMaxWidth()) {
        if (loading) {
            Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp, color = Link)
                Spacer(Modifier.width(9.dp))
                Text("Loading usage…", color = TextSecondary, fontSize = 12.sp)
            }
        } else if (provider == "Codex") {
            val cErr = codexError
            if (cErr != null) {
                NoteCard(cErr)
            } else {
                var snapshot = codex?.optJSONObject("rateLimits")
                if (snapshot == null) snapshot = codex?.optJSONObject("rateLimitsByLimitId")?.optJSONObject("codex")
                if (snapshot == null) NoteCard("Codex usage limits are unavailable for this account.")
                else {
                    val plan = snapshot.optString("planType", "")
                    if (plan.isNotEmpty() && plan != "null") NoteCard("Plan: $plan")
                    UsageWindowCard("Short window", snapshot.optJSONObject("primary"))
                    UsageWindowCard("Long window", snapshot.optJSONObject("secondary"))
                    if (snapshot.optBoolean("spendControlReached")) NoteCard("The account's usage limit has been reached.")
                }
            }
        } else {
            val oErr = opencodeError
            if (oErr != null) {
                NoteCard(oErr)
            } else {
                val usage = opencode?.optJSONObject("usage")
                if (usage == null) NoteCard("OpenCode usage limits are unavailable for this account.")
                else {
                    OpenCodeMeterCard("5-hour window", usage.optJSONObject("rolling"))
                    OpenCodeMeterCard("Weekly window", usage.optJSONObject("weekly"))
                    OpenCodeMeterCard("Monthly window", usage.optJSONObject("monthly"))
                }
            }
        }
    }
}

@Composable
private fun NoteCard(message: String) {
    RoundedPanel(Modifier.fillMaxWidth().padding(vertical = 4.dp), Surface1, false, 14.dp) {
        Text(message, color = TextSecondary, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun UsageWindowCard(title: String, window: JSONObject?) {
    if (window == null) return
    val minutes = window.optInt("windowDurationMins", 0)
    val period = when {
        minutes >= 1440 -> "${minutes / 1440} day window"
        minutes >= 60 -> "${minutes / 60} hour window"
        else -> "$minutes minute window"
    }
    val used = window.optInt("usedPercent", -1)
    RoundedPanel(Modifier.fillMaxWidth().padding(top = 8.dp), Surface1, false, 17.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (used < 0) "—" else "$used%", color = Link, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        Text(period, color = TextMuted, fontSize = 12.sp)
        Spacer(Modifier.height(9.dp))
        if (used >= 0) {
            LinearProgressIndicator(
                progress = { used / 100f },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(5.dp)),
                color = Link,
                trackColor = Surface3
            )
        }
        val reset = window.optLong("resetsAt", 0)
        if (reset > 0) {
            Spacer(Modifier.height(8.dp))
            Text("Resets " + SimpleDateFormat("MMM d, HH:mm", Locale.ENGLISH).format(Date(reset * 1000L)), color = TextMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun OpenCodeMeterCard(title: String, meter: JSONObject?) {
    if (meter == null) return
    val percent = meter.optInt("percent", -1)
    val limited = meter.optString("status", "") == "rate-limited"
    val accent = if (limited) Danger else Link
    RoundedPanel(Modifier.fillMaxWidth().padding(top = 8.dp), Surface1, false, 17.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (percent < 0) "—" else "$percent%", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        if (limited) {
            Spacer(Modifier.height(3.dp))
            Text("Limit reached", color = accent, fontSize = 12.sp)
        }
        Spacer(Modifier.height(9.dp))
        if (percent >= 0) {
            LinearProgressIndicator(
                progress = { percent.coerceIn(0, 100) / 100f },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(5.dp)),
                color = accent,
                trackColor = Surface3
            )
        }
        val resets = meter.optString("resetsAt", "")
        if (resets.isNotEmpty()) {
            val label = try {
                val instant = java.time.Instant.parse(resets)
                val fmt = java.time.format.DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)
                "Resets " + fmt.format(instant.atZone(java.time.ZoneId.systemDefault()))
            } catch (e: Exception) {
                "Resets $resets"
            }
            Spacer(Modifier.height(8.dp))
            Text(label, color = TextMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun SettingsScreen(
    showTools: Boolean,
    version: String,
    onShowTools: (Boolean) -> Unit,
    onMenu: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", onMenu)
        DividerLine()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp)) {
            SectionLabel("CHAT", Modifier.padding(0.dp, 0.dp, 0.dp, 8.dp))
            RoundedPanel(Modifier.fillMaxWidth(), Surface1, true, 20.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Tool & thinking activity", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Show OpenCode tool cards and reasoning in chat", color = TextMuted, fontSize = 12.sp)
                    }
                    Switch(
                        checked = showTools,
                        onCheckedChange = onShowTools,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Bg,
                            checkedTrackColor = Link,
                            uncheckedThumbColor = TextMuted,
                            uncheckedTrackColor = Surface3,
                            uncheckedBorderColor = Stroke
                        )
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            SectionLabel("ABOUT", Modifier.padding(0.dp, 4.dp, 0.dp, 8.dp))
            RoundedPanel(Modifier.fillMaxWidth(), Surface1, true, 20.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.ic_pocket_agents), null, modifier = Modifier.size(38.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Pocket Agents", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Version $version, Kotlin + Jetpack Compose", color = TextMuted, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Local OpenCode runtime on Android with PRoot, session browser, usage limits and background keep-alive.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        }
    }
}
