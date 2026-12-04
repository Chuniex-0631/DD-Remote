// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

package core

import (
	"strconv"
	"strings"

	"golang.org/x/sys/windows/registry"
)

// windowsVersion names the system as people know it ("Windows 11 24H2"); Windows 11 still calls itself 10 in
// ProductName, so the build number decides.
func windowsVersion() string {
	k, err := registry.OpenKey(registry.LOCAL_MACHINE, `SOFTWARE\Microsoft\Windows NT\CurrentVersion`, registry.QUERY_VALUE)
	if err != nil {
		return "Windows"
	}
	defer k.Close()
	name := "Windows"
	if build, _, err := k.GetStringValue("CurrentBuild"); err == nil {
		if n, err := strconv.Atoi(build); err == nil && n >= 22000 {
			name = "Windows 11"
		} else if err == nil {
			name = "Windows 10"
		}
	}
	if v, _, err := k.GetStringValue("DisplayVersion"); err == nil && strings.TrimSpace(v) != "" {
		name += " " + strings.TrimSpace(v)
	}
	return name
}

// windowsModel is the computer's model as its maker names it.
func windowsModel() string {
	k, err := registry.OpenKey(registry.LOCAL_MACHINE, `HARDWARE\DESCRIPTION\System\BIOS`, registry.QUERY_VALUE)
	if err != nil {
		return ""
	}
	defer k.Close()
	v, _, _ := k.GetStringValue("SystemProductName")
	return strings.TrimSpace(v)
}
