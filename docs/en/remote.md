<!-- SPDX-FileCopyrightText: 2026 ybblab -->
<!-- SPDX-License-Identifier: Apache-2.0 -->

# Transport and remote use

[简体中文概览](../zh-CN/remote.md) · [Back to README](../../README.md)

## Owner-controlled session

Remote control has an explicit Home switch and displays the live session duration while on:

- Turning it off immediately stops the loopback server, closes the virtual display, stops the shell engine,
  and shuts down the embedded Tailscale helper so zero listening sockets or remote entry points remain active.
- While turned on, it starts the engine through the configured shell path and recovers automatically if the
  engine restarts (backoff 10 s → 20 → 40 → 80 s; Try again skips the wait).
- With the Home switch left on, remote resumes on its own after an update of the app, whatever the shell path,
  and after a reboot on the Root path only (the other paths need debugging turned on again by hand).
- The Tailnet server binds to `127.0.0.1:47820`. The Tailscale helper forwards a tailnet connection to it only
  when Tailscale's WhoIs names the same user as the phone; other people's devices, nodes shared in and tagged
  nodes are closed and logged as a blocked connection. A separate Local network switch exposes TLS on
  the selected Wi-Fi's private IPv4 subnet while Remote is on. It defaults off and turns off when the Wi-Fi
  network is lost.
- To connect without Tailscale, open Local network on the controller on the same Wi-Fi. It discovers the
  phone over DNS-SD. Open Add device on the phone and display a QR code or pairing code. Scan the QR
  code or enter the six-digit pairing code on the controller. With manual entry, confirm the verification
  code shown on both screens before the controller sends the one-time pairing code. Local WebRTC falls back to the same local TLS connection.

### Tailcat (no sign-in)

On Android, open Add device, select No sign-in, and create a one-time Tailcat invitation. The controller can scan
the QR code or paste the invitation code across networks. Confirm that both devices display the same
verification code and approve the request on Android. The temporary pairing listener expires after
three minutes and only accepts pairing requests. Once approved, the controller's node key is added to
the device's regular allowlist. A public relay forwards encrypted traffic when direct connectivity is
unavailable, and its throughput may limit video quality.

Sign in to the same Tailscale account on both devices. With remote control on, the Android device
appears in My devices automatically. On the first connection, follow the device verification and
pairing code prompts.

## Today

```
controller ── TLS WebSocket (signaling, control) ───┐
           ── TLS WebSocket (fallback video) ──────┤
           ── WebRTC data channels (UDP) ───────────┴── phone app ── engine (shell uid)
                 ctl   ordered, reliable   input, status, quality, pong
                 video unordered, short lifetime  H.264 frames, 60 kB messages
```

- The controller authenticates the control socket with its pairing token and receives the ICE settings and a
  session ID in the reply. It starts the WebRTC offer and opens an independently authenticated video socket.
  ICE checks automatically include public STUN servers to attempt a direct DTLS-encrypted UDP path and fall back
  silently to the Tailscale tunnel.
- When a phone is selected or its control WebSocket reconnects, the controller probes for a direct WireGuard
  path in parallel with the connection. If Tailscale finds one, it can upgrade the existing tunnel while
  WebRTC negotiates independently.
- The first message on `ctl` carries the pairing token again. Signaling is not trusted: a relay can pass
  messages but cannot make the phone act on them.
- A responsive WebRTC control channel can keep a viewer session alive while the control WebSocket reconnects.
  The new socket must present the same pairing token and session ID. Without activity on either connection,
  the phone releases the detached viewer.
- When the network changes or ICE reports the path lost, the controller sends `rtc_restart` (an ICE-restart offer for
  the same authenticated link) and the phone answers on the existing peer, so the data channels survive the
  switch. A phone that does not answer within 5 s gets a fresh connection as before.
- The route label reads the selected candidate pair: host candidates on private addresses on both ends show as the
  local network, anything else as a direct Internet (P2P) path.
