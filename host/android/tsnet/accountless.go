// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package main

import (
	"bufio"
	"bytes"
	"context"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/netip"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"time"

	"github.com/tailscale/tailcat"
	"tailscale.com/ipn"
	"tailscale.com/types/key"
)

func runAccountless(scanner *bufio.Scanner, dir, target, port, initialInterface string, stateKey []byte) error {
	store, err := openSealedStore(filepath.Join(dir, "accountless-state.sealed"), stateKey)
	if err != nil {
		return err
	}
	var identity tailcat.PrivateKey
	saved, err := store.ReadState("identity")
	if errors.Is(err, ipn.ErrStateNotExist) {
		identity = *tailcat.NewPrivateKey()
	} else if err != nil || json.Unmarshal(saved, &identity) != nil {
		return errors.New("invalid accountless identity")
	}
	clear(saved)
	var allowed tailcat.KeySet
	server := &tailcat.Server{
		Key: identity.Private, PresharedKey: identity.Public.PresharedKey,
		AllowClient: allowed.Contains, Logf: func(string, ...any) {},
	}
	if len(identity.Public.Region) > 0 {
		server.Region = identity.Public.Region[0]
	}
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	watchParentExit(cancel)
	path := filepath.Join(dir, "interfaces.json")
	initial, _ := os.ReadFile(path)
	ready := make(chan struct{})
	go func() {
		defer cancel()
		stopInvite := func() {}
		defer func() { stopInvite() }()
		keys := map[key.NodePublic]bool{}
		for scanner.Scan() {
			var cmd struct {
				Cmd, DefaultInterface string
				Invite                string
				Keys                  []key.NodePublic
			}
			if json.Unmarshal(scanner.Bytes(), &cmd) != nil {
				continue
			}
			switch cmd.Cmd {
			case "invite":
				if id, err := hex.DecodeString(cmd.Invite); err == nil && len(id) == 16 {
					stopInvite()
					inviteCtx, stop := context.WithTimeout(ctx, 3*time.Minute)
					stopInvite = stop
					go servePairingInvite(inviteCtx, target, cmd.Invite)
				}
			case "cancel_invite":
				stopInvite()
			case "allow":
				next := make(map[key.NodePublic]bool, len(cmd.Keys))
				for _, peer := range cmd.Keys {
					next[peer] = true
					allowed.Add(peer)
				}
				for peer := range keys {
					if !next[peer] {
						allowed.Remove(peer)
						// The listener can be starting. Leave session teardown to the phone's
						// revocation listener until Start has finished.
						select {
						case <-ready:
							server.DisconnectClient(peer)
						default:
						}
					}
				}
				keys = next
			case "network":
				current, err := os.ReadFile(path)
				if cmd.DefaultInterface != initialInterface || (err == nil && routeChanged(initial, current, initialInterface)) {
					// Android's Go network monitor may miss the default-network change.
					// Restart with the same identity and refresh the UDP sockets and relay connection.
					return
				}
			}
		}
	}()
	startup, stopStartup := context.WithTimeout(ctx, 15*time.Second)
	defer stopStartup()
	if err := server.StartContext(startup); err != nil {
		return err
	}
	defer server.Close()
	defer cancel()
	close(ready)
	address := server.TailcatAddr()
	info, err := tailcat.ParseAddr(address)
	if err != nil {
		return err
	}
	if len(identity.Public.Region) == 0 {
		identity.Public = info
		data, err := json.Marshal(identity)
		if err != nil {
			return err
		}
		err = store.WriteState("identity", data)
		clear(data)
		if err != nil {
			return err
		}
	}
	listener, err := server.Listen(ctx, "tcp", ":"+port)
	if err != nil {
		return err
	}
	defer listener.Close()
	go func() { <-ctx.Done(); listener.Close() }()
	emit(map[string]any{"type": "up", "connection": string(address)})
	slots := make(chan struct{}, 64)
	for {
		conn, err := listener.Accept()
		if err != nil {
			if ctx.Err() != nil {
				return nil
			}
			return err
		}
		ra := conn.RemoteAddr()
		if ra == nil {
			conn.Close()
			continue
		}
		peer, ok := server.PeerKey(ra)
		if !ok || !allowed.Contains(peer) {
			conn.Close()
			continue
		}
		select {
		case slots <- struct{}{}:
			go func(c net.Conn) {
				defer func() { <-slots }()
				defer c.Close()
				forwardConnection(c, target)
			}(conn)
		default:
			conn.Close()
		}
	}
}

// routeChanged says whether the default interface's own addresses differ between two interfaces.json snapshots.
// Other interfaces come and go (VPN tools, a second SIM, rotating IPv6 privacy addresses) without touching the
// path this phone is reached on; restarting for them would drop every session for nothing.
func routeChanged(before, after []byte, name string) bool {
	addrs := func(data []byte) ([]string, bool) {
		var entries []ifaceEntry
		if json.Unmarshal(data, &entries) != nil {
			return nil, false
		}
		for _, e := range entries {
			if e.Name == name {
				var list []string
				for _, a := range e.Addrs {
					p, err := netip.ParsePrefix(strings.TrimSpace(a))
					if err != nil || !p.Addr().IsGlobalUnicast() {
						continue
					}
					if p.Addr().Is4() {
						list = append(list, p.Addr().String())
					} else if network, err := p.Addr().Prefix(64); err == nil {
						// Privacy addresses rotate within the same /64; a new network brings a new prefix.
						list = append(list, network.String())
					}
				}
				slices.Sort(list)
				return append(slices.Compact(list), fmt.Sprint(e.Up)), true
			}
		}
		return nil, true
	}
	a, okA := addrs(before)
	b, okB := addrs(after)
	if !okA || !okB {
		return !bytes.Equal(before, after)
	}
	return !slices.Equal(a, b)
}
