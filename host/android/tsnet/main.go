// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

// Command tsnet-helper joins a tailnet from user space (no VPN permission, no Tailscale app) and forwards the
// tailnet port to the DD-Remote server on this phone. The app starts it as a child process and talks to it
// with one JSON object per line on stdout. It exits when its stdin closes, so it never outlives the app.
package main

import (
	"bufio"
	"context"
	"encoding/hex"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"net"
	"net/netip"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"time"

	"tailscale.com/client/local"
	"tailscale.com/envknob"
	"tailscale.com/ipn"
	"tailscale.com/net/netmon"
	"tailscale.com/net/netns"
	"tailscale.com/tsnet"
)

var (
	out          sync.Mutex
	bridgeMu     sync.RWMutex
	bridgeSecret []byte
)

func emit(event map[string]any) {
	line, _ := json.Marshal(event)
	out.Lock()
	defer out.Unlock()
	fmt.Println(string(line))
}

func main() {
	dir := flag.String("dir", "", "state directory (kept between runs, holds the login)")
	hostname := flag.String("hostname", "dd-remote-phone", "device name on the tailnet")
	forward := flag.String("forward", "127.0.0.1:47820", "local server that tailnet peers reach")
	port := flag.String("port", "47820", "tailnet port to listen on")
	defaultInterface := flag.String("default-interface", "", "Android default network interface")
	accountless := flag.Bool("accountless", false, "enable accountless remote access")
	flag.Parse()
	if *dir == "" {
		fmt.Fprintln(os.Stderr, "-dir is required")
		os.Exit(2)
	}

	lock, err := acquireHelperLock(*dir)
	if err != nil {
		emit(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}

	// Android does not let an app list its network interfaces, so the app writes them to a file (it can) and we
	// read that. Tailscale's own Android app does the same through a hook.
	listFile := filepath.Join(*dir, "interfaces.json")
	netmon.RegisterInterfaceGetter(func() ([]netmon.Interface, error) { return readInterfaces(listFile) })
	setDefaultInterface(*defaultInterface)

	// Without this, tsnet binds its sockets to the physical interface and cannot reach Tailscale on a device
	// whose proxy or VPN tool captures traffic with a virtual interface and fake addresses.
	netns.SetEnabled(false)

	// Tailscale's client uploads its logs to Tailscale's log server unless told not to. DD-Remote promises that
	// no server sees the owner's data, so the helper opts out before tsnet reads the setting.
	envknob.SetNoLogsNoSupport()
	// Tailscale may also cache the tailnet's device list on disk in the clear; keep it in memory only (an
	// existing cache is deleted).
	envknob.Setenv("TS_USE_CACHED_NETMAP", "false")

	// The app's first line carries the keys, before anything touches the state: the 32-byte key that seals the
	// Tailscale state (the app keeps it wrapped by Android Keystore) and the loopback bridge secret.
	commands := bufio.NewScanner(os.Stdin)
	commands.Buffer(make([]byte, 0, 64<<10), 1<<20)
	stateKey, err := readInit(commands)
	if err != nil {
		lock.release()
		emit(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}
	if *accountless {
		defer clear(stateKey)
		if err := runAccountless(commands, *dir, *forward, *port, *defaultInterface, stateKey); err != nil {
			emit(map[string]any{"type": "error", "message": "accountless connection unavailable"})
		}
		lock.release()
		return
	}
	// Earlier builds let tsnet keep the node and machine keys in the clear; that file is erased, never read.
	_ = os.Remove(filepath.Join(*dir, "tailscaled.state"))
	store, err := openSealedStore(filepath.Join(*dir, "tailnet-state.sealed"), stateKey)
	clear(stateKey)
	if err != nil {
		lock.release()
		emit(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}

	discard := func(string, ...any) {}
	s := &tsnet.Server{Dir: *dir, Store: store, Hostname: *hostname, Logf: discard, UserLogf: discard}
	var shutdownOnce sync.Once
	shutdown := func() {
		shutdownOnce.Do(func() {
			closed := make(chan struct{})
			go func() {
				_ = s.Close()
				close(closed)
			}()
			select {
			case <-closed:
			case <-time.After(1200 * time.Millisecond):
			}
			lock.release()
			os.Exit(0)
		})
	}
	watchParentExit(shutdown)
	sigCh := make(chan os.Signal, 2)
	signal.Notify(sigCh, os.Interrupt, syscall.SIGTERM)
	go func() {
		<-sigCh
		shutdown()
	}()
	emit(map[string]any{"type": "state", "state": "Starting"})
	if err := s.Start(); err != nil {
		lock.release()
		emit(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}
	lc, err := s.LocalClient()
	if err != nil {
		lock.release()
		emit(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}
	go readCommands(commands, s, lc, shutdown) // the app closes our stdin to stop us
	go func() {
		for {
			watcher, err := lc.WatchIPNBus(context.Background(), ipn.NotifyInitialState|ipn.NotifyNoPrivateKeys)
			if err != nil {
				time.Sleep(2 * time.Second)
				continue
			}
			for {
				n, err := watcher.Next()
				if err != nil {
					break
				}
				if n.BrowseToURL != nil {
					emit(map[string]any{"type": "login", "url": *n.BrowseToURL})
				}
				if n.State != nil {
					emit(map[string]any{"type": "state", "state": n.State.String()})
				}
			}
			watcher.Close()
		}
	}()

	st, err := s.Up(context.Background())
	if err != nil {
		emit(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}
	var ips []string
	for _, ip := range st.TailscaleIPs {
		ips = append(ips, ip.String())
	}
	dns := ""
	if st.Self != nil {
		dns = st.Self.DNSName
	}
	listener, err := s.Listen("tcp", ":"+*port)
	if err != nil {
		emit(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}
	emit(map[string]any{"type": "up", "ips": ips, "dns": dns, "port": *port})

	connections := make(chan struct{}, 64)
	for {
		c, err := listener.Accept()
		if err != nil {
			emit(map[string]any{"type": "error", "message": err.Error()})
			os.Exit(1)
		}
		select {
		case connections <- struct{}{}:
		default:
			_ = c.Close()
			continue
		}
		go func() {
			defer func() { <-connections }()
			defer c.Close()
			ra := c.RemoteAddr()
			if ra == nil || !peerAllowed(lc, ra.String()) {
				if ra != nil {
					emit(map[string]any{"type": "peer_rejected"})
				}
				return
			}
			forwardConnection(c, *forward)
		}()
	}
}

// forwardConnection authenticates the hop to the phone's HTTPS server and preserves the peer address.
func forwardConnection(c net.Conn, target string) {
	ra := c.RemoteAddr()
	if ra == nil {
		return
	}
	addr, err := netip.ParseAddrPort(ra.String())
	if err != nil || !addr.Addr().IsValid() || addr.Addr().IsUnspecified() {
		return
	}
	peer := addr.Addr().As16()
	forwardBridge(c, target, peer[:])
}

func forwardBridge(c net.Conn, target string, peer []byte) {
	bridgeMu.RLock()
	secret := bridgeSecret
	bridgeMu.RUnlock()
	if len(secret) != 32 {
		return
	}
	upstream, err := net.DialTimeout("tcp", target, 5*time.Second)
	if err != nil {
		return
	}
	defer upstream.Close()
	header := append(append(make([]byte, 0, len(secret)+len(peer)), secret...), peer...)
	if _, err := upstream.Write(header); err != nil {
		return
	}
	go func() {
		_, _ = io.Copy(upstream, c)
		_ = upstream.Close()
	}()
	_, _ = io.Copy(c, upstream)
}

// readInit reads the app's first line: {"cmd":"init","stateKey":"<64 hex>","secret":"<64 hex>"}.
func readInit(scanner *bufio.Scanner) ([]byte, error) {
	if !scanner.Scan() {
		return nil, errors.New("the app sent no keys")
	}
	var first struct {
		Cmd      string `json:"cmd"`
		StateKey string `json:"stateKey"`
		Secret   string `json:"secret"`
	}
	if err := json.Unmarshal(scanner.Bytes(), &first); err != nil || first.Cmd != "init" {
		return nil, errors.New("the app's first line is not init")
	}
	key, err := hex.DecodeString(strings.TrimSpace(first.StateKey))
	if err != nil || len(key) != 32 {
		return nil, errors.New("the state key is not 32 bytes")
	}
	secret, err := hex.DecodeString(strings.TrimSpace(first.Secret))
	if err != nil || len(secret) != 32 {
		return nil, errors.New("the bridge secret is not 32 bytes")
	}
	bridgeMu.Lock()
	bridgeSecret = secret
	bridgeMu.Unlock()
	return key, nil
}

// readCommands handles the app's commands, one JSON object per line, and exits when stdin closes.
// "network" says the phone's network changed (Wi-Fi to mobile data, say): Android gives this process no way to
// notice, so the app tells us and we re-read the interfaces and rebind at once instead of on the next poll.
// "logout" signs this device out of the tailnet (it disappears from the account) and exits.
func readCommands(scanner *bufio.Scanner, s *tsnet.Server, lc *local.Client, shutdown func()) {
	for scanner.Scan() {
		var cmd struct {
			Cmd              string `json:"cmd"`
			DefaultInterface string `json:"defaultInterface"`
		}
		if json.Unmarshal(scanner.Bytes(), &cmd) != nil {
			continue
		}
		if cmd.Cmd == "network" {
			setDefaultInterface(cmd.DefaultInterface)
			if mon, ok := s.Sys().NetMon.GetOK(); ok {
				mon.InjectEvent()
			}
			continue
		}
		if cmd.Cmd == "logout" {
			ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
			err := lc.Logout(ctx)
			cancel()
			if err != nil {
				emit(map[string]any{"type": "error", "message": err.Error()})
			}
			emit(map[string]any{"type": "logged_out"})
			shutdown()
		}
	}
	shutdown()
}

type ifaceEntry struct {
	Name  string   `json:"name"`
	Index int      `json:"index"`
	MTU   int      `json:"mtu"`
	Up    bool     `json:"up"`
	Loop  bool     `json:"loopback"`
	Addrs []string `json:"addrs"` // CIDR, e.g. "192.168.1.5/24"
}

func readInterfaces(path string) ([]netmon.Interface, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	var entries []ifaceEntry
	if err := json.Unmarshal(data, &entries); err != nil {
		return nil, err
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
	return list, nil
}