- While the isolated display shows the virtual home, a controller that sent `local_home` draws the desktop
  itself from `/api/apps`, `/api/icon/<package>` (cached by the app's `v`, its last update time) and the wallpaper,
  and the phone sends it no video. The phone reports `home` (`visible`) as the home comes and goes and requests a key
  frame when an app comes up; the controller keeps its desktop until that app's first picture or 1.5 s. Installing,
  removing, updating or allowing an app sends `apps_changed` and the controller fetches the list once.
- A late video frame is dropped, never queued behind others. Frames are numbered; a gap makes the controller ask for a
  key frame. When the phone's send buffer is behind it also drops, asks for a key frame and steps the frame rate
  and bitrate down (60, 30, 15, 10, 5 fps). Quiet for 8 s steps them back up.
- Each H.264 frame identifies its encoder generation. The controller requests a fresh key frame if it finishes
  applying a new configuration without one. After ICE connects and control replies arrive, WebRTC gets a
  short video trial while WebSocket video continues. The controller confirms the switch after painting the
  direct key frame. If direct video stops, the WebSocket can carry the next key frame.

## Owner protection

DD-Remote must never be usable on a phone without its owner seeing it.

- `NotificationGate` checks, before remote starts and every 2 s while it runs, that the app may post notifications
  and that the `remote_session` (at least low importance, so it shows in the status bar), `security` and
  `privacy_use` channels are on. Otherwise remote does not start (Home shows *Turn on notifications*), and a
  running session stops, logging `service_stop` with `reason: notifications_off`.
- The session notification sets a delete intent that posts it again, and a public version for lock screens that
  hide notification content.
- The engine registers `AppOpsManager.startWatchingActive` for camera, record audio and the two location-monitoring
  ops. An app counts when it has a root task on the engine's virtual display at the moment a use starts; its end
  is always reported. The two location ops are one use. The engine sends `{"type":"sensitive_use","kind",
  "package","active"}` to the app, which never forwards it to controllers; `SensitiveUseMonitor` logs
  `sensitive_use` entries and posts one notification per use, live while it lasts. A use that restarts within 10 s
  continues the same notification.
- Alerts carry a group of their own and `BigTextStyle`, so Android shows each one separately and in full.

## Data at rest

`KeystoreVault` (in the `adb` module, shared by the app) does envelope encryption: a non-exportable AES-256 key in
Android Keystore (StrongBox when present) wraps a random 256-bit data key per store, kept as `no_backup/vault/<name>.key`
(the ADB key's next to it in `files/`); records are sealed with AES-256-GCM under that data key, bound to the store's
name. Sealed today: `files/connection-log.sealed` (one record per line; the hash chain is over the clear text), the
paired-device list (`trusted_controllers` › `devices_sealed`) and `files/adb_key.sealed`. Clear copies written by
earlier builds are deleted on start and never read, so updating from one means pairing controllers and Wireless
debugging again.

The Tailscale helper's state (node and machine keys, login, prefs) is one file, `files/tailnet/tailnet-state.sealed`,
written through an `ipn.StateStore` that seals it with AES-256-GCM. Its 32-byte key is random, kept only as
`no_backup/vault/tailnet-state.sealed` under the `tailnet-state` vault, and reaches the helper as the first line on its
stdin (`{"cmd":"init","stateKey":…,"secret":…}`, together with the loopback bridge secret), never in its arguments.
The helper deletes a clear `tailscaled.state` left by earlier builds without reading it, so the phone signs in to
Tailscale again once.

The desktop core does the same in its state directory: `tailnet-state.sealed` for Tailscale and `tokens.sealed`
for the pairing tokens, under one key from the system's credential store (macOS login Keychain through
`/usr/bin/security`, Windows DPAPI, Linux Secret Service through `secret-tool`, with an owner-only key file only
where there is none). The key travels over the tool's stdin. Clear `tailscaled.state` and `tokens.json` from
earlier builds are deleted, so the desktop signs in and pairs again once. If the key is lost, the sealed files
read as empty.

Neither embedded node uploads logs: both set `TS_NO_LOGS_NO_SUPPORT` before starting tsnet, which swaps the log
upload for a no-op and tells Tailscale's control plane the node opted out. Both also set `TS_USE_CACHED_NETMAP=false`, so the tailnet's
device list is never cached on disk in the clear.

## Connection records

Connection records stay on the Android device until its app data is cleared. The app offers no edit or delete action
and applies no age or size cutoff. Each new record is compressed when it saves space, then encrypted and appended
to the existing authenticated journal. The timeline can show a recent preview while older records are indexed in
the background. Search covers the full journal and results are loaded in pages. Export streams readable JSON lines
to a destination the owner selects.

## Access password

Remote control requires an access password. Set it during Android setup or under Settings › Access password
after upgrading an installation that did not have one. Setting or changing it requires the Android device's
screen lock or strong biometrics. New passwords use 6–64 characters. Six digits are sufficient.

- The verifier uses a random 16-byte salt, PBKDF2-HMAC-SHA256 with 600,000 iterations, and HMAC-SHA256
  with a non-exportable Android Keystore key. StrongBox is preferred when available. The verifier and failure
  counters stay in credential-encrypted Android storage. The password itself is never stored. A successful
  unlock upgrades an older verifier's work factor while preserving its password.
- `GET /api/lock` reports the password prompt and cooldown to a paired controller. `POST /api/unlock`
  checks one attempt at a time and returns a random grant. Authenticated control requires `X-DD-Unlock`
  on HTTP and `unlock` in the control socket's first message. Without a grant, HTTP returns 403 `locked`
  and the control socket closes with 4004. The media socket and WebRTC use the authorized session.
- One controller uses the phone at a time. When another paired controller is in use, a new control socket closes
  with 4005 (`in_use|<name>`) and the picture and input HTTP endpoints answer 409 `in_use`; the controller asks
  its owner and, on Continue, connects again with `takeover: true` in the first message. The phone then ends the
  one in use with 4006 (`taken_over|<name>`, or `taken_over` on its direct channel) and keeps the virtual screen
  and its apps for the new controller. Neither controller reconnects by itself after 4005 or 4006, so two never
  take the phone back and forth. The same controller connecting again simply replaces its earlier session.
- The controller keeps its grant in memory. It expires after 30 minutes without user activity, when the password
  changes, or when its pairing is revoked. Background pings and polls leave the inactivity deadline unchanged.
- Failed attempts are counted per controller and survive host restarts. The first four failures impose waits of
  10 seconds, 30 seconds, 2 minutes and 10 minutes. The fifth consecutive failure revokes pairing. A successful
  unlock resets the count. Failed attempts are recorded and trigger security alerts.

## Making it work from anywhere

STUN alone connects most home networks. It fails behind symmetric NAT and some carrier networks, and it needs the
controller to reach the phone's HTTPS port to start. To remove both limits, add:

1. **A signaling relay** (a small WebSocket service you host). The phone connects out to it and waits; the
   controller opens the page served by the relay and exchanges `rtc_offer`, `rtc_answer` and `rtc_ice` through it.
   The messages are the same as today's; only the carrier changes. The data-channel token check above already
   makes this safe. Also have the phone sign its DTLS fingerprint with its TLS identity key and put that key's
   fingerprint in the pairing QR code, so the relay cannot swap fingerprints.
2. **A TURN server** (for example coturn) listed in `iceServers`, for networks where UDP cannot go direct. Video
   then passes through it, encrypted end to end by DTLS.

Neither is built yet.

## Verified

Compile and unit tests (frame chunking, send queue, frame-rate steps). On the Android 15 emulator, a WebView
controller on the same device reached ICE `CONNECTED`, authenticated over the data channel, measured RTT through
`ctl` and decoded video from the `video` channel. Not verified: behaviour under packet loss or on a real network,
Safari, and the Internet/STUN path.

## Tailscale inside our own apps (spike, `spike/`)

Goal: users install only DD-Remote on the phone and on the controller, and sign in to Tailscale inside those
apps. Nothing else to install, no VPN permission, no server to run.

- **Phone**: `tsnet` (Tailscale's embeddable library) runs in user space. It joins the tailnet and forwards the
  tailnet port 47820 to the app's own server. First start shows a login link; later starts take 2 to 5 s with the
  saved state. Android arm64 binary: 22 MB stripped.
- **Controller**: the same library in the controller app, plus a loopback proxy: the app's web view opens
  `http://127.0.0.1:<port>` (a secure context, so WebCodecs works and there is no certificate warning), and the proxy
  dials the phone over the tailnet. The phone's self-signed certificate is accepted by pinning its fingerprint,
  so Tailscale's HTTPS certificates (an admin setting) are not needed.
- **Measured (same Mac, emulator as phone)**: page loads in 0.65 s, H.264 video flows, round trip median 8 ms
  through the tunnel versus 6 ms through `adb forward`, and the two nodes connected directly. This does not
  prove behaviour across two different networks.
- **Must do**: call `netns.SetEnabled(false)` before starting `tsnet`. Without it, `tsnet` binds its sockets to the
  physical interface and cannot reach Tailscale at all on a machine whose proxy tool runs in TUN mode with fake IPs
  (198.18.x.x), which is common.
- **Not done**: WebRTC over the tailnet (the browser's WebRTC cannot use `tsnet`; the tunnel carries the
  WebSocket, TCP inside an already direct WireGuard path), Windows, iOS and Linux builds, Funnel (needs a policy
  edit and has bandwidth limits), and a real two-network test.

### Phone side, built in (this build)

`host/android/tsnet` is a small Go program (about 22 MB per ABI, arm64 and x86_64) that the app starts as a child
process and talks to with one JSON line per event. `scripts/build-tsnet.sh` builds it into `jniLibs`; builds
without it still work and the switch says it is not included.

- The Tailscale toggle under Settings › Connection starts it. First run shows a sign-in link (open it in a browser,
  scan its QR code, or copy it to another device). The login is kept in the app's own folder; later starts connect in a few seconds.
- It listens on the tailnet at port 47820 and passes bytes to the app's server on `127.0.0.1`, so the LAN switch
  can stay off. Reaching the port is not enough: the pairing token is still required.
- It exits when the app's stdin pipe closes, so it never outlives the app (checked: no process left after
  force-stop).
- Android hides the interface list from apps. The app writes it to `interfaces.json` every 5 s when it changes
  and the helper reads it through Tailscale's `RegisterInterfaceGetter` hook.
- Verified on the Android 15 emulator, signed in to a real tailnet: node connected, the controller spike on a Mac
  loaded the page, video arrived, and round trip median was 8 ms. Not verified: a real phone, other
  networks, battery cost, and what happens when Android freezes the app in the background.

### Desktop controllers: one core, one set of pages

Every desktop controller is the same two parts:

- `controller/core`, a Go program: it joins the tailnet in user space (no Tailscale app, no VPN), lists the
  DD-Remote phones, opens a loopback port per phone (enforcing exact origin checks and pinning `frame-ancestors` to
  the shell origin), and serves the app's own pages (`controller/core/shell`: starting, signing in, the phone list,
  preferences for language/account/about) on `127.0.0.1:47829`. Their small API asks for a key the
  window is given at start, so other programs on the computer cannot drive it.
