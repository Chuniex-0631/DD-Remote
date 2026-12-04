// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build !android

package ddcore

// Other systems let Tailscale read the network itself.
func setNetwork(string, string) bool { return false }

func prepare(string) {}
