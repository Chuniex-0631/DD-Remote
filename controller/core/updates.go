// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"regexp"
	"runtime"
	"strings"
	"sync"
	"time"
)

const (
	releaseBase      = "https://github.com/ybblab/DD-Remote/releases/"
	updateInterval   = 6 * time.Hour
	maxManifestBytes = 512 << 10
)

var (
	stableVersion = regexp.MustCompile(`^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$`)
	localVersion  = regexp.MustCompile(`^((?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*))(?:-(?:dev|(?:beta|rc)\.(?:0|[1-9][0-9]*)))?$`)
	digestPattern = regexp.MustCompile(`^[a-f0-9]{64}$`)
	errIntegrity  = errors.New("asset size or SHA-256 does not match")
)

type releaseAsset struct {
	Size   int64  `json:"size"`
	SHA256 string `json:"sha256"`
}

type releaseManifest struct {
	Tag     string                  `json:"tag"`
	Version string                  `json:"version"`
	Notes   map[string]string       `json:"notes"`
	Assets  map[string]releaseAsset `json:"assets"`
}

type releaseOffer struct {
	Version string            `json:"version"`
	Name    string            `json:"name"`
	Size    int64             `json:"size"`
	Notes   map[string]string `json:"notes"`
	Action  string            `json:"action"`
}

type checkResult struct {
	Status string        `json:"status"`
	Offer  *releaseOffer `json:"offer,omitempty"`
}

type updateCache struct {
	Checked time.Time        `json:"checked"`
	Status  string           `json:"status"`
	Release *releaseManifest `json:"release,omitempty"`
}

type updateService struct {
	dir, version, os, arch, base string
	client                       *http.Client
	mu                           sync.Mutex
	cache                        updateCache
	download                     sync.Mutex
}

func newUpdateService(dir, version string) *updateService {
	transport := http.DefaultTransport.(*http.Transport).Clone()
	transport.ResponseHeaderTimeout = 30 * time.Second
	u := &updateService{
		dir: dir, version: version, os: runtime.GOOS, arch: runtime.GOARCH, base: releaseBase,
		client: &http.Client{
			Transport: transport,
			CheckRedirect: func(req *http.Request, via []*http.Request) error {
				host := req.URL.Hostname()
				if len(via) >= 5 || req.URL.Scheme != "https" || (req.URL.Port() != "" && req.URL.Port() != "443") ||
					(host != "github.com" && host != "release-assets.githubusercontent.com" && host != "objects.githubusercontent.com") {
					return errors.New("unexpected release redirect")
				}
				return nil
			},
		},
	}
	if data, err := os.ReadFile(filepath.Join(u.dir, "check.json")); err == nil && len(data) <= maxManifestBytes {
		var cache updateCache
		if json.Unmarshal(data, &cache) == nil && (cache.Release == nil || cache.Release.valid()) && cache.Status != "network" {
			u.cache = cache
		}
	}
	return u
}

func (m releaseManifest) valid() bool {
	return stableVersion.MatchString(m.Version) && m.Tag == "v"+m.Version &&
		strings.TrimSpace(m.Notes["en"]) != "" && strings.TrimSpace(m.Notes["zh"]) != ""
}

// The feed contains stable releases. A stable release also succeeds a build of the same version with a suffix.
func newerStableRelease(version, installed string) bool {
	v, current := stableVersion.FindStringSubmatch(version), localVersion.FindStringSubmatch(installed)
	if v == nil || current == nil {
		return false
	}
	parts := strings.Split(current[1], ".")
	for i, want := range v[1:] {
		have := parts[i]
		if len(want) != len(have) {
			return len(want) > len(have)
		}
		if want != have {
			return want > have
		}
	}
	return installed != version
}

func (u *updateService) target() (suffix, action string) {
	switch u.os {
	case "android":
		return "android.apk", "install"
	case "darwin":
		return "macos-universal.dmg", "open"
	case "ios":
		return "ios.ipa", "share"
	case "windows":
		if u.arch == "amd64" || u.arch == "arm64" {
			return "windows-x64.exe", "windows"
		}
	case "linux":
		switch u.arch {
		case "amd64":
			return "linux-x86_64.tar.gz", "linux"
		case "arm64":
			return "linux-aarch64.tar.gz", "linux"
		}
	}
	return "", ""
}