- A thin window per platform that runs the core and shows a web view: first the core's pages, then the phone's
  controller page (served by the phone itself). `controller/macos/DDRemote.swift` is the Mac one; it also gives
  the window the phone's shape while a phone is shown. Windows and Linux get the same core and pages.

Behaviour: the first launch opens Tailscale's sign-in in the browser once; the login is kept in
`~/Library/Application Support/DDRemote/tailnet`. The last phone used is reopened automatically. Each phone gets a
fixed loopback port protected by a per-port `HttpOnly; SameSite=Strict` launch secret cookie, and before loading
any page on first connection the core performs a TLS-only handshake so the owner verifies the phone's public key
in the trusted desktop shell (pinning the key, not the certificate, which the phone reissues when its addresses
change); an unverified or different key later is refused and reported.

Both `ddremote-core` and the Android `tsnet-helper` hold an exclusive lock file (`core.lock` / `tsnet.lock`) inside
their Tailscale state directory, monitor parent exit and `SIGTERM`/`SIGINT`, and cleanly terminate any stale instance
sharing the same state directory on startup so two processes can never fight over the same Tailscale node identity
and force traffic onto DERP relays. When a TUN proxy tool (such as Clash/Mihomo) is active on the controller, letting
Tailscale UDP/STUN traffic go `DIRECT` improves cross-network direct peer-to-peer upgrades.

