#!/bin/sh
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0

# Authenticode-sign a Windows binary in place when release signing is configured.
set -eu
[ -n "${DDREMOTE_WINDOWS_PFX:-}" ] || exit 0
: "${DDREMOTE_WINDOWS_PASSWORD_FILE:?Set the protected signing password file}"
: "${DDREMOTE_WINDOWS_CERT_SHA256:?Set the signing certificate SHA-256}"
file=$1
trap 'rm -f "$file.signed"' 0
if [ -n "${DDREMOTE_DESKTOP_SELF_SIGNED_CERT:-}" ]; then
  set --
else
  : "${DDREMOTE_WINDOWS_TIMESTAMP_URL:?Set the RFC 3161 timestamp service}"
  set -- -ts "$DDREMOTE_WINDOWS_TIMESTAMP_URL"
fi
osslsigncode sign -pkcs12 "$DDREMOTE_WINDOWS_PFX" -readpass "$DDREMOTE_WINDOWS_PASSWORD_FILE" \
  -n "DD-Remote" -i "https://dd-remote.ybblab.com" \
  -h sha256 "$@" -in "$file" -out "$file.signed"
if [ -n "${DDREMOTE_DESKTOP_SELF_SIGNED_CERT:-}" ]; then
  set -- -CAfile "$DDREMOTE_DESKTOP_SELF_SIGNED_CERT"
else
  set --
fi
osslsigncode verify "$@" -in "$file.signed" -require-leaf-hash "sha256:$DDREMOTE_WINDOWS_CERT_SHA256"
mv "$file.signed" "$file"
