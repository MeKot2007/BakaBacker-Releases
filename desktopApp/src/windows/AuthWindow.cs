using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

internal sealed class AuthServiceSpec
{
    internal readonly string Id;
    internal readonly string Title;
    internal readonly string DefaultUrl;

    private AuthServiceSpec(string id, string title, string defaultUrl)
    {
        Id = id;
        Title = title;
        DefaultUrl = defaultUrl;
    }

    internal static AuthServiceSpec Find(string id)
    {
        switch (id)
        {
            case "yandex":
                return new AuthServiceSpec(
                    "yandex",
                    "Вход в Яндекс Музыку",
                    "https://oauth.yandex.ru/authorize?response_type=token&client_id=23cabbbdc6cd418abb4b39c32c41195d");
            case "soundcloud":
                return new AuthServiceSpec(
                    "soundcloud",
                    "Вход в SoundCloud",
                    "https://soundcloud.com/signin");
            case "youtube":
                return new AuthServiceSpec(
                    "youtube",
                    "Вход в YouTube Music",
                    "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=https%3A%2F%2Fmusic.youtube.com%2F");
            default:
                return null;
        }
    }
}

internal sealed class AuthWindow : Form
{
    private static readonly Regex ValidClientIdRegex = new Regex("^[a-zA-Z0-9]{20,48}$", RegexOptions.Compiled);

    private readonly AuthServiceSpec service;
    private readonly string profileDir;
    private readonly string startUrl;
    private readonly bool allowLoopbackHttp;
    private readonly bool popup;
    private readonly AuthWindow parentWindow;

    private readonly WebView2 view = new WebView2 { Dock = DockStyle.Fill };
    private readonly ToolStripButton back = new ToolStripButton("Назад") { Enabled = false };
    private readonly ToolStripButton reload = new ToolStripButton("Обновить") { Enabled = false };
    private readonly ToolStripLabel statusLabel = new ToolStripLabel();
    private readonly ProgressBar progressBar = new ProgressBar {
        Dock = DockStyle.Top, Height = 3, Style = ProgressBarStyle.Marquee, Visible = true
    };
    private readonly System.Windows.Forms.Timer pollTimer = new System.Windows.Forms.Timer { Interval = 650 };

    private readonly HashSet<string> seenClientIds = new HashSet<string>(StringComparer.Ordinal);
    private readonly HashSet<string> rejectedKeys = new HashSet<string>(StringComparer.Ordinal);
    private readonly object stdoutLock = new object();

    private string pendingKey;
    private bool checkingCookies;
    private DateTime youtubeLandedAtUtc = DateTime.MinValue;
    private bool accepted;
    internal int ExitCode;

    internal AuthWindow(AuthServiceSpec service, string profileDir, string startUrl, bool popup, AuthWindow parentWindow)
    {
        this.service = service;
        this.profileDir = profileDir;
        this.startUrl = startUrl;
        this.popup = popup;
        this.parentWindow = parentWindow;

        Uri parsedStart;
        allowLoopbackHttp = Uri.TryCreate(startUrl, UriKind.Absolute, out parsedStart)
            && parsedStart.Scheme == "http"
            && (parsedStart.Host == "127.0.0.1" || parsedStart.Host.Equals("localhost", StringComparison.OrdinalIgnoreCase));

        Text = (popup ? "Подтверждение входа" : service.Title) + "  ·  Baka Backer";
        try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch (Exception) { }
        StartPosition = FormStartPosition.CenterScreen;
        AutoScaleMode = AutoScaleMode.Dpi;
        ClientSize = popup ? new Size(520, 680) : new Size(620, 760);
        MinimumSize = new Size(420, 500);
        BackColor = Color.FromArgb(22, 23, 27);
        Font = new Font("Segoe UI", 9.5f);

        var toolbar = new ToolStrip {
            Dock = DockStyle.Top,
            GripStyle = ToolStripGripStyle.Hidden,
            RenderMode = ToolStripRenderMode.System,
            Padding = new Padding(8, 5, 8, 5),
            Font = Font,
            BackColor = Color.FromArgb(244, 244, 246)
        };
        statusLabel.Text = "Загружаем страницу входа…";
        toolbar.Items.AddRange(new ToolStripItem[] { back, reload, new ToolStripSeparator(), statusLabel });

        back.Click += delegate { if (view.CanGoBack) view.GoBack(); };
        reload.Click += delegate {
            pendingKey = null;
            if (view.CoreWebView2 != null) view.Reload();
        };

        Controls.Add(view);
        Controls.Add(progressBar);
        Controls.Add(toolbar);

        pollTimer.Tick += async delegate { await PollStateAsync(); };
        FormClosed += delegate {
            pollTimer.Stop();
            if (popup && parentWindow != null && !parentWindow.IsDisposed) {
                parentWindow.BeginInvoke((Action)(async () => { await parentWindow.PollStateAsync(); }));
            }
        };
    }

