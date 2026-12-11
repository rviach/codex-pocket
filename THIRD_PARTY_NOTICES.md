# Third-party notices

Codex Pocket includes or builds with the following separately licensed software.
Their licenses apply to those components; the GPL-3.0-only license in `LICENSE`
covers the Codex Pocket application and its modifications to the Termux terminal
runtime. Package versions and SHA-256 checksums are pinned in
`scripts/native-runtime.py`.

| Component | Version | License | Source / notice |
| --- | --- | --- | --- |
| OpenAI Codex CLI | 0.175.0 | Apache-2.0 | [OpenAI Codex](https://github.com/openai/codex/tree/rust-v0.175.0); its `LICENSE` and `NOTICE` are included in the APK assets. |
| Termux terminal PTY and runtime | 0.118.3 | GPL-3.0-only | [Termux app](https://github.com/termux/termux-app/tree/v0.118.3); the matching native library and local PTY source are used. |
| Termux Terminal Emulator and Terminal View Java components | 0.118.3 | Apache-2.0 exception | See [`app/src/main/assets/termux-LICENSE.md`](app/src/main/assets/termux-LICENSE.md) and the [Termux source](https://github.com/termux/termux-app/tree/v0.118.3). |
| Bash | 5.3.20 | GPL-3.0 | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/bash/build.sh); recipe identifies the upstream GNU source archive. |
| Readline | 8.3.6 | GPL-3.0 | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/readline/build.sh); recipe identifies the upstream GNU source archive. |
| libiconv | 1.19.1 | LGPL-2.1 and GPL-3.0 | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/libiconv/build.sh). |
| OpenSSL | 3.6.5 | Apache-2.0 | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/openssl/build.sh). |
| PCRE2 | 10.49 | BSD-3-Clause | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/pcre2/build.sh). |
| ripgrep | 16.0.0 | MIT | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/ripgrep/build.sh). |
| ncurses | 6.6.20260307+really6.5.20250830 | MIT | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/ncurses/build.sh). |
| libandroid-support | 29-1 | Apache-2.0 and MIT | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/libandroid-support/build.sh). |
| CA certificates | 2026.12.03 | MPL-2.0 | [Pinned Termux recipe](https://github.com/termux/termux-packages/blob/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/ca-certificates/build.sh); certificates are sourced from curl's CA bundle. |
| AndroidX Annotation | 1.3.0 | Apache-2.0 | [AndroidX Annotation](https://developer.android.com/jetpack/androidx/releases/annotation). |
| OpenAI knot icon path | — | MIT | Adapted from T3Code's OpenAI provider icon; see [`third_party/t3code-openai-mark/NOTICE.md`](third_party/t3code-openai-mark/NOTICE.md) and the included MIT license. T3Code branding is not used. |
| Termux PRoot | 5.1.107.105 | GPL-2.0 | Bundled Android/AArch64 executable, loader, and libraries; [pinned Termux recipe](https://github.com/termux/termux-packages/tree/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages/proot). |
| libtalloc | 2.5.0 | GPL-3.0 | Bundled PRoot dependency; [pinned Termux package](https://packages.termux.dev/apt/termux-main/pool/main/libt/libtalloc/libtalloc_2.5.0_aarch64.deb). |
| libandroid-shmem | 0.7 | BSD-3-Clause | Bundled PRoot dependency; [pinned Termux package](https://packages.termux.dev/apt/termux-main/pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb). |
| Alpine Linux minirootfs | 3.23.8 | Mixed | Downloaded on-device from the [Alpine project](https://alpinelinux.org/downloads/) after the user selects Install Agent tools. |
| Node.js and npm | Alpine package repository | MIT / Artistic-2.0 | Installed inside the on-device Alpine environment. |
| Claude Code CLI | 2.1.341 | Anthropic commercial terms | Downloaded from npm on-device after the user selects Install Agent tools; see [Anthropic's terms](https://www.anthropic.com/legal/consumer-terms). |
| OpenCode CLI | 1.19.6 | MIT | Downloaded from npm on-device after the user selects Install Agent tools; [OpenCode source](https://github.com/anomalyco/opencode). |

The APK includes runtime license material for Codex, Termux, PRoot, and its
native dependencies. The component
licenses remain separate from the Codex Pocket application license.
