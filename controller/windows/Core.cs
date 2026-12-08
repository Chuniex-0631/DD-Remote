// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Text.Json;
using System.Threading.Tasks;

namespace DDRemote;

/// <summary>
/// The shared core (Tailscale, the phone tunnels and the app's own pages), a program next to the app, as on macOS.
/// It tells where its pages are on stdout, one JSON object per line, and exits when its stdin closes.
/// </summary>
sealed class Core
{
    Process? process;

    public async Task<(int ExitCode, string? Error)> RunAsync(
        string executable, string directory, string version, string licensesDir,
        Action<Dictionary<string, JsonElement>> onEvent)
    {
        var info = new ProcessStartInfo(executable)
        {
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardInput = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            StandardOutputEncoding = Encoding.UTF8,
            StandardErrorEncoding = Encoding.UTF8,
        };
        info.ArgumentList.Add("-dir");
        info.ArgumentList.Add(directory);
        if (version.Length > 0) { info.ArgumentList.Add("-version"); info.ArgumentList.Add(version); }
        if (licensesDir.Length > 0) { info.ArgumentList.Add("-licenses-dir"); info.ArgumentList.Add(licensesDir); }
        using var p = new Process { StartInfo = info };
        p.Start();
        process = p;
        try
        {
            var job = Native.KillOnCloseJob();
            if (job != IntPtr.Zero)
            {
                try { Native.AssignProcessToJobObject(job, p.Handle); }
                catch (InvalidOperationException) { }
            }

            var stderrTask = ReadStderrAsync(p.StandardError);
            using var stdout = p.StandardOutput;
            while (await stdout.ReadLineAsync() is { } line)
            {
                try
                {
                    var obj = JsonSerializer.Deserialize<Dictionary<string, JsonElement>>(line);
                    if (obj != null) onEvent(obj);
                }
                catch (JsonException) { }
            }

            // The core can send its startup error immediately before exiting. Drain both pipes before returning.
            await p.WaitForExitAsync();
            var error = await stderrTask;
            return (p.ExitCode, error);
        }
        finally
        {
            Stop();
        }
    }

    static async Task<string?> ReadStderrAsync(StreamReader reader)
    {
        var sb = new StringBuilder();
        using (reader)
        {
            while (await reader.ReadLineAsync() is { } line)
            {
                if (string.IsNullOrWhiteSpace(line)) continue;
                if (sb.Length > 0) sb.Append('\n');
                sb.Append(line);
                if (sb.Length >= 4096) break;
            }
        }
        return sb.Length > 0 ? sb.ToString() : null;
    }

    public void Stop()
    {
        var p = process;
        process = null;
        if (p == null) return;
        try { p.StandardInput.Close(); } catch (Exception ex) when (ex is IOException or InvalidOperationException or ObjectDisposedException) { } // the core exits when its stdin closes
        try
        {
            if (!p.WaitForExit(2000)) p.Kill();
        }
        catch (Exception ex) when (ex is InvalidOperationException or Win32Exception or ObjectDisposedException) { }
    }
}
