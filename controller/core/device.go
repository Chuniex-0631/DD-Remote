// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"context"
	"encoding/json"
	"os"
	"os/exec"
	"runtime"
	"strings"
	"sync"
	"time"
)

// Device is what this controller tells a phone about itself when it pairs, so the phone's owner can tell their
// devices apart: the device's own name, its platform (macos, windows, linux, android, ios, ipados), model and
// system. Every field may be empty.
type Device struct {
	Name     string `json:"name"`
	Platform string `json:"platform"`
	Model    string `json:"model"`
	OS       string `json:"os"`
}

// deviceInfo is the window's description of this device, filled in from the system once, when first asked.
type deviceInfo struct {
	given Device
	once  sync.Once
	value Device
}

func newDeviceInfo(given Device) *deviceInfo { return &deviceInfo{given: given} }

func (d *deviceInfo) get() Device {
	d.once.Do(func() {
		d.value = d.given
		if d.value.Name != "" && d.value.Platform != "" && d.value.Model != "" && d.value.OS != "" {
			return
		}
		// The tools asked are quick but not free, so only when the window left something out.
		sys := readComputer()
		if d.value.Name == "" {
			d.value.Name = sys.Name
		}
		if d.value.Platform == "" {
			d.value.Platform = sys.Platform
		}
		if d.value.Model == "" {
			d.value.Model = sys.Model
		}
		if d.value.OS == "" {
			d.value.OS = sys.OS
		}
	})
	return d.value
}

func (d *deviceInfo) fast() Device {
	c := d.given
	if c.Platform == "" {
		if runtime.GOOS == "darwin" {
			c.Platform = "macos"
		} else {
			c.Platform = runtime.GOOS
		}
	}
	if c.Name == "" {
		host, _ := os.Hostname()
		c.Name = strings.TrimSuffix(host, ".local")
	}
	return c
}

func readComputer() Device {
	c := Device{Platform: runtime.GOOS}
	host, _ := os.Hostname()
	c.Name = strings.TrimSuffix(host, ".local")
	switch runtime.GOOS {
	case "darwin":
		c.Platform = "macos"
		if name := run("/usr/sbin/scutil", "--get", "ComputerName"); name != "" {
			c.Name = name
		}
		var hw struct {
			Items []struct {
				MachineName string `json:"machine_name"`
			} `json:"SPHardwareDataType"`
		}
		if json.Unmarshal([]byte(run("/usr/sbin/system_profiler", "-json", "SPHardwareDataType")), &hw) == nil && len(hw.Items) > 0 {
			// The model as people know it ("MacBook Air"); the chip is not part of the name.
			c.Model = strings.TrimSpace(hw.Items[0].MachineName)
		}
		if v := run("/usr/bin/sw_vers", "-productVersion"); v != "" {
			c.OS = "macOS " + v
		}
	case "windows":
		c.OS = windowsVersion()
		c.Model = windowsModel()
	case "linux":
		c.Model = strings.TrimSpace(readFile("/sys/devices/virtual/dmi/id/product_name"))
		for _, line := range strings.Split(readFile("/etc/os-release"), "\n") {
			if v, ok := strings.CutPrefix(line, "PRETTY_NAME="); ok {
				c.OS = strings.Trim(v, `"`)
			}
		}
	}
	return c
}

func run(name string, args ...string) string {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	out, err := exec.CommandContext(ctx, name, args...).Output()
	if err != nil {
		return ""
	}
	return strings.TrimSpace(string(out))
}

func readFile(path string) string {
	b, err := os.ReadFile(path)
	if err != nil {
		return ""
	}
	return string(b)
}
