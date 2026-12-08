// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"bytes"
	"context"
	"encoding/hex"
	"errors"
	"fmt"
	"os/exec"
	"strings"
	"time"
)

var errNoKey = errors.New("no key")

const keychainTimeout = 10 * time.Second

// On macOS the key is a generic password in the login Keychain. The core is built without cgo, so it asks
// /usr/bin/security; the key travels over that tool's stdin, never its arguments, where other programs could see it.

func loadKey(_ string, account string) ([]byte, error) {
	ctx, cancel := context.WithTimeout(context.Background(), keychainTimeout)
	defer cancel()
	var stdout, stderr bytes.Buffer
	cmd := exec.CommandContext(ctx, "/usr/bin/security", "find-generic-password", "-s", keyService, "-a", account, "-w")
	cmd.Stdout, cmd.Stderr = &stdout, &stderr
	if err := cmd.Run(); err != nil {
		if errors.Is(ctx.Err(), context.DeadlineExceeded) {
			return nil, errors.New("Keychain: timed out waiting for login Keychain")
		}
		var exit *exec.ExitError
		if errors.As(err, &exit) && exit.ExitCode() == 44 { // errSecItemNotFound
			return nil, errNoKey
		}
		return nil, fmt.Errorf("Keychain: %s", strings.TrimSpace(stderr.String()))
	}
	key, err := hex.DecodeString(strings.TrimSpace(stdout.String()))
	if err != nil || len(key) != 32 {
		return nil, errNoKey
	}
	return key, nil
}

func saveKey(_ string, account string, key []byte) error {
	ctx, cancel := context.WithTimeout(context.Background(), keychainTimeout)
	defer cancel()
	var stderr bytes.Buffer
	cmd := exec.CommandContext(ctx, "/usr/bin/security", "-i")
	cmd.Stdin = strings.NewReader(fmt.Sprintf("add-generic-password -U -s %s -a %s -l %s -w %s\n",
		keyService, account, keyService, hex.EncodeToString(key)))
	cmd.Stderr = &stderr
	if err := cmd.Run(); err != nil || strings.TrimSpace(stderr.String()) != "" {
		if errors.Is(ctx.Err(), context.DeadlineExceeded) {
			return errors.New("Keychain: timed out waiting for login Keychain")
		}
		return fmt.Errorf("Keychain: %s", strings.TrimSpace(stderr.String()))
	}
	return nil
}

func deleteKey(_ string, account string) error {
	ctx, cancel := context.WithTimeout(context.Background(), keychainTimeout)
	defer cancel()
	err := exec.CommandContext(ctx, "/usr/bin/security", "delete-generic-password", "-s", keyService, "-a", account).Run()
	var exit *exec.ExitError
	if errors.As(err, &exit) && exit.ExitCode() == 44 {
		return nil
	}
	return err
}
