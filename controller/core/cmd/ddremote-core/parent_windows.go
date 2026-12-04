// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package main

// The Windows app links the core itself; stdin closing covers this program there.
func watchParentExit(onExit func()) {}
