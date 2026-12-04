// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package main

import (
	"bytes"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"time"
)

const tsnetLockName = "tsnet.lock"

type helperLock struct {
	file *os.File
}

// acquireHelperLock ensures only one tsnet-helper runs against dir at a time so an orphaned
// helper never fights a restarted instance over the same Tailscale node identity.
func acquireHelperLock(dir string) (*helperLock, error) {
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	lockPath := filepath.Join(dir, tsnetLockName)
	f, err := os.OpenFile(lockPath, os.O_CREATE|os.O_RDWR, 0o600)
	if err != nil {
		return nil, err
	}
	_ = f.Chmod(0o600)

	locked, err := tryFlock(f)
	if err != nil {
		f.Close()
		return nil, err
	}
	if !locked {
		deadline := time.Now().Add(4 * time.Second)
		for time.Now().Before(deadline) {
			pid := readHelperLockPID(lockPath)
			if pid > 1 && pid != os.Getpid() && verifyHelperPID(pid, dir) {
				_ = syscall.Kill(pid, syscall.SIGTERM)
				termDeadline := time.Now().Add(1200 * time.Millisecond)
				for time.Now().Before(termDeadline) {
					if ok, _ := tryFlock(f); ok {
						locked = true
						break
					}
					time.Sleep(40 * time.Millisecond)
				}
				if locked {
					break
				}
				_ = syscall.Kill(pid, syscall.SIGKILL)
				killDeadline := time.Now().Add(1200 * time.Millisecond)
				for time.Now().Before(killDeadline) {
					if ok, _ := tryFlock(f); ok {
						locked = true
						break
					}
					time.Sleep(40 * time.Millisecond)
				}
				if locked {
					break
				}
			}
			if ok, _ := tryFlock(f); ok {
				locked = true
				break
			}
			time.Sleep(50 * time.Millisecond)
		}
	}
	if !locked {
		f.Close()
		return nil, fmt.Errorf("tailnet state directory is still held by another helper")
	}
	if err := f.Truncate(0); err == nil {
		_, _ = f.Seek(0, io.SeekStart)
		_, _ = fmt.Fprintf(f, "%d\n", os.Getpid())
		_ = f.Sync()
	}
	return &helperLock{file: f}, nil
}

func (l *helperLock) release() {
	if l == nil || l.file == nil {
		return
	}
	_ = syscall.Flock(int(l.file.Fd()), syscall.LOCK_UN)
	_ = l.file.Close()
	l.file = nil
}

func tryFlock(f *os.File) (bool, error) {
	err := syscall.Flock(int(f.Fd()), syscall.LOCK_EX|syscall.LOCK_NB)
	if err == nil {
		return true, nil
	}
	if errors.Is(err, syscall.EWOULDBLOCK) || errors.Is(err, syscall.EAGAIN) {
		return false, nil
	}
	return false, err
}

func readHelperLockPID(path string) int {
	data, err := os.ReadFile(path)
	if err != nil {
		return 0
	}
	pid, err := strconv.Atoi(strings.TrimSpace(string(data)))
	if err != nil || pid <= 0 {
		return 0
	}
	return pid
}

func helperExecBase() string {
	if exe, err := os.Executable(); err == nil && exe != "" {
		return filepath.Base(exe)
	}
	return "libtsnet.so"
}

func verifyHelperPID(pid int, dir string) bool {
	if pid <= 1 || pid == os.Getpid() {
		return false
	}
	raw, err := os.ReadFile(fmt.Sprintf("/proc/%d/cmdline", pid))
	if err != nil || len(raw) == 0 {
		return false
	}
	return cmdlineMatchesHelper(raw, helperExecBase(), dir)
}

func cmdlineMatchesHelper(raw []byte, wantBase, wantDir string) bool {
	if wantBase == "" || wantDir == "" {
		return false
	}
	parts := bytes.Split(raw, []byte{0})
	args := make([]string, 0, len(parts))
	for _, p := range parts {
		if len(p) > 0 {
			args = append(args, string(p))
		}
	}
	if len(args) < 2 || filepath.Base(args[0]) != wantBase {
		return false
	}
	for i := 1; i < len(args); i++ {
		arg := args[i]
		if (arg == "-dir" || arg == "--dir") && i+1 < len(args) {
			return sameHelperDir(args[i+1], wantDir)
		}
		if val, ok := strings.CutPrefix(arg, "-dir="); ok {
			return sameHelperDir(val, wantDir)
		}
		if val, ok := strings.CutPrefix(arg, "--dir="); ok {
			return sameHelperDir(val, wantDir)
		}
	}
	return false
}

func sameHelperDir(a, b string) bool {
	ca := filepath.Clean(strings.TrimSpace(a))
	cb := filepath.Clean(strings.TrimSpace(b))
	if ca == "" || cb == "" {
		return false
	}
	if ca == cb {
		return true
	}
	ra, errA := filepath.EvalSymlinks(ca)
	rb, errB := filepath.EvalSymlinks(cb)
	return errA == nil && errB == nil && ra == rb
}

func watchParentExit(onExit func()) {
	initPPID := os.Getppid()
	if initPPID <= 1 {
		return
	}
	go func() {
		tick := time.NewTicker(2 * time.Second)
		defer tick.Stop()
		for range tick.C {
			if os.Getppid() != initPPID {
				onExit()
				return
			}
		}
	}()
}
