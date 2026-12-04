// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

// Command ddremote-core runs the shared core as its own program, for a window that cannot link Go (the macOS
// app). On stdout it says where the pages are, one JSON object per line:
//
//	{"type":"shell","url":"http://127.0.0.1:47829/?s=…#k=…"}   show this
//	{"type":"error","message":"…"}                            it could not start
//	{"type":"restart"}                                        the pages asked to restart or sign out; it exits
//
// It exits when its stdin closes, or when the window that started it goes away.
package main

import (
	"encoding/json"
	"flag"
	"fmt"
	"io"
	"os"
	"os/signal"
	"sync"
	"syscall"

	core "ybblab/ddremote-core"
)

var out sync.Mutex

func tell(event map[string]any) {
	line, _ := json.Marshal(event)
	out.Lock()
	defer out.Unlock()
	fmt.Println(string(line))
}

func main() {
	dir := flag.String("dir", "", "state directory")
	version := flag.String("version", "", "controller application version")
	licensesDir := flag.String("licenses-dir", "", "directory containing open-source license notices")
	flag.Parse()
	if *dir == "" {
		fmt.Fprintln(os.Stderr, "-dir is required")
		os.Exit(2)
	}
	c, err := core.Start(core.Options{
		Dir:         *dir,
		Version:     *version,
		LicensesDir: *licensesDir,
		ProcessName: "ddremote-core",
		OnRestart: func() {
			tell(map[string]any{"type": "restart"})
			os.Exit(0)
		},
	})
	if err != nil {
		tell(map[string]any{"type": "error", "message": err.Error()})
		os.Exit(1)
	}
	tell(map[string]any{"type": "shell", "url": c.URL})

	stop := func() {
		c.Stop()
		os.Exit(0)
	}
	go func() { // the window closes our stdin when it goes
		io.Copy(io.Discard, os.Stdin)
		stop()
	}()
	watchParentExit(stop)
	sigCh := make(chan os.Signal, 2)
	signal.Notify(sigCh, os.Interrupt, syscall.SIGTERM)
	<-sigCh
	stop()
}
