using System.Buffers.Binary;
using System.Net;
using System.Net.Sockets;

namespace CastlyLaptop.Protocol;

public static class CastlyProtocol
{
    public const short Magic = 0x414D;
    public const int HeaderSize = 16;
    public const int MaxChunkBytes = 1160;

    public const int DiscoveryPort = 8920;
    public const int VideoPort = 8921;
    public const int AudioPort = 8922;
    public const int ControlPort = 8923;
    public const int TvControlPort = 8924;
    public const int CastHttpPort = 8925;
    public const int TvHttpPort = 8926;

    public const byte PktVideoConfig = 1;
    public const byte PktVideoFrame = 2;
    public const byte PktAudioConfig = 3;
    public const byte PktAudioFrame = 4;
    public const byte PktIdrRequest = 5;
    public const byte PktStop = 6;

    public const int VideoFlagKeyFrame = 1;

    public const int AudioRouteBoth = 0;
    public const int AudioRouteTv = 1;
    public const int AudioRoutePhone = 2; // Laptop / Phone Private Output
    public const int AudioRouteMute = 3;

    public const string BrandName = "Castly";
    public const string CreatorName = "Rahul Roshiya";
    public const string InstagramHandle = "@r0shiya.rahul";
    public const string InstagramUrl = "https://www.instagram.com/r0shiya.rahul/";

    public const string DiscoverQuery = "AURAMIRROR_PING";
    public const string DiscoverPrefix = "AURAMIRROR_TV|";

    public static void WriteHeader(
        byte[] buf,
        byte type,
        int flags,
        int frameId,
        int fragIndex,
        int fragCount,
        long ptsUs)
    {
        BinaryPrimitives.WriteInt16BigEndian(buf.AsSpan(0, 2), Magic);
        buf[2] = type;
        buf[3] = (byte)(flags & 0xFF);
        BinaryPrimitives.WriteUInt16BigEndian(buf.AsSpan(4, 2), (ushort)(frameId & 0xFFFF));
        buf[6] = (byte)(fragIndex & 0xFF);
        buf[7] = (byte)(fragCount & 0xFF);
        BinaryPrimitives.WriteInt64BigEndian(buf.AsSpan(8, 8), ptsUs);
    }

    public static bool TryReadPacketType(ReadOnlySpan<byte> buf, out byte type)
    {
        type = 0;
        if (buf.Length < HeaderSize) return false;
        if (BinaryPrimitives.ReadInt16BigEndian(buf[..2]) != Magic) return false;
        type = buf[2];
        return true;
    }

    public static string? ResolveRoutableLocalIp(string tvIp)
    {
        try
        {
            using var ds = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp);
            ds.Connect(IPAddress.Parse(tvIp.Trim()), TvControlPort);
            if (ds.LocalEndPoint is IPEndPoint ep && !IPAddress.IsLoopback(ep.Address))
            {
                return ep.Address.ToString();
            }
        }
        catch
        {
        }
        return null;
    }

    public static string FormatBytes(long bytes)
    {
        if (bytes < 1024) return $"{bytes} B";
        double kb = bytes / 1024.0;
        if (kb < 1024) return $"{kb:F1} KB";
        double mb = kb / 1024.0;
        if (mb < 1024) return $"{mb:F1} MB";
        return $"{mb / 1024.0:F2} GB";
    }
}

public sealed record DiscoveredTv(string Name, string Ip, string Via, long PingMs)
{
    public override string ToString() => $"{Name} ({Ip}) • {PingMs}ms";
}

public sealed class TvCastInfo
{
    public string State { get; init; } = "idle";
    public long PosMs { get; init; }
    public long DurMs { get; init; }
    public string Title { get; init; } = "";
    public int AudioRoute { get; init; }
    public string Error { get; init; } = "";
}

public sealed class TvStatusSnapshot
{
    public string TvName { get; init; } = "Smart TV";
    public string Ip { get; init; } = "";
    public string Network { get; init; } = "Wi-Fi";
    public int AudioRoute { get; init; }
    public bool FillMode { get; init; }
    public bool MirrorActive { get; init; }
    public bool PrivacyActive { get; init; }
    public bool LowLatencyMode { get; init; }
    public long StorageFreeMb { get; init; }
    public long StorageTotalMb { get; init; }
    public long RamFreeMb { get; init; }
    public long RamTotalMb { get; init; }
    public TvCastInfo Cast { get; init; } = new();
}

public sealed record TvAppEntry(string Label, string Package);

public sealed record LaptopDriveItem(string Token, string FilePath, string Name, string Mime, long SizeBytes)
{
    public string SizeText => CastlyProtocol.FormatBytes(SizeBytes);
}