func (u *updateService) result(cache updateCache) checkResult {
	if !localVersion.MatchString(u.version) {
		return checkResult{Status: "unsupported"}
	}
	m := cache.Release
	if m == nil {
		return checkResult{Status: cache.Status}
	}
	if !newerStableRelease(m.Version, u.version) {
		return checkResult{Status: "up_to_date"}
	}
	suffix, action := u.target()
	name := "DD-Remote-Controller-" + m.Version + "-" + suffix
	asset, ok := m.Assets[name]
	if suffix == "" || !ok {
		return checkResult{Status: "no_asset"}
	}
	if asset.Size <= 0 || !digestPattern.MatchString(asset.SHA256) {
		return checkResult{Status: "invalid"}
	}
	return checkResult{Status: "available", Offer: &releaseOffer{m.Version, name, asset.Size, m.Notes, action}}
}

func (u *updateService) get(ctx context.Context, path string) (*http.Response, error) {
	r, err := http.NewRequestWithContext(ctx, http.MethodGet, u.base+path, nil)
	if err != nil {
		return nil, err
	}
	r.Header.Set("User-Agent", "DD-Remote-AppUpdate")
	return u.client.Do(r)
}

func (u *updateService) check(ctx context.Context, automatic bool) checkResult {
	u.mu.Lock()
	if !localVersion.MatchString(u.version) {
		u.mu.Unlock()
		return checkResult{Status: "unsupported"}
	}
	if age := time.Since(u.cache.Checked); automatic && age >= 0 && age < updateInterval && u.cache.Status != "network" {
		res := u.result(u.cache)
		u.mu.Unlock()
		return res
	}
	u.mu.Unlock()
	fetchCtx, cancel := context.WithTimeout(ctx, 20*time.Second)
	defer cancel()
	cache := u.fetchManifest(fetchCtx)
	if fetchCtx.Err() != nil && !errors.Is(fetchCtx.Err(), context.DeadlineExceeded) {
		return checkResult{Status: "network"}
	}
	if cache.Status == "network" {
		// Do not cache transient network failures or wipe a previously discovered release offer.
		return checkResult{Status: "network"}
	}
	cache.Checked = time.Now()
	u.mu.Lock()
	u.cache = cache
	res := u.result(cache)
	u.mu.Unlock()
	if data, err := json.Marshal(cache); err == nil && os.MkdirAll(u.dir, 0o700) == nil {
		_ = writeFileAtomic(filepath.Join(u.dir, "check.json"), data, 0o600)
	}
	return res
}

func (u *updateService) fetchManifest(ctx context.Context) updateCache {
	resp, err := u.get(ctx, "latest/download/release.json")
	if err != nil {
		return updateCache{Status: "network"}
	}
	defer resp.Body.Close()
	switch resp.StatusCode {
	case http.StatusNotFound:
		return updateCache{Status: "no_release"}
	case http.StatusOK:
	default:
		return updateCache{Status: "network"}
	}
	body, err := io.ReadAll(io.LimitReader(resp.Body, maxManifestBytes+1))
	if err != nil {
		return updateCache{Status: "network"}
	}
	var m releaseManifest
	if len(body) > maxManifestBytes || json.Unmarshal(body, &m) != nil || !m.valid() {
		return updateCache{Status: "invalid"}
	}
	return updateCache{Release: &m}
}

type updateEvent struct {
	State    string `json:"state"`
	Received int64  `json:"received,omitempty"`
	Attempt  int    `json:"attempt,omitempty"`
	Name     string `json:"name,omitempty"`
}

func (u *updateService) receive(ctx context.Context, tag, name string, asset releaseAsset, progress func(int64)) error {
	if err := os.MkdirAll(u.dir, 0o700); err != nil {
		return err
	}
	resp, err := u.get(ctx, "download/"+tag+"/"+name)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return fmt.Errorf("release asset: HTTP %d", resp.StatusCode)
	}
	if resp.ContentLength >= 0 && resp.ContentLength != asset.Size {
		return errIntegrity
	}
	file, err := os.CreateTemp(u.dir, ".download-*")
	if err != nil {
		return err
	}
	defer os.Remove(file.Name())
	defer file.Close()
	digest := sha256.New()
	writer := io.MultiWriter(file, digest)
	buf := make([]byte, 64<<10)
	var size int64
	var last time.Time
	for {
		n, readErr := resp.Body.Read(buf)
		if int64(n) > asset.Size-size {
			return errIntegrity
		}
		if _, err := writer.Write(buf[:n]); err != nil {
			return err
		}
		size += int64(n)
		if time.Since(last) >= 125*time.Millisecond {
			progress(size)
			last = time.Now()
		}
		if readErr == io.EOF {
			break
		}
		if readErr != nil {
			return readErr
		}
	}
	if size != asset.Size || hex.EncodeToString(digest.Sum(nil)) != asset.SHA256 {
		return errIntegrity
	}
	if err := file.Close(); err != nil {
		return err
	}
	return os.Rename(file.Name(), filepath.Join(u.dir, name))
}

