// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build unix

package main

import (
	"os"
	"time"
)

// watchParentExit notices the window that started the core going away even when stdin gave no EOF (a hard kill
// or a leaked pipe descriptor).
func watchParentExit(onExit func()) {
	initPPID := os.Getppid()
	if initPPID <= 1 {
		return
	}
	go func() {
		tick := time.NewTicker(1 * time.Second)
		defer tick.Stop()
		for range tick.C {
			if os.Getppid() != initPPID {
				onExit()
				return
			}
		}
	}()
}
