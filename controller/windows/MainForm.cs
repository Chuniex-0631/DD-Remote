// SPDX-FileCopyrightText: 2026 ybblab
// SPDX-License-Identifier: Apache-2.0

using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Reflection;
using System.Text.Json;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;
using Windows.Security.Credentials.UI;

namespace DDRemote;

/// <summary>
/// The Windows window around the shared pages, the counterpart of controller/macos: it starts the core, shows its
/// pages and the phone's, takes the phone's shape while a phone is shown, and does for the pages what only the
/// system can (controller/README.md lists the messages).
/// </summary>
sealed class MainForm : Form
{
    public static readonly int ShowMessage = Native.RegisterWindowMessage("DDRemote.Controller.Show");
    const int PinCommand = 0x1000;
    static readonly Size PlainSize = new(460, 660);
    static readonly Size PlainMinimum = new(300, 380);

    readonly WebView2 web = new();
    Core core = new();
    Strings strings;
    Prefs prefs;
    Uri? shellUrl;
    int tunnelPort;
    bool quitting;
    bool showingMessage;
    // The phone picture's width over height while it is shown, and the height of the page's bar under it (CSS px).
    double? screenAspect;
    double barHeight = 44;
    bool fullScreen;
    FormWindowState restoreState;
    Rectangle restoreBounds;

    public MainForm()
    {
        prefs = Prefs.Load();
        strings = Strings.For(prefs.Language);
        Text = strings.AppName;
        Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = Scale(PlainSize);
        MinimumSize = SizeFromClientSize(Scale(PlainMinimum));
        web.Dock = DockStyle.Fill;
        Controls.Add(web);
        // One light appearance on every platform: the design/ui.css canvas behind the pages.
        BackColor = Canvas;
        web.DefaultBackgroundColor = Canvas;
    }

    Size Scale(Size logical) => new((int)Math.Round(logical.Width * DeviceDpi / 96.0), (int)Math.Round(logical.Height * DeviceDpi / 96.0));

    protected override async void OnHandleCreated(EventArgs e)
    {
        base.OnHandleCreated(e);
        AddPinMenuItem();
        await StartWebView();
    }

