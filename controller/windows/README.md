# Windows

The Windows window around the shared core and pages (`../README.md`): C# WinForms with WebView2, starting
`ddremote-core.exe` next to it as the macOS app does. `scripts/build-windows.sh [x64|arm64]` builds it on any
system with Go and the .NET 10 SDK into `build/windows/DD-Remote/`: a self-contained `DD-Remote.exe` (no .NET to
install), `ddremote-core.exe` and the licences. The controller uses the Microsoft Edge WebView2 Runtime.

GitHub Actions runs `scripts/dist.sh windows` with NSIS (`makensis`) to create the x64 installer. It installs in
`%LOCALAPPDATA%\Programs\DD-Remote` for the current Windows user, adds a Start menu shortcut and registers the
uninstaller in Windows Settings. Run the installer from Downloads and close DD-Remote before upgrading or uninstalling.
The installer stages the new files, then replaces the app directory together. Uninstalling keeps the app's data.

- The default data folder is `%LOCALAPPDATA%\DDRemote`. It contains `tailnet` (network state sealed with a
  DPAPI-protected key), `tailnet\updates` (downloads), `webview` (browser data), and `window.json` (preferences).
  If the default folder is inaccessible, close DD-Remote and set `DDREMOTE_DATA_DIR` to a writable absolute
  local folder before launching it. An empty folder starts with fresh settings and pairings.
- Owner check for the page's lock: Windows Hello.
- Keep on top: Ctrl+Shift+P or the window menu (Alt+Space). F11 toggles full screen.
