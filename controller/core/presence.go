// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"context"
	"crypto/tls"
	"crypto/x509"
	"maps"
	"net"
	"net/http"
	"strconv"
	"sync"
	"time"
)

const presenceLease = 15 * time.Second

// markPresent counts a phone as online now, as one that just answered pairing, without waiting for the next round.
func (h *hub) markPresent(ip string) {
	h.mu.Lock()
	defer h.mu.Unlock()
	if h.presence == nil {
		h.presence = make(map[string]time.Time)
	}
	h.presence[ip] = time.Now().Add(presenceLease)
	h.publishSnapshotLocked()
}

func (h *hub) watchPresence(ctx context.Context, check func(context.Context, string) bool) {
	var refresh chan struct{}
	for ctx.Err() == nil {
		h.mu.Lock()
		if h.expireLANLocked(time.Now()) {
			h.publishSnapshotLocked()
		}
		candidates := h.phonesLocked()
		h.mu.Unlock()

		next := make(map[string]time.Time)
		var mu sync.Mutex
		var checks sync.WaitGroup
		for _, p := range candidates {
			checks.Go(func() {
				probe, cancel := context.WithTimeout(ctx, 4*time.Second)
				defer cancel()
				if check(probe, p.IP) {
					mu.Lock()
					next[p.IP] = time.Now().Add(presenceLease)
					mu.Unlock()
				}
			})
		}
		checks.Wait()

		h.mu.Lock()
		now := time.Now()
		// In the background, one slow check over a relay must not flip a phone offline: it keeps its lease until
		// the lease runs out. A refresh the owner asked for shows what the phones answer now.
		for _, p := range candidates {
			if _, ok := next[p.IP]; !ok && refresh == nil && now.Before(h.presence[p.IP]) {
				next[p.IP] = h.presence[p.IP]
			}
		}
		changed := !maps.EqualFunc(h.presence, next, func(old, _ time.Time) bool { return now.Before(old) })
		h.presence = next
		if changed {
			h.publishSnapshotLocked()
		}
		h.mu.Unlock()
		if refresh != nil {
			close(refresh)
			refresh = nil
		}

		timer := time.NewTimer(5 * time.Second)
		select {
		case refresh = <-h.presenceChecks:
		case <-timer.C:
		case <-ctx.Done():
		}
		timer.Stop()
	}
}

func (h *hub) refreshPresence(ctx context.Context) bool {
	done := make(chan struct{})
	select {
	case h.presenceChecks <- done:
	case <-ctx.Done():
		return false
	}
	select {
	case <-done:
		return true
	case <-ctx.Done():
		return false
	}
}

// Ask only previously paired hosts. The response carries no device metadata and renews no remote session.
func (ps *proxySet) checkPresence(ctx context.Context, ip string) bool {
	pin := ps.pinFor(ip)
	token := ps.tokens.get(pin)
	if token == "" {
		return false
	}
	addr, target, err := phoneTarget(ip)
	if err != nil {
		return false
	}
	target.Path = "/api/presence"
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, target.String(), nil)
	if err != nil {
		return false
	}
	req.Header.Set("Authorization", "Bearer "+token)
	transport := &http.Transport{
		DialContext: func(ctx context.Context, network, address string) (net.Conn, error) {
			if ps.dialFn == nil && ps.accountless != nil && accountlessPrefix.Contains(addr) {
				port, _ := strconv.ParseUint(target.Port(), 10, 16)
				return ps.accountless.dialPresence(ctx, ip, uint16(port))
			}
			return ps.dial(ctx, network, address)
		},
		TLSClientConfig: &tls.Config{
			MinVersion: tls.VersionTLS12, InsecureSkipVerify: true,
			VerifyPeerCertificate: func(raw [][]byte, _ [][]*x509.Certificate) error {
				return verifyPhoneKey(pin, raw)
			},
		},
		DisableKeepAlives: true,
	}
	res, err := transport.RoundTrip(req)
	if err != nil {
		return false
	}
	defer res.Body.Close()
	return res.StatusCode == http.StatusNoContent && ps.pinFor(ip) == pin && ps.tokens.get(pin) == token
}
