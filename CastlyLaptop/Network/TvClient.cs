using System.Collections.Concurrent;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Http;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using CastlyLaptop.Protocol;

namespace CastlyLaptop.Network;

public static class TvClient
{
    private static readonly HttpClient Http = new() { Timeout = TimeSpan.FromSeconds(4) };
    private static readonly HttpClient UploadHttp = new() { Timeout = TimeSpan.FromMinutes(10) };

    public static async Task<List<DiscoveredTv>> DiscoverTvsAsync(CancellationToken ct = default)
    {
        var results = new ConcurrentDictionary<string, DiscoveredTv>(StringComparer.OrdinalIgnoreCase);
        var probeBytes = Encoding.UTF8.GetBytes(CastlyProtocol.DiscoverQuery);
        var targets = new HashSet<IPAddress> { IPAddress.Broadcast };

        foreach (var ni in NetworkInterface.GetAllNetworkInterfaces())
        {
            if (ni.OperationalStatus != OperationalStatus.Up) continue;
            if (ni.NetworkInterfaceType == NetworkInterfaceType.Loopback) continue;
            foreach (var ua in ni.GetIPProperties().UnicastAddresses)
            {
                if (ua.Address.AddressFamily != AddressFamily.InterNetwork) continue;
                var ipBytes = ua.Address.GetAddressBytes();
                var maskBytes = ua.IPv4Mask?.GetAddressBytes();
                if (maskBytes is { Length: 4 })
                {
                    var bcast = new byte[4];
                    for (int i = 0; i < 4; i++) bcast[i] = (byte)(ipBytes[i] | ~maskBytes[i]);
                    targets.Add(new IPAddress(bcast));
                }
            }
        }

        try
        {
            using var udp = new UdpClient(0) { EnableBroadcast = true };
            var sw = Stopwatch.StartNew();

            foreach (var target in targets)
            {
                try
                {
                    await udp.SendAsync(probeBytes, new IPEndPoint(target, CastlyProtocol.DiscoveryPort), ct);
                }
                catch
                {
                }
            }

            var deadline = DateTime.UtcNow.AddMilliseconds(1500);
            while (DateTime.UtcNow < deadline && !ct.IsCancellationRequested)
            {
                var remaining = deadline - DateTime.UtcNow;
                if (remaining <= TimeSpan.Zero) break;

                try
                {
                    using var recvCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
                    recvCts.CancelAfter(remaining);
                    var res = await udp.ReceiveAsync(recvCts.Token);
                    var text = Encoding.UTF8.GetString(res.Buffer).Trim();
                    if (text.StartsWith(CastlyProtocol.DiscoverPrefix, StringComparison.Ordinal))
                    {
                        var payload = text[CastlyProtocol.DiscoverPrefix.Length..].Split('|');
                        var name = payload.ElementAtOrDefault(0);
                        if (string.IsNullOrWhiteSpace(name)) name = "Smart TV";
                        var ip = res.RemoteEndPoint.Address.ToString();
                        results.TryAdd(ip, new DiscoveredTv(name, ip, "Wi-Fi", Math.Max(1, sw.ElapsedMilliseconds)));
                    }
                }
                catch
                {
                    break;
                }
            }
        }
        catch
        {
        }

        return results.Values.OrderBy(t => t.PingMs).ToList();
    }

    public static async Task<DiscoveredTv?> PingTvByIpAsync(string tvIp, CancellationToken ct = default)
    {
        var clean = tvIp.Trim();
        if (string.IsNullOrWhiteSpace(clean)) return null;

        try
        {
            var probeBytes = Encoding.UTF8.GetBytes(CastlyProtocol.DiscoverQuery);
            using var udp = new UdpClient(0);
            var sw = Stopwatch.StartNew();
            await udp.SendAsync(probeBytes, new IPEndPoint(IPAddress.Parse(clean), CastlyProtocol.DiscoveryPort), ct);

            using var recvCts = CancellationTokenSource.CreateLinkedTokenSource(ct);
            recvCts.CancelAfter(1200);
            var res = await udp.ReceiveAsync(recvCts.Token);
            var text = Encoding.UTF8.GetString(res.Buffer).Trim();
            if (text.StartsWith(CastlyProtocol.DiscoverPrefix, StringComparison.Ordinal))
            {
                var parts = text[CastlyProtocol.DiscoverPrefix.Length..].Split('|');
                var name = parts.ElementAtOrDefault(0);
                if (string.IsNullOrWhiteSpace(name)) name = "Smart TV";
                return new DiscoveredTv(name, clean, "Direct IP", Math.Max(1, sw.ElapsedMilliseconds));
            }
        }
        catch
        {
        }
        return null;
    }

