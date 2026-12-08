// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

const instanceLockName = "core.lock"

// instanceLock holds an exclusive OS lock on <dir>/core.lock so two ddremote-core processes
// never share the same Tailscale state directory (which corrupts endpoints and forces DERP relay).
type instanceLock struct {
	file *os.File
	path string
}

// acquireInstanceLockFor ensures only this process owns dir. When the core runs as its own program (procBase,
// e.g. "ddremote-core"), a previous copy (including an orphan from a prior crash or unmounted app bundle) that
// still holds the lock or uses the same -dir is terminated cleanly (SIGTERM, then SIGKILL on timeout) first.
// Inside an app (procBase empty) a held lock means another copy of the app is running: ErrInUse.
func acquireInstanceLockFor(dir, procBase string) (*instanceLock, error) {
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	lockPath := filepath.Join(dir, instanceLockName)
	f, err := os.OpenFile(lockPath, os.O_CREATE|os.O_RDWR, 0o600)
	if err != nil {
		return nil, err
	}
	_ = f.Chmod(0o600)

	locked, err := tryLockFile(f)
	if err != nil {
		f.Close()
		return nil, err
	}
	if !locked && procBase == "" {
		f.Close()
		return nil, ErrInUse
	}
	if !locked {
		locked, err = takeOverInstanceLock(f, lockPath, dir, procBase)
		if err != nil {
			f.Close()
			return nil, err
		}
		if !locked {
			f.Close()
			return nil, fmt.Errorf("state directory %q is still held by another process", dir)
		}
	}

	// Also clean up any legacy ddremote-core started before core.lock existed that shares the same -dir.
	if procBase != "" {
		terminateMatchingCores(dir, procBase, 1500*time.Millisecond)
	}

	if err := writeLockPID(f, os.Getpid()); err != nil {
		releaseLockFile(f)
		f.Close()
		return nil, err
	}
	return &instanceLock{file: f, path: lockPath}, nil
}

func takeOverInstanceLock(f *os.File, lockPath, dir, procBase string) (bool, error) {
	deadline := time.Now().Add(5 * time.Second)
	triedScan := false
	for time.Now().Before(deadline) {
		pid := readLockPID(lockPath)
		if pid > 1 && pid != os.Getpid() && verifyCorePID(pid, dir, procBase) {
			if terminatePID(pid, func() bool {
				ok, _ := tryLockFile(f)
				return ok
			}, 1500*time.Millisecond) {
				return true, nil
			}
		} else if !triedScan {
			// Give a concurrent startup a brief moment to write its PID before scanning ps.
			time.Sleep(100 * time.Millisecond)
			if ok, err := tryLockFile(f); err != nil || ok {
				return ok, err
			}
			pid = readLockPID(lockPath)
			if pid > 1 && pid != os.Getpid() && verifyCorePID(pid, dir, procBase) {
				continue
			}
			triedScan = true
			terminateMatchingCores(dir, procBase, 1500*time.Millisecond)
		}
		if ok, err := tryLockFile(f); err != nil || ok {
			return ok, err
		}
		time.Sleep(50 * time.Millisecond)
	}
	return tryLockFile(f)
}

func (l *instanceLock) release() {
	if l == nil || l.file == nil {
		return
	}
	_ = releaseLockFile(l.file)
	_ = l.file.Close()
	l.file = nil
}

func readLockPID(path string) int {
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

func writeLockPID(f *os.File, pid int) error {
	if err := f.Truncate(0); err != nil {
		return err
	}
	if _, err := f.Seek(0, io.SeekStart); err != nil {
		return err
	}
	if _, err := fmt.Fprintf(f, "%d\n", pid); err != nil {
		return err
	}
	return f.Sync()
}

func sameDir(a, b string) bool {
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
	if errA == nil && errB == nil && ra == rb {
		return true
	}
	return false
}

// commandMatchesCoreDir returns true when a process command line runs allowedBase with -dir pointing to wantDir.
// Handles spaces in both the executable path and the state directory path (e.g. "~/Library/Application Support/...").
func commandMatchesCoreDir(cmdLine, wantDir, allowedBase string) bool {
	if allowedBase == "" || wantDir == "" {
		return false
	}
	line := strings.TrimSpace(cmdLine)
	if line == "" {
		return false
	}
	// Locate the -dir / --dir flag token.
	markers := []string{" -dir ", " --dir ", " -dir=", " --dir=", "\t-dir ", "\t--dir "}
	idx := -1
	markerLen := 0
	for _, m := range markers {
		if pos := strings.Index(line, m); pos >= 0 && (idx < 0 || pos < idx) {
			idx = pos
			markerLen = len(m)
		}
	}
	if idx < 0 {
		return false
	}
	prefix := strings.TrimSpace(line[:idx])
	if flagPos := indexFlagStart(prefix); flagPos >= 0 {
		prefix = strings.TrimSpace(prefix[:flagPos])
	}
	prefix = strings.Trim(prefix, `"'`)
	if filepath.Base(prefix) != allowedBase {
		return false
	}

	rest := strings.TrimSpace(line[idx+markerLen:])
	if rest == "" {
		return false
	}
	// Extract the directory value up to the next flag token or end of command line.
	dirVal := rest
	if rest[0] == '"' || rest[0] == '\'' {
		q := rest[0]
		if end := strings.IndexByte(rest[1:], q); end >= 0 {
			dirVal = rest[1 : 1+end]
		}
	} else if nextFlag := indexFlagStart(rest); nextFlag >= 0 {
		dirVal = strings.TrimSpace(rest[:nextFlag])
	}
	return sameDir(dirVal, wantDir)
}

// indexFlagStart locates the next CLI flag (" -foo" / " --foo") without misinterpreting " - " inside a path.
func indexFlagStart(s string) int {
	for i := 0; i+2 < len(s); i++ {
		if (s[i] == ' ' || s[i] == '\t') && s[i+1] == '-' {
			c := s[i+2]
			if (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '-' {
				return i
			}
		}
	}
	return -1
}