    async Task StartWebView()
    {
        try
        {
            var dataDir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "DDRemote", "webview");
            var env = await CoreWebView2Environment.CreateAsync(null, dataDir);
            await web.EnsureCoreWebView2Async(env);
        }
        catch (WebView2RuntimeNotFoundException)
        {
            MessageBox.Show(this, strings.NoWebView, strings.AppName, MessageBoxButtons.OK, MessageBoxIcon.Warning);
            Close();
            return;
        }
        var cw = web.CoreWebView2;
        var settings = cw.Settings;
        settings.AreDevToolsEnabled = false;
        settings.AreDefaultContextMenusEnabled = false;
        settings.IsStatusBarEnabled = false;
        settings.IsZoomControlEnabled = false; // Ctrl + scroll is the phone's pinch
        settings.AreBrowserAcceleratorKeysEnabled = false;
        settings.IsGeneralAutofillEnabled = false;
        settings.IsPasswordAutosaveEnabled = false;
        cw.NavigationStarting += OnNavigationStarting;
        cw.FrameNavigationStarting += OnFrameNavigationStarting;
        cw.NewWindowRequested += (_, a) => a.Handled = true;
        cw.NavigationCompleted += OnNavigationCompleted;
        cw.WebMessageReceived += OnWebMessage;
        cw.PermissionRequested += (_, args) => {
            if (args.PermissionKind == CoreWebView2PermissionKind.Camera && IsShell(args.Uri) && args.IsUserInitiated)
                args.State = CoreWebView2PermissionState.Default;
            else
                args.State = CoreWebView2PermissionState.Deny;
        };
        cw.ContainsFullScreenElementChanged += (_, _) => SetFullScreen(cw.ContainsFullScreenElement);
        cw.Profile.PreferredColorScheme = CoreWebView2PreferredColorScheme.Light;
        StartCore();
    }

    protected override void OnFormClosing(FormClosingEventArgs e)
    {
        quitting = true;
        core.Stop();
        base.OnFormClosing(e);
    }

    // ---- core

    void StartCore()
    {
        core.Stop();
        var executable = Path.Combine(AppContext.BaseDirectory, "ddremote-core.exe");
        if (!File.Exists(executable))
        {
            ShowText(strings.MissingCore);
            return;
        }
        Directory.CreateDirectory(Core.Directory);
        core = new Core();
        core.Event += ev => BeginInvoke(() => OnCoreEvent(ev));
        // Signing out or restarting ends the core; start it again cleanly.
        core.Exited += () => BeginInvoke(async () =>
        {
            if (quitting) return;
            await Task.Delay(500);
            if (!quitting) StartCore();
        });
        try
        {
            core.Start(executable, Core.Directory, AppVersion(), Path.Combine(AppContext.BaseDirectory, "licenses"));
        }
        catch (Exception ex) when (ex is System.ComponentModel.Win32Exception or InvalidOperationException)
        {
            ShowText(strings.StartCoreFailed);
        }
    }

    static string AppVersion()
    {
        var v = Assembly.GetExecutingAssembly().GetCustomAttribute<AssemblyInformationalVersionAttribute>()?.InformationalVersion ?? "";
        var plus = v.IndexOf('+');
        return plus >= 0 ? v[..plus] : v;
    }

    void OnCoreEvent(Dictionary<string, JsonElement> ev)
    {
        switch (Str(ev, "type"))
        {
            case "shell":
                if (Uri.TryCreate(Str(ev, "url"), UriKind.Absolute, out var url) && url.Scheme == "http" && url.Host == "127.0.0.1")
                {
                    shellUrl = url;
                    ShowShell();
                }
                break;
            case "error":
                ShowText(Str(ev, "message"));
                break;
        }
    }

    void ShowShell()
    {
        if (shellUrl == null || web.CoreWebView2 == null) return;
        tunnelPort = 0;
        showingMessage = false;
        web.CoreWebView2.Navigate(shellUrl.AbsoluteUri);
    }

    void ShowText(string message)
    {
        if (web.CoreWebView2 == null) return;
        showingMessage = true;
        web.CoreWebView2.NavigateToString(
            "<meta name='color-scheme' content='light'>" +
            "<body style='margin:0;padding:24px;font:14px/1.5 \"Segoe UI\",system-ui,sans-serif;color:#7C8492;background:transparent;display:grid;place-items:center;text-align:center;height:100vh;box-sizing:border-box'><div>" +
            WebUtility.HtmlEncode(message) + "</div></body>");
    }

    // ---- what may load

    bool IsShell(string uri) =>
        shellUrl != null && Uri.TryCreate(uri, UriKind.Absolute, out var u) && u.Scheme == "http" && u.Host == "127.0.0.1" && u.Port == shellUrl.Port;

    void OnNavigationStarting(object? sender, CoreWebView2NavigationStartingEventArgs e)
    {
        var uri = e.Uri ?? "";
        if (uri == "about:blank" || IsShell(uri)) return;
        if (showingMessage && uri.StartsWith("data:text/html", StringComparison.Ordinal)) return;
        e.Cancel = true;
    }

    // The embedded phone page may only load the tunnel reported by the trusted shell.
    void OnFrameNavigationStarting(object? sender, CoreWebView2NavigationStartingEventArgs e)
    {
        var uri = e.Uri ?? "";
        if (uri == "about:blank" || uri == "about:srcdoc") return;
        if (tunnelPort != 0 && Uri.TryCreate(uri, UriKind.Absolute, out var u) && u.Scheme == "http" && u.Host == "127.0.0.1" && u.Port == tunnelPort) return;
        e.Cancel = true;
    }

    void OnNavigationCompleted(object? sender, CoreWebView2NavigationCompletedEventArgs e)
    {
        // A phone that went away: back to the list, which says why.
        if (!e.IsSuccess && !showingMessage && !IsShell(web.CoreWebView2.Source)) ShowShell();
    }

    static bool IsAllowedExternal(Uri url)
    {
        if (url.Scheme != "https") return false;
        var host = url.Host.ToLowerInvariant();
        if (host == "dd-remote.ybblab.com") return true;
        if (host == "github.com" && (url.AbsolutePath == "/ybblab/DD-Remote" || url.AbsolutePath.StartsWith("/ybblab/DD-Remote/", StringComparison.Ordinal))) return true;
        return host == "login.tailscale.com" || host.EndsWith(".tailscale.com", StringComparison.Ordinal);
    }

    // ---- the pages' messages

    void OnWebMessage(object? sender, CoreWebView2WebMessageReceivedEventArgs e)
    {
        // Only the app's own pages, in the top frame, on the core's loopback port.
        if (!IsShell(e.Source)) return;
        Dictionary<string, JsonElement>? m;
        try
        {
            string json;
            try { json = e.TryGetWebMessageAsString(); }
            catch (ArgumentException) { json = e.WebMessageAsJson; }
            m = JsonSerializer.Deserialize<Dictionary<string, JsonElement>>(json);
        }
        catch (JsonException) { return; }
        if (m == null) return;
        switch (Str(m, "type"))
        {
            case "tunnel":
                tunnelPort = 0;
                if (m.TryGetValue("port", out var value) && value.ValueKind == JsonValueKind.Number &&
                    value.TryGetInt32(out var port) && port is >= 1024 and <= 65535 && port != shellUrl?.Port)
                {
                    tunnelPort = port;
                    Eval($"window.ddTunnelReady?.({port})");
                }
                break;
            case "screen":
                FitWindow(Num(m, "width"), Num(m, "height"), Math.Clamp(Num(m, "bar", 44), 0, 120));
                break;
            case "pair":
            case "plain":
                ReleaseShape();
                break;
            case "phones":
                ShowShell();
                break;
            case "unlock_request":
                UnlockWithOwner();
                break;
            case "language":
                ApplyLanguage(Str(m, "lang"), m.ContainsKey("pref") ? Str(m, "pref") : null);
                break;
            case "open":
                if (Uri.TryCreate(Str(m, "url"), UriKind.Absolute, out var url) && IsAllowedExternal(url))
                    Process.Start(new ProcessStartInfo(url.AbsoluteUri) { UseShellExecute = true });
                break;
            case "open_update":
                OpenUpdate(Str(m, "name"), Str(m, "version"));
                break;
            case "copy":
                var text = Str(m, "text");
                if (text.Length is > 0 and <= 8192) Clipboard.SetText(text);
                break;
        }
    }

    async void OpenUpdate(string name, string version)
    {
        if (!System.Text.RegularExpressions.Regex.IsMatch(version, @"\A[0-9]+\.[0-9]+\.[0-9]+\z") ||
            name != $"DD-Remote-Controller-{version}-windows-x64.exe") return;
        var file = Path.Combine(Core.Directory, "updates", name);
        if (!File.Exists(file))
        {
            Eval("window.ddUpdateOpened?.('open_failed')");
            return;
        }
        var source = shellUrl;
        var verified = await Task.Run(() => Native.IsTrustedUpdate(Application.ExecutablePath, file));
        if (quitting || source != shellUrl || !IsShell(web.CoreWebView2.Source)) return;
        if (!verified)
        {
            Eval("window.ddUpdateOpened?.('invalid_publisher')");
            return;
        }
        if (ActiveForm != this)
        {
            Eval("window.ddUpdateOpened?.('ready')");
            return;
        }
        try
        {
            using var installer = Process.Start(new ProcessStartInfo(file) { UseShellExecute = true });
            if (installer != null)
            {
                Close();
                return;
            }
        }
        catch (System.ComponentModel.Win32Exception) { }
        Eval("window.ddUpdateOpened?.('open_failed')");
    }

    static string Str(Dictionary<string, JsonElement> m, string key) =>
        m.TryGetValue(key, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() ?? "" : "";

    static double Num(Dictionary<string, JsonElement> m, string key, double fallback = 0) =>
        m.TryGetValue(key, out var v) && v.ValueKind == JsonValueKind.Number ? v.GetDouble() : fallback;

    void Eval(string script) => web.CoreWebView2?.ExecuteScriptAsync(script);

    // ---- keys the window handles, as the Mac's menu does

    // The web view hands its accelerator keys to the form first.
    protected override bool ProcessCmdKey(ref Message msg, Keys keyData)
    {
        var cw = web.CoreWebView2;
        if (cw != null)
        {
            switch (keyData)
            {
                case Keys.Control | Keys.Shift | Keys.P: TogglePinned(); return true;
                case Keys.Control | Keys.OemOpenBrackets: BackToPhones(); return true;
                case Keys.Control | Keys.Oemcomma: Eval("window.ddOpenSettings && window.ddOpenSettings()"); return true;
                case Keys.Control | Keys.R:
                case Keys.F5: cw.Reload(); return true;
                case Keys.F11: SetFullScreen(!fullScreen); return true;
            }
        }
        return base.ProcessCmdKey(ref msg, keyData);
    }

    async void BackToPhones()
    {
        // The page goes back to its list itself; loading it again would reopen the last phone.
        var result = await web.CoreWebView2.ExecuteScriptAsync("window.ddShowPhones ? (window.ddShowPhones(), true) : false");
        if (result != "true") ShowShell();
    }

    // ---- keep on top (the window menu and Ctrl+Shift+P)

    void AddPinMenuItem()
    {
        var menu = Native.GetSystemMenu(Handle, false);
        Native.AppendMenu(menu, Native.MF_SEPARATOR, UIntPtr.Zero, null);
        Native.AppendMenu(menu, Native.MF_STRING, (UIntPtr)PinCommand, strings.Pin);
    }

    void UpdatePinMenuItem()
    {
        var menu = Native.GetSystemMenu(Handle, false);
        Native.ModifyMenu(menu, PinCommand, Native.MF_BYCOMMAND | Native.MF_STRING | (TopMost ? Native.MF_CHECKED : Native.MF_UNCHECKED),
            (UIntPtr)PinCommand, strings.Pin);
    }

    void TogglePinned()
    {
        TopMost = !TopMost;
        UpdatePinMenuItem();
    }

    protected override void WndProc(ref Message m)
    {
        if (m.Msg == Native.WM_SYSCOMMAND && ((int)m.WParam & 0xFFF0) == PinCommand)
        {
            TogglePinned();
            return;
        }
        if (m.Msg == ShowMessage)
        {
            if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal;
            Show();
            Activate();
            Native.SetForegroundWindow(Handle);
            return;
        }
        if (m.Msg == Native.WM_SIZING && screenAspect is double aspect && !fullScreen)
        {
            KeepShape(ref m, aspect);
            return;
        }
        base.WndProc(ref m);
    }

    // ---- the phone's shape: the window takes the picture's shape, plus the page's bar under it

    int BarPixels => (int)Math.Round(barHeight * DeviceDpi / 96.0);
    Rectangle WorkArea => Screen.FromControl(this).WorkingArea;
    Size Chrome => Size - ClientSize;

    void FitWindow(double width, double height, double bar)
    {
        if (!(width > 0) || !(height > 0) || double.IsInfinity(width) || double.IsInfinity(height)) return;
        var aspect = width / height;
        var turned = screenAspect is not double current || (current > 1) != (aspect > 1);
        var sameAspect = screenAspect is double same && Math.Abs(same - aspect) < 0.001;
        if (sameAspect && bar == barHeight) return;
        // The width preserves the picture size even when restoring from a maximized window.
        var pictureHeight = sameAspect ? ClientSize.Width / aspect : ClientSize.Height - BarPixels;
        screenAspect = aspect;
        barHeight = bar;
        if (fullScreen || WindowState != FormWindowState.Normal) return;
        ResizeToScreen(aspect, turned ? null : pictureHeight);
    }

    (double Min, double Max) PictureHeightLimits(double aspect)
    {
        var chrome = Chrome;
        var area = WorkArea;
        var max = Math.Max(1, Math.Min(area.Height - chrome.Height - BarPixels, (area.Width - chrome.Width) / aspect));
        var scale = DeviceDpi / 96.0;
        var min = Math.Min(max, Math.Max(180 * scale, 238 * scale / aspect));
        return (min, max);
    }

    Size FittedClientSize(double pictureHeight, double aspect)
    {
        var (min, max) = PictureHeightLimits(aspect);
        var h = Math.Min(Math.Max(pictureHeight, min), max);
        return new Size((int)Math.Round(h * aspect), (int)Math.Round(h) + BarPixels);
    }

    void ResizeToScreen(double aspect, double? pictureHeight)
    {
        var (min, max) = PictureHeightLimits(aspect);
        MinimumSize = SizeFromClientSize(FittedClientSize(min, aspect));
        var preferred = pictureHeight ?? max * 0.94;
        Place(SizeFromClientSize(FittedClientSize(preferred, aspect)));
    }

    /// <summary>Back to an ordinary window for the app's own pages.</summary>
    void ReleaseShape()
    {
        if (screenAspect == null) return;
        screenAspect = null;
        MinimumSize = SizeFromClientSize(Scale(PlainMinimum));
        if (fullScreen || WindowState != FormWindowState.Normal) return;
        Place(SizeFromClientSize(Scale(PlainSize)));
    }

    void Place(Size size)
    {
        var area = WorkArea;
        var old = Bounds;
        var x = Math.Min(Math.Max(old.Left + old.Width / 2 - size.Width / 2, area.Left), area.Right - size.Width);
        var y = Math.Min(Math.Max(old.Top, area.Top), area.Bottom - size.Height);
        Bounds = new Rectangle(x, y, size.Width, size.Height);
    }

    /// <summary>Follow whichever edge the user drags, keeping the picture's shape.</summary>
    void KeepShape(ref Message m, double aspect)
    {
        var r = System.Runtime.InteropServices.Marshal.PtrToStructure<Native.RECT>(m.LParam);
        var edge = (int)m.WParam;
        var chrome = Chrome;
        var proposed = new Size(r.Right - r.Left - chrome.Width, r.Bottom - r.Top - chrome.Height);
        var current = ClientSize;
        bool sideways = edge is Native.WMSZ_LEFT or Native.WMSZ_RIGHT;
        bool upright = edge is Native.WMSZ_TOP or Native.WMSZ_BOTTOM;
        bool horizontal = sideways ||
            (!upright && Math.Abs(proposed.Width - current.Width) > Math.Abs(proposed.Height - current.Height));
        var height = horizontal ? proposed.Width / aspect : proposed.Height - BarPixels;
        var size = FittedClientSize(height, aspect) + chrome;
        if (edge is Native.WMSZ_LEFT or Native.WMSZ_TOPLEFT or Native.WMSZ_BOTTOMLEFT) r.Left = r.Right - size.Width;
        else r.Right = r.Left + size.Width;
        if (edge is Native.WMSZ_TOP or Native.WMSZ_TOPLEFT or Native.WMSZ_TOPRIGHT) r.Top = r.Bottom - size.Height;
        else r.Bottom = r.Top + size.Height;
        System.Runtime.InteropServices.Marshal.StructureToPtr(r, m.LParam, false);
        m.Result = (IntPtr)1;
    }

    void SetFullScreen(bool on)
    {
        if (on == fullScreen) return;
        fullScreen = on;
        if (on)
        {
            restoreState = WindowState;
            restoreBounds = Bounds;
            FormBorderStyle = FormBorderStyle.None;
            WindowState = FormWindowState.Normal;
            Bounds = Screen.FromControl(this).Bounds;
        }
        else
        {
            FormBorderStyle = FormBorderStyle.Sizable;
            Bounds = restoreBounds;
            WindowState = restoreState;
            if (screenAspect is double aspect) ResizeToScreen(aspect, ClientSize.Width / aspect);
        }
    }

    // ---- the page's lock asks for this computer's owner: Windows Hello (face, fingerprint or PIN)

    async void UnlockWithOwner()
    {
        var ok = false;
        try
        {
            if (await UserConsentVerifier.CheckAvailabilityAsync() == UserConsentVerifierAvailability.Available)
            {
                var result = await UserConsentVerifierInterop.RequestVerificationForWindowAsync(Handle, strings.UnlockReason);
                ok = result == UserConsentVerificationResult.Verified;
            }
        }
        catch (Exception ex) when (ex is System.Runtime.InteropServices.COMException or UnauthorizedAccessException) { }
        Eval($"window.ddUnlockResult && window.ddUnlockResult({(ok ? "true" : "false")})");
    }

    // ---- appearance: one light look on every platform, the design/ui.css canvas behind the pages

    static readonly Color Canvas = Color.FromArgb(0xF5, 0xF6, 0xF8);

    // ---- language

    void ApplyLanguage(string lang, string? pref)
    {
        if (pref != null) { prefs.Language = pref; prefs.Save(); }
        strings = Strings.For(lang);
        Text = strings.AppName;
        UpdatePinMenuItem();
    }
}

/// <summary>The window's language, as the pages last set it.</summary>
sealed class Prefs
{
    public string Language { get; set; } = "";

    static string File => Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "DDRemote", "window.json");

    public static Prefs Load()
    {
        try { return JsonSerializer.Deserialize<Prefs>(System.IO.File.ReadAllText(File)) ?? new Prefs(); }
        catch (Exception ex) when (ex is IOException or JsonException or UnauthorizedAccessException) { return new Prefs(); }
    }

    public void Save()
    {
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(File)!);
            System.IO.File.WriteAllText(File, JsonSerializer.Serialize(this));
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException) { }
    }
}
