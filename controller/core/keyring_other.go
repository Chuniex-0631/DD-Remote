// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build !darwin && !windows

package core

import (
	"bytes"
	"context"
	"encoding/hex"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"
)

var errNoKey = errors.New("no key")

const secretToolTimeout = 10 * time.Second

// On Linux the key goes to the desktop's Secret Service (GNOME Keyring, KWallet) through secret-tool, the key over
// its stdin. Only where there is no Secret Service does it fall back to an owner-only file in the state
// directory, which keeps the state readable to this user alone but not apart from the directory.

func keyFile(dir, account string) string { return filepath.Join(dir, account+".key") }

func secretTool() string {
	for _, p := range []string{"/usr/bin/secret-tool", "/bin/secret-tool"} {
		if _, err := os.Stat(p); err == nil {
			return p
		}
	}
	path, err := exec.LookPath("secret-tool")
	if err != nil {
		return ""
	}
	return path
}

func loadKey(dir, account string) ([]byte, error) {
	var secretErr error
	if tool := secretTool(); tool != "" {
		ctx, cancel := context.WithTimeout(context.Background(), secretToolTimeout)
		defer cancel()
		var stdout, stderr bytes.Buffer
		cmd := exec.CommandContext(ctx, tool, "lookup", "service", keyService, "account", account)
		cmd.Stdout, cmd.Stderr = &stdout, &stderr
		if err := cmd.Run(); err == nil {
			if key, err := hex.DecodeString(strings.TrimSpace(stdout.String())); err == nil && len(key) == 32 {
				return key, nil
			}
		} else if errors.Is(ctx.Err(), context.DeadlineExceeded) {
			secretErr = errors.New("Secret Service: timed out waiting for keyring")
		} else if msg := strings.TrimSpace(stderr.String()); msg != "" {
			secretErr = fmt.Errorf("Secret Service: %s", msg)
		}
	}
	data, err := os.ReadFile(keyFile(dir, account))
	if err != nil {
		// If Secret Service errored (e.g. locked keyring or D-Bus temporarily unavailable) and sealed state already
		// exists on disk, surface the error instead of silently rotating the key and downgrading to a plaintext file.
		if secretErr != nil && hasSealedState(dir) {
			return nil, secretErr
		}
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
		ctx, cancel := context.WithTimeout(context.Background(), secretToolTimeout)
		defer cancel()
		cmd := exec.CommandContext(ctx, tool, "store", "--label", keyService, "service", keyService, "account", account)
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
		ctx, cancel := context.WithTimeout(context.Background(), secretToolTimeout)
		defer cancel()
		_ = exec.CommandContext(ctx, tool, "clear", "service", keyService, "account", account).Run()
	}
	if err := os.Remove(keyFile(dir, account)); err != nil && !errors.Is(err, os.ErrNotExist) {
		return err
	}
	return nil
}
