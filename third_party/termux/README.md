# Termux terminal components

Codex Pocket uses the `terminal-emulator` and `terminal-view` sources from
[Termux 0.118.3](https://github.com/termux/termux-app/tree/v0.118.3).
Their license and Apache 2.0 exception for Android Terminal Emulator code are
described in `app/src/main/assets/termux-LICENSE.md` and the upstream repository.

The local Java changes use the app resource package, expose TerminalView for error
handling, and use Android's public ParcelFileDescriptor API for PTY ownership.
The matching ARM64 native library comes from the pinned upstream Termux APK.
The C source and build file for it are included here.
