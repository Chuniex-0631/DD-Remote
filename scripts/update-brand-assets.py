#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0

"""Generate every logo and native icon from the geometry and palette below, on macOS.

The mark is two half-discs ("D") of radius 27 that touch at the centre of a 120-unit tile.
The host (the Android phone being controlled) uses a white tile: a sapphire D for the phone and a
misty D for the remote screen. Every controller uses a sapphire tile: a frosted D and a white D,
sides swapped. Soft colour is drawn with radial gradients instead of blur filters, so the same scene
renders identically as SVG, as an Android vector drawable and through `sips`.

Outputs: design/logo.svg, logo-controller.svg, logo-macos.svg, logo-mark.svg, mark.svg; the launcher, monochrome
and small-icon drawables of both Android apps; the macOS .icns, the Windows .ico and the iOS app icon.
"""

from math import exp, hypot, sqrt
from pathlib import Path
import struct
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[1]
DESIGN = ROOT / "design"
HOST_RES = ROOT / "host/android/app/src/main/res"
CONTROLLER_RES = ROOT / "controller/android/app/src/main/res"

R, CY, FILLET, RING = 27, 60, 2.7, 4.6
LEFT, RIGHT = CY - R, CY  # flat edges of the two Ds; they touch at x = 60


def num(v):
    return f"{v:.2f}".rstrip("0").rstrip(".")


def d_shape(x0, r=R):
    """Half disc, flat edge at x0, bowl to the right, corners rounded by exact tangent fillets."""
    k = FILLET * r / R
    dy = sqrt((r - k) ** 2 - k * k)
    sc = r / (r - k)
    px, py = x0 + k * sc, CY - dy * sc
    return (f"M{num(x0)} {num(CY - dy)}A{num(k)} {num(k)} 0 0 1 {num(px)} {num(py)}"
            f"A{num(r)} {num(r)} 0 0 1 {num(px)} {num(2 * CY - py)}"
            f"A{num(k)} {num(k)} 0 0 1 {num(x0)} {num(CY + dy)}Z")


def ring_shape(x0):
    """Outline D of even width: the D minus a concentric inner chord shape (fill with even-odd)."""
    ri = R - RING
    h = sqrt(ri * ri - RING * RING)
    return (d_shape(x0) + f"M{num(x0 + RING)} {num(CY - h)}"
            f"A{num(ri)} {num(ri)} 0 0 1 {num(x0 + RING)} {num(CY + h)}Z")


def rect(x, y, w, h, rx=0):
    if not rx:
        return f"M{num(x)} {num(y)}H{num(x + w)}V{num(y + h)}H{num(x)}Z"
    return (f"M{num(x + rx)} {num(y)}H{num(x + w - rx)}A{num(rx)} {num(rx)} 0 0 1 {num(x + w)} {num(y + rx)}"
            f"V{num(y + h - rx)}A{num(rx)} {num(rx)} 0 0 1 {num(x + w - rx)} {num(y + h)}H{num(x + rx)}"
            f"A{num(rx)} {num(rx)} 0 0 1 {num(x)} {num(y + h - rx)}V{num(y + rx)}"
            f"A{num(rx)} {num(rx)} 0 0 1 {num(x + rx)} {num(y)}Z")


TILE = rect(0, 0, 120, 120, 27)

# Paints: ("solid", colour, alpha) | ("linear", x1, y1, x2, y2, stops) | ("radial", cx, cy, r, stops)
# with stops as (offset, colour, alpha).


def linear(x1, y1, x2, y2, *stops):
    return ("linear", x1, y1, x2, y2, [s if len(s) == 3 else (*s, 1) for s in stops])


def fill(shape, paint, even_odd=False, clip=None):
    return {"fill": paint, "d": shape, "even_odd": even_odd, "clip": clip}


def stroke(shape, colour, alpha, width, clip):
    return {"stroke": (colour, alpha, width), "d": shape, "clip": clip}


def glow(shape, cx, cy, r, colour, alpha, sigma):
    """A disc of radius r softened by a Gaussian blur of sigma, as a radial gradient."""
    reach = r + 2.6 * sigma
    samples = 24
    stops = []
    for i in range(7):
        t = i / 6
        d = t * reach
        # Blurred-disc intensity at distance d: mean of a sampled Gaussian over the disc.
        acc = norm = 0.0
        for a in range(-samples, samples + 1):
            for b in range(-samples, samples + 1):
                x, y = a / samples * reach, b / samples * reach
                g = exp(-((x - d) ** 2 + y * y) / (2 * sigma * sigma))
                norm += g
                if hypot(x, y) <= r:
                    acc += g
        stops.append((t, colour, alpha * acc / norm))
    return fill(shape, ("radial", cx, cy, reach, stops))


