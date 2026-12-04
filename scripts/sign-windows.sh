#!/bin/sh
# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0

# Authenticode-sign a Windows binary in place when release signing is configured.
set -eu
[ -n "${DDREMOTE_WINDOWS_PFX:-}" ] || exit 0
: "${DDREMOTE_WINDOWS_PASSWORD_FILE:?Set the protected signing password file}"
: "${DDREMOTE_WINDOWS_TIMESTAMP_URL:?Set the RFC 3161 timestamp service}"
: "${DDREMOTE_WINDOWS_CERT_SHA256:?Set the signing certificate SHA-256}"
file=$1
trap 'rm -f "$file.signed"' 0
osslsigncode sign -pkcs12 "$DDREMOTE_WINDOWS_PFX" -readpass "$DDREMOTE_WINDOWS_PASSWORD_FILE" \
  -h sha256 -ts "$DDREMOTE_WINDOWS_TIMESTAMP_URL" -in "$file" -out "$file.signed"
osslsigncode verify -in "$file.signed" -require-leaf-hash "sha256:$DDREMOTE_WINDOWS_CERT_SHA256"
mv "$file.signed" "$file"
