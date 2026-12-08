// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"context"
	"net/netip"
	"net/url"
	"slices"
	"time"
)

func (ps *proxySet) endpoint(address string) string {
	addr, err := netip.ParseAddr(address)
	if err != nil {
		return ""
	}
	ps.mu.Lock()
	p := ps.byIP[addr]
	ps.mu.Unlock()
	if p == nil {
		return ""
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	return p.target.Hostname()
}

func (ps *proxySet) reroute(ctx context.Context, address string) (string, bool) {
	anchor, err := netip.ParseAddr(address)
	if err != nil || ps.hub == nil {
		return "", false
	}
	expected := ps.pinFor(address)
	ps.mu.Lock()
	p := ps.byIP[anchor]
	ps.mu.Unlock()
	if p == nil || expected == "" || !p.routeMu.TryLock() {
		return "", false
	}
	defer p.routeMu.Unlock()
	ctx, cancel := context.WithCancel(ctx)
	defer cancel()
	pins := make(map[string]string)
	for _, entry := range ps.allPins() {
		pins[entry.IP] = entry.Pin
	}
	p.mu.Lock()
	current := p.target.Hostname()
	p.mu.Unlock()

	ps.hub.mu.Lock()
	phones := ps.hub.phonesLocked()
	ps.hub.mu.Unlock()
	// Discovery can expire while a session over the same Wi-Fi still works.
	// Probe the current LAN address before switching away from it.
	if addr, err := netip.ParseAddr(current); err == nil && lanAddress(addr) &&
		!slices.ContainsFunc(phones, func(p phone) bool { return p.IP == current && p.Online && p.Route == "lan" }) {
		phones = append(phones, phone{IP: current, Online: true, Route: "lan"})
	}
	// Prefer an available LAN route. On the same transport, keep a working endpoint.
	slices.SortStableFunc(phones, func(a, b phone) int {
		rank := func(p phone) int {
			if p.Route == "lan" {
				if p.IP == current {
					return 0
				}
				if pins[p.IP] == expected {
					return 1
				}
				return 2
			}
			if p.IP == current {
				return 3
			}
			if pins[p.IP] == expected {
				return 4
			}
			return 5
		}
		return rank(a) - rank(b)
	})
	type probeResult struct {
		index int
		ok    bool
	}
	results := make(chan probeResult, len(phones))
	var targets []*url.URL
	for _, phone := range phones {
		if !phone.Online && phone.Route != "accountless" {
			continue
		}
		if accountlessPrefix.Contains(anchor) && phone.Route != "lan" {
			continue
		}
		if known := pins[phone.IP]; known != "" && known != expected {
			continue
		}
		_, target, err := phoneTarget(phone.IP)
		if err != nil {
			continue
		}
		idx := len(targets)
		targets = append(targets, target)
		go func(i int, ip string) {
			pctx, pcancel := context.WithTimeout(ctx, 1600*time.Millisecond)
			defer pcancel()
			pin, err := ps.probeKey(pctx, ip)
			results <- probeResult{index: i, ok: err == nil && pin == expected}
		}(idx, phone.IP)
		if len(targets) == 12 {
			break
		}
	}
	// Pick the highest-ranked candidate that responds. If a lower-ranked route (e.g., Tailscale) is already ready
	// while a higher-ranked route (e.g., a blackholed LAN IP) has not answered, wait only a brief grace window
	// before switching to the ready route instead of stalling for the full 1600ms timeout.
	done := make([]bool, len(targets))
	ok := make([]bool, len(targets))
	remaining := len(targets)
	bestOK := -1
	var grace <-chan time.Time
	var graceTimer *time.Timer
	defer func() {
		if graceTimer != nil {
			graceTimer.Stop()
		}
	}()
	for remaining > 0 {
		// Check whether every candidate ranked ahead of bestOK has already finished.
		if bestOK >= 0 {
			higherPending := false
			for i := 0; i < bestOK; i++ {
				if !done[i] {
					higherPending = true
					break
				}
			}
			if !higherPending {
				return ps.setRoute(anchor, p, targets[bestOK])
			}
			if graceTimer == nil {
				graceTimer = time.NewTimer(400 * time.Millisecond)
				grace = graceTimer.C
			}
		}
		select {
		case <-ctx.Done():
			return "", false
		case <-grace:
			if bestOK >= 0 {
				return ps.setRoute(anchor, p, targets[bestOK])
			}
		case r := <-results:
			remaining--
			done[r.index] = true
			ok[r.index] = r.ok
			if r.ok && (bestOK < 0 || r.index < bestOK) {
				bestOK = r.index
			}
		}
	}
	if bestOK >= 0 {
		return ps.setRoute(anchor, p, targets[bestOK])
	}
	if accountlessPrefix.Contains(anchor) {
		_, target, err := phoneTarget(address)
		if err == nil {
			return ps.setRoute(anchor, p, target)
		}
	}

	return "", false
}

func (ps *proxySet) setRoute(anchor netip.Addr, p *proxy, target *url.URL) (string, bool) {
	ps.mu.Lock()
	if ps.byIP[anchor] != p {
		ps.mu.Unlock()
		return "", false
	}
	p.mu.Lock()
	changed := p.target.Host != target.Host
	p.target = target
	p.mu.Unlock()
	ps.mu.Unlock()
	if changed {
		p.transport.CloseIdleConnections()
	}
	return target.Hostname(), changed
}
