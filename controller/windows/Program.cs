// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

using System;
using System.IO;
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
        var rawEnvDir = Environment.GetEnvironmentVariable("DDREMOTE_DATA_DIR");
        var dataDir = rawEnvDir?.Trim().Trim('"');
        if (string.IsNullOrWhiteSpace(dataDir))
        {
            var localAppData = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
            if (string.IsNullOrWhiteSpace(localAppData))
            {
                var strings = Strings.For(null);
                MessageBox.Show($"{strings.InvalidDataDirectory}\n\n%LOCALAPPDATA%", strings.AppName, MessageBoxButtons.OK, MessageBoxIcon.Error);
                return;
            }
            dataDir = Path.Combine(localAppData, "DDRemote");
        }
        if (!Path.IsPathFullyQualified(dataDir) || dataDir.StartsWith(@"\\", StringComparison.Ordinal))
        {
            var strings = Strings.For(null);
            MessageBox.Show($"{strings.InvalidDataDirectory}\n\n{dataDir}", strings.AppName, MessageBoxButtons.OK, MessageBoxIcon.Error);
            return;
        }
        Application.Run(new MainForm(dataDir));
    }
}
