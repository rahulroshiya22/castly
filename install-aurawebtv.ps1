param(
    [string]$TvIp = "",
    [switch]$KeepData
)

$adb = "C:\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "c:\Users\rahul\Downloads\tv\android-sdk\platform-tools\adb.exe" }
if (-not (Test-Path $adb)) { $adb = "adb" }
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$apkPath = Join-Path $scriptDir "AuraWebTV.apk"
$pkg = "com.rahulop.aurawebtv"

if (-not (Test-Path $apkPath)) {
    Write-Host "AuraWebTV.apk not found at $apkPath"
    exit 1
}

$dev = ""
if ([string]::IsNullOrWhiteSpace($TvIp)) {
    $attached = (& $adb devices) | Select-String "^\s*([^\s]+)\s+device\s*$" | ForEach-Object { $_.Matches[0].Groups[1].Value } | Select-Object -First 1
    if ($attached) {
        $dev = $attached
        Write-Host "Using already connected device: $dev"
    }
}

if ([string]::IsNullOrWhiteSpace($dev)) {
    if ([string]::IsNullOrWhiteSpace($TvIp)) {
        $TvIp = (Read-Host "Enter TV IP (or press Enter to auto-scan Wi-Fi/hotspot)").Trim()
    }

    if ([string]::IsNullOrWhiteSpace($TvIp)) {
        $ips = (Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
            $_.InterfaceAlias -notmatch "Loopback|vEthernet|WSL" -and $_.IPAddress -notlike "169.*"
        }).IPAddress
        foreach ($localIp in $ips) {
            $prefix = $localIp -replace '\.\d+$', ''
            Write-Host "Scanning ${prefix}.1..254 on port 5555..."
            $tasks = 1..254 | ForEach-Object {
                $target = "$prefix.$_"
                $client = New-Object System.Net.Sockets.TcpClient
                [pscustomobject]@{
                    IP = $target
                    Client = $client
                    Ar = $client.BeginConnect($target, 5555, $null, $null)
                }
            }
            Start-Sleep -Milliseconds 2500
            foreach ($x in $tasks) {
                try {
                    if ($x.Ar.IsCompleted -and $x.Client.Connected) {
                        $TvIp = $x.IP
                        break
                    }
                } catch {} finally {
                    $x.Client.Dispose()
                }
            }
            foreach ($x in $tasks) { try { $x.Client.Dispose() } catch {} }
            if (-not [string]::IsNullOrWhiteSpace($TvIp)) { break }
        }
    }

    if ([string]::IsNullOrWhiteSpace($TvIp)) {
        Write-Host "TV not found. Make sure TV is awake on Wi-Fi/hotspot and ADB debugging is ON."
        exit 1
    }

    $dev = if ($TvIp -match ":") { $TvIp } else { "${TvIp}:5555" }
    Write-Host "Connecting to $dev..."
    & $adb connect $dev
    $devList = (& $adb devices) | Out-String
    if ($devList -notmatch [regex]::Escape($dev) + "\s+device") {
        Write-Host "Could not connect to $dev."
        exit 1
    }
}

if (-not $KeepData) {
    Write-Host "Removing old $pkg (if installed)..."
    & $adb -s $dev uninstall $pkg | Out-Null
}

Write-Host "Installing new AuraWebTV.apk..."
& $adb -s $dev install -r -g $apkPath
if ($LASTEXITCODE -ne 0) {
    Write-Host "APK install failed."
    exit 1
}

Write-Host "Launching AuraWebTV..."
& $adb -s $dev shell "am force-stop $pkg"
& $adb -s $dev shell "am start -n $pkg/com.auraweb.tv.MainActivity"
Write-Host "Done! Old build replaced and AuraWebTV is now running on your TV."
