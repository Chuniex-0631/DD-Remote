// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build !darwin && !windows

package core

import (
	"bytes"
	"encoding/hex"
	"errors"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
)

var errNoKey = errors.New("no key")

// On Linux the key goes to the desktop's Secret Service (GNOME Keyring, KWallet) through secret-tool, the key over
// its stdin. Only where there is no Secret Service does it fall back to an owner-only file in the state
// directory, which keeps the state readable to this user alone but not apart from the directory.

func keyFile(dir, account string) string { return filepath.Join(dir, account+".key") }

func secretTool() string {
	path, err := exec.LookPath("secret-tool")
	if err != nil {
		return ""
	}
	return path
}

func loadKey(dir, account string) ([]byte, error) {
	if tool := secretTool(); tool != "" {
		var stdout bytes.Buffer
		cmd := exec.Command(tool, "lookup", "service", keyService, "account", account)
		cmd.Stdout = &stdout
		if cmd.Run() == nil {
			if key, err := hex.DecodeString(strings.TrimSpace(stdout.String())); err == nil && len(key) == 32 {
				return key, nil
			}
		}
	}
	data, err := os.ReadFile(keyFile(dir, account))
	if err != nil {
		return nil, errNoKey
	}
	key, err := hex.DecodeString(strings.TrimSpace(string(data)))
	if err != nil || len(key) != 32 {
		return nil, errNoKey
	}
	return key, nil
}

func saveKey(dir, account string, key []byte) error {
	if tool := secretTool(); tool != "" {
		cmd := exec.Command(tool, "store", "--label", keyService, "service", keyService, "account", account)
		cmd.Stdin = strings.NewReader(hex.EncodeToString(key))
		if cmd.Run() == nil {
			_ = os.Remove(keyFile(dir, account))
			return nil
		}
	}
	return writeFileAtomic(keyFile(dir, account), []byte(hex.EncodeToString(key)), 0o600)
}

func deleteKey(dir, account string) error {
	if tool := secretTool(); tool != "" {
		_ = exec.Command(tool, "clear", "service", keyService, "account", account).Run()
	}
	if err := os.Remove(keyFile(dir, account)); err != nil && !errors.Is(err, os.ErrNotExist) {
		return err
	}
	return nil
}
