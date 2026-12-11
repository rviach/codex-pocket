# Codex Pocket

An experimental ARM64 Android app with Codex CLI 0.175.0, Bash, and ripgrep.
Projects and commands run on the phone. ChatGPT sign-in and model requests
require internet access.

- The back button in the header opens saved chats; tap the project name to switch projects.
- The header menu switches Chat, Terminal, and Usage limits, and contains workspace actions.
- Use **+** in the composer to choose a model and reasoning effort, take or select photos,
  or browse files. The expanded prompt editor appears after a longer prompt is entered.
- **Terminal** opens a local Bash session in a PTY. Use the keyboard or the extra
  keys to work with interactive programs. The **Codex** button can open the current
  conversation in the CLI, including the explicit **Open with --yolo** option.
  You can also type `codex --yolo` to start an interactive CLI session yourself.
- The header menu includes ZIP import and export, sign-in, the activity log, and a
  toggle for showing or hiding tool activity in chat.
- The composer can attach photos and files, open a full-screen photo preview,
  and expand into a larger editor for long prompts. Usage limits are available
  from the header menu.

Install updates over the previous version to keep the existing app data and sessions.
Terminal programs run with the app's Android permissions.

## Build

Use Android SDK Platform 35 and Build Tools 35.0.0, Java 17 or newer,
Python 3.11 or newer, curl, dpkg-deb, and zip. The script reads
`ANDROID_HOME` or `ANDROID_SDK_ROOT` and writes `build/Codex-Pocket.apk`.

```sh
./scripts/build-apk.sh
```

## Runtime sources

- [Codex 0.175.0](https://github.com/openai/codex/tree/rust-v0.175.0)
- [Termux component sources and licenses](https://github.com/termux/termux-app/tree/v0.118.3)
- [Termux package recipes, patches, and sources](https://github.com/termux/termux-packages/tree/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages)
- `scripts/native-runtime.py` pins the package versions and SHA-256 checksums.

## Licensing

Codex Pocket's application source is licensed under GPL-3.0-only. Some bundled
components have their own licenses; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
and the license files under `app/src/main/assets` and `third_party/`. The build
script pins the runtime package versions and hashes and downloads them from the
Termux package repository.