    private void SendLine(string line)
    {
        if (popup && parentWindow != null) {
            parentWindow.SendLine(line);
            return;
        }
        lock (stdoutLock) {
            Console.WriteLine(line);
            Console.Out.Flush();
        }
    }

    private bool IsAllowedUrl(string url)
    {
        if (string.IsNullOrEmpty(url)) return false;
        if (url == "about:blank") return true;
        Uri uri;
        if (!Uri.TryCreate(url, UriKind.Absolute, out uri)) return false;
        if (uri.Scheme == "https") return true;
        if (allowLoopbackHttp && uri.Scheme == "http" &&
            (uri.Host == "127.0.0.1" || uri.Host.Equals("localhost", StringComparison.OrdinalIgnoreCase))) {
            return true;
        }
        return false;
    }

    internal async Task InitializeAsync(CoreWebView2Environment environment)
    {
        await view.EnsureCoreWebView2Async(environment);
        if (IsDisposed) return;

        var core = view.CoreWebView2;
        core.Settings.AreHostObjectsAllowed = false;
        core.Settings.IsWebMessageEnabled = false;
        core.Settings.AreDevToolsEnabled = false;
        core.Settings.IsStatusBarEnabled = false;
        core.Settings.IsBuiltInErrorPageEnabled = true;

        core.PermissionRequested += (s, e) => { e.State = CoreWebView2PermissionState.Deny; };
        core.DownloadStarting += (s, e) => { e.Cancel = true; };
        core.LaunchingExternalUriScheme += (s, e) => { e.Cancel = true; };

        if (service.Id == "soundcloud") {
            core.AddWebResourceRequestedFilter("https://*.soundcloud.com/*", CoreWebView2WebResourceContext.All);
            core.AddWebResourceRequestedFilter("https://*.sndcdn.com/*", CoreWebView2WebResourceContext.All);
            if (allowLoopbackHttp) {
                core.AddWebResourceRequestedFilter("http://127.0.0.1:*/*", CoreWebView2WebResourceContext.All);
            }
            core.WebResourceRequested += (s, e) => {
                TryExtractSoundCloudClientId(e.Request.Uri);
            };
        }

        core.NavigationStarting += (s, e) => {
            if (service.Id == "yandex") TryExtractYandexToken(e.Uri);
            if (service.Id == "soundcloud") TryExtractSoundCloudClientId(e.Uri);
            if (!IsAllowedUrl(e.Uri)) {
                e.Cancel = true;
                return;
            }
            progressBar.Visible = true;
        };

        core.SourceChanged += async (s, e) => {
            var src = core.Source;
            UpdateStatusHost(src);
            if (service.Id == "yandex") TryExtractYandexToken(src);
            if (service.Id == "soundcloud") TryExtractSoundCloudClientId(src);
            await PollStateAsync();
        };

        core.HistoryChanged += (s, e) => {
            back.Enabled = view.CanGoBack;
            if (service.Id == "yandex") TryExtractYandexToken(core.Source);
        };

        core.NavigationCompleted += async (s, e) => {
            progressBar.Visible = false;
            var src = core.Source;
            UpdateStatusHost(src);
            if (service.Id == "yandex") TryExtractYandexToken(src);
            await PollStateAsync();
        };

        core.NewWindowRequested += OnNewWindowRequested;
        core.WindowCloseRequested += delegate {
            if (popup) Close();
        };
        core.ProcessFailed += (s, e) => {
            if (e.ProcessFailedKind == CoreWebView2ProcessFailedKind.BrowserProcessExited) {
                ExitCode = 4;
                Close();
            }
        };

        reload.Enabled = true;
        if (!popup) {
            pollTimer.Start();
            core.Navigate(startUrl);
        }
    }

    private void UpdateStatusHost(string url)
    {
        Uri u;
        if (Uri.TryCreate(url, UriKind.Absolute, out u) && !string.IsNullOrEmpty(u.Host)) {
            statusLabel.Text = u.Scheme + "://" + u.IdnHost;
        }
    }

