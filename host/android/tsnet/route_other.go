// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

//go:build !android

package main

// The host OS supplies its default route when building the helper on a development machine.
func setDefaultInterface(string) {}
