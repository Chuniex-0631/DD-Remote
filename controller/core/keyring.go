// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"os"
	"path/filepath"
)

// KeyStore keeps the 32-byte key that seals a core's state directory, under an account name. Load returns nil
// and no error when there is no key yet. Android and iOS give one backed by Android Keystore or the Keychain;
// the desktops use the system's credential store.
type KeyStore interface {
	Load(account string) ([]byte, error)
	Save(account string, key []byte) error
	Delete(account string) error
}

// systemKeys is the desktop's credential store (keyring_*.go).
type systemKeys struct{ dir string }

func (k systemKeys) Load(account string) ([]byte, error) {
	key, err := loadKey(k.dir, account)
	if err == errNoKey {
		return nil, nil
	}
	return key, err
}

func (k systemKeys) Save(account string, key []byte) error { return saveKey(k.dir, account, key) }
func (k systemKeys) Delete(account string) error           { return deleteKey(k.dir, account) }

// stateKey returns the 32-byte key that seals this core's state directory (pairing tokens, Tailscale state). The
// key lives in the operating system's credential store (see keyring_*.go), so a copy of the state directory alone,
// in a backup or synced folder say, is ciphertext. A key that is missing makes a new one; what the old one sealed
// then reads as empty: phones pair again and Tailscale signs in again.
func stateKey(keys KeyStore, dir string) ([]byte, error) {
	account := keyAccount(dir)
	key, err := keys.Load(account)
	if err != nil {
		return nil, err
	}
	if len(key) == 32 {
		return key, nil
	}
	key = make([]byte, 32)
	if _, err := rand.Read(key); err != nil {
		return nil, err
	}
	if err := keys.Save(account, key); err != nil {
		return nil, err
	}
	return key, nil
}

// keyAccount names the key after its state directory, so two installs (a release and a development build) do not
// share one.
func keyAccount(dir string) string {
	if abs, err := filepath.Abs(dir); err == nil {
		dir = abs
	}
	sum := sha256.Sum256([]byte(dir))
	return "state-" + hex.EncodeToString(sum[:8])
}

const keyService = "DD-Remote"

func hasSealedState(dir string) bool {
	for _, name := range []string{"tailnet-state.sealed", "tokens.sealed", "accountless.sealed"} {
		if _, err := os.Stat(filepath.Join(dir, name)); err == nil {
			return true
		}
	}
	return false
}