    private async void OnNewWindowRequested(object sender, CoreWebView2NewWindowRequestedEventArgs e)
    {
        e.Handled = true;
        if (!IsAllowedUrl(e.Uri)) return;
        var deferral = e.GetDeferral();
        var child = new AuthWindow(service, profileDir, startUrl, true, popup ? parentWindow : this);
        try {
            child.Show(this);
            await child.InitializeAsync(view.CoreWebView2.Environment);
            if (!child.IsDisposed) {
                e.NewWindow = child.view.CoreWebView2;
            }
        } catch (Exception) {
            child.Dispose();
        } finally {
            deferral.Complete();
        }
    }

    private void TryExtractSoundCloudClientId(string url)
    {
        if (string.IsNullOrEmpty(url)) return;
        Uri uri;
        if (!Uri.TryCreate(url, UriKind.Absolute, out uri)) return;
        var host = uri.Host.ToLowerInvariant();
        bool allowedHost = host.EndsWith("soundcloud.com") || host.EndsWith("sndcdn.com")
            || (allowLoopbackHttp && (host == "127.0.0.1" || host == "localhost"));
        if (!allowedHost) return;
        var query = uri.Query;
        if (string.IsNullOrEmpty(query)) return;
        foreach (var pair in query.TrimStart('?').Split('&')) {
            if (!pair.StartsWith("client_id=", StringComparison.Ordinal)) continue;
            var raw = pair.Substring("client_id=".Length);
            var val = DecodeQueryValue(raw).Trim();
            if (ValidClientIdRegex.IsMatch(val)) {
                var target = popup && parentWindow != null ? parentWindow : this;
                if (target.seenClientIds.Add(val)) {
                    SendLine("CLIENT_ID " + val);
                }
            }
        }
    }

    private void TryExtractYandexToken(string url)
    {
        if (accepted || string.IsNullOrEmpty(url)) return;
        const string marker = "access_token=";
        int idx = url.IndexOf(marker, StringComparison.Ordinal);
        if (idx < 0) return;
        var rest = url.Substring(idx + marker.Length);
        int amp = rest.IndexOf('&');
        if (amp >= 0) rest = rest.Substring(0, amp);
        int hash = rest.IndexOf('#');
        if (hash >= 0) rest = rest.Substring(0, hash);
        var token = DecodeQueryValue(rest).Trim();
        if (token.Length < 16) return;
        EmitCandidate(token, token);
    }

    private void EmitCandidate(string key, string credential)
    {
        var target = popup && parentWindow != null ? parentWindow : this;
        if (target.accepted || target.pendingKey == key || target.rejectedKeys.Contains(key)) return;
        target.pendingKey = key;
        target.statusLabel.Text = "Проверяем вход…";
        var b64 = Convert.ToBase64String(Encoding.UTF8.GetBytes(credential));
        SendLine("CREDENTIAL " + b64);
    }

