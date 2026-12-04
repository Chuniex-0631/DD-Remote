// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package ddcore

import (
	"encoding/json"
	"net"
	"net/netip"
	"os"
	"path/filepath"
	"strings"
	"sync"

	"tailscale.com/net/netmon"
)

// Android does not let an app list its network interfaces from native code, so the app hands them over (it can
// read them) and Tailscale asks us. Tailscale's own Android app does the same through this hook.

type ifaceEntry struct {
	Name  string   `json:"name"`
	Index int      `json:"index"`
	MTU   int      `json:"mtu"`
	Up    bool     `json:"up"`
	Loop  bool     `json:"loopback"`
	Addrs []string `json:"addrs"`
}

var (
	ifMu   sync.Mutex
	ifList []netmon.Interface
	ifLast string
)

func init() {
	netmon.RegisterInterfaceGetter(func() ([]netmon.Interface, error) {
		ifMu.Lock()
		defer ifMu.Unlock()
		return ifList, nil
	})
}

func setNetwork(interfaces, defaultInterface string) bool {
	var entries []ifaceEntry
	if json.Unmarshal([]byte(interfaces), &entries) != nil {
		return false
	}
	var list []netmon.Interface
	for _, e := range entries {
		flags := net.Flags(0)
		if e.Up {
			flags |= net.FlagUp | net.FlagRunning
		}
		if e.Loop {
			flags |= net.FlagLoopback
		} else {
			flags |= net.FlagBroadcast | net.FlagMulticast
		}
		var addrs []net.Addr
		for _, a := range e.Addrs {
			p, err := netip.ParsePrefix(strings.TrimSpace(a))
			if err != nil {
				continue
			}
			addrs = append(addrs, &net.IPNet{IP: p.Addr().AsSlice(), Mask: net.CIDRMask(p.Bits(), p.Addr().BitLen())})
		}
		list = append(list, netmon.Interface{
			Interface: &net.Interface{Index: e.Index, MTU: e.MTU, Name: e.Name, Flags: flags},
			AltAddrs:  addrs,
		})
	}
	netmon.UpdateLastKnownDefaultRouteInterface(defaultInterface)
	ifMu.Lock()
	defer ifMu.Unlock()
	key := interfaces + "\x00" + defaultInterface
	changed := key != ifLast
	ifLast, ifList = key, list
	return changed
}

// prepare gives the core a temporary directory: an Android app's process has no TMPDIR, and the default one is not
// the app's to write.
func prepare(dir string) {
	if os.Getenv("TMPDIR") == "" {
		tmp := filepath.Join(dir, "tmp")
		if os.MkdirAll(tmp, 0o700) == nil {
			os.Setenv("TMPDIR", tmp)
		}
	}
}
