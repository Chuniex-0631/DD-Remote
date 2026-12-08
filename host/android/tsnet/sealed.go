// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package main

import (
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"sync"

	"tailscale.com/ipn"
)

// The desktop core keeps the same store in controller/core/sealed.go; change both together.

const sealVersion = 1

// sealBox is AES-256-GCM with a fresh random 96-bit nonce per record, bound to a label as associated data so a
// record sealed for one purpose cannot be passed off as another. Layout: version byte, nonce, ciphertext and tag.
type sealBox struct {
	aead cipher.AEAD
	aad  []byte
}

func newSealBox(key []byte, label string) (*sealBox, error) {
	if len(key) != 32 {
		return nil, errors.New("the key must be 32 bytes")
	}
	block, err := aes.NewCipher(key)
	if err != nil {
		return nil, err
	}
	aead, err := cipher.NewGCM(block)
	if err != nil {
		return nil, err
	}
	return &sealBox{aead: aead, aad: []byte("ddremote/" + label + "/v1")}, nil
}

func (b *sealBox) seal(plain []byte) []byte {
	nonce := make([]byte, b.aead.NonceSize())
	if _, err := rand.Read(nonce); err != nil {
		panic(err)
	}
	out := append([]byte{sealVersion}, nonce...)
	return b.aead.Seal(out, nonce, plain, b.aad)
}

func (b *sealBox) open(sealed []byte) ([]byte, error) {
	n := b.aead.NonceSize()
	if len(sealed) < 1+n+b.aead.Overhead() || sealed[0] != sealVersion {
		return nil, errors.New("unknown record")
	}
	return b.aead.Open(nil, sealed[1:1+n], sealed[1+n:], b.aad)
}

// sealedStore is the Tailscale state (node and machine keys, login, prefs) as one sealed file. tsnet's own
// FileStore writes it in the clear as tailscaled.state. A file this key cannot open (another key, damage) starts
// an empty state: the node signs in again rather than running on something it cannot trust.
type sealedStore struct {
	mu    sync.Mutex
	path  string
	box   *sealBox
	state map[ipn.StateKey][]byte
}

func openSealedStore(path string, key []byte) (*sealedStore, error) {
	box, err := newSealBox(key, "tailnet-state")
	if err != nil {
		return nil, err
	}
	s := &sealedStore{path: path, box: box, state: map[ipn.StateKey][]byte{}}
	data, err := os.ReadFile(path)
	switch {
	case errors.Is(err, os.ErrNotExist):
	case err != nil:
		return nil, err
	default:
		if plain, err := box.open(data); err == nil {
			_ = json.Unmarshal(plain, &s.state)
			clear(plain)
		}
	}
	return s, nil
}

func (s *sealedStore) String() string { return "sealedStore" }

func (s *sealedStore) ReadState(id ipn.StateKey) ([]byte, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	v, ok := s.state[id]
	if !ok {
		return nil, ipn.ErrStateNotExist
	}
	return append([]byte(nil), v...), nil
}

func (s *sealedStore) WriteState(id ipn.StateKey, bs []byte) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	prev, had := s.state[id]
	if bs == nil {
		delete(s.state, id)
	} else {
		s.state[id] = append([]byte(nil), bs...)
	}
	plain, err := json.Marshal(s.state)
	if err != nil {
		if had {
			s.state[id] = prev
		} else {
			delete(s.state, id)
		}
		return err
	}
	sealed := s.box.seal(plain)
	clear(plain)
	if err := writeFileAtomic(s.path, sealed, 0o600); err != nil {
		if had {
			s.state[id] = prev
		} else {
			delete(s.state, id)
		}
		return err
	}
	return nil
}

func writeFileAtomic(path string, data []byte, perm os.FileMode) error {
	tmp, err := os.CreateTemp(filepath.Dir(path), ".tmp-*")
	if err != nil {
		return err
	}
	defer os.Remove(tmp.Name())
	if err := tmp.Chmod(perm); err != nil {
		tmp.Close()
		return err
	}
	if _, err := tmp.Write(data); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Sync(); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	return os.Rename(tmp.Name(), path)
}
