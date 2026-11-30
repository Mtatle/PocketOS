[CmdletBinding(SupportsShouldProcess)]
param(
    [ValidateSet('Status','Apply','Restore')][string]$Action = 'Status',
    [ValidateSet('Standby','Hotspot')][string]$Profile,
    [string]$AdbPath
)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/Adb.ps1"
Initialize-PocketAdb $AdbPath

$firmware = (Invoke-PocketAdb shell getprop ro.build.fingerprint).Trim()
if ($firmware -ne 'samsung/a20dd/a20:10/QP1A.190711.020/A205FXXU7BTD3:user/release-keys') {
    throw 'These profiles are only for the investigated Galaxy A20 firmware.'
}
if ((Invoke-PocketAdb shell am get-current-user).Trim() -ne '0') { throw 'Switch to the owner profile first.' }

$timeouts = @{Standby='30000'; Hotspot='15000'}
$journal = Join-Path $PSScriptRoot '../.pocketos/power-profile.json'
$deviceKey = Get-PocketDeviceKey

function Read-Timeout {
    $value = (Invoke-PocketAdb shell settings --user 0 get system screen_off_timeout).Trim()
    if ($value -notmatch '^(null|[0-9]{1,10})$') { throw 'Cannot read the current screen timeout.' }
    $value
}

function Write-Timeout([string]$Value) {
    if ($Value -eq 'null') {
        Invoke-PocketAdb shell settings --user 0 delete system screen_off_timeout | Out-Null
    } else {
        Invoke-PocketAdb shell settings --user 0 put system screen_off_timeout $Value | Out-Null
    }
    if ((Read-Timeout) -ne $Value) { throw 'The screen timeout write was not verified. Keep the rollback record.' }
}

$current = Read-Timeout
$record = $null
if (Test-Path -LiteralPath $journal) {
    $record = Get-Content -LiteralPath $journal -Raw | ConvertFrom-Json
    if ($record.DeviceKey -ne $deviceKey -or $record.Firmware -ne $firmware -or
        $record.Profile -notin $timeouts.Keys -or $timeouts[$record.Profile] -ne $record.Applied -or
        $record.Previous -notmatch '^(null|[0-9]{1,10})$') {
        throw 'The rollback record does not match this firmware, device, and profile.'
    }
}

if ($Action -eq 'Status') {
    $active = if ($record -and $current -eq $record.Applied) { $record.Profile } else { 'Stock or manually set' }
    [pscustomobject]@{Profile=$active; DisplayTimeoutMs=$current; RollbackRecorded=[bool]$record;
        StandbyTimeoutMs=$timeouts.Standby; HotspotTimeoutMs=$timeouts.Hotspot}
    return
}

if ($Action -eq 'Restore') {
    if (!$record) { throw 'No profile rollback record exists.' }
    if (!$PSCmdlet.ShouldProcess('Galaxy A20 screen timeout', "Restore recorded value $($record.Previous)")) { return }
    if ((Read-Timeout) -eq $record.Applied) {
        Write-Timeout $record.Previous
        "Restored the display timeout to $($record.Previous)."
    } else {
        'The current display timeout was set separately and has been preserved.'
    }
    Remove-Item -LiteralPath $journal
    return
}

if (!$Profile) { throw 'Use -Profile Standby or -Profile Hotspot with Apply.' }
if ($record) { throw 'Restore the current profile before applying another.' }
$requested = $timeouts[$Profile]
if ($current -eq $requested) { "The display already uses the $Profile timeout."; return }
if (!$PSCmdlet.ShouldProcess('Galaxy A20 screen timeout', "Apply $Profile with a $requested ms timeout")) { return }

$null = New-Item -ItemType Directory -Force (Split-Path -Parent $journal)
$snapshot = @{DeviceKey=$deviceKey; Firmware=$firmware; Profile=$Profile; Previous=$current; Applied=$requested}
$stream = [IO.File]::Open($journal, 'CreateNew', 'Write', 'None')
try {
    $bytes = [Text.Encoding]::UTF8.GetBytes(($snapshot | ConvertTo-Json))
    $stream.Write($bytes, 0, $bytes.Length)
    $stream.Flush($true)
} finally { $stream.Dispose() }
if ((Read-Timeout) -ne $current) { throw 'The timeout changed before application. Run Restore to close this trial.' }
Write-Timeout $requested
"Applied $Profile. Restore uses the saved timeout of $current ms."
