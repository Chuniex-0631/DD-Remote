// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text.Json;

namespace DDRemote;

/// <summary>
/// The shared core (Tailscale, the phone tunnels and the app's own pages), a program next to the app, as on macOS.
/// It tells where its pages are on stdout, one JSON object per line, and exits when its stdin closes.
/// </summary>
sealed class Core
{
    Process? process;
    public event Action<Dictionary<string, JsonElement>>? Event;
    public event Action? Exited;

    public void Start(string executable, string directory, string version, string licensesDir)
    {
        var info = new ProcessStartInfo(executable)
        {
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardInput = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
        };
        info.ArgumentList.Add("-dir");
        info.ArgumentList.Add(directory);
        if (version.Length > 0) { info.ArgumentList.Add("-version"); info.ArgumentList.Add(version); }
        if (licensesDir.Length > 0) { info.ArgumentList.Add("-licenses-dir"); info.ArgumentList.Add(licensesDir); }
        var p = new Process { StartInfo = info, EnableRaisingEvents = true };
        p.OutputDataReceived += (_, e) =>
        {
            if (string.IsNullOrEmpty(e.Data)) return;
            try
            {
                var obj = JsonSerializer.Deserialize<Dictionary<string, JsonElement>>(e.Data);
                if (obj != null) Event?.Invoke(obj);
            }
            catch (JsonException) { }
        };
        p.ErrorDataReceived += (_, _) => { };
        p.Exited += (_, _) => Exited?.Invoke();
        p.Start();
        var job = Native.KillOnCloseJob();
        if (job != IntPtr.Zero) Native.AssignProcessToJobObject(job, p.Handle);
        p.BeginOutputReadLine();
        p.BeginErrorReadLine();
        process = p;
    }

    public void Stop()
    {
        var p = process;
        process = null;
        if (p == null) return;
        Event = null;
        Exited = null;
        try { p.StandardInput.Close(); } catch (IOException) { } catch (InvalidOperationException) { } // the core exits when its stdin closes
        try
        {
            if (!p.WaitForExit(2000)) p.Kill();
        }
        catch (InvalidOperationException) { }
        p.Dispose();
    }

    public static string Directory =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "DDRemote", "tailnet");
}
