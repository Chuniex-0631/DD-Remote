# Controllers

The five native controllers show the same two kinds of page and run the same core, so the look, the behaviour and the
networking are written once:

- `web/`: the controller page (the phone's picture, the bar, settings). The phone serves it, built into the host app.
- `core/`: the one Go core: Tailscale in user space, a loopback tunnel per phone with its key pinned, sealed state,
  and `core/shell/`, the app's own pages (starting, signing in, the phone list, settings).
  - `core/cmd/ddremote-core`: the core as a program. macOS, Windows and Linux start it next to their window and
    read where its pages are from its stdout, one JSON object per line; it exits when its stdin closes.
  - `core/mobile`: the core as a library, bound with gomobile, for Android (AAR) and iOS (xcframework), which
    cannot start a helper program. The app hands it a key store (Android Keystore, the Keychain).

Each platform folder is only a thin window: it starts the core, shows its pages in the system's web view, keeps
that web view to the core's loopback pages and phone tunnels, and does the few things only the system can.

| Folder | Platform | Window | Core | State |
| --- | --- | --- | --- | --- |
| `macos/` | macOS 13+ | Swift, WebKit | program | in use |
| `windows/` | Windows 10 1809+ and 11 | C#, WebView2 | program | built, not yet run on Windows |
| `linux/` | Linux with GTK 3 | C, WebKitGTK 4.1 | program | built in CI |
| `android/` | Android 8+ | Kotlin, WebView | library | runs on emulators to sign-in |
| `ios/` | iOS and iPadOS 16+ | Swift, WKWebView | library | runs in the Simulator to sign-in |

The [standalone browser controller](browser/README.md) runs the shared control page in a browser tab.
Its Node.js gateway connects to explicitly configured Android hosts over verified TLS. It can serve the
local browser over loopback or other devices over HTTPS. The Android host and native apps use the same wire protocol.

## The bridge between the pages and the window

The app's pages (`core/shell/shell.js`) talk to the window with one set of messages. WebKit windows (macOS, iOS,
Linux) receive them as objects through `window.webkit.messageHandlers.ddremote`; WebView2 (Windows,
`window.chrome.webview`) and Android's WebView (`window.ddremote`) receive the same objects as JSON text. A window
accepts them only from the core's pages in the top frame.

Page → window:

| Message | The window |
| --- | --- |
| `{type: "tunnel", port}` | allows the shell's selected loopback tunnel, then calls `window.ddTunnelReady(port)` so the shell can load its frame. Port `0` clears the allowance |
| `{type: "screen", width, height, bar, edgeToEdge}` | takes the phone picture's shape on desktops; keeps the screen on on phones and allows the page to paint behind the system bars when `edgeToEdge` is true |
| `{type: "status_bar", darkIcons}` | sets the local status bar icons to contrast with the session background on Android and iOS |
| `{type: "pair"}`, `{type: "plain"}` | goes back to an ordinary window |
| `{type: "phones"}` | loads the pages again (back to the phone list) |
| `{type: "unlock_request"}` | asks for the device's owner (Touch ID, Windows Hello, screen lock, Face ID) and answers `window.ddUnlockResult(ok)`; Linux answers false, and the pages offer no such lock there |
| `{type: "language", lang, pref}` | follows the pages' choice |
| `{type: "open", url}` | opens an allowed https address (the project site, the repository, Tailscale sign-in) in the browser |
| `{type: "open_update", name, version}` | opens the verified local update with the platform’s installer, file manager, or share sheet; reports the result to `window.ddUpdateOpened(result)` |
| `{type: "copy", text}` | puts text on the clipboard |
| `{type: "lan_qr_read", source, request, channel}` / `{type: "lan_qr_camera_cancel"}` | on macOS, reads an invitation using the native camera or image picker and returns `window.ddMacPairingQRResult(request, status, invitation)` to the shell |

Window → page: `window.ddOpenSettings()`, `window.ddShowPhones()`, `window.ddUnlockResult(ok)`, and `window.ddBack()` for a system Back button: it closes
the topmost sheet, then leaves the phone for the list, and returns false at the list itself.
The controller refreshes My devices at startup. Select an online device to start a session.
On iOS, `window.ddRefreshState()` reopens the core's event stream on foreground and refreshes the list while at home.
On Android and iOS, `window.ddSafeArea({top, left, bottom, right, edgeToEdge})` gives the page the insets in CSS pixels.
The picture stays inside those insets, and a separate background matches the picture's top edge behind the local status bar.

Keys the desktop windows handle (Command on macOS, Ctrl elsewhere): keep on top (⇧⌘P), switch Android device
(⌘[), settings (⌘,), reload (⌘R); the settings page lists them for the platform it runs on.

## App updates

Settings › About checks the latest stable GitHub Release. The remote session’s About page leads to the same
controller settings through the frame bridge (`open_updates`) when the controller advertises that entry.
Automatic checks are on by default, are cached for six hours, and show each release once
when the controller is idle. Downloads require the user's action and show progress and retries.

The controller selects its own platform package and checks its size and SHA-256 both after downloading and
before handing it off. Android checks the APK's package name, version and signing certificate before opening
the system installer. macOS checks the disk image’s Apple team signature before opening it. On Windows, the
explicit Install update button checks the installer’s Authenticode signature against the running controller and
closes the app once the installer starts. Linux shows the verified x86_64 or ARM64 archive in the file manager
for installation with `install.sh`. On iPhone and iPad, the share sheet hands off the verified IPA for signing
and installation through SideStore or AltStore.
