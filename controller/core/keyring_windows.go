// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"unsafe"

	"golang.org/x/sys/windows"
)

var errNoKey = errors.New("no key")

// On Windows the key is kept in the state directory protected by DPAPI for the signed-in user: only that user's
// logon can unprotect it, so the file is useless copied to another account or machine.

func keyFile(dir, account string) string { return filepath.Join(dir, account+".dpapi") }

func loadKey(dir, account string) ([]byte, error) {
	data, err := os.ReadFile(keyFile(dir, account))
	if errors.Is(err, os.ErrNotExist) {
		return nil, errNoKey
	}
	if err != nil {
		return nil, err
	}
	key, err := dpapi(data, false)
	if err != nil {
		if hasSealedState(dir) {
			return nil, fmt.Errorf("DPAPI: %w", err)
		}
		return nil, errNoKey
	}
	if len(key) != 32 {
		return nil, errNoKey
	}
	return key, nil
}

func saveKey(dir, account string, key []byte) error {
	sealed, err := dpapi(key, true)
	if err != nil {
		return err
	}
	return writeFileAtomic(keyFile(dir, account), sealed, 0o600)
}

func dpapi(data []byte, protect bool) ([]byte, error) {
	if len(data) == 0 {
		return nil, errors.New("empty")
	}
	in := windows.DataBlob{Size: uint32(len(data)), Data: &data[0]}
	entropy := []byte(keyService)
	extra := windows.DataBlob{Size: uint32(len(entropy)), Data: &entropy[0]}
	var out windows.DataBlob
	var err error
	if protect {
		err = windows.CryptProtectData(&in, nil, &extra, 0, nil, windows.CRYPTPROTECT_UI_FORBIDDEN, &out)
	} else {
		err = windows.CryptUnprotectData(&in, nil, &extra, 0, nil, windows.CRYPTPROTECT_UI_FORBIDDEN, &out)
	}
	if err != nil {
		return nil, err
	}
	defer windows.LocalFree(windows.Handle(unsafe.Pointer(out.Data)))
	return append([]byte(nil), unsafe.Slice(out.Data, out.Size)...), nil
}

func deleteKey(dir, account string) error {
	if err := os.Remove(keyFile(dir, account)); err != nil && !errors.Is(err, os.ErrNotExist) {
		return err
	}
	return nil
}
