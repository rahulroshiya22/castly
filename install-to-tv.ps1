param(
    [string]$TvIp = "",
    [switch]$ScanOnly
)

$adb = "C:\platform-tools\adb.exe"
if (-not (Test-Path $adb)) { $adb = "adb" }
$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path

if ([string]::IsNullOrWhiteSpace($TvIp)) {
    $prompt = if ($ScanOnly) { "" } else { Read-Host "Enter TV IP (or press Enter to auto-scan hotspot)" }
    $TvIp = $prompt.Trim()
}

if ([string]::IsNullOrWhiteSpace($TvIp)) {
    $localIp = (Get-NetIPAddress -AddressFamily IPv4 | Where-Object {
        $_.InterfaceAlias -notmatch "Loopback" -and $_.IPAddress -notlike "169.*"
    } | Select-Object -First 1).IPAddress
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
    Start-Sleep -Milliseconds 500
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
    # Dispose any remaining clients
    foreach ($x in $tasks) { try { $x.Client.Dispose() } catch {} }
}

if ($ScanOnly) {
    Write-Host "Scan complete. Found: $TvIp"
    exit 0
}

if ([string]::IsNullOrWhiteSpace($TvIp)) {
    Write-Host "TV not found. Make sure TV is awake on Wi-Fi/hotspot and ADB debugging is ON."
    exit 1
}

$dev = "${TvIp}:5555"
Write-Host "Connecting to $dev..."
& $adb connect $dev
$devList = & $adb devices
if ($devList -notmatch [regex]::Escape($dev) + "\s+device") {
    Write-Host "Could not connect to $dev (TV may be asleep or on a new hotspot IP)."
    exit 1
}

Write-Host "Installing TVLauncher-RahulOP.apk..."
& $adb -s $dev install -r -g (Join-Path $scriptDir "TVLauncher-RahulOP.apk")
if ($LASTEXITCODE -ne 0) {
    Write-Host "APK install failed."
    exit 1
}

Write-Host "Pushing TVRemote-PhoneApp.apk to /sdcard/TVLauncher/..."
& $adb -s $dev shell "mkdir -p /sdcard/TVLauncher"
& $adb -s $dev push (Join-Path $scriptDir "TVRemote-PhoneApp.apk") "/sdcard/TVLauncher/TVRemote-PhoneApp.apk"

Write-Host "Granting permissions and enabling Phone Keyboard / Remote Accessibility..."
& $adb -s $dev shell "pm grant com.rahulop.tvlauncher android.permission.PACKAGE_USAGE_STATS"
& $adb -s $dev shell "pm grant com.rahulop.tvlauncher android.permission.WRITE_SECURE_SETTINGS"
& $adb -s $dev shell "appops set com.rahulop.tvlauncher SYSTEM_ALERT_WINDOW allow"
& $adb -s $dev shell "appops set com.rahulop.tvlauncher REQUEST_INSTALL_PACKAGES allow"
& $adb -s $dev shell "ime enable com.rahulop.tvlauncher/com.ultratv.launcher.services.RemoteKeyboardService"

$rawA11y = (& $adb -s $dev shell "settings get secure enabled_accessibility_services")
$curA11y = if ($rawA11y) { ($rawA11y | Out-String).Trim() } else { "" }
$ourA11y = "com.rahulop.tvlauncher/com.ultratv.launcher.services.RemoteAccessibilityService"
if ($curA11y -and $curA11y -ne "null" -and $curA11y -notlike "*$ourA11y*") {
    $newA11y = "${curA11y}:${ourA11y}"
} elseif ($curA11y -like "*$ourA11y*") {
    $newA11y = $curA11y
} else {
    $newA11y = $ourA11y
}
& $adb -s $dev shell "settings put secure enabled_accessibility_services '$newA11y'"
& $adb -s $dev shell "settings put secure accessibility_enabled 1"

Write-Host "Launching TV Launcher..."
& $adb -s $dev shell "am force-stop com.rahulop.tvlauncher"
& $adb -s $dev shell "am start -n com.rahulop.tvlauncher/com.ultratv.launcher.activities.MainActivity"
Write-Host "`nDone! Copy TVRemote-PhoneApp.apk to your phone and install it!"
