# Roadmap

- Optional Tailscale Funnel access for PC sessions. It will need explicit authentication and remain off by default because it makes the endpoint reachable from the public internet.

## Full phone access (PocketBridge)

Goal: let the AI agent running in Pocket's proot runtime control the phone directly, without a laptop and without requiring an extra third-party app. Root is optional, not required for the base feature set.

### Phase A — no-root, works on mobile data only (Accessibility bridge in our app)

- Add an `AccessibilityService` in our own APK with:
  - UI tree dump (text, ids, bounds, clickable/enabled/focused);
  - actions: tap, long-press, swipe, scroll, set text, key events, back/home/recents/notifications;
  - `takeScreenshot()` (API 30+);
  - optional notification listener.
- Add `PocketBridge`: a local Android-side server bound to `127.0.0.1` (random port + random token stored in app files) and a proot-side CLI `pocketctl`.
- Capabilities:
  - launch apps, open URLs, send intents, share text/files;
  - read/write shared storage with `MANAGE_EXTERNAL_STORAGE` (bind `/storage/emulated/0` into proot as `/sdcard` when granted);
  - install APK through `PackageInstaller` (one system confirmation; Accessibility can confirm dialogs automatically);
  - uninstall / force-stop via the corresponding system settings UI automation;
  - clipboard, notifications, battery/network info, open relevant settings screens.
- Explicitly out of scope without shell/root: reading other apps' `/data/data`, silent `pm install`, raw `dumpsys`, arbitrary shell.
- Security: localhost only, token file `0600`, explicit one-time user permission toggles, easy kill-switch/disconnect.

### Phase B — ADB-level (UID 2000) without root, no extra app

- Embed the ADB client / pairing logic in our app (or use the `adb` binary shipped with our runtime) and connect to Android's built-in Wireless debugging:
  - in-app wizard: open Wireless debugging settings, accept pairing port + 6-digit code (or capture code via notification listener like Shizuku does);
  - store the ADB private key in app-private storage;
  - connect to `adbd` (loopback or Wi-Fi/tailnet address);
  - auto-reconnect with stored key after reboot once Wireless debugging is re-enabled.
- Expose through the same `pocketctl` bridge: `shell`, `pm install/uninstall`, `am start/force-stop`, `input`, `screencap`, `dumpsys`, `/sdcard` access.
- Limitation: Android requires a Wi-Fi connection to enable Wireless debugging; mobile data only is not enough. Workarounds:
  - any Wi-Fi network/hotspot (internet not required) for pairing;
  - test whether `adbd` stays reachable after switching back to mobile data (not guaranteed across devices/reboots);
  - USB ADB from a host once: `adb tcpip 5555`, then connect via `127.0.0.1:5555` over mobile data.
- Optional backend: detect Shizuku if installed and use it instead; Shizuku is not required.

### Phase C — optional elevated modes (not default)

- Device Owner provisioning (factory reset + QR) for silent install/permission management without root; still no raw shell or other apps' private data.
- Optional root helper via Magisk `su` when available: full shell, `/data/data`, system access; always opt-in with clear warnings.

### Build/delivery

- CI build (GitHub Actions) producing signed APK artifacts so the laptop is not needed for every build.
- In-app updater using `PackageInstaller`; download via browser or local `http://127.0.0.1` server when shared storage is not yet bound.
- Keep a stable signing key once restored; new packages use a new key only when an in-place update is impossible.

## Terminal

- Fix `LeftCompositionCancellationException` / `The coroutine scope left the composition`:
  - never catch `CancellationException` as a generic error; rethrow it in every `LaunchedEffect` and coroutine catch block;
  - clean up partially created terminal sessions with `NonCancellable` on cancellation;
  - hold terminal session/controller outside screen composition (activity/ViewModel scope) so switching screens does not create/cancel sessions accidentally.
- Keep Termux `TerminalEmulator`/`TerminalView`/`TerminalRenderer` as the terminal engine (already bundled).
- UI polish inspired by Termux/Termius:
  - OpenCode color palette and configurable colors/font (support `~/.termux/colors.properties` + `font.ttf` style overrides);
  - Termius-like touch keyboard add-on (Esc, Ctrl, Alt, Tab, arrows, Home/End/PgUp/PgDn, paste, extra row);
  - long-press drag cursor/history gesture, pinch font size, selection copy/paste;
  - URL tap, screenshot-friendly rendering, no Compose recomposition on terminal output.