def gem(x0, base, blobs, sigma, sheen, rim=None):
    """A D filled with a silky gradient: base sweep, three soft colour glows, a top-left sheen."""
    shape = d_shape(x0)
    layers = [fill(shape, linear(30, 88, 90, 32, *base))]
    layers += [glow(shape, cx + x0, cy, r, c, a, sigma) for cx, cy, r, c, a in blobs]
    layers.append(fill(shape, linear(33, 30, 72, 85, (0, "#FFFFFF", sheen), (.48, "#FFFFFF", 0))))
    if rim:
        layers.append(stroke(shape, rim[0], rim[1], 1.8, shape))
    return layers


def sapphire(x0):
    return gem(x0, [(0, "#1E46F0"), (.55, "#5C5CFF"), (1, "#9B66F2")],
               [(1, 82, 24, "#1638D8", .96), (19, 36, 20, "#38AEFF", .76), (25, 76, 18, "#B56BF5", .76)], 9.5, .16)


def mist(x0, rim=("#7A90F5", .24)):
    return gem(x0, [(0, "#C4D7FF"), (.52, "#DACEFF"), (1, "#BFEFE8")],
               [(6, 38, 22, "#92C6FF", .78), (24, 58, 22, "#DCC0FF", .82), (14, 84, 22, "#94EADD", .8)],
               10.5, .22, rim)


def frost(x0):
    shape = d_shape(x0)
    return [fill(shape, linear(x0, 33, x0 + 30, 87, (0, "#FFFFFF", .46), (1, "#FFFFFF", .2))),
            stroke(shape, "#FFFFFF", .55, 2, shape)]


def white_tile(shape):
    return [fill(shape, linear(0, 0, 0, 120, (0, "#FFFFFF"), (1, "#F6F5FC")))]


def sapphire_tile(shape):
    return [fill(shape, linear(0, 120, 120, 0, (0, "#1636D6"), (.55, "#4A52F2"), (1, "#8A5FEA"))),
            glow(shape, 14, 108, 42, "#0E2BC4", .95, 16),
            glow(shape, 46, 10, 34, "#38AEFF", .7, 16),
            glow(shape, 112, 70, 34, "#B56BF5", .6, 16),
            fill(shape, linear(0, 0, 0, 120, (0, "#FFFFFF", .16), (.45, "#FFFFFF", 0)))]


HOST_GLYPH = mist(RIGHT) + sapphire(LEFT)
BRAND_GLYPH = mist(RIGHT, ("#7A90F5", .32)) + sapphire(LEFT)
CONTROLLER_GLYPH = frost(LEFT) + [fill(d_shape(RIGHT), ("solid", "#FFFFFF", 1))]
HOST_MONO = [fill(d_shape(LEFT), ("solid", "#FFFFFF", 1)), fill(ring_shape(RIGHT), ("solid", "#FFFFFF", 1), True)]
CONTROLLER_MONO = [fill(ring_shape(LEFT), ("solid", "#FFFFFF", 1), True), fill(d_shape(RIGHT), ("solid", "#FFFFFF", 1))]

BLEED = rect(-30, -30, 180, 180)  # Android backgrounds and the iOS square extend past the tile


def host_tile():
    return (white_tile(TILE) + HOST_GLYPH
            + [stroke(rect(.5, .5, 119, 119, 26.5), "#E6E4F2", 1, 1, None),
               stroke(rect(1.25, 1.25, 117.5, 117.5, 26.25), "#FFFFFF", .85, .75, None)])


def controller_tile():
    return (sapphire_tile(TILE) + [stroke(rect(.6, .6, 118.8, 118.8, 26.4), "#FFFFFF", .22, 1.2, TILE)]
            + CONTROLLER_GLYPH)


# --- SVG ---------------------------------------------------------------------------------------

