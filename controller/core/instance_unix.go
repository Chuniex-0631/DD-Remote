// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build unix

package core

import (
	"errors"
	"os"
	"os/exec"
	"strconv"
	"strings"
	"syscall"
	"time"
)

func tryLockFile(f *os.File) (bool, error) {
	err := syscall.Flock(int(f.Fd()), syscall.LOCK_EX|syscall.LOCK_NB)
	if err == nil {
		return true, nil
	}
	if errors.Is(err, syscall.EWOULDBLOCK) || errors.Is(err, syscall.EAGAIN) {
		return false, nil
	}
	return false, err
}

func releaseLockFile(f *os.File) error {
	return syscall.Flock(int(f.Fd()), syscall.LOCK_UN)
}

func psBinary() string {
	if _, err := os.Stat("/bin/ps"); err == nil {
		return "/bin/ps"
	}
	return "ps"
}

func verifyCorePID(pid int, dir, procBase string) bool {
	if pid <= 1 || pid == os.Getpid() {
		return false
	}
	out, err := exec.Command(psBinary(), "-ww", "-p", strconv.Itoa(pid), "-o", "uid=,command=").Output()
	if err != nil {
		return false
	}
	line := strings.TrimSpace(string(out))
	if line == "" {
		return false
	}
	uidStr, cmd, ok := cutFirstField(line)
	if !ok {
		return false
	}
	uid, err := strconv.Atoi(uidStr)
	if err != nil || uid != os.Getuid() {
		return false
	}
	return commandMatchesCoreDir(cmd, dir, procBase)
}

func findMatchingCorePIDs(dir, procBase string) []int {
	out, err := exec.Command(psBinary(), "-awwx", "-o", "pid=,uid=,command=").Output()
	if err != nil {
		return nil
	}
	self := os.Getpid()
	wantUID := os.Getuid()
	var pids []int
	for _, raw := range strings.Split(string(out), "\n") {
		line := strings.TrimSpace(raw)
		if line == "" {
			continue
		}
		pidStr, rest, ok := cutFirstField(line)
		if !ok {
			continue
		}
		uidStr, cmd, ok := cutFirstField(rest)
		if !ok {
			continue
		}
		pid, err1 := strconv.Atoi(pidStr)
		uid, err2 := strconv.Atoi(uidStr)
		if err1 != nil || err2 != nil || pid <= 1 || pid == self || uid != wantUID {
			continue
		}
		if commandMatchesCoreDir(cmd, dir, procBase) {
			pids = append(pids, pid)
		}
	}
	return pids
}

func cutFirstField(s string) (field, rest string, ok bool) {
	s = strings.TrimSpace(s)
	if s == "" {
		return "", "", false
	}
	i := strings.IndexAny(s, " \t")
	if i < 0 {
		return s, "", false
	}
	return s[:i], strings.TrimSpace(s[i+1:]), true
}

func processGone(pid int) bool {
	err := syscall.Kill(pid, 0)
	return errors.Is(err, syscall.ESRCH)
}

func terminatePID(pid int, acquired func() bool, grace time.Duration) bool {
	if pid <= 1 || pid == os.Getpid() {
		return false
	}
	if err := syscall.Kill(pid, syscall.SIGTERM); err != nil && !errors.Is(err, syscall.ESRCH) {
		return false
	}
	deadline := time.Now().Add(grace)
	for time.Now().Before(deadline) {
		if acquired != nil && acquired() {
			return true
		}
		if processGone(pid) {
			return acquired == nil || acquired()
		}
		time.Sleep(40 * time.Millisecond)
	}
	_ = syscall.Kill(pid, syscall.SIGKILL)
	killDeadline := time.Now().Add(grace)
	for time.Now().Before(killDeadline) {
		if acquired != nil && acquired() {
			return true
		}
		if processGone(pid) {
			return acquired == nil || acquired()
		}
		time.Sleep(40 * time.Millisecond)
	}
	return acquired != nil && acquired()
}

func terminateMatchingCores(dir, procBase string, grace time.Duration) {
	for _, pid := range findMatchingCorePIDs(dir, procBase) {
		terminatePID(pid, nil, grace)
	}
}
