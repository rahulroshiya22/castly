using System.Buffers.Binary;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Windows.Forms;
using CastlyLaptop.Protocol;
using NAudio.Wave;

namespace CastlyLaptop.Mirror;

public enum MirrorQualityPreset
{
    Balanced720p30,
    Cinema1080p30,
    Game720p60
}

/// <summary>
/// Captures Windows screen (via FFmpeg GDI + Baseline H.264 Annex-B) and WASAPI Desktop System Audio Loopback
/// (via NAudio + AAC-LC) and streams packets using the exact AuraMirror/Castly 16-byte UDP protocol (ports 8921/8922/8923).
/// </summary>
public sealed class LaptopMirrorEngine : IDisposable
{
    private Process? _videoProc;
    private Process? _audioProc;
    private WasapiLoopbackCapture? _loopback;
    private BufferedWaveProvider? _pcmBuffer;
    private CancellationTokenSource? _cts;
    private long _startTimestamp;
    private int _videoFrameId;
    private int _audioFrameId;
    private byte[]? _lastVideoConfigPayload;
    private string _activeTvIp = "";
    private int _activeW = 1280;
    private int _activeH = 720;

    public bool IsStreaming { get; private set; }
    public event Action<bool, string>? StateChanged;
    public event Action<int, int, long>? StatsUpdated;

    public static string? FindFfmpegPath()
    {
        var candidates = new List<string>
        {
            Path.Combine(AppContext.BaseDirectory, "ffmpeg.exe"),
            "ffmpeg.exe"
        };

        var local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        var wingetRoot = Path.Combine(local, "Microsoft", "WinGet", "Packages");
        if (Directory.Exists(wingetRoot))
        {
            try
            {
                foreach (var pkg in Directory.EnumerateDirectories(wingetRoot, "*FFmpeg*"))
                {
                    foreach (var exe in Directory.EnumerateFiles(pkg, "ffmpeg.exe", SearchOption.AllDirectories))
                        candidates.Add(exe);
                }
            }
            catch
            {
            }
        }

        candidates.Add(@"C:\ffmpeg\bin\ffmpeg.exe");
        candidates.Add(@"C:\Program Files\ffmpeg\bin\ffmpeg.exe");

        foreach (var path in candidates)
        {
            if (path == "ffmpeg.exe")
            {
                var pathEnv = Environment.GetEnvironmentVariable("PATH") ?? "";
                foreach (var dir in pathEnv.Split(';', StringSplitOptions.RemoveEmptyEntries))
                {
                    var full = Path.Combine(dir.Trim(), "ffmpeg.exe");
                    if (File.Exists(full)) return full;
                }
            }
            else if (File.Exists(path))
            {
                return path;
            }
        }
        return null;
    }