    private async Task PollStateAsync()
    {
        if (popup || accepted || IsDisposed || view.CoreWebView2 == null || checkingCookies) return;
        if (pendingKey != null) return;

        checkingCookies = true;
        try {
            var core = view.CoreWebView2;
            if (service.Id == "yandex") {
                TryExtractYandexToken(core.Source);
                return;
            }

            if (service.Id == "soundcloud") {
                var origins = allowLoopbackHttp
                    ? new[] { startUrl, "https://soundcloud.com", "https://m.soundcloud.com", "https://secure.soundcloud.com" }
                    : new[] { "https://soundcloud.com", "https://m.soundcloud.com", "https://secure.soundcloud.com" };
                foreach (var origin in origins) {
                    var list = await core.CookieManager.GetCookiesAsync(origin);
                    foreach (var cookie in list) {
                        if (cookie.Name == "oauth_token") {
                            var tok = (cookie.Value ?? string.Empty).Trim().Trim('"');
                            if (tok.Length >= 12) {
                                EmitCandidate(tok, tok);
                                return;
                            }
                        }
                    }
                }
                return;
            }

            if (service.Id == "youtube") {
                Uri cur;
                if (!Uri.TryCreate(core.Source, UriKind.Absolute, out cur)) return;
                var host = cur.Host.ToLowerInvariant();
                bool onMusicHost = host == "music.youtube.com"
                    || (allowLoopbackHttp && (host == "127.0.0.1" || host == "localhost") && cur.AbsolutePath.StartsWith("/music", StringComparison.OrdinalIgnoreCase));
                if (!onMusicHost) {
                    youtubeLandedAtUtc = DateTime.MinValue;
                    return;
                }
                if (youtubeLandedAtUtc == DateTime.MinValue) {
                    youtubeLandedAtUtc = DateTime.UtcNow;
                    return;
                }
                if ((DateTime.UtcNow - youtubeLandedAtUtc).TotalMilliseconds < 450) return;

                var merged = new Dictionary<string, string>(StringComparer.Ordinal);
                var origins = allowLoopbackHttp
                    ? new[] { startUrl }
                    : new[] { "https://www.youtube.com", "https://music.youtube.com" };
                foreach (var origin in origins) {
                    var list = await core.CookieManager.GetCookiesAsync(origin);
                    foreach (var c in list) {
                        var name = (c.Name ?? string.Empty).Trim();
                        var val = (c.Value ?? string.Empty).Trim();
                        if (name.Length > 0 && val.Length > 0) {
                            merged[name] = val;
                        }
                    }
                }
                string sapisid = null;
                if (merged.ContainsKey("SAPISID")) sapisid = merged["SAPISID"];
                else if (merged.ContainsKey("__Secure-3PAPISID")) sapisid = merged["__Secure-3PAPISID"];
                if (string.IsNullOrEmpty(sapisid)) return;

                var sb = new StringBuilder();
                foreach (var kv in merged) {
                    if (sb.Length > 0) sb.Append("; ");
                    sb.Append(kv.Key).Append('=').Append(kv.Value);
                }
                EmitCandidate(sapisid, sb.ToString());
            }
        } catch (Exception) {
            // Игнорируем разовые сбои во время закрытия/перезагрузки WebView2
        } finally {
            checkingCookies = false;
        }
    }

    private static string DecodeQueryValue(string value)
    {
        try { return Uri.UnescapeDataString(value.Replace('+', ' ')); }
        catch (Exception) { return value; }
    }

    private void HandleRejectExpired()
    {
        if (pendingKey != null) {
            rejectedKeys.Add(pendingKey);
            pendingKey = null;
        }
        youtubeLandedAtUtc = DateTime.MinValue;
        statusLabel.Text = "Сессия устарела — войдите заново";
        if (view.CoreWebView2 != null) {
            try { view.CoreWebView2.CookieManager.DeleteAllCookies(); } catch (Exception) { }
            try { view.CoreWebView2.Navigate(startUrl); } catch (Exception) { }
        }
    }

    private void RestoreWindow()
    {
        if (WindowState == FormWindowState.Minimized) WindowState = FormWindowState.Normal;
        BringToFront();
        Activate();
    }

    private void WatchParent()
    {
        try {
            string line;
            while ((line = Console.ReadLine()) != null) {
                if (line == "ACCEPT") {
                    accepted = true;
                    ExitCode = 0;
                    break;
                }
                if (line == "CLOSE") {
                    break;
                }
                if (line == "SHOW") {
                    BeginInvoke((Action)RestoreWindow);
                } else if (line == "REJECT_EXPIRED") {
                    BeginInvoke((Action)HandleRejectExpired);
                }
            }
        } catch (IOException) {
        } catch (InvalidOperationException) { return; }
        try { BeginInvoke((Action)Close); } catch (InvalidOperationException) { }
    }

    internal async void StartHost(object sender, EventArgs args)
    {
        new Thread(WatchParent) { IsBackground = true }.Start();
        try {
            Directory.CreateDirectory(profileDir);
            var environment = await CoreWebView2Environment.CreateAsync(null, profileDir);
            if (IsDisposed) return;
            await InitializeAsync(environment);
            if (IsDisposed) return;
            SendLine("READY");
        } catch (Exception ex) {
            SendLine("ERROR " + Convert.ToBase64String(Encoding.UTF8.GetBytes(ex.Message ?? ex.GetType().Name)));
            if (!IsDisposed) {
                ExitCode = 3;
                Close();
            }
        }
    }

    [STAThread]
    public static int Main(string[] args)
    {
        if (args.Length < 2) return 2;
        var service = AuthServiceSpec.Find(args[0]);
        if (service == null) return 2;
        var profileDir = Path.GetFullPath(args[1]);
        var startUrl = args.Length >= 3 && !string.IsNullOrWhiteSpace(args[2]) ? args[2] : service.DefaultUrl;

        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        using (var window = new AuthWindow(service, profileDir, startUrl, false, null)) {
            window.Shown += window.StartHost;
            Application.Run(window);
            return window.ExitCode;
        }
    }
}
