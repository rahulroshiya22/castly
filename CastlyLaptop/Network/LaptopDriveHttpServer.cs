using System.Collections.Concurrent;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Text;
using System.Text.Json;
using CastlyLaptop.Protocol;

namespace CastlyLaptop.Network;

/// <summary>
/// Zero-privilege TCP HTTP/1.1 Byte-Range server bound to port 8925.
/// Serves both single Cast movies (/media/<token>) and Laptop-as-TV-Drive folders (/drive/list, /drive/file).
/// Supports O(1) random-access seeking via 206 Partial Content with zero TV storage consumed.
/// </summary>
public sealed class LaptopDriveHttpServer : IDisposable
{
    private readonly ConcurrentDictionary<string, LaptopDriveItem> _driveItems = new();
    private volatile LaptopDriveItem? _currentMedia;
    private TcpListener? _listener;
    private CancellationTokenSource? _cts;

    public IReadOnlyCollection<LaptopDriveItem> Items => _driveItems.Values.OrderBy(i => i.Name).ToList();

    public void EnsureStarted()
    {
        if (_cts != null) return;
        _cts = new CancellationTokenSource();
        var token = _cts.Token;
        try
        {
            _listener = new TcpListener(IPAddress.Any, CastlyProtocol.CastHttpPort);
            _listener.Server.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            _listener.Start();
            _ = Task.Run(() => AcceptLoopAsync(token), token);
        }
        catch
        {
        }
    }

    public LaptopDriveItem? HostSingleMedia(string filePath)
    {
        var item = BuildItem(filePath);
        if (item == null) return null;
        _currentMedia = item;
        EnsureStarted();
        return item;
    }

    public LaptopDriveItem? AddDriveFile(string filePath)
    {
        var item = BuildItem(filePath);
        if (item == null) return null;
        _driveItems[item.Token] = item;
        EnsureStarted();
        return item;
    }

    public int AddDriveFolder(string folderPath)
    {
        if (!Directory.Exists(folderPath)) return 0;
        var allowedExts = new HashSet<string>(StringComparer.OrdinalIgnoreCase)
        {
            ".mp4", ".mkv", ".webm", ".mov", ".avi", ".ts", ".m3u8",
            ".jpg", ".jpeg", ".png", ".webp", ".apk", ".mp3", ".aac", ".m4a"
        };
        int added = 0;
        foreach (var file in Directory.EnumerateFiles(folderPath).Take(120))
        {
            if (!allowedExts.Contains(Path.GetExtension(file))) continue;
            if (AddDriveFile(file) != null) added++;
        }
        EnsureStarted();
        return added;
    }

    public void RemoveDriveItem(string token) => _driveItems.TryRemove(token, out _);

    public void ClearDriveItems() => _driveItems.Clear();

    public string GetSingleMediaUrl(string tvIp, LaptopDriveItem item)
    {
        var localIp = CastlyProtocol.ResolveRoutableLocalIp(tvIp) ?? "127.0.0.1";
        EnsureStarted();
        return $"http://{localIp}:{CastlyProtocol.CastHttpPort}/media/{item.Token}";
    }

    public string GetDriveBaseUrl(string tvIp)
    {
        var localIp = CastlyProtocol.ResolveRoutableLocalIp(tvIp) ?? "127.0.0.1";
        EnsureStarted();
        return $"http://{localIp}:{CastlyProtocol.CastHttpPort}";
    }

    private static LaptopDriveItem? BuildItem(string filePath)
    {
        try
        {
            if (!File.Exists(filePath)) return null;
            var fi = new FileInfo(filePath);
            if (fi.Length <= 0) return null;
            var ext = fi.Extension.ToLowerInvariant();
            var mime = ext switch
            {
                ".mp4" => "video/mp4",
                ".mkv" => "video/x-matroska",
                ".webm" => "video/webm",
                ".mov" => "video/quicktime",
                ".avi" => "video/x-msvideo",
                ".ts" => "video/mp2t",
                ".m3u8" => "application/vnd.apple.mpegurl",
                ".jpg" or ".jpeg" => "image/jpeg",
                ".png" => "image/png",
                ".webp" => "image/webp",
                ".apk" => "application/vnd.android.package-archive",
                ".mp3" => "audio/mpeg",
                ".aac" or ".m4a" => "audio/mp4",
                _ => "application/octet-stream"
            };
            var token = Guid.NewGuid().ToString("N")[..12];
            return new LaptopDriveItem(token, fi.FullName, fi.Name, mime, fi.Length);
        }
        catch
        {
            return null;
        }
    }

