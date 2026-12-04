// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package main

import "tailscale.com/net/netmon"

func setDefaultInterface(name string) {
	netmon.UpdateLastKnownDefaultRouteInterface(name)
}
