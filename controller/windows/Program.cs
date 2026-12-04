// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

using System;
using System.Threading;
using System.Windows.Forms;

namespace DDRemote;

static class Program
{
    [STAThread]
    static void Main()
    {
        // One window per user: a second launch brings the first one forward. Two would fight over the core's state.
        using var single = new Mutex(true, @"Local\DDRemote.Controller", out var first);
        if (!first)
        {
            Native.PostMessage(Native.HWND_BROADCAST, MainForm.ShowMessage, IntPtr.Zero, IntPtr.Zero);
            return;
        }
        ApplicationConfiguration.Initialize();
        Application.Run(new MainForm());
    }
}
