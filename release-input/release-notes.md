## What's new

- An iOS-inspired dark interface with blue message bubbles, a compact navigation bar, and themed sheets.
- A dedicated **Chats** list and a model picker backed by the Codex model catalog. A model ID can also be entered manually.
- A terminal emulator with a real PTY, interactive Bash, keyboard controls, and support for the full-screen Codex CLI. Type `codex --yolo` or use **Terminal → Codex → Open with --yolo**.
- Chat history hides generated environment context blocks.

Install the ARM64 APK over the existing app to keep sign-in, projects, and sessions. It uses the same signing certificate. The updated interface and terminal have not been run on a physical Galaxy A24.

The attached source archive includes the terminal integration and native PTY source. [Termux terminal upstream](https://github.com/termux/termux-app/tree/v0.118.3) · [Codex CLI upstream](https://github.com/openai/codex/tree/rust-v0.175.0) · [Android package sources](https://github.com/termux/termux-packages/tree/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages)
