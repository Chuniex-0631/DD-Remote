// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"bytes"
	"encoding/hex"
	"errors"
	"fmt"
	"os/exec"
	"strings"
)

var errNoKey = errors.New("no key")

// On macOS the key is a generic password in the login Keychain. The core is built without cgo, so it asks
// /usr/bin/security; the key travels over that tool's stdin, never its arguments, where other programs could see it.

func loadKey(_ string, account string) ([]byte, error) {
	var stdout, stderr bytes.Buffer
	cmd := exec.Command("/usr/bin/security", "find-generic-password", "-s", keyService, "-a", account, "-w")
	cmd.Stdout, cmd.Stderr = &stdout, &stderr
	if err := cmd.Run(); err != nil {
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
	var stderr bytes.Buffer
	cmd := exec.Command("/usr/bin/security", "-i")
	cmd.Stdin = strings.NewReader(fmt.Sprintf("add-generic-password -U -s %s -a %s -l %s -w %s\n",
		keyService, account, keyService, hex.EncodeToString(key)))
	cmd.Stderr = &stderr
	if err := cmd.Run(); err != nil || strings.TrimSpace(stderr.String()) != "" {
		return fmt.Errorf("Keychain: %s", strings.TrimSpace(stderr.String()))
	}
	return nil
}

func deleteKey(_ string, account string) error {
	err := exec.Command("/usr/bin/security", "delete-generic-password", "-s", keyService, "-a", account).Run()
	var exit *exec.ExitError
	if errors.As(err, &exit) && exit.ExitCode() == 44 {
		return nil
	}
	return err
}
