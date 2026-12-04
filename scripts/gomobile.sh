# SPDX-FileCopyrightText: 2026 ybblab
# SPDX-License-Identifier: Apache-2.0
#
# Sourced by the Android and iOS controller builds: puts gomobile and gobind, at the version pinned in
# controller/core/mobile/go.mod, on PATH from build/gotools.
tools="$root/build/gotools"
(cd "$root/controller/core/mobile" && GOBIN="$tools" go install golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind)
PATH="$tools:$PATH"
export PATH