func (u *updateService) streamDownload(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "post only", http.StatusMethodNotAllowed)
		return
	}
	if !u.download.TryLock() {
		http.Error(w, "download already in progress", http.StatusConflict)
		return
	}
	defer u.download.Unlock()
	offer, asset := u.requestedRelease(w, r)
	if offer == nil {
		return
	}
	w.Header().Set("Content-Type", "application/x-ndjson")
	encoder := json.NewEncoder(w)
	ctx, cancel := context.WithCancel(r.Context())
	defer cancel()
	send := func(e updateEvent) {
		if encoder.Encode(e) != nil || http.NewResponseController(w).Flush() != nil {
			cancel()
		}
	}
	for attempt := 1; attempt <= 3; attempt++ {
		send(updateEvent{State: "downloading", Attempt: attempt})
		err := u.receive(ctx, "v"+offer.Version, offer.Name, asset, func(received int64) {
			send(updateEvent{State: "downloading", Received: received, Attempt: attempt})
		})
		switch {
		case err == nil:
			entries, _ := os.ReadDir(u.dir)
			for _, entry := range entries {
				name := entry.Name()
				if name != offer.Name && !entry.IsDir() && strings.HasPrefix(name, "DD-Remote-") {
					_ = os.Remove(filepath.Join(u.dir, name))
				}
			}
			send(updateEvent{State: "ready", Name: offer.Name})
			return
		case errors.Is(err, errIntegrity):
			send(updateEvent{State: "integrity"})
			return
		case ctx.Err() != nil:
			return
		}
		if attempt < 3 {
			sleepCtx(ctx, time.Duration(attempt)*time.Second)
		}
	}
	send(updateEvent{State: "download_failed"})
}

func (u *updateService) requestedRelease(w http.ResponseWriter, r *http.Request) (*releaseOffer, releaseAsset) {
	var request struct{ Version string }
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 256)).Decode(&request); err != nil {
		http.Error(w, "invalid request", http.StatusBadRequest)
		return nil, releaseAsset{}
	}
	u.mu.Lock()
	defer u.mu.Unlock()
	offer := u.result(u.cache).Offer
	if offer == nil || offer.Version != request.Version {
		http.Error(w, "check for updates again", http.StatusConflict)
		return nil, releaseAsset{}
	}
	return offer, u.cache.Release.Assets[offer.Name]
}

func (u *updateService) verifyDownloaded(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		http.Error(w, "post only", http.StatusMethodNotAllowed)
		return
	}
	if !u.download.TryLock() {
		http.Error(w, "download already in progress", http.StatusConflict)
		return
	}
	defer u.download.Unlock()
	offer, asset := u.requestedRelease(w, r)
	if offer == nil {
		return
	}

	event := updateEvent{State: "open_failed"}
	path := filepath.Join(u.dir, offer.Name)
	if info, err := os.Lstat(path); err == nil && info.Mode().IsRegular() {
		event.State = "integrity"
		if info.Size() == asset.Size && validUpdateFile(path, asset) {
			event = updateEvent{State: "ready", Name: offer.Name}
		}
	}
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(event)
}

func validUpdateFile(path string, asset releaseAsset) bool {
	file, err := os.Open(path)
	if err != nil {
		return false
	}
	defer file.Close()
	digest := sha256.New()
	if _, err := io.CopyN(digest, file, asset.Size); err != nil {
		return false
	}
	var tail [1]byte
	n, err := file.Read(tail[:])
	return n == 0 && err == io.EOF && hex.EncodeToString(digest.Sum(nil)) == asset.SHA256
}