    public static async Task<(bool Ok, string Message)> InstallFfmpegViaWingetAsync()
    {
        try
        {
            var psi = new ProcessStartInfo("winget", "install --id Gyan.FFmpeg -e --accept-source-agreements --accept-package-agreements")
            {
                UseShellExecute = false,
                CreateNoWindow = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            using var p = Process.Start(psi);
            if (p == null) return (false, "Could not launch Windows Package Manager (winget).");
            await p.WaitForExitAsync();
            var found = FindFfmpegPath();
            return found != null
                ? (true, $"Mirror Engine ready at {found}")
                : (false, $"winget exited with code {p.ExitCode}. Please install Gyan.FFmpeg and retry.");
        }
        catch (Exception ex)
        {
            return (false, ex.Message);
        }
    }

    public void Start(string tvIp, MirrorQualityPreset preset, bool captureSystemAudio)
    {
        Stop();
        var ffmpeg = FindFfmpegPath();
        if (ffmpeg == null)
        {
            StateChanged?.Invoke(false, "Mirror Engine (FFmpeg) not found on this laptop. Click 'Setup Mirror Engine' below.");
            return;
        }

        var bounds = Screen.PrimaryScreen?.Bounds ?? new System.Drawing.Rectangle(0, 0, 1920, 1080);
        int rawW = Math.Max(640, bounds.Width);
        int rawH = Math.Max(480, bounds.Height);

        int maxW = preset == MirrorQualityPreset.Cinema1080p30 ? 1920 : 1280;
        int maxH = preset == MirrorQualityPreset.Cinema1080p30 ? 1072 : 720;
        int fps = preset == MirrorQualityPreset.Game720p60 ? 60 : 30;
        int bitrateKbps = preset == MirrorQualityPreset.Cinema1080p30 ? 5500 : preset == MirrorQualityPreset.Game720p60 ? 4500 : 3500;

        float scale = Math.Min(1f, Math.Min((float)maxW / rawW, (float)maxH / rawH));
        _activeW = Math.Max(256, ((int)(rawW * scale)) / 16 * 16);
        _activeH = Math.Max(256, ((int)(rawH * scale)) / 16 * 16);

        _cts = new CancellationTokenSource();
        var ct = _cts.Token;
        _startTimestamp = Stopwatch.GetTimestamp();
        _videoFrameId = 0;
        _audioFrameId = 0;
        _lastVideoConfigPayload = null;
        _activeTvIp = tvIp.Trim();
        IsStreaming = true;

        StateChanged?.Invoke(true, $"Starting {_activeW}x{_activeH} @ {fps}fps -> {_activeTvIp}...");

        _ = Task.Run(() => RunControlListenerAsync(ct), ct);
        _ = Task.Run(() => RunVideoLoopAsync(ffmpeg, _activeTvIp, fps, bitrateKbps, ct), ct);
        if (captureSystemAudio)
        {
            _ = Task.Run(() => RunAudioLoopAsync(ffmpeg, _activeTvIp, ct), ct);
        }
    }

    public void Stop(string reason = "Mirror stopped")
    {
        if (!IsStreaming && _cts == null) return;
        IsStreaming = false;
        try { _cts?.Cancel(); } catch { }
        _cts = null;

        try { _loopback?.StopRecording(); } catch { }
        try { _loopback?.Dispose(); } catch { }
        _loopback = null;

        KillQuietly(_videoProc);
        KillQuietly(_audioProc);
        _videoProc = null;
        _audioProc = null;

        SendStopPacketQuietly(_activeTvIp);
        StateChanged?.Invoke(false, reason);
    }

    private static void SendStopPacketQuietly(string tvIp)
    {
        if (string.IsNullOrWhiteSpace(tvIp)) return;
        try
        {
            var pkt = new byte[CastlyProtocol.HeaderSize];
            CastlyProtocol.WriteHeader(pkt, CastlyProtocol.PktStop, 0, 0, 0, 1, 0L);
            using var udp = new UdpClient();
            var addr = IPAddress.Parse(tvIp);
            udp.Send(pkt, pkt.Length, new IPEndPoint(addr, CastlyProtocol.VideoPort));
            udp.Send(pkt, pkt.Length, new IPEndPoint(addr, CastlyProtocol.AudioPort));
        }
        catch
        {
        }
    }

    private long ElapsedUs => (long)((Stopwatch.GetTimestamp() - _startTimestamp) * 1_000_000.0 / Stopwatch.Frequency);

    private async Task RunControlListenerAsync(CancellationToken ct)
    {
        try
        {
            using var udp = new UdpClient(CastlyProtocol.ControlPort);
            udp.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
            while (!ct.IsCancellationRequested)
            {
                var res = await udp.ReceiveAsync(ct);
                if (CastlyProtocol.TryReadPacketType(res.Buffer, out var type) && type == CastlyProtocol.PktStop)
                {
                    Stop();
                    break;
                }
            }
        }
        catch
        {
        }
    }

    private async Task RunVideoLoopAsync(string ffmpeg, string tvIp, int fps, int bitrateKbps, CancellationToken ct)
    {
        Socket? sock = null;
        try
        {
            sock = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp)
            {
                SendBufferSize = 512 * 1024
            };
            var endpoint = new IPEndPoint(IPAddress.Parse(tvIp), CastlyProtocol.VideoPort);

            var args = $"-hide_banner -loglevel error -f gdigrab -framerate {fps} -draw_mouse 1 -i desktop " +
                       $"-vf \"scale={_activeW}:{_activeH}:flags=fast_bilinear\" " +
                       $"-c:v libx264 -preset ultrafast -tune zerolatency -profile:v baseline -level 3.1 " +
                       $"-x264-params \"sliced-threads=0:slices=1:repeat-headers=1\" " +
                       $"-pix_fmt yuv420p -b:v {bitrateKbps}k -maxrate {bitrateKbps}k -bufsize {bitrateKbps / 2}k " +
                       $"-g {fps * 2} -keyint_min {fps} -bf 0 -aud 0 -f h264 pipe:1";

            var psi = new ProcessStartInfo(ffmpeg, args)
            {
                UseShellExecute = false,
                CreateNoWindow = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            _videoProc = Process.Start(psi);
            if (_videoProc == null)
            {
                StateChanged?.Invoke(false, "Failed to start mirror encoder.");
                return;
            }
            var stderrTask = _videoProc.StandardError.ReadToEndAsync(ct);

            StateChanged?.Invoke(true, $"Live Mirror {_activeW}x{_activeH} @ {fps}fps -> {tvIp}");

            var stdout = _videoProc.StandardOutput.BaseStream;
            var readBuf = new byte[128 * 1024];
            var annexBuffer = new List<byte>(256 * 1024);

            byte[]? pendingSps = null;
            byte[]? pendingPps = null;
            long framesInSec = 0;
            long bytesInSec = 0;
            long totalFrames = 0;
            var lastStatTick = Environment.TickCount64;

            while (!ct.IsCancellationRequested)
            {
                int n = await stdout.ReadAsync(readBuf, ct);
                if (n <= 0) break;
                for (int i = 0; i < n; i++) annexBuffer.Add(readBuf[i]);

                // Extract complete NALUs terminated by next Annex-B start code
                while (TryExtractNextNalu(annexBuffer, out var nalu))
                {
                    if (nalu.Length < 5) continue;
                    int hdrOffset = (nalu[2] == 1) ? 3 : 4;
                    int nalType = nalu[hdrOffset] & 0x1F;
                    long ptsUs = ElapsedUs;

                    if (nalType == 7) // SPS
                    {
                        pendingSps = nalu;
                        continue;
                    }
                    if (nalType == 8) // PPS
                    {
                        pendingPps = nalu;
                        if (pendingSps != null)
                        {
                            var csd = new byte[pendingSps.Length + pendingPps.Length];
                            Buffer.BlockCopy(pendingSps, 0, csd, 0, pendingSps.Length);
                            Buffer.BlockCopy(pendingPps, 0, csd, pendingSps.Length, pendingPps.Length);

                            var cfg = new byte[8 + csd.Length];
                            BinaryPrimitives.WriteInt32BigEndian(cfg.AsSpan(0, 4), _activeW);
                            BinaryPrimitives.WriteInt32BigEndian(cfg.AsSpan(4, 4), _activeH);
                            Buffer.BlockCopy(csd, 0, cfg, 8, csd.Length);
                            _lastVideoConfigPayload = cfg;

                            SendFragmented(sock, endpoint, CastlyProtocol.PktVideoConfig, 0, Interlocked.Increment(ref _videoFrameId), ptsUs, cfg);
                        }
                        continue;
                    }
                    if (nalType == 6 || nalType == 9) // SEI or AUD
                    {
                        continue;
                    }

                    bool isKey = nalType == 5;
                    if (isKey && _lastVideoConfigPayload != null)
                    {
                        SendFragmented(sock, endpoint, CastlyProtocol.PktVideoConfig, 0, Interlocked.Increment(ref _videoFrameId), ptsUs, _lastVideoConfigPayload);
                    }

                    int flags = isKey ? CastlyProtocol.VideoFlagKeyFrame : 0;
                    SendFragmented(sock, endpoint, CastlyProtocol.PktVideoFrame, flags, Interlocked.Increment(ref _videoFrameId), ptsUs, nalu);

                    totalFrames++;
                    framesInSec++;
                    bytesInSec += nalu.Length;

                    long now = Environment.TickCount64;
                    if (now - lastStatTick >= 1000)
                    {
                        long elapsed = Math.Max(1, now - lastStatTick);
                        int calcFps = (int)(framesInSec * 1000 / elapsed);
                        int calcKbps = (int)(bytesInSec * 8 / elapsed);
                        StatsUpdated?.Invoke(calcFps, calcKbps, totalFrames);
                        framesInSec = 0;
                        bytesInSec = 0;
                        lastStatTick = now;
                    }
                }
            }

            if (totalFrames == 0 && !ct.IsCancellationRequested)
            {
                var err = (await stderrTask).Trim();
                if (!string.IsNullOrEmpty(err))
                {
                    Stop($"Encoder error: {err.Split('\n')[0].Trim()}");
                    return;
                }
            }
        }
        catch (OperationCanceledException)
        {
        }
        catch (Exception ex)
        {
            if (!ct.IsCancellationRequested)
            {
                Stop($"Mirror stopped: {ex.Message}");
                return;
            }
        }
        finally
        {
            sock?.Dispose();
            if (IsStreaming) Stop();
        }
    }

    private async Task RunAudioLoopAsync(string ffmpeg, string tvIp, CancellationToken ct)
    {
        Socket? sock = null;
        try
        {
            sock = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp);
            var endpoint = new IPEndPoint(IPAddress.Parse(tvIp), CastlyProtocol.AudioPort);

            // Capture desktop audio via WASAPI loopback and convert to clean 48kHz Stereo 16-bit PCM
            _loopback = new WasapiLoopbackCapture();
            var targetFmt = new WaveFormat(48000, 16, 2);
            _pcmBuffer = new BufferedWaveProvider(_loopback.WaveFormat)
            {
                DiscardOnBufferOverflow = true,
                BufferDuration = TimeSpan.FromMilliseconds(250)
            };
            using var resampler = new MediaFoundationResampler(_pcmBuffer, targetFmt) { ResamplerQuality = 30 };

            _loopback.DataAvailable += (_, e) =>
            {
                if (e.BytesRecorded > 0)
                    _pcmBuffer?.AddSamples(e.Buffer, 0, e.BytesRecorded);
            };
            _loopback.StartRecording();

            var args = "-hide_banner -loglevel error -f s16le -ar 48000 -ac 2 -i pipe:0 -c:a aac -b:a 96k -f adts pipe:1";
            var psi = new ProcessStartInfo(ffmpeg, args)
            {
                UseShellExecute = false,
                CreateNoWindow = true,
                RedirectStandardInput = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true
            };
            _audioProc = Process.Start(psi);
            if (_audioProc == null) return;
            _ = _audioProc.StandardError.ReadToEndAsync(ct);

            // Send initial AudioConfig: 48000Hz, 2ch, AAC-LC AudioSpecificConfig [0x11, 0x90]
            var cfg = new byte[10];
            BinaryPrimitives.WriteInt32BigEndian(cfg.AsSpan(0, 4), 48000);
            BinaryPrimitives.WriteInt32BigEndian(cfg.AsSpan(4, 4), 2);
            cfg[8] = 0x11;
            cfg[9] = 0x90;
            SendFragmented(sock, endpoint, CastlyProtocol.PktAudioConfig, 0, Interlocked.Increment(ref _audioFrameId), ElapsedUs, cfg);

            // Feed PCM writer loop (pushes silence when system sound pauses so AAC timestamps never stall)
            var stdin = _audioProc.StandardInput.BaseStream;
            _ = Task.Run(async () =>
            {
                var pcmChunk = new byte[3840]; // 20ms at 48kHz 16-bit stereo
                while (!ct.IsCancellationRequested)
                {
                    Array.Clear(pcmChunk);
                    if (_pcmBuffer.BufferedBytes > 0)
                    {
                        resampler.Read(pcmChunk, 0, pcmChunk.Length);
                    }
                    try
                    {
                        await stdin.WriteAsync(pcmChunk, ct);
                        await stdin.FlushAsync(ct);
                    }
                    catch
                    {
                        break;
                    }
                    await Task.Delay(18, ct);
                }
            }, ct);

            // Read ADTS AAC frames, strip 7-byte ADTS header, send raw AAC frame to TV UDP 8922
            var stdout = _audioProc.StandardOutput.BaseStream;
            var adtsBuf = new List<byte>(8192);
            var rx = new byte[4096];
            int cfgCounter = 0;

            while (!ct.IsCancellationRequested)
            {
                int n = await stdout.ReadAsync(rx, ct);
                if (n <= 0) break;
                for (int i = 0; i < n; i++) adtsBuf.Add(rx[i]);

                while (TryExtractNextAdtsRawPayload(adtsBuf, out var rawAac))
                {
                    long ptsUs = ElapsedUs;
                    if (++cfgCounter % 50 == 0)
                    {
                        SendFragmented(sock, endpoint, CastlyProtocol.PktAudioConfig, 0, Interlocked.Increment(ref _audioFrameId), ptsUs, cfg);
                    }
                    SendFragmented(sock, endpoint, CastlyProtocol.PktAudioFrame, 0, Interlocked.Increment(ref _audioFrameId), ptsUs, rawAac);
                }
            }
        }
        catch
        {
        }
        finally
        {
            sock?.Dispose();
        }
    }

