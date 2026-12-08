// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build windows

package core

import (
	"os"
	"path/filepath"
	"strings"
	"time"

	"golang.org/x/sys/windows"
)

const windowsLockOffset = 0x7FFFFFFF

func tryLockFile(f *os.File) (bool, error) {
	// Lock a non-overlapping byte offset beyond the PID written at offset 0 so another process
	// can read the PID while the mandatory Windows byte-range lock is held.
	ol := windows.Overlapped{Offset: windowsLockOffset}
	err := windows.LockFileEx(windows.Handle(f.Fd()), windows.LOCKFILE_EXCLUSIVE_LOCK|windows.LOCKFILE_FAIL_IMMEDIATELY, 0, 1, 0, &ol)
	if err == nil {
		return true, nil
	}
	if err == windows.ERROR_LOCK_VIOLATION {
		return false, nil
	}
	return false, err
}

func releaseLockFile(f *os.File) error {
	ol := windows.Overlapped{Offset: windowsLockOffset}
	return windows.UnlockFileEx(windows.Handle(f.Fd()), 0, 1, 0, &ol)
}

func verifyCorePID(pid int, dir, procBase string) bool {
	if pid <= 0 || pid == os.Getpid() || procBase == "" {
		return false
	}
	h, err := windows.OpenProcess(windows.PROCESS_QUERY_LIMITED_INFORMATION, false, uint32(pid))
	if err != nil {
		return false
	}
	defer windows.CloseHandle(h)
	buf := make([]uint16, 1024)
	size := uint32(len(buf))
	if err := windows.QueryFullProcessImageName(h, 0, &buf[0], &size); err != nil || size == 0 {
		return false
	}
	exeBase := strings.ToLower(filepath.Base(windows.UTF16ToString(buf[:size])))
	want := strings.ToLower(procBase)
	return exeBase == want || exeBase == want+".exe"
}

func terminatePID(pid int, acquired func() bool, grace time.Duration) bool {
	if pid <= 0 || pid == os.Getpid() {
		return false
	}
	h, err := windows.OpenProcess(windows.PROCESS_TERMINATE|windows.SYNCHRONIZE, false, uint32(pid))
	if err != nil {
		return acquired != nil && acquired()
	}
	defer windows.CloseHandle(h)
	_ = windows.TerminateProcess(h, 0)
	_, _ = windows.WaitForSingleObject(h, uint32(grace.Milliseconds()))
	return acquired == nil || acquired()
}

func terminateMatchingCores(dir, procBase string, grace time.Duration) {}