def svg(viewbox, layers, transform=None, size=1024, note="Generated by scripts/update-brand-assets.py."):
    defs, body = [], []
    for i, layer in enumerate(layers):
        attrs = ""
        if layer["clip"]:
            defs.append(f'<clipPath id="c{i}"><path d="{layer["clip"]}"/></clipPath>')
            attrs += f' clip-path="url(#c{i})"'
        if "stroke" in layer:
            colour, alpha, width = layer["stroke"]
            opacity = f' stroke-opacity="{num(alpha)}"' if alpha < 1 else ""
            body.append(f'<path d="{layer["d"]}" fill="none" stroke="{colour}"{opacity} '
                        f'stroke-width="{num(width)}"{attrs}/>')
            continue
        paint = layer["fill"]
        if paint[0] == "solid":
            fill_attr = paint[1] + (f'" fill-opacity="{num(paint[2])}' if paint[2] < 1 else "")
        else:
            stops = "".join(f'<stop offset="{num(o)}" stop-color="{c}"'
                            + (f' stop-opacity="{num(a, )}"' if a < 1 else "") + "/>" for o, c, a in paint[-1])
            if paint[0] == "linear":
                _, x1, y1, x2, y2, _ = paint
                defs.append(f'<linearGradient id="g{i}" x1="{num(x1)}" y1="{num(y1)}" x2="{num(x2)}" y2="{num(y2)}" '
                            f'gradientUnits="userSpaceOnUse">{stops}</linearGradient>')
            else:
                _, cx, cy, r, _ = paint
                defs.append(f'<radialGradient id="g{i}" cx="{num(cx)}" cy="{num(cy)}" r="{num(r)}" '
                            f'gradientUnits="userSpaceOnUse">{stops}</radialGradient>')
            fill_attr = f"url(#g{i})"
        rule = ' fill-rule="evenodd"' if layer["even_odd"] else ""
        body.append(f'<path d="{layer["d"]}" fill="{fill_attr}"{rule}{attrs}/>')
    inner = "\n  ".join(body)
    if transform:
        inner = f'<g transform="{transform}">\n  {inner}\n  </g>'
    return (f'<!-- {note} -->\n'
            f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{viewbox}" width="{size}" height="{size}">\n'
            + (f'  <defs>\n    ' + "\n    ".join(defs) + '\n  </defs>\n' if defs else "")
            + f'  {inner}\n</svg>\n')


# --- Android vector drawables ------------------------------------------------------------------

def argb(colour, alpha):
    return f"#{round(alpha * 255):02X}{colour[1:].upper()}"


def vector(size, viewport, layers, transform=None):
    out = []
    for layer in layers:
        lines = []
        if "stroke" in layer:
            colour, alpha, width = layer["stroke"]
            lines.append(f'<path android:pathData="{layer["d"]}" android:strokeColor="{argb(colour, alpha)}" '
                         f'android:strokeWidth="{num(width)}" />')
        else:
            paint = layer["fill"]
            rule = ' android:fillType="evenOdd"' if layer["even_odd"] else ""
            if paint[0] == "solid":
                lines.append(f'<path android:pathData="{layer["d"]}" android:fillColor="{argb(paint[1], paint[2])}"{rule} />')
            else:
                if paint[0] == "linear":
                    _, x1, y1, x2, y2, stops = paint
                    head = (f'<gradient android:type="linear" android:startX="{num(x1)}" android:startY="{num(y1)}" '
                            f'android:endX="{num(x2)}" android:endY="{num(y2)}">')
                else:
                    _, cx, cy, r, stops = paint
                    head = (f'<gradient android:type="radial" android:centerX="{num(cx)}" android:centerY="{num(cy)}" '
                            f'android:gradientRadius="{num(r)}">')
                lines += [f'<path android:pathData="{layer["d"]}"{rule}>',
                          '    <aapt:attr name="android:fillColor">', f'        {head}']
                lines += [f'            <item android:offset="{num(o)}" android:color="{argb(c, a)}" />' for o, c, a in stops]
                lines += ['        </gradient>', '    </aapt:attr>', '</path>']
        if layer["clip"]:
            lines = ['<group>', f'    <clip-path android:pathData="{layer["clip"]}" />'] + ["    " + l for l in lines] + ['</group>']
        out += lines
    if transform:
        out = [f'<group {transform}>'] + ["    " + l for l in out] + ['</group>']
    return ('<?xml version="1.0" encoding="utf-8"?>\n'
            '<!-- Generated by scripts/update-brand-assets.py. -->\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:aapt="http://schemas.android.com/aapt"\n'
            f'    android:width="{size}dp" android:height="{size}dp"\n'
            f'    android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">\n'
            + "".join(f"    {l}\n" for l in out) + '</vector>\n')