    private static bool TryExtractNextNalu(List<byte> buf, out byte[] nalu)
    {
        nalu = Array.Empty<byte>();
        int first = FindStartCode(buf, 0);
        if (first < 0)
        {
            if (buf.Count > 16) buf.RemoveRange(0, buf.Count - 4);
            return false;
        }
        if (first > 0) buf.RemoveRange(0, first);

        int startLen = (buf.Count >= 4 && buf[2] == 0 && buf[3] == 1) ? 4 : 3;
        int next = FindStartCode(buf, startLen);
        if (next < 0) return false;

        nalu = new byte[next];
        buf.CopyTo(0, nalu, 0, next);
        buf.RemoveRange(0, next);
        return true;
    }

    private static int FindStartCode(List<byte> buf, int startIdx)
    {
        int limit = buf.Count - 3;
        for (int i = startIdx; i <= limit; i++)
        {
            if (buf[i] == 0 && buf[i + 1] == 0)
            {
                if (buf[i + 2] == 1) return i;
                if (i + 3 < buf.Count && buf[i + 2] == 0 && buf[i + 3] == 1) return i;
            }
        }
        return -1;
    }

    private static bool TryExtractNextAdtsRawPayload(List<byte> buf, out byte[] rawAac)
    {
        rawAac = Array.Empty<byte>();
        while (buf.Count >= 2 && !(buf[0] == 0xFF && (buf[1] & 0xF0) == 0xF0))
            buf.RemoveAt(0);
        if (buf.Count < 7) return false;

        int frameLen = ((buf[3] & 0x03) << 11) | (buf[4] << 3) | ((buf[5] & 0xE0) >> 5);
        int headerLen = (buf[1] & 0x01) == 0 ? 9 : 7;
        if (frameLen <= headerLen || frameLen > 8192)
        {
            buf.RemoveAt(0);
            return false;
        }
        if (buf.Count < frameLen) return false;

        int payloadLen = frameLen - headerLen;
        rawAac = new byte[payloadLen];
        buf.CopyTo(headerLen, rawAac, 0, payloadLen);
        buf.RemoveRange(0, frameLen);
        return true;
    }

