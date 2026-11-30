[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('Start','Finish')][string]$Action,
    [Parameter(Mandatory)][ValidateSet('Standby','HotspotIdle','HotspotLoad','Daily')][string]$Mode,
    [ValidatePattern('^[A-Za-z0-9_-]+$')][string]$Run = '01',
    [string]$AdbPath
)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/Adb.ps1"
Initialize-PocketAdb $AdbPath
$dir = Join-Path $PSScriptRoot '../.pocketos/battery'
New-Item -ItemType Directory -Force $dir | Out-Null
$startFile = Join-Path $dir "$Mode-$Run.start.json"
$resultFile = Join-Path $dir "$Mode-$Run.result.json"
if (Test-Path -LiteralPath $resultFile) { throw 'That run is complete. Select a new run ID.' }

function Read-Endpoint {
    $lines = @(Invoke-PocketShell @'
dumpsys batterystats --charged -c | awk -F, '$3=="l" && ($4=="bt" || $4=="dc" || $4=="m") && $0 ~ /^[0-9,lbtcdm.-]+$/ {print}'
dumpsys battery | grep -Ei '^ *(level|temperature|charge counter|(AC|USB|Wireless) powered): (true|false|-?[0-9]+)$'
awk '{printf "uptime_ms=%.0f\n", $1 * 1000}' /proc/uptime
for name in wifi_on mobile_data low_power; do printf '%s=' "$name"; settings get global "$name"; done
printf 'screen_off_timeout='
settings --user 0 get system screen_off_timeout
dumpsys -t 4 wifi | awk '
    /SoftApTetheredEvents:/ {tethered=1; next}
    /SoftApLocalOnlyEvents:/ {tethered=0}
    match($0, /mWifiApState[:= ]+[0-9]+/) {print substr($0, RSTART, RLENGTH)}
    tethered && match($0, /event_type=[0-2],time_stamp_millis=[0-9]+,num_connected_clients=[0-9]+/) {print substr($0, RSTART, RLENGTH)}'
getprop gsm.network.type | grep -E '^[a-zA-Z0-9,+ -]+$'
'@)
    $bt = @($lines | Where-Object { $_ -match '^\d+,0,l,bt,' })
    $dc = @($lines | Where-Object { $_ -match '^\d+,0,l,dc,' })
    $misc = @($lines | Where-Object { $_ -match '^\d+,0,l,m,' })
    if ($bt.Count -ne 1 -or $dc.Count -ne 1 -or $misc.Count -ne 1) { throw 'The current battery counters were unavailable or ambiguous.' }
    $bt = $bt[0].Split(','); $dc = $dc[0].Split(','); $misc = $misc[0].Split(',')
    if ($bt.Length -lt 12 -or $dc.Length -lt 10 -or $misc.Length -lt 10) { throw 'The battery counter layout does not match this firmware.' }
    $level = @($lines | Where-Object { $_ -match '^\s*level: \d+$' })[0]
    $temp = @($lines | Where-Object { $_ -match '^\s*temperature: -?\d+$' })[0]
    $charge = @($lines | Where-Object { $_ -match '^\s*charge counter: -?\d+$' })[0]
    $ap = @($lines | Where-Object { $_ -match '^mWifiApState[:= ]+\d+$' } | Select-Object -Unique)
    $uptime = $lines | Where-Object { $_ -match '^uptime_ms=\d+$' } | Select-Object -First 1
    $wifiClient = $lines | Where-Object { $_ -match '^wifi_on=\d+$' } | Select-Object -First 1
    $mobileData = $lines | Where-Object { $_ -match '^mobile_data=\d+$' } | Select-Object -First 1
    $powerSaver = $lines | Where-Object { $_ -match '^low_power=[01]$' } | Select-Object -First 1
    $timeout = $lines | Where-Object { $_ -match '^screen_off_timeout=\d+$' } | Select-Object -First 1
    $events = @(foreach ($line in $lines) {
        if ($line -match '^event_type=([0-2]),time_stamp_millis=(\d+),num_connected_clients=(\d+)$') {
            [pscustomobject]@{ Type = [int]$Matches[1]; TimeMs = [long]$Matches[2]; Clients = [int]$Matches[3] }
        }
    })
    [pscustomobject]@{
        CapturedUtc = [DateTimeOffset]::UtcNow.ToString('o')
        DeviceKey = Get-PocketDeviceKey
        StatsEpoch = [long]$bt[9]
        BatteryMs = [long]$bt[5]
        ScreenOffMs = [long]$bt[10]
        ScreenOffAwakeMs = [long]$bt[11]
        MobileRadioMs = [long]$misc[8]
        DischargeMah = [double]$dc[8]
        ScreenOffDischargeMah = [double]$dc[9]
        Level = $(if ($level) { [int](($level -split ': ')[-1]) })
        TemperatureC = $(if ($temp) { [int](($temp -split ': ')[-1]) / 10 })
        RemainingUah = $(if ($charge) { [long](($charge -split ': ')[-1]) })
        Powered = @($lines | Where-Object { $_ -match ' powered: true$' }).Count -gt 0
        Hotspot = $(if ($ap.Count -eq 1) { [int]($ap[0] -replace '^mWifiApState[:= ]+', '') })
        DeviceUptimeMs = $(if ($uptime) { [long]($uptime -replace '^uptime_ms=', '') })
        WifiClientSetting = $(if ($wifiClient) { [int]($wifiClient -replace '^wifi_on=', '') })
        MobileDataSetting = $(if ($mobileData) { [int]($mobileData -replace '^mobile_data=', '') })
        BatterySaver = $(if ($powerSaver) { [int]($powerSaver -replace '^low_power=', '') })
        ScreenTimeoutMs = $(if ($timeout) { [long]($timeout -replace '^screen_off_timeout=', '') })
        HotspotClients = $(if ($events.Count) { $events[-1].Clients })
        HotspotEvents = $events
        Radio = @($lines | Where-Object { $_ -match '^[A-Za-z][A-Za-z0-9,+ -]*$' }) | Select-Object -Last 1
    }
}

$end = Read-Endpoint
$expectedAp = switch ($Mode) {
    'Standby' { 11 }
    'Daily' { $null }
    default { 13 }
}
if ($Action -eq 'Start') {
    if ($null -ne $expectedAp -and $null -ne $end.Hotspot -and $end.Hotspot -ne $expectedAp) {
        throw "Hotspot state $($end.Hotspot) does not match $Mode. Set the mode before sampling."
    }
    if ($expectedAp -eq 13 -and $null -ne $end.HotspotClients -and $end.HotspotClients -eq 0) {
        throw 'Connect a hotspot client before starting this run.'
    }
    if (Test-Path -LiteralPath $startFile) { throw 'A start already exists. Finish it or choose a new run ID.' }
    $end.PSObject.Properties.Remove('HotspotEvents')
    $end | ConvertTo-Json | Set-Content -LiteralPath $startFile -Encoding UTF8
    $workload = if ($Mode -eq 'Daily') { 'Use the phone normally while unplugged.' } else { 'Unplug USB promptly and let the screen sleep.' }
    "Started $Mode $Run at $($end.Level)% ($($end.TemperatureC) C). $workload"
    return
}

if (!(Test-Path -LiteralPath $startFile)) { throw 'Start this run before taking its end sample.' }
$start = Get-Content -Raw -LiteralPath $startFile | ConvertFrom-Json
if ($start.DeviceKey -ne $end.DeviceKey -or $start.StatsEpoch -ne $end.StatsEpoch) {
    throw 'The connected device or battery stats epoch changed. Start a new run.'
}
$elapsedMs = ([DateTimeOffset]::Parse($end.CapturedUtc) - [DateTimeOffset]::Parse($start.CapturedUtc)).TotalMilliseconds
$ms = $end.BatteryMs - $start.BatteryMs
$discharge = $end.DischargeMah - $start.DischargeMah
$offMs = $end.ScreenOffMs - $start.ScreenOffMs
$awakeMs = $end.ScreenOffAwakeMs - $start.ScreenOffAwakeMs
$radioMs = $end.MobileRadioMs - $start.MobileRadioMs
if ($elapsedMs -le 0 -or $ms -le 0 -or (@($discharge,$offMs,$awakeMs,$radioMs) | Where-Object { $_ -lt 0 })) {
    throw 'The counters did not advance consistently. Wait until the next unplugged run.'
}
$onBatteryPercent = 100 * $ms / $elapsedMs
$screenOffPercent = 100 * $offMs / $ms
$minimumMinutes = switch ($Mode) {
    'Standby' { 60 }
    'Daily' { 240 }
    default { 20 }
}
$apObserved = $null -ne $expectedAp -and $start.Hotspot -eq $expectedAp -and $end.Hotspot -eq $expectedAp
$apMismatch = $null -ne $expectedAp -and (
    ($null -ne $start.Hotspot -and $start.Hotspot -ne $expectedAp) -or
    ($null -ne $end.Hotspot -and $end.Hotspot -ne $expectedAp))
$apEvents = @(if ($null -ne $start.DeviceUptimeMs -and $end.DeviceUptimeMs -gt $start.DeviceUptimeMs) {
    $end.HotspotEvents | Where-Object { $_.TimeMs -ge $start.DeviceUptimeMs -and $_.TimeMs -le $end.DeviceUptimeMs }
})
$apInterrupted = switch ($expectedAp) {
    11 { @($apEvents | Where-Object Type -eq 0).Count -gt 0 }
    13 { @($apEvents | Where-Object { $_.Type -eq 1 -or ($_.Type -eq 2 -and $_.Clients -eq 0) }).Count -gt 0 }
    default { $false }
}
$levelDrop = if ($null -ne $start.Level -and $null -ne $end.Level) { $start.Level - $end.Level }
$result = [pscustomobject]@{
    Mode = $Mode; Run = $Run
    StartUtc = $start.CapturedUtc; EndUtc = $end.CapturedUtc
    BatteryMinutes = [math]::Round($ms / 60000, 2)
    OnBatteryPercent = [math]::Round($onBatteryPercent, 1)
    ScreenOffPercent = [math]::Round($screenOffPercent, 1)
    DischargeMah = $discharge
    MahPerHour = [math]::Round($discharge * 3600000 / $ms, 2)
    ScreenOffDischargeMah = $end.ScreenOffDischargeMah - $start.ScreenOffDischargeMah
    ScreenOffAwakeMinutes = [math]::Round($awakeMs / 60000, 2)
    RadioActiveMinutes = [math]::Round($radioMs / 60000, 2)
    StartLevel = $start.Level; EndLevel = $end.Level
    DischargePercentagePoints = $levelDrop
    PercentagePointsPerHour = $(if ($null -ne $levelDrop) { [math]::Round($levelDrop * 3600000 / $ms, 2) })
    StartTempC = $start.TemperatureC; EndTempC = $end.TemperatureC
    StartRadio = $start.Radio; EndRadio = $end.Radio
    StartHotspotState = $start.Hotspot; EndHotspotState = $end.Hotspot
    StartWifiClientSetting = $start.WifiClientSetting; EndWifiClientSetting = $end.WifiClientSetting
    StartMobileDataSetting = $start.MobileDataSetting; EndMobileDataSetting = $end.MobileDataSetting
    StartBatterySaver = $start.BatterySaver; EndBatterySaver = $end.BatterySaver
    StartScreenTimeoutMs = $start.ScreenTimeoutMs; EndScreenTimeoutMs = $end.ScreenTimeoutMs
    StartHotspotClientCount = $start.HotspotClients; EndHotspotClientCount = $end.HotspotClients
    HotspotEndpointsConfirmed = $apObserved
    HotspotStateMismatch = $apMismatch
    HotspotConditionInterrupted = $apInterrupted
    MeetsDurationAndCoverage = $ms -ge $minimumMinutes * 60000 -and $onBatteryPercent -ge 90 -and
        $onBatteryPercent -le 105 -and ($Mode -eq 'Daily' -or $screenOffPercent -ge 90)
}
$result | ConvertTo-Json | Set-Content -LiteralPath $resultFile -Encoding UTF8
$result