# The 120-unit tile maps onto the adaptive icon's visible 72 dp, centred in the 108 dp layer.
LAYER = 'android:translateX="18" android:translateY="18" android:scaleX="0.6" android:scaleY="0.6"'
SMALL = 'android:translateX="-28" android:translateY="-28"'  # glyph (33..87) fills a 64-unit viewport

ADAPTIVE = '''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated by scripts/update-brand-assets.py. -->
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@drawable/ic_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
'''


def android(res, background, glyph, mono):
    drawable = res / "drawable"
    drawable.mkdir(parents=True, exist_ok=True)
    (drawable / "ic_launcher_background.xml").write_text(vector(108, 108, background, LAYER))
    (drawable / "ic_launcher_foreground.xml").write_text(vector(108, 108, glyph, LAYER))
    (drawable / "ic_launcher_monochrome.xml").write_text(vector(108, 108, mono, LAYER))
    (drawable / "ic_mark.xml").write_text(vector(24, 64, mono, SMALL))
    (res / "mipmap-anydpi/ic_launcher.xml").write_text(ADAPTIVE)


def rasterize(source, size, target):
    subprocess.run(["sips", "-s", "format", "png", "-z", str(size), str(size), source, "--out", target],
                   check=True, stdout=subprocess.DEVNULL)


def main():
    (DESIGN / "logo.svg").write_text(svg("0 0 120 120", host_tile()))
    (DESIGN / "logo-controller.svg").write_text(svg("0 0 120 120", controller_tile()))
    (DESIGN / "logo-mark.svg").write_text(svg("30 30 60 60", BRAND_GLYPH))
    mono = [dict(layer, fill=("solid", "currentColor", 1)) for layer in HOST_MONO]
    (DESIGN / "mark.svg").write_text(svg("30 30 60 60", mono, size=24))
    mac_svg = DESIGN / "logo-macos.svg"  # macOS grid: an 824-pixel tile centred on a 1024 canvas
    mac_svg.write_text(svg("0 0 1024 1024", controller_tile(), "translate(100 100) scale(6.8666667)"))

    android(HOST_RES, white_tile(BLEED), HOST_GLYPH, HOST_MONO)
    android(CONTROLLER_RES, sapphire_tile(BLEED), CONTROLLER_GLYPH, CONTROLLER_MONO)

    with TemporaryDirectory() as temp:
        # Windows: one .ico with PNG frames, the rounded tile as on macOS.
        frames = []
        for size in (16, 20, 24, 32, 40, 48, 64, 128, 256):
            target = Path(temp) / f"win-{size}.png"
            rasterize(mac_svg, size, target)
            frames.append((size, target.read_bytes()))
        header = struct.pack("<HHH", 0, 1, len(frames))
        offset = len(header) + 16 * len(frames)
        entries, images = b"", b""
        for size, data in frames:
            entries += struct.pack("<BBBBHHII", size % 256, size % 256, 0, 0, 1, 32, len(data), offset + len(images))
            images += data
        (ROOT / "controller/windows/AppIcon.ico").write_bytes(header + entries + images)

        # iOS: a full-bleed 1024-pixel square; the system rounds the corners. No transparency allowed.
        square = Path(temp) / "ios.svg"
        square.write_text(svg("0 0 120 120", sapphire_tile(BLEED) + CONTROLLER_GLYPH))
        ios = ROOT / "controller/ios/DDRemote/Assets.xcassets/AppIcon.appiconset"
        ios.mkdir(parents=True, exist_ok=True)
        rasterize(square, 1024, ios / "AppIcon.png")

        iconset = Path(temp) / "AppIcon.iconset"
        iconset.mkdir()
        for size in (16, 32, 128, 256, 512):
            for scale, suffix in ((1, ""), (2, "@2x")):
                rasterize(mac_svg, size * scale, iconset / f"icon_{size}x{size}{suffix}.png")
        subprocess.run(["iconutil", "-c", "icns", iconset, "-o", ROOT / "controller/macos/AppIcon.icns"], check=True)


if __name__ == "__main__":
    main()