    private static void SendFragmented(
        Socket sock,
        EndPoint endpoint,
        byte type,
        int flags,
        int frameId,
        long ptsUs,
        byte[] payload)
    {
        const int maxChunk = CastlyProtocol.MaxChunkBytes;
        int totalFrags = Math.Max(1, (payload.Length + maxChunk - 1) / maxChunk);
        if (totalFrags > 255) return;

        var pkt = new byte[CastlyProtocol.HeaderSize + maxChunk];
        int offset = 0;
        for (int idx = 0; idx < totalFrags; idx++)
        {
            int len = Math.Min(maxChunk, payload.Length - offset);
            CastlyProtocol.WriteHeader(pkt, type, flags, frameId, idx, totalFrags, ptsUs);
            Buffer.BlockCopy(payload, offset, pkt, CastlyProtocol.HeaderSize, len);
            sock.SendTo(pkt, 0, CastlyProtocol.HeaderSize + len, SocketFlags.None, endpoint);
            offset += len;
            if (totalFrags > 3 && idx + 1 < totalFrags)
                Thread.SpinWait(400);
        }
    }

    private static void KillQuietly(Process? proc)
    {
        if (proc == null) return;
        try { if (!proc.HasExited) proc.Kill(entireProcessTree: true); } catch { }
        try { proc.Dispose(); } catch { }
    }

    public void Dispose() => Stop();
}