- Evaluate libghostty only if Termux Canvas renderer becomes a real bottleneck; not planned now.

### Deferred terminal-engine discussion (keep Termux for now)

- Decision: keep the bundled Termux `terminal-emulator` + `TerminalView`/`TerminalRenderer` stack.
- Termius-style `libghostty-vt` + JNI + custom native renderer is technically more modern/faster on heavy output and handles Unicode/grapheme/kitty protocols better, but:
  - Termius code is proprietary — cannot copy it; only the open-source `libghostty` core can be used;
  - still requires our own JNI wrapper + native/Surface renderer + NDK/Zig build + crash/maintenance burden;
  - not worth it for Pocket's workload (text chat/agent, small terminal), where the speed difference is not noticeable.
- `xterm.js`/WebView is rejected for our native local case (extra WebView process, RAM/IME/latency issues).
- No need for dozens of themes: one OpenCode dark palette + one light (follow system), optional mono font (OpenMono / JetBrains Mono / Fira Code OFL). Ligatures are not a goal; can be revisited only with a future renderer.

## Session continuation and attachments (parity with native OpenCode Android)

### Session continuation bug

- Sending a follow-up into an existing/selected OpenCode session fails or appears not to continue.
- Suspected causes to verify/fix:
  - Compose `sendPrompt` never calls `runtime.allowProcess()` before `askAgent`; after any `/stop` or `runtime.stop()` the `cancelled` flag stays `true`, so every later `askAgent` throws "Operation stopped." Fix: reset `cancelled=false` inside `askAgent` (or call `allowProcess()` in `sendPrompt`) and keep explicit stop only for the active run.
  - Verify `opencode run --format json --session '<id>'` works with session IDs loaded from the API and the project path `/workspace`; confirm emitted `session_id` matches selected session and refresh transcript page from the API after completion.
  - Ensure selecting a session in the drawer sets the same `sessionId` used by `sendPrompt`, and that restored prefs/session IDs survive app restart.
- Test end-to-end: select old session → send prompt → new entries append to same session → refresh/reopen keeps session.

### Photos and files in the composer / session viewer

- Port legacy Java attachments (`Photos` / `Files` pickers) into Compose:
  - use `PickVisualMedia`/`PickMultipleVisualMedia` for images and `OpenMultipleDocuments` (SAF) for arbitrary files;
  - copy chosen content URIs into project/app storage (`ContentResolver.openInputStream`), preserve display name + MIME, show removable preview chips/thumbnails in composer and pending user bubble;
  - pass real files to OpenCode, not just path text:
    - preferred: OpenCode HTTP upload endpoint + `files` references like native Android client (`uploadFile` / message `files`);
    - or CLI `opencode run --file <path>` for each attachment (verify repeatable; keep paths inside `/workspace` bind).
  - parse and display user message `files`/image attachments in transcript (`OpenCodeSessions.appendMessageEntries`), with names/cards and image preview where practical;
  - handle large images/base64 memory carefully (stream/copy files, avoid holding many base64 blobs).
- Add camera capture / clipboard image paste only after basic picker support works.
- Match native OpenCode Android viewer where reasonable: attachment previews, file cards, tool details, live session updates/streaming.

## OpenCode live data and UI

- Load sessions and transcripts from OpenCode's local HTTP API (not SQLite/manual snapshots):
  - `/api/session` list;
  - `/api/session/:id/message` with `cursor` pagination and `Load earlier`;
  - live refresh/streaming for active sessions (SSE/API polling) like the official client.
- Remove external pairing-link viewer hacks; keep the official OpenCode app optional only.
- Match official transcript presentation:
  - group tool/thinking runs with activity labels (`Used N tools`, `Ran N commands`, `Read N files`, failed counts);
  - collapsible compact tool/thinking rows; Markdown assistant replies; pending/running/error states.
- No manual DB sync for the production app; test side APKs are isolated snapshots only.
- Complete multi-provider plans: pinned versions via `providers.json`, usage/accounts per provider, per-provider profiles isolated via env (`CODEX_HOME`, `CLAUDE_CONFIG_DIR`, OpenCode data dirs).

## Fallback while phone-only (no Wi-Fi / no laptop)

- Telegram relay bot running entirely in the phone runtime (sessions, new chat, streaming replies, files, allowlisted chat id).
- PocketBridge Phase A via CI-built APK (works on mobile data).
- Immediate ADB shell when any Wi-Fi/hotspot is available for ~2 minutes.
