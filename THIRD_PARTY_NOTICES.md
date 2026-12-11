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
| Termux runtime packages (Bash, Readline, OpenSSL, PCRE2, ripgrep, ncurses, libiconv, libandroid-support, CA certificates) | Pinned in build script | Their respective upstream licenses | [Pinned Termux package recipes](https://github.com/termux/termux-packages/tree/b4e0480b71e6144b00a32f9c1fbe5936636dfe5d/packages); each package retains its own license and copyright notices. |
| AndroidX Annotation | 1.3.0 | Apache-2.0 | [AndroidX Annotation](https://developer.android.com/jetpack/androidx/releases/annotation). |
| OpenAI knot icon path | — | MIT | Adapted from T3Code's OpenAI provider icon; see [`third_party/t3code-openai-mark/NOTICE.md`](third_party/t3code-openai-mark/NOTICE.md) and the included MIT license. T3Code branding is not used. |

The APK includes runtime license material for Codex and Termux. The component
licenses remain separate from the Codex Pocket application license.
