// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

// Package ddcore is the shared core for the Android and iOS controllers, which link it as a library (gomobile
// bind): Android as an AAR, iOS as an xcframework. It is the same core the desktops run; only how it is reached
// differs.
package ddcore

import (
	"errors"
	"sync"

	core "ybblab/ddremote-core"
)

// Host is the app around the core. Its key store keeps the key that seals the core's state (Android Keystore,
// the iOS Keychain). Restart is called after the core stopped itself because its pages asked to restart or sign
// out: the app calls Start again and shows the new address.
type Host interface {
	LoadKey(account string) ([]byte, error)
	SaveKey(account string, key []byte) error
	DeleteKey(account string) error
	Restart()
}

var (
	mu      sync.Mutex
	running *core.Core
)

type keys struct{ host Host }

func (k keys) Load(account string) ([]byte, error) {
	key, err := k.host.LoadKey(account)
	if len(key) == 0 {
		key = nil
	}
	return key, err
}
func (k keys) Save(account string, key []byte) error { return k.host.SaveKey(account, key) }
func (k keys) Delete(account string) error           { return k.host.DeleteKey(account) }

// Start starts the core with its state in dir and returns the address of its pages. A core already running is
// stopped first. platform is "android", "ios" or "ipados"; name, model and osName describe this device to phones.
func Start(dir, version, licensesDir, updatesDir, name, platform, model, osName string, host Host) (string, error) {
	if host == nil {
		return "", errors.New("no host")
	}
	Stop()
	prepare(dir)
	c, err := core.Start(core.Options{
		Dir:         dir,
		Version:     version,
		LicensesDir: licensesDir,
		UpdatesDir:  updatesDir,
		Device:      core.Device{Name: name, Platform: platform, Model: model, OS: osName},
		Keys:        keys{host},
		OnRestart: func() {
			mu.Lock()
			running = nil
			mu.Unlock()
			host.Restart()
		},
	})
	if err != nil {
		return "", err
	}
	mu.Lock()
	running = c
	mu.Unlock()
	return c.URL, nil
}

// Stop stops the core, if one runs.
func Stop() {
	mu.Lock()
	c := running
	running = nil
	mu.Unlock()
	if c != nil {
		c.Stop()
	}
}

// SetNetwork gives the core the device's network interfaces and default route, where the system hides them from
// native code (Android). interfaces is a JSON array of {name, index, mtu, up, loopback, addrs: ["ip/bits"]}.
// Other platforms ignore it.
func SetNetwork(interfaces, defaultInterface string) {
	if !setNetwork(interfaces, defaultInterface) {
		return
	}
	mu.Lock()
	c := running
	mu.Unlock()
	if c != nil {
		c.NetworkChanged()
	}
}