    public static async Task SendUdpCommandAsync(string tvIp, object payload)
    {
        var clean = tvIp.Trim();
        if (string.IsNullOrWhiteSpace(clean)) return;
        try
        {
            var json = JsonSerializer.Serialize(payload);
            var bytes = Encoding.UTF8.GetBytes(json);
            using var udp = new UdpClient();
            await udp.SendAsync(bytes, new IPEndPoint(IPAddress.Parse(clean), CastlyProtocol.TvControlPort));
        }
        catch
        {
        }
    }

    public static async Task<TvStatusSnapshot?> FetchStatusHttpAsync(string tvIp, CancellationToken ct = default)
    {
        var clean = tvIp.Trim();
        if (string.IsNullOrWhiteSpace(clean)) return null;
        try
        {
            var raw = await Http.GetStringAsync($"http://{clean}:{CastlyProtocol.TvHttpPort}/status", ct);
            using var doc = JsonDocument.Parse(raw);
            return ParseStatus(doc.RootElement);
        }
        catch
        {
            return null;
        }
    }

    public static async Task<TvStatusSnapshot?> PostCommandHttpAsync(string tvIp, object payload, CancellationToken ct = default)
    {
        var clean = tvIp.Trim();
        if (string.IsNullOrWhiteSpace(clean)) return null;
        try
        {
            var json = JsonSerializer.Serialize(payload);
            using var content = new StringContent(json, Encoding.UTF8, "application/json");
            using var resp = await Http.PostAsync($"http://{clean}:{CastlyProtocol.TvHttpPort}/cmd", content, ct);
            var raw = await resp.Content.ReadAsStringAsync(ct);
            using var doc = JsonDocument.Parse(raw);
            return ParseStatus(doc.RootElement);
        }
        catch
        {
            // UDP fallback if HTTP fails
            await SendUdpCommandAsync(clean, payload);
            return null;
        }
    }

    public static async Task<List<TvAppEntry>> FetchTvAppsHttpAsync(string tvIp, CancellationToken ct = default)
    {
        var list = new List<TvAppEntry>();
        var clean = tvIp.Trim();
        if (string.IsNullOrWhiteSpace(clean)) return list;
        try
        {
            var raw = await Http.GetStringAsync($"http://{clean}:{CastlyProtocol.TvHttpPort}/apps", ct);
            using var doc = JsonDocument.Parse(raw);
            if (doc.RootElement.TryGetProperty("apps", out var arr) && arr.ValueKind == JsonValueKind.Array)
            {
                foreach (var el in arr.EnumerateArray())
                {
                    var label = el.TryGetProperty("label", out var l) ? l.GetString() ?? "" : "";
                    var pkg = el.TryGetProperty("package", out var p) ? p.GetString() ?? "" : "";
                    if (!string.IsNullOrWhiteSpace(pkg))
                    {
                        list.Add(new TvAppEntry(string.IsNullOrWhiteSpace(label) ? pkg : label, pkg));
                    }
                }
            }
        }
        catch
        {
        }
        return list;
    }

