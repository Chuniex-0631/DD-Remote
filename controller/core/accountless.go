// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"context"
	"encoding/hex"
	"encoding/json"
	"errors"
	"maps"
	"net"
	"net/netip"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/tailscale/tailcat"
	"tailscale.com/types/key"
)

// A private identifier for the local proxy. It is never assigned to an interface or dialed on the network.
var accountlessPrefix = netip.MustParsePrefix("fd58:2f32:835b:4ff2::/64")

func accountlessID(pin string) netip.Addr {
	addr := accountlessPrefix.Addr().As16()
	_, _ = hex.Decode(addr[8:], []byte(pin[:16]))
	return netip.AddrFrom16(addr)
}

type accountlessPeer struct {
	Phone phone
	Addr  tailcat.Addr
	Key   key.NodePrivate
}

type accountlessStore struct {
	hub     *hub
	mu      sync.Mutex
	file    string
	box     *sealBox
	peers   map[string]accountlessPeer
	clients map[string]*tailcat.Client
	misses  map[string]int // Failed presence checks in a row of the current client.
	closed  bool
}

// presenceMissLimit is how many presence checks in a row may fail before the client is rebuilt. A client that
// keeps failing is usually stuck on sockets or a relay session from before a sleep or a phone restart.
const presenceMissLimit = 3

func openAccountlessStore(dir string, secret []byte, hub *hub) (*accountlessStore, error) {
	box, err := newSealBox(secret, "accountless-devices")
	if err != nil {
		return nil, err
	}
	s := &accountlessStore{hub: hub, file: filepath.Join(dir, "accountless.sealed"), box: box,
		peers: map[string]accountlessPeer{}, clients: map[string]*tailcat.Client{},
		misses: map[string]int{}}
	data, err := os.ReadFile(s.file)
	if errors.Is(err, os.ErrNotExist) {
		return s, nil
	}
	if err != nil {
		return nil, err
	}
	if raw, err := box.open(data); err == nil {
		defer clear(raw)
		if err := json.Unmarshal(raw, &s.peers); err != nil {
			return nil, err
		}
	}
	return s, nil
}

func (s *accountlessStore) put(id string, peer accountlessPeer) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.closed {
		return net.ErrClosed
	}
	next := maps.Clone(s.peers)
	if peer.Addr == "" {
		delete(next, id)
	} else {
		peer.Phone.Online = false
		next[id] = peer
	}
	data, err := json.Marshal(next)
	if err != nil {
		return err
	}
	defer clear(data)
	if err := writeFileAtomic(s.file, s.box.seal(data), 0o600); err != nil {
		return err
	}
	s.peers = next
	if client := s.clients[id]; client != nil {
		delete(s.clients, id)
		s.hub.setTailcatPath(id, "")
		_ = client.Close()
	}
	return nil
}

func (s *accountlessStore) client(id string) (*tailcat.Client, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	peer, ok := s.peers[id]
	if !ok || s.closed {
		return nil, errors.New("unknown accountless device")
	}
	client := s.clients[id]
	if client == nil {
		client = &tailcat.Client{Server: peer.Addr, Key: peer.Key, Logf: func(string, ...any) {}}
		s.clients[id] = client
		delete(s.misses, id)
	}
	return client, nil
}

func (s *accountlessStore) resetClients(stop bool) {
	s.mu.Lock()
	if stop {
		s.closed = true
	}
	clients := s.clients
	s.clients = make(map[string]*tailcat.Client)
	for id := range clients {
		s.hub.setTailcatPath(id, "")
	}
	s.mu.Unlock()
	for _, client := range clients {
		_ = client.Close()
	}
}

func (s *accountlessStore) dial(ctx context.Context, id string, port uint16) (net.Conn, error) {
	client, err := s.client(id)
	if err != nil {
		return nil, err
	}
	conn, err := client.DialTCPPort(ctx, port)
	if err != nil {
		// A restarted phone can lose the previous tunnel while keeping the same identity.
		// The next dial must register with the relay again.
		s.mu.Lock()
		if s.clients[id] == client {
			delete(s.clients, id)
			s.hub.setTailcatPath(id, "")
		}
		s.mu.Unlock()
		_ = client.Close()
	}
	return conn, err
}

func (s *accountlessStore) dialPresence(ctx context.Context, id string, port uint16) (net.Conn, error) {
	client, err := s.client(id)
	if err != nil {
		return nil, err
	}
	conn, err := presenceDial(ctx, client, port)
	s.notePresence(id, client, err == nil)
	return conn, err
}

func presenceDial(ctx context.Context, client *tailcat.Client, port uint16) (net.Conn, error) {
	attempt, cancel := context.WithTimeout(ctx, 2*time.Second)
	conn, err := client.DialTCPPort(attempt, port)
	cancel()
	if err == nil || ctx.Err() != nil {
		return conn, err
	}
	// A restarted host needs a fresh handshake. Keep the shared client and any open streams.
	if _, err := client.Ping(ctx); err != nil {
		return nil, err
	}
	return client.DialTCPPort(ctx, port)
}

// notePresence counts failed presence checks per client and drops a client after presenceMissLimit in a row,
// so a phone that comes back is found again without the owner restarting the app.
func (s *accountlessStore) notePresence(id string, client *tailcat.Client, ok bool) {
	s.mu.Lock()
	if s.clients[id] != client {
		s.mu.Unlock()
		return
	}
	if ok {
		delete(s.misses, id)
		s.mu.Unlock()
		return
	}
	s.misses[id]++
	if s.misses[id] < presenceMissLimit {
		s.mu.Unlock()
		return
	}
	delete(s.misses, id)
	delete(s.clients, id)
	s.hub.setTailcatPath(id, "")
	s.mu.Unlock()
	_ = client.Close()
}

func (s *accountlessStore) probePath(ctx context.Context, id string) {
	s.mu.Lock()
	client := s.clients[id]
	s.mu.Unlock()
	if client == nil || client.DERPRegion() == nil {
		return
	}
	// A relay reply can arrive before the direct path answers during the same probe.
	// Publish one result so a live encoder doesn't switch quality twice.
	path := probeDirectPath(ctx, time.Second, client.DiscoPing)
	s.mu.Lock()
	defer s.mu.Unlock()
	if path != "" && s.clients[id] == client {
		s.hub.setTailcatPath(id, path)
	}
}

func (h *hub) setTailcatPath(id, path string) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if p, ok := h.accountless[id]; ok && p.TailcatPath != path {
		p.TailcatPath = path
		h.accountless[id] = p
		h.publishSnapshotLocked()
	}
}

func (h *hub) rememberAccountless(p phone) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if p.Route == "" {
		delete(h.accountless, p.IP)
	} else {
		h.accountless[p.IP] = p
	}
	h.publishSnapshotLocked()
}
