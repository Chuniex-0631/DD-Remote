// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package main

import (
	"context"
	"time"

	"tailscale.com/client/local"
	"tailscale.com/client/tailscale/apitype"
	"tailscale.com/ipn/ipnstate"
)

const peerCheckTimeout = 3 * time.Second

// sameOwner reports whether a tailnet peer belongs to the person this phone is signed in as. A tailnet can hold
// other people's devices (family, a team, a node shared in from elsewhere) and tagged servers; the access policy
// may let them reach this port, but only the owner's own devices are let through to the app.
func sameOwner(self *ipnstate.PeerStatus, peer *apitype.WhoIsResponse) bool {
	if self == nil || self.UserID == 0 || (self.Tags != nil && self.Tags.Len() > 0) {
		return false
	}
	if peer == nil || peer.Node == nil || peer.Node.IsTagged() || peer.Node.Sharer != 0 {
		return false
	}
	return peer.Node.User == self.UserID
}

// peerAllowed asks the embedded node who is on the other end of an incoming tailnet connection.
func peerAllowed(lc *local.Client, remoteAddr string) bool {
	ctx, cancel := context.WithTimeout(context.Background(), peerCheckTimeout)
	defer cancel()
	who, err := lc.WhoIs(ctx, remoteAddr)
	if err != nil {
		return false
	}
	st, err := lc.StatusWithoutPeers(ctx)
	if err != nil {
		return false
	}
	return sameOwner(st.Self, who)
}
