// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

using System.Globalization;

namespace DDRemote;

/// <summary>The window's own few words; everything else is in the pages.</summary>
sealed record Strings(
    string AppName, string Pin, string MissingCore, string StartCoreFailed, string NoWebView, string UnlockReason)
{
    public static string Resolve(string? pref)
    {
        var code = string.IsNullOrEmpty(pref) ? CultureInfo.CurrentUICulture.Name : pref;
        return code.ToLowerInvariant().StartsWith("zh") ? "zh-CN" : "en";
    }

    public static Strings For(string? pref) => Resolve(pref) == "zh-CN"
        ? new Strings("DD远程", "窗口置顶\tCtrl+Shift+P", "本应用缺少网络组件。", "无法启动网络组件。",
            "需要 Microsoft Edge WebView2 运行时。请从 Microsoft 安装后再打开 DD远程。", "解锁 DD远程 的远程画面")
        : new Strings("DD-Remote", "Keep on top\tCtrl+Shift+P", "This app is missing its network component.",
            "Could not start the network component.",
            "DD-Remote needs the Microsoft Edge WebView2 Runtime. Install it from Microsoft, then open DD-Remote again.",
            "Unlock DD-Remote's remote screen");
}