    public static async Task<(bool Ok, string Message)> UploadFileToTvAsync(
        string tvIp,
        string filePath,
        string kind,
        Action<int>? onProgress = null,
        CancellationToken ct = default)
    {
        var clean = tvIp.Trim();
        if (string.IsNullOrWhiteSpace(clean)) return (false, "Connect to a Smart TV first.");
        if (!File.Exists(filePath)) return (false, "Selected file does not exist.");

        try
        {
            var fi = new FileInfo(filePath);
            var encodedName = Uri.EscapeDataString(fi.Name);
            var url = $"http://{clean}:{CastlyProtocol.TvHttpPort}/upload?kind={Uri.EscapeDataString(kind)}&name={encodedName}";

            using var content = new ProgressStreamContent(filePath, fi.Length, onProgress);
            using var resp = await UploadHttp.PostAsync(url, content, ct);
            var body = await resp.Content.ReadAsStringAsync(ct);

            if (!resp.IsSuccessStatusCode)
            {
                try
                {
                    using var doc = JsonDocument.Parse(body);
                    if (doc.RootElement.TryGetProperty("error", out var err))
                        return (false, err.GetString() ?? resp.ReasonPhrase ?? "Upload failed");
                }
                catch
                {
                }
                return (false, $"HTTP {(int)resp.StatusCode} {resp.ReasonPhrase}");
            }

            return (true, $"Sent {fi.Name} ({CastlyProtocol.FormatBytes(fi.Length)}) to TV cleanly.");
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }

    private static TvStatusSnapshot ParseStatus(JsonElement root)
    {
        TvCastInfo castInfo = new();
        if (root.TryGetProperty("cast", out var castEl) && castEl.ValueKind == JsonValueKind.Object)
        {
            castInfo = new TvCastInfo
            {
                State = GetStr(castEl, "state", "idle"),
                PosMs = GetLong(castEl, "posMs"),
                DurMs = GetLong(castEl, "durMs"),
                Title = GetStr(castEl, "title"),
                AudioRoute = (int)GetLong(castEl, "audioRoute"),
                Error = GetStr(castEl, "err")
            };
        }

        return new TvStatusSnapshot
        {
            TvName = GetStr(root, "tvName", "Smart TV"),
            Ip = GetStr(root, "ip"),
            Network = GetStr(root, "network", "Wi-Fi"),
            AudioRoute = (int)GetLong(root, "audioRoute"),
            FillMode = GetBool(root, "fillMode"),
            MirrorActive = GetBool(root, "mirrorActive"),
            PrivacyActive = GetBool(root, "privacyActive"),
            LowLatencyMode = GetBool(root, "lowLatencyMode"),
            StorageFreeMb = GetLong(root, "storageFreeMb"),
            StorageTotalMb = GetLong(root, "storageTotalMb"),
            RamFreeMb = GetLong(root, "ramFreeMb"),
            RamTotalMb = GetLong(root, "ramTotalMb"),
            Cast = castInfo
        };
    }

    private static string GetStr(JsonElement el, string prop, string fallback = "")
        => el.TryGetProperty(prop, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() ?? fallback : fallback;

    private static long GetLong(JsonElement el, string prop)
        => el.TryGetProperty(prop, out var v) && v.TryGetInt64(out var n) ? n : 0;

    private static bool GetBool(JsonElement el, string prop)
        => el.TryGetProperty(prop, out var v) && (v.ValueKind == JsonValueKind.True || v.ValueKind == JsonValueKind.False) && v.GetBoolean();

    private sealed class ProgressStreamContent : HttpContent
    {
        private readonly string _path;
        private readonly long _length;
        private readonly Action<int>? _onProgress;

        public ProgressStreamContent(string path, long length, Action<int>? onProgress)
        {
            _path = path;
            _length = length;
            _onProgress = onProgress;
            Headers.ContentLength = length;
            Headers.TryAddWithoutValidation("Content-Type", "application/octet-stream");
        }

        protected override async Task SerializeToStreamAsync(Stream stream, TransportContext? context)
        {
            var buf = new byte[32 * 1024];
            long sent = 0;
            int lastPct = -1;
            await using var fs = new FileStream(_path, FileMode.Open, FileAccess.Read, FileShare.ReadWrite, 32 * 1024, true);
            while (true)
            {
                int read = await fs.ReadAsync(buf);
                if (read <= 0) break;
                await stream.WriteAsync(buf.AsMemory(0, read));
                sent += read;
                if (_length > 0 && _onProgress != null)
                {
                    int pct = (int)Math.Clamp(sent * 100L / _length, 0, 100);
                    if (pct != lastPct)
                    {
                        lastPct = pct;
                        _onProgress(pct);
                    }
                }
            }
            await stream.FlushAsync();
        }

        protected override bool TryComputeLength(out long length)
        {
            length = _length;
            return true;
        }
    }
}
