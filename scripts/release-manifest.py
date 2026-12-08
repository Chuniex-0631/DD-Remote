#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0

"""Write the update metadata for the finalized assets produced by dist.sh."""

import json
import plistlib
import re
import sys
from pathlib import Path
from zipfile import BadZipFile, ZipFile


def release_notes(changelog, version):
    text = changelog.read_text(encoding="utf-8")
    # Stable and preview builds use the changelog section matching their full version.
    match = re.search(rf"^## \[{re.escape(version)}\][^\n]*\n(.*?)(?=^## |\Z)", text, re.M | re.S)
    if not match or not match[1].strip():
        raise SystemExit(f"Missing {version} release notes in {changelog.name}")
    return re.sub(r"\n {2}(?=\S)", " ", match[1].strip())


def validate_ios_package(path, version):
    try:
        with ZipFile(path) as ipa:
            names = ipa.namelist()
            if any("_CodeSignature/" in n or n.endswith("embedded.mobileprovision") for n in names):
                raise SystemExit(f"Release iOS package {path.name} must be unsigned")
            info = plistlib.loads(ipa.read("Payload/DD-Remote.app/Info.plist"))
    except (BadZipFile, KeyError, ValueError, plistlib.InvalidFileException) as error:
        raise SystemExit(f"Invalid iOS package {path.name}: {error}")
    if not isinstance(info, dict) or (
        info.get("CFBundleIdentifier"),
        info.get("CFBundleShortVersionString"),
        info.get("DDRemoteVersion"),
    ) != ("com.ybblab.ddremote.controller", version.split("-", 1)[0], version):
        raise SystemExit(f"Unexpected iOS bundle identifier or version in {path.name}")


def main():
    root, out = map(Path, sys.argv[1:3])
    version = (root / "VERSION").read_text().strip()
    if not re.fullmatch(r"(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)(?:-(?:beta|rc)\.(?:0|[1-9][0-9]*))?", version):
        raise SystemExit(f"Invalid release version: {version}")
    ver = re.escape(version)
    pattern = re.compile(
        rf"DD-Remote-(?:Host-{ver}-android\.apk"
        rf"|Controller-{ver}-(?:android\.apk|macos-universal\.dmg|windows-x64\.exe|linux-(?:x86_64|aarch64)\.tar\.gz|ios\.ipa))"
    )
    assets = {}
    for line in (out / "SHA256SUMS").read_text().splitlines():
        digest, name = line.split("  ", 1)
        if pattern.fullmatch(name):
            path = out / name
            size = path.stat().st_size
            if not size or not re.fullmatch(r"[0-9a-f]{64}", digest):
                raise SystemExit(f"Invalid release asset: {name}")
            if path.suffix == ".ipa":
                validate_ios_package(path, version)
            assets[name] = {"size": size, "sha256": digest}
    if not assets:
        # A local build without release signing may have produced only a debug APK.
        return
    manifest = {
        "tag": f"v{version}",
        "version": version,
        "notes": {"en": release_notes(root / "docs/en/CHANGELOG.md", version),
                  "zh": release_notes(root / "docs/zh-CN/CHANGELOG.md", version)},
        "assets": assets,
    }
    data = (json.dumps(manifest, indent=2, ensure_ascii=False) + "\n").encode("utf-8")
    if len(data) > 512 * 1024:
        raise SystemExit("Update manifest exceeds 512 KiB")
    (out / "release.json").write_bytes(data)


if __name__ == "__main__":
    main()
