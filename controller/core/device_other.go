// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build !windows

package core

func windowsVersion() string { return "" }
func windowsModel() string   { return "" }