## Screen size

The virtual screen starts at the phone's own size and orientation (the engine reads it from the real display).
A controller can change the size, orientation, density, or virtual home wallpaper from the settings panel; the engine
resizes the running virtual display, so the open apps stay and simply get a new configuration, like a rotation. The choice is
kept on the phone for the next session, and "Native" in portrait puts it back to the phone's own size. Sizes are
limited to 360 px on the short side, 3840 px on the long side and 4.7 million pixels.

## Network changes

- The controller checks WebSocket control, WebSocket video and the direct data channels separately. A stale
  video socket can be replaced while controls stay connected.
- Once SDP is exchanged, ICE has a separate window for connectivity checks. On disconnect the phone sends video
  over the fallback socket while the controller gives ICE a short chance to recover before retrying.
- The Android app tells its Tailscale helper when the default network changes so it can rebind. The desktop core
  and Android app notify the controller page of network changes, so it can probe a working path and restart an
  in-progress WebRTC attempt on the new network.

## Media and app access

The controller receives video and playback from allowed apps in the virtual space, and sends input. Notification
contents stay on the Android device.
Android security alerts for remote sessions are posted to the device owner. The owner selects which apps may be
opened remotely. DD-Remote checks visible task ownership before forwarding pixels or applying input, and stops the
session when the owner removes an allowed app. App-to-app navigation is governed by Android.

## Sound

While an unlocked controller requests sound, the shell engine checks which allowed apps have running tasks exclusively
on the remote display. It uses Android's per-UID `AudioPolicy` with a loop-back-only `AudioMix` for those apps'
media, game and default playback. Shared UIDs and apps with tasks on another display are excluded. The engine
rechecks task ownership before forwarding packets. Android routes by app UID, so a playback track has the scope of
its app, even if a background service of that app produces it. If the engine cannot determine a scope or the system
rejects the scoped mix, audio stays off.

The engine sends 20 ms frames as 48 kHz stereo Opus or 24 kHz stereo IMA-ADPCM over the WebRTC `audio` data channel
or `/ws/video` (packet type `0x03`). Forwarded playback is routed away from the Android speaker. The sound key
adjusts the controller's own volume. The engine releases the route when the last unlocked listener leaves or when
the virtual display closes.
