# Linux

The Linux window around the shared core and pages (`../README.md`): C with GTK 3 and WebKitGTK 4.1, starting
`ddremote-core` next to it as the macOS app does. `scripts/build-linux.sh` builds it on Linux into
`build/linux/DD-Remote/`; `install.sh` there installs it for the user with a menu entry (`--remove` takes it away).

Build needs: a C compiler, pkg-config, Go, `libgtk-3-dev` and `libwebkit2gtk-4.1-dev` (Debian and Ubuntu names).

- State: `~/.local/share/DDRemote/tailnet`, sealed with a key in the Secret Service (GNOME Keyring, KWallet), or an
  owner-only file where there is none.
- Linux has no one way to ask for the computer's owner, so the page's lock is offered only with a phone's access
  password.