    private async Task AcceptLoopAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested && _listener != null)
        {
            try
            {
                var client = await _listener.AcceptTcpClientAsync(ct);
                _ = Task.Run(() => HandleClientAsync(client, ct), ct);
            }
            catch
            {
                if (ct.IsCancellationRequested) break;
            }
        }
    }

    private async Task HandleClientAsync(TcpClient client, CancellationToken ct)
    {
        using (client)
        {
            try
            {
                client.ReceiveTimeout = 15000;
                client.SendTimeout = 30000;
                await using var netStream = client.GetStream();
                using var reader = new StreamReader(netStream, Encoding.ASCII, false, 4096, leaveOpen: true);

                var reqLine = await reader.ReadLineAsync(ct);
                if (string.IsNullOrWhiteSpace(reqLine)) return;
                var parts = reqLine.Split(' ');
                if (parts.Length < 2) return;
                var method = parts[0].ToUpperInvariant();
                var rawTarget = parts[1];
                var qIdx = rawTarget.IndexOf('?');
                var path = qIdx >= 0 ? rawTarget[..qIdx] : rawTarget;
                var query = qIdx >= 0 ? rawTarget[(qIdx + 1)..] : "";

                string? rangeHeader = null;
                while (true)
                {
                    var line = await reader.ReadLineAsync(ct);
                    if (string.IsNullOrEmpty(line)) break;
                    if (line.StartsWith("Range:", StringComparison.OrdinalIgnoreCase))
                        rangeHeader = line["Range:".Length..].Trim();
                }

                if (path == "/drive/list")
                {
                    var filesPayload = _driveItems.Values.OrderBy(x => x.Name).Select(x => new
                    {
                        id = x.Token,
                        name = x.Name,
                        mime = x.Mime,
                        size = x.SizeBytes
                    });
                    var json = JsonSerializer.SerializeToUtf8Bytes(new { ok = true, files = filesPayload });
                    var hdr = $"HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: {json.Length}\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n";
                    await netStream.WriteAsync(Encoding.ASCII.GetBytes(hdr), ct);
                    await netStream.WriteAsync(json, ct);
                    await netStream.FlushAsync(ct);
                    return;
                }

                LaptopDriveItem? media = null;
                if (path == "/drive/file")
                {
                    var id = query.Split('&')
                        .FirstOrDefault(p => p.StartsWith("id=", StringComparison.Ordinal))?
                        .Split('=', 2).ElementAtOrDefault(1) ?? "";
                    _driveItems.TryGetValue(id, out media);
                }
                else if (_currentMedia is { } cur && path.EndsWith($"/media/{cur.Token}", StringComparison.Ordinal))
                {
                    media = cur;
                }

                if (media == null || !File.Exists(media.FilePath))
                {
                    await netStream.WriteAsync("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"u8.ToArray(), ct);
                    return;
                }

                long total = new FileInfo(media.FilePath).Length;
                long start = 0;
                long end = total - 1;
                bool isPartial = false;

                if (!string.IsNullOrEmpty(rangeHeader) && rangeHeader.StartsWith("bytes=", StringComparison.OrdinalIgnoreCase))
                {
                    var spec = rangeHeader["bytes=".Length..].Split(',')[0].Trim();
                    var dash = spec.IndexOf('-');
                    if (dash >= 0)
                    {
                        var left = spec[..dash].Trim();
                        var right = spec[(dash + 1)..].Trim();
                        if (string.IsNullOrEmpty(left) && long.TryParse(right, out var suffix))
                        {
                            start = Math.Max(0, total - suffix);
                            end = total - 1;
                            isPartial = true;
                        }
                        else if (long.TryParse(left, out var parsedStart))
                        {
                            start = parsedStart;
                            end = long.TryParse(right, out var parsedEnd) ? Math.Min(total - 1, parsedEnd) : total - 1;
                            isPartial = true;
                        }
                    }
                }

                if (start >= total || start > end)
                {
                    var hdr416 = $"HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */{total}\r\nConnection: close\r\n\r\n";
                    await netStream.WriteAsync(Encoding.ASCII.GetBytes(hdr416), ct);
                    return;
                }

                long len = end - start + 1;
                var sb = new StringBuilder();
                sb.Append(isPartial ? "HTTP/1.1 206 Partial Content\r\n" : "HTTP/1.1 200 OK\r\n");
                sb.Append($"Content-Type: {media.Mime}\r\n");
                sb.Append("Accept-Ranges: bytes\r\n");
                sb.Append($"Content-Length: {len}\r\n");
                if (isPartial) sb.Append($"Content-Range: bytes {start}-{end}/{total}\r\n");
                sb.Append("Access-Control-Allow-Origin: *\r\n");
                sb.Append("Connection: close\r\n\r\n");

                await netStream.WriteAsync(Encoding.ASCII.GetBytes(sb.ToString()), ct);
                if (method == "HEAD") return;

                var buf = new byte[64 * 1024];
                await using var fs = new FileStream(media.FilePath, FileMode.Open, FileAccess.Read, FileShare.ReadWrite, 64 * 1024, true);
                if (start > 0) fs.Seek(start, SeekOrigin.Begin);
                long remaining = len;
                while (remaining > 0 && !ct.IsCancellationRequested)
                {
                    int toRead = (int)Math.Min(buf.Length, remaining);
                    int read = await fs.ReadAsync(buf.AsMemory(0, toRead), ct);
                    if (read <= 0) break;
                    await netStream.WriteAsync(buf.AsMemory(0, read), ct);
                    remaining -= read;
                }
                await netStream.FlushAsync(ct);
            }
            catch
            {
            }
        }
    }

    public void Dispose()
    {
        _cts?.Cancel();
        try { _listener?.Stop(); } catch { }
        _listener = null;
        _cts = null;
    }
}
