# Pocket Agents

An experimental ARM64 Android app with local projects, chats, and optional AI
provider CLIs. Projects and commands run on the phone. ChatGPT sign-in and model
requests require internet access.

- Swipe right across the chat or terminal to open the main menu; swipe left to close it. Provider pages use a right swipe to go back. The system Back button follows the same navigation.
- **Chats** lists saved conversations, with search in the current chat or across saved Codex and agent chats. **Projects** switches between local folders; **New project** creates a blank folder.
- **PC sessions** lists Codex and Claude Code chats, searches across sessions and within a chat, and can continue a session from the phone. On the PC, run `python3 scripts/pc-sessions-server.py` and `tailscale serve --bg 8765`. In Pocket Agents, open **Chats → PC sessions** and enter the HTTPS Serve address shown by Tailscale, such as `https://pc-name.tailnet.ts.net`. Keep Tailscale and the Python server running on both devices.
- **Import project ZIP** adds a project folder from an archive. **Save project ZIP** makes a backup of the current folder.
- Chat, Terminal, Usage limits, and the update checker are in the main menu.
- **AI providers** manages Codex, Claude Code, and OpenCode separately. The APK
  includes only the small shared runtime; provider files download on demand.
  Choose a provider to browse available versions, install or update one, open it
  in Terminal, or remove its runtime files. Codex downloads its verified Termux
  ARM64 package; Claude Code and OpenCode install from npm into a shared Alpine
  runtime. Sign in from Terminal, then select the provider under **+ → Model &
  effort** to use it in Chat. Provider updates and removal preserve chat history
  and sign-in files.
- Use **+** in the composer to choose a model and reasoning effort, take or select photos,
  or browse files. Tap the microphone to dictate; recognized words appear in the prompt
  as you speak. The expanded prompt editor appears after a longer prompt is entered.
- **Terminal** opens a local Bash session in a PTY. Use the keyboard or the extra
  keys to work with interactive programs. The **Codex** button can open the current
  conversation in the CLI, including the explicit **Open with --yolo** option.
  You can also type `codex --yolo` to start an interactive CLI session yourself.
- The side menu includes ZIP import and export, sign-in, the activity log,
  and a toggle for showing or hiding tool activity in chat.
- The composer can attach photos and files, open a full-screen photo preview,
  and expand into a larger editor for long prompts. Usage limits are available
  from the header menu.
- The update checker reads public GitHub releases, verifies the APK SHA-256,
  and starts Android's normal install confirmation. Allow installs for Pocket
  Agents in Android settings when asked. The permission screen returns to the
  installer automatically after permission is granted.

Install updates over the previous version to keep the existing app data and sessions.
Terminal programs run with the app's Android permissions.

## First Agent on the phone

The **First Agent** icon opens first-agent running on this phone, with no PC or server: Node.js for Android runs
first-agent's server on `127.0.0.1:3001`, which serves the same web UI the laptop and Azure use, and starts Codex and
Claude Code installed under **AI providers**. A foreground service with a wake lock keeps it running when the screen
is off and restarts it if it exits; the notification has **Stop**. Only the model providers need internet. Codex
chats made in Pocket Agents appear in first-agent's Sessions, and projects are the same `projects` folders.
The server log is `files/phone-host/server.log`.

## Build

Use Android SDK Platform 35 and Build Tools 35.0.0, Java 17 or newer,
Python 3.11 or newer, curl, dpkg-deb, and zip. The script reads
`ANDROID_HOME` or `ANDROID_SDK_ROOT` and writes `build/Pocket-Agents.apk`.

```sh
./scripts/build-apk.sh
```

To include first-agent, build its bundle (`npm run build:phone` in the first-agent repository) and pass it:
`FIRST_AGENT_PHONE_BUNDLE=/path/to/first-agent/dist/phone/first-agent-phone.tar.gz ./scripts/build-apk.sh`.
Without it the APK still builds; the First Agent screen then says the server is not included. `POCKET_KEYSTORE`
selects the signing key; an update installs over the previous version only when it is signed with the same key.
Where `dpkg-deb` is missing the scripts unpack packages with `bsdtar`.

## Runtime sources

- [Codex CLI](https://github.com/openai/codex), downloaded from the Termux ARM64 package repository after installation is selected.
- [Termux component sources and licenses](https://github.com/termux/termux-app/tree/v0.118.3)
- [Termux PRoot package](https://github.com/termux/termux-packages/tree/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/proot)
- [Alpine Linux ARM64 minirootfs](https://alpinelinux.org/downloads/)
- Optional CLI packages: [Claude Code](https://www.npmjs.com/package/@anthropic-ai/claude-code) and [OpenCode](https://www.npmjs.com/package/opencode-ai); the app retrieves available releases from npm.
- [Termux package recipes, patches, and sources](https://github.com/termux/termux-packages/tree/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages)
- `scripts/native-runtime.py` pins the shared runtime package versions and SHA-256 checksums. Codex package downloads are checked against SHA-256 metadata from Termux.

## Licensing

Pocket Agents' application source is licensed under GPL-3.0-only. Some bundled
components have their own licenses; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
and the license files under `app/src/main/assets` and `third_party/`. The build
script pins the runtime package versions and hashes and downloads them from the
Termux package repository.

- Tool activity cards accept both Codex app-server item formats and can be hidden or shown from the main menu.
