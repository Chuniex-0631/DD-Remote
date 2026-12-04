# Brand

DD-Remote's mark is two half-discs ("D") of radius 27 that touch at the centre of a 120-unit tile,
with corners rounded by exact tangent fillets. The solid D is the phone; the other is its screen
shown somewhere else.

- **Brand mark** (website wordmark, favicon, README): the two Ds without a tile, cropped to
  `30 30 60 60` — `logo-mark.svg`.
- **Host** (the Android app on the phone being controlled): white tile, a sapphire D on the left and
  a misty iridescent D on the right — `logo.svg`.
- **Controllers** (Windows, macOS, Linux, Android, iOS): sapphire tile, a frosted D on the left and a
  white D on the right — `logo-controller.svg`, `logo-macos.svg`. On Android the controller is also
  named "DD-Remote Control" / "DD远程控制" so the two apps stay apart on one phone.
- **One colour** (`mark.svg`, notification and themed icons): a solid D and an outline D. The host's
  solid D is on the left, the controller's on the right, so themed icons still differ.

The geometry and palette live in `scripts/update-brand-assets.py`. Run it on macOS to regenerate the
files above, both Android apps' launcher, monochrome and small-icon drawables,
`controller/macos/AppIcon.icns`, `controller/windows/AppIcon.ico` and the iOS app icon. Soft colour is
drawn with radial gradients rather than blur filters, so SVG, Android vectors and `sips` render alike.

Both web pages run inside the controllers, so both show the controller icon: the builds copy
`logo-controller.svg` in as `logo.svg`, next to `ui.css`, into the host's Android assets (the controller
page the phone serves) and into the core's embedded pages. The host app itself shows its own launcher
icon, and its notifications and tile use `ic_mark`. The CSS defines the colors,
type scale, and component styles shared with the phone app.
