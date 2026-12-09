using System.Diagnostics;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Threading;
using CastlyLaptop.Mirror;
using CastlyLaptop.Network;
using CastlyLaptop.Protocol;
using Forms = System.Windows.Forms;
using MediaColor = System.Windows.Media.Color;
using WpfDragEventArgs = System.Windows.DragEventArgs;
using WpfKeyEventArgs = System.Windows.Input.KeyEventArgs;
using WpfMouseEventArgs = System.Windows.Input.MouseEventArgs;
using WpfPoint = System.Windows.Point;
using WpfRadioButton = System.Windows.Controls.RadioButton;

namespace CastlyLaptop;

public partial class MainWindow : Window
{
    private readonly LaptopDriveHttpServer _driveServer = new();
    private readonly LaptopMirrorEngine _mirrorEngine = new();
    private readonly DispatcherTimer _statusTimer;
    private readonly List<DiscoveredTv> _discoveredTvs = new();

    private string _activeTvIp = "";
    private bool _fillMode;
    private int _audioRoute = CastlyProtocol.AudioRouteBoth;
    private bool _isDraggingSeek;
    private WpfPoint? _lastTouchPt;
    private long _lastMouseSendMs;

    public MainWindow()
    {
        InitializeComponent();
        _driveServer.EnsureStarted();
        _mirrorEngine.StateChanged += MirrorEngine_StateChanged;
        _mirrorEngine.StatsUpdated += MirrorEngine_StatsUpdated;

        _statusTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1.5) };
        _statusTimer.Tick += async (_, _) => await RefreshTvStatusAsync();

        Loaded += MainWindow_Loaded;
        Closed += MainWindow_Closed;
    }

    private async void MainWindow_Loaded(object sender, RoutedEventArgs e)
    {
        PlayLaunchIntro();
        CheckMirrorEngineBanner();

        // Auto-scan network immediately on launch
        await ScanAndAutoSelectAsync();
    }

    private void MainWindow_Closed(object? sender, EventArgs e)
    {
        _statusTimer.Stop();
        _mirrorEngine.Dispose();
        _driveServer.Dispose();
    }

    private void PlayLaunchIntro()
    {
        var scaleAnim = new DoubleAnimation(0.84, 1.0, TimeSpan.FromMilliseconds(450))
        {
            EasingFunction = new BackEase { EasingMode = EasingMode.EaseOut, Amplitude = 0.35 }
        };
        IntroScale.BeginAnimation(ScaleTransform.ScaleXProperty, scaleAnim);
        IntroScale.BeginAnimation(ScaleTransform.ScaleYProperty, scaleAnim);

        var timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(1550) };
        timer.Tick += (_, _) =>
        {
            timer.Stop();
            DismissIntro();
        };
        timer.Start();
    }

    private void DismissIntro()
    {
        if (IntroOverlay.Visibility != Visibility.Visible) return;
        var fade = new DoubleAnimation(1.0, 0.0, TimeSpan.FromMilliseconds(320));
        fade.Completed += (_, _) => IntroOverlay.Visibility = Visibility.Collapsed;
        IntroOverlay.BeginAnimation(OpacityProperty, fade);
    }

    private void IntroOverlay_Click(object sender, MouseButtonEventArgs e) => DismissIntro();

    private void CheckMirrorEngineBanner()
    {
        var path = LaptopMirrorEngine.FindFfmpegPath();
        if (path != null)
        {
            TxtEnginePath.Text = $"Ready: {path}";
            TxtEnginePath.Foreground = new SolidColorBrush(MediaColor.FromRgb(0x2E, 0xCC, 0x8F));
            BtnSetupEngine.Visibility = Visibility.Collapsed;
        }
        else
        {
            TxtEnginePath.Text = "Screen Mirror encoder not installed on this laptop yet. Click below to install automatically.";
            TxtEnginePath.Foreground = new SolidColorBrush(MediaColor.FromRgb(0xE5, 0xB9, 0x5C));
            BtnSetupEngine.Visibility = Visibility.Visible;
        }
    }

    private async void BtnSetupEngine_Click(object sender, RoutedEventArgs e)
    {
        BtnSetupEngine.IsEnabled = false;
        BtnSetupEngine.Content = "Installing Engine...";
        TxtFooterMessage.Text = "Installing Gyan.FFmpeg via Windows Package Manager...";
        var (ok, msg) = await LaptopMirrorEngine.InstallFfmpegViaWingetAsync();
        TxtFooterMessage.Text = msg;
        BtnSetupEngine.Content = "1-Tap Install Engine (FFmpeg)";
        BtnSetupEngine.IsEnabled = true;
        if (ok) CheckMirrorEngineBanner();
    }

    private void NavTab_Checked(object sender, RoutedEventArgs e)
    {
        if (!IsLoaded) return;
        PanelMirror.Visibility = TabMirror.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
        PanelCast.Visibility = TabCast.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
        PanelDrive.Visibility = TabDrive.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
        PanelRemote.Visibility = TabRemote.IsChecked == true ? Visibility.Visible : Visibility.Collapsed;
    }

    private void BtnMinimize_Click(object sender, RoutedEventArgs e) => WindowState = WindowState.Minimized;
    private void BtnMaximize_Click(object sender, RoutedEventArgs e) =>
        WindowState = WindowState == WindowState.Maximized ? WindowState.Normal : WindowState.Maximized;
    private void BtnClose_Click(object sender, RoutedEventArgs e) => Close();

    private async void BtnScanTvs_Click(object sender, RoutedEventArgs e) => await ScanAndAutoSelectAsync();

    private async Task ScanAndAutoSelectAsync()
    {
        BtnScanTvs.IsEnabled = false;
        TxtFooterMessage.Text = "Scanning Wi-Fi / Hotspot for Castly Smart TVs...";
        var found = await TvClient.DiscoverTvsAsync();

        // Also probe the currently typed TV IP directly in case multicast is restricted by router
        var manualIp = TxtTvIp.Text.Trim();
        if (!string.IsNullOrWhiteSpace(manualIp) && found.All(t => t.Ip != manualIp))
        {
            var direct = await TvClient.PingTvByIpAsync(manualIp);
            if (direct != null) found.Insert(0, direct);
        }

        _discoveredTvs.Clear();
        _discoveredTvs.AddRange(found);
        CmbTvs.ItemsSource = null;
        CmbTvs.ItemsSource = _discoveredTvs;

        if (found.Count > 0)
        {
            CmbTvs.SelectedIndex = 0;
            TxtTvIp.Text = found[0].Ip;
            await ConnectToTvAsync(found[0].Ip, found[0].Name);
        }
        else
        {
            TxtFooterMessage.Text = "No TVs replied automatically — verify TV & Laptop share Wi-Fi/Hotspot or enter TV IP.";
        }
        BtnScanTvs.IsEnabled = true;
    }

    private void CmbTvs_SelectionChanged(object sender, SelectionChangedEventArgs e)
    {
        if (CmbTvs.SelectedItem is DiscoveredTv tv)
            TxtTvIp.Text = tv.Ip;
    }

    private async void BtnConnectTv_Click(object sender, RoutedEventArgs e)
    {
        var ip = TxtTvIp.Text.Trim();
        if (string.IsNullOrWhiteSpace(ip)) return;
        await ConnectToTvAsync(ip, "Smart TV");
    }

    private async Task ConnectToTvAsync(string ip, string fallbackName)
    {
        BtnConnectTv.IsEnabled = false;
        TxtFooterMessage.Text = $"Connecting to Castly TV at {ip}...";

        var status = await TvClient.PostCommandHttpAsync(ip, new
        {
            cmd = "hello",
            phoneName = $"{Environment.MachineName} (Laptop)",
            via = "Windows Studio"
        });

        if (status != null)
        {
            _activeTvIp = ip;
            ApplyTvStatusUi(status);
            _statusTimer.Start();
            TxtFooterMessage.Text = $"Connected to {status.TvName} ({ip}) over {status.Network}.";
            await RefreshTvAppsAsync();
        }
        else
        {
            var ping = await TvClient.PingTvByIpAsync(ip);
            if (ping != null)
            {
                _activeTvIp = ip;
                TxtHudTvName.Text = ping.Name;
                TxtConnState.Text = ping.Name;
                DotConnState.Fill = new SolidColorBrush(MediaColor.FromRgb(0x2E, 0xCC, 0x8F));
                _statusTimer.Start();
                TxtFooterMessage.Text = $"Paired via UDP to {ping.Name} ({ip}).";
            }
            else
            {
                _activeTvIp = "";
                _statusTimer.Stop();
                TxtConnState.Text = "Unreachable";
                DotConnState.Fill = new SolidColorBrush(MediaColor.FromRgb(0xFF, 0x4D, 0x2E));
                TxtFooterMessage.Text = $"Could not reach Castly TV on {ip}. Open Castly on TV and confirm same Wi-Fi/Hotspot.";
            }
        }
        BtnConnectTv.IsEnabled = true;
    }

    private async Task RefreshTvStatusAsync()
    {
        if (string.IsNullOrWhiteSpace(_activeTvIp)) return;
        var status = await TvClient.FetchStatusHttpAsync(_activeTvIp);
        if (status != null) ApplyTvStatusUi(status);
    }

    private void ApplyTvStatusUi(TvStatusSnapshot st)
    {
        _fillMode = st.FillMode;
        _audioRoute = st.AudioRoute;
        DotConnState.Fill = new SolidColorBrush(MediaColor.FromRgb(0x2E, 0xCC, 0x8F));
        TxtConnState.Text = st.TvName;
        TxtHudTvName.Text = st.TvName;
        TxtHudStats.Text = $"RAM: {st.RamFreeMb} MB free  •  Disk: {st.StorageFreeMb} MB";
        string aspectLabel = st.FillMode ? "Fill" : "Fit";
        string routeLabel = st.AudioRoute switch
        {
            1 => "TV Only",
            2 => "Private Mute TV",
            3 => "Mute",
            _ => "Both"
        };
        TxtHudMode.Text = $"Aspect: {aspectLabel}  •  Audio: {routeLabel}";
        TxtUploadStorageNote.Text = $"TV Storage Free: {st.StorageFreeMb} MB (minimum 100 MB safety buffer kept free). Drag & drop APK/Image/File below.";

        ChkMirrorFill.IsChecked = st.FillMode;
        ChkLowLatency.IsChecked = st.LowLatencyMode;
        ChkPrivacyCurtain.IsChecked = st.PrivacyActive;

        if (!string.IsNullOrWhiteSpace(st.Cast.Title) && st.Cast.State != "idle")
        {
            TxtCastNowPlaying.Text = $"{st.Cast.Title} ({st.Cast.State})";
            if (!_isDraggingSeek && st.Cast.DurMs > 0)
            {
                SliderSeek.Maximum = st.Cast.DurMs;
                SliderSeek.Value = Math.Clamp(st.Cast.PosMs, 0, st.Cast.DurMs);
            }
            TxtCastTime.Text = $"{FormatMs(st.Cast.PosMs)} / {FormatMs(st.Cast.DurMs)}";
        }
        else
        {
            TxtCastNowPlaying.Text = "TV Player Idle";
            TxtCastTime.Text = "00:00 / 00:00";
        }
    }

    private string RequireTvIp()
    {
        var ip = string.IsNullOrWhiteSpace(_activeTvIp) ? TxtTvIp.Text.Trim() : _activeTvIp;
        if (string.IsNullOrWhiteSpace(ip))
        {
            TxtFooterMessage.Text = "Enter or scan your Smart TV IP first.";
            return "";
        }
        return ip;
    }

    // ==================== MIRROR ====================

    private async void BtnMirrorStart_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;

        var preset = PresetCinema.IsChecked == true
            ? MirrorQualityPreset.Cinema1080p30
            : PresetGame.IsChecked == true
                ? MirrorQualityPreset.Game720p60
                : MirrorQualityPreset.Balanced720p30;

        if (preset == MirrorQualityPreset.Game720p60)
        {
            ChkLowLatency.IsChecked = true;
            await TvClient.SendUdpCommandAsync(ip, new { cmd = "low_latency", enabled = true });
        }

        await TvClient.SendUdpCommandAsync(ip, new { cmd = "audio_route", route = _audioRoute });
        _mirrorEngine.Start(ip, preset, ChkMirrorAudio.IsChecked == true);
    }

    private void BtnMirrorStop_Click(object sender, RoutedEventArgs e) => _mirrorEngine.Stop();

    private void MirrorEngine_StateChanged(bool streaming, string note)
    {
        Dispatcher.Invoke(() =>
        {
            TxtMirrorStatusTitle.Text = streaming ? "Screen Mirror Active on TV" : "Ready to Mirror Desktop";
            TxtMirrorStatsLine.Text = note;
            BtnMirrorStart.Visibility = streaming ? Visibility.Collapsed : Visibility.Visible;
            BtnMirrorStop.Visibility = streaming ? Visibility.Visible : Visibility.Collapsed;
            TxtFooterMessage.Text = note;
        });
    }

    private void MirrorEngine_StatsUpdated(int fps, int kbps, long frames)
    {
        Dispatcher.Invoke(() =>
        {
            if (_mirrorEngine.IsStreaming)
            {
                TxtMirrorStatsLine.Text = $"Streaming {fps} FPS  •  {kbps} kbps  •  {frames} frames sent cleanly over UDP";
            }
        });
    }

    private async void ChkFill_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        _fillMode = ChkMirrorFill.IsChecked == true;
        await TvClient.PostCommandHttpAsync(ip, new { cmd = "aspect", fill = _fillMode });
    }

    private async void BtnToggleAspect_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        _fillMode = !_fillMode;
        ChkMirrorFill.IsChecked = _fillMode;
        await TvClient.PostCommandHttpAsync(ip, new { cmd = "aspect", fill = _fillMode });
        TxtFooterMessage.Text = $"TV screen scaling switched to {(_fillMode ? "Fill Fullscreen" : "Fit Aspect")}.";
    }

    private async void ChkLowLatency_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        await TvClient.PostCommandHttpAsync(ip, new { cmd = "low_latency", enabled = ChkLowLatency.IsChecked == true });
    }

    private async void ChkPrivacy_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        await TvClient.PostCommandHttpAsync(ip, new { cmd = "privacy", enabled = ChkPrivacyCurtain.IsChecked == true });
    }

    private async void AudioRoute_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        if (sender is WpfRadioButton rb && int.TryParse(rb.Tag?.ToString(), out int route))
        {
            _audioRoute = route;
            await TvClient.PostCommandHttpAsync(ip, new { cmd = "audio_route", route });
        }
    }

    // ==================== VIDEO CAST ====================

    private async void BtnBrowseCastVideo_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;

        var dlg = new Microsoft.Win32.OpenFileDialog
        {
            Title = "Choose Movie / Video to Cast to TV",
            Filter = "Video Files|*.mp4;*.mkv;*.webm;*.mov;*.avi;*.ts;*.m3u8|All Files|*.*"
        };
        if (dlg.ShowDialog() != true) return;

        TxtLocalVideoPath.Text = dlg.FileName;
        var hosted = _driveServer.HostSingleMedia(dlg.FileName);
        if (hosted == null)
        {
            TxtFooterMessage.Text = "Could not host selected file.";
            return;
        }
        var url = _driveServer.GetSingleMediaUrl(ip, hosted);
        TxtCastUrl.Text = url;
        TxtCastTitle.Text = Path.GetFileNameWithoutExtension(hosted.Name);

        await TvClient.PostCommandHttpAsync(ip, new
        {
            cmd = "cast_play",
            url,
            title = hosted.Name,
            audioRoute = _audioRoute,
            posMs = 0L
        });
        TxtFooterMessage.Text = $"Casting {hosted.Name} directly to TV — safe to minimize laptop!";
    }

    private async void BtnCastUrl_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        var url = TxtCastUrl.Text.Trim();
        if (string.IsNullOrWhiteSpace(url)) return;

        await TvClient.PostCommandHttpAsync(ip, new
        {
            cmd = "cast_play",
            url,
            title = TxtCastTitle.Text.Trim(),
            audioRoute = _audioRoute,
            posMs = 0L
        });
        TxtFooterMessage.Text = "Sent stream link directly to TV hardware player.";
    }

    private async void BtnCastResume_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.PostCommandHttpAsync(ip, new { cmd = "cast_resume" });
    }

    private async void BtnCastPause_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.PostCommandHttpAsync(ip, new { cmd = "cast_pause" });
    }

    private async void BtnCastStop_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.PostCommandHttpAsync(ip, new { cmd = "cast_stop" });
    }

    private async void BtnSyncBeep_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.PostCommandHttpAsync(ip, new { cmd = "sync_beep" });
    }

    private void SliderSeek_MouseDown(object sender, MouseButtonEventArgs e) => _isDraggingSeek = true;

    private async void SliderSeek_MouseUp(object sender, MouseButtonEventArgs e)
    {
        _isDraggingSeek = false;
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip))
            await TvClient.PostCommandHttpAsync(ip, new { cmd = "cast_seek", posMs = (long)SliderSeek.Value });
    }

    // ==================== DRIVE & UPLOAD ====================

    private void RefreshDriveListUi()
    {
        var items = _driveServer.Items;
        LstDriveFiles.ItemsSource = null;
        LstDriveFiles.ItemsSource = items;
        TxtDriveSummary.Text = $"{items.Count} file(s) ready in Laptop-as-TV-Drive (port 8925)";
    }

    private void BtnAddDriveFiles_Click(object sender, RoutedEventArgs e)
    {
        var dlg = new Microsoft.Win32.OpenFileDialog
        {
            Title = "Add Videos, Photos, or APKs to Laptop Drive",
            Multiselect = true
        };
        if (dlg.ShowDialog() != true) return;
        foreach (var file in dlg.FileNames) _driveServer.AddDriveFile(file);
        RefreshDriveListUi();
    }

    private void BtnAddDriveFolder_Click(object sender, RoutedEventArgs e)
    {
        using var dlg = new Forms.FolderBrowserDialog { Description = "Choose folder to browse & stream on TV" };
        if (dlg.ShowDialog() == Forms.DialogResult.OK && !string.IsNullOrWhiteSpace(dlg.SelectedPath))
        {
            int count = _driveServer.AddDriveFolder(dlg.SelectedPath);
            RefreshDriveListUi();
            TxtFooterMessage.Text = $"Shared {count} media/APK files from folder without using TV storage.";
        }
    }

    private void BtnClearDrive_Click(object sender, RoutedEventArgs e)
    {
        _driveServer.ClearDriveItems();
        RefreshDriveListUi();
    }

    private async void BtnOpenDriveOnTv_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        var baseUrl = _driveServer.GetDriveBaseUrl(ip);
        await TvClient.PostCommandHttpAsync(ip, new { cmd = "open_phone_drive", url = baseUrl });
        TxtFooterMessage.Text = $"Opened Laptop-as-TV-Drive on TV ({baseUrl}).";
    }

    private async void BtnSendApk_Click(object sender, RoutedEventArgs e) => await PickAndUploadAsync("apk", "APK Files|*.apk|All Files|*.*");
    private async void BtnSendPhoto_Click(object sender, RoutedEventArgs e) => await PickAndUploadAsync("image", "Image Files|*.jpg;*.jpeg;*.png;*.webp|All Files|*.*");
    private async void BtnSendAnyFile_Click(object sender, RoutedEventArgs e) => await PickAndUploadAsync("file", "All Files|*.*");

    private async Task PickAndUploadAsync(string kind, string filter)
    {
        var dlg = new Microsoft.Win32.OpenFileDialog { Filter = filter };
        if (dlg.ShowDialog() != true) return;
        await UploadPathToTvAsync(dlg.FileName, kind);
    }

    private void PanelDrive_DragOver(object sender, WpfDragEventArgs e)
    {
        if (e.Data.GetDataPresent(System.Windows.DataFormats.FileDrop))
            e.Effects = System.Windows.DragDropEffects.Copy;
        else
            e.Effects = System.Windows.DragDropEffects.None;
        e.Handled = true;
    }

    private async void PanelDrive_Drop(object sender, WpfDragEventArgs e)
    {
        if (!e.Data.GetDataPresent(System.Windows.DataFormats.FileDrop)) return;
        if (e.Data.GetData(System.Windows.DataFormats.FileDrop) is string[] files)
        {
            foreach (var f in files)
            {
                if (!File.Exists(f)) continue;
                var ext = Path.GetExtension(f).ToLowerInvariant();
                var kind = ext == ".apk" ? "apk"
                    : (ext is ".jpg" or ".jpeg" or ".png" or ".webp") ? "image"
                    : "file";
                await UploadPathToTvAsync(f, kind);
            }
        }
    }

    private async Task UploadPathToTvAsync(string path, string kind)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;

        PbUpload.Visibility = Visibility.Visible;
        PbUpload.Value = 0;
        TxtUploadStatus.Foreground = new SolidColorBrush(MediaColor.FromRgb(0xE5, 0xB9, 0x5C));
        TxtUploadStatus.Text = $"Sending {Path.GetFileName(path)} to TV...";

        var (ok, msg) = await TvClient.UploadFileToTvAsync(ip, path, kind, pct =>
        {
            Dispatcher.Invoke(() => PbUpload.Value = pct);
        });

        PbUpload.Visibility = Visibility.Collapsed;
        TxtUploadStatus.Foreground = new SolidColorBrush(ok
            ? MediaColor.FromRgb(0x2E, 0xCC, 0x8F)
            : MediaColor.FromRgb(0xFF, 0x4D, 0x2E));
        TxtUploadStatus.Text = msg;
        TxtFooterMessage.Text = msg;
        await RefreshTvStatusAsync();
    }

    private async void BtnOpenVault_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.PostCommandHttpAsync(ip, new { cmd = "open_vault", tab = 0 });
    }

    private async void BtnSpeedup_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        var st = await TvClient.PostCommandHttpAsync(ip, new { cmd = "tv_speedup" });
        if (st != null) ApplyTvStatusUi(st);
        TxtFooterMessage.Text = "1-Tap TV Speedup RAM executed on Smart TV.";
    }

    private async void BtnToggleHud_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.PostCommandHttpAsync(ip, new { cmd = "toggle_hud" });
    }

    // ==================== REMOTE & APPS ====================

    private async void TxtTypeToTv_KeyDown(object sender, WpfKeyEventArgs e)
    {
        if (e.Key == Key.Enter)
        {
            e.Handled = true;
            await SendTypedTextAsync();
        }
    }

    private async void BtnSendTypeText_Click(object sender, RoutedEventArgs e) => await SendTypedTextAsync();

    private async Task SendTypedTextAsync()
    {
        var ip = RequireTvIp();
        var text = TxtTypeToTv.Text;
        if (string.IsNullOrEmpty(ip) || string.IsNullOrEmpty(text)) return;
        await TvClient.SendUdpCommandAsync(ip, new { cmd = "type_text", text });
        TxtTypeToTv.Clear();
        TxtFooterMessage.Text = $"Typed \"{text}\" on TV.";
    }

    private async void NavKey_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip) || sender is not FrameworkElement fe) return;
        var key = fe.Tag?.ToString() ?? "";
        if (!string.IsNullOrEmpty(key)) await TvClient.SendUdpCommandAsync(ip, new { cmd = "nav", key });
    }

    private async void SliderVolume_MouseUp(object sender, MouseButtonEventArgs e)
    {
        var ip = RequireTvIp();
        int pct = (int)Math.Round(SliderVolume.Value);
        TxtVolumePct.Text = $"{pct}%";
        if (!string.IsNullOrEmpty(ip)) await TvClient.SendUdpCommandAsync(ip, new { cmd = "vol_set", pct });
    }

    private void TouchpadArea_MouseMove(object sender, WpfMouseEventArgs e)
    {
        var pos = e.GetPosition(TouchpadArea);
        if (_lastTouchPt == null)
        {
            _lastTouchPt = pos;
            return;
        }
        var dx = (float)((pos.X - _lastTouchPt.Value.X) / Math.Max(100, TouchpadArea.ActualWidth));
        var dy = (float)((pos.Y - _lastTouchPt.Value.Y) / Math.Max(100, TouchpadArea.ActualHeight));
        _lastTouchPt = pos;

        long now = Environment.TickCount64;
        if (now - _lastMouseSendMs < 24 || string.IsNullOrWhiteSpace(_activeTvIp)) return;
        if (Math.Abs(dx) < 0.002f && Math.Abs(dy) < 0.002f) return;
        _lastMouseSendMs = now;
        _ = TvClient.SendUdpCommandAsync(_activeTvIp, new { cmd = "mouse_move", dx = dx * 1.4f, dy = dy * 1.4f });
    }

    private void TouchpadArea_MouseLeave(object sender, WpfMouseEventArgs e) => _lastTouchPt = null;

    private async void TouchpadArea_MouseUp(object sender, MouseButtonEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.SendUdpCommandAsync(ip, new { cmd = "mouse_click" });
    }

    private async void BtnMouseClick_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (!string.IsNullOrEmpty(ip)) await TvClient.SendUdpCommandAsync(ip, new { cmd = "mouse_click" });
    }

    private async void BtnRefreshApps_Click(object sender, RoutedEventArgs e) => await RefreshTvAppsAsync();

    private async Task RefreshTvAppsAsync()
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip)) return;
        var apps = await TvClient.FetchTvAppsHttpAsync(ip);
        IcTvApps.ItemsSource = apps;
    }

    private async void BtnLaunchTvApp_Click(object sender, RoutedEventArgs e)
    {
        var ip = RequireTvIp();
        if (string.IsNullOrEmpty(ip) || sender is not FrameworkElement fe) return;
        var pkg = fe.Tag?.ToString() ?? "";
        if (!string.IsNullOrEmpty(pkg))
        {
            await TvClient.PostCommandHttpAsync(ip, new { cmd = "launch_app", pkg });
            TxtFooterMessage.Text = $"Launched app ({pkg}) on Smart TV.";
        }
    }

    private void TxtInstagram_Click(object sender, MouseButtonEventArgs e)
    {
        try
        {
            Process.Start(new ProcessStartInfo(CastlyProtocol.InstagramUrl) { UseShellExecute = true });
        }
        catch
        {
        }
    }

    private static string FormatMs(long ms)
    {
        if (ms <= 0) return "00:00";
        var ts = TimeSpan.FromMilliseconds(ms);
        return ts.TotalHours >= 1 ? ts.ToString(@"hh\:mm\:ss") : ts.ToString(@"mm\:ss");
    }
}
