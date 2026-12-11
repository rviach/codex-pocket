## Codex Pocket 0.5.3

- Added optional Claude Code 2.1.341 and OpenCode 1.19.6 support in Chat and Terminal. The app installs a small Alpine Linux runtime after the user chooses Install Agent tools; this downloads both CLI packages (around 450 MB) and uses up to 500 MB of storage.
- Added an Agent & model picker. Claude Code offers model and effort choices; OpenCode loads model IDs from its CLI. Agent chats and sign-in data are kept separately from Codex.
- Added `claude` and `opencode` terminal commands and shortcuts to sign in or launch them. Sign in once in Terminal, then select the agent in Chat. Each agent uses its own provider account or API credentials.
- Included PRoot dependency license files and runtime package notices.

Install over v0.5.2 to keep app data; future releases can be started from the in-app updater. Android's system installer asks for confirmation. The APK compiles and its signature and SHA-256 were checked; physical Galaxy A24 installation and provider sign-in could not be verified in this environment.
