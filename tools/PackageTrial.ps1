[CmdletBinding(SupportsShouldProcess, ConfirmImpact='High')]
param(
    [ValidateSet('Review','Disable','Restore')][string]$Action = 'Review',
    [string]$Package,
    [string]$AdbPath
)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/Adb.ps1"
Initialize-PocketAdb $AdbPath
$allowed = [ordered]@{
    'com.netflix.partner.activation' = 'Netflix activation preload'
    'com.samsung.android.app.watchmanagerstub' = 'Galaxy Watch setup stub'
    'com.google.android.apps.tachyon' = 'Google Duo / Meet (consumer)'
    'com.facebook.appmanager' = 'Meta preload app manager'
    'com.facebook.services' = 'Meta preload services'
    'com.facebook.system' = 'Meta preload installer'
    'com.samsung.android.app.galaxyfinder' = 'Samsung Home search (Finder)'
    'com.google.android.youtube' = 'YouTube'
    'com.google.android.gm' = 'Gmail'
    'com.google.android.apps.maps' = 'Google Maps'
    'com.google.android.projection.gearhead' = 'Android Auto'
    'com.google.android.googlequicksearchbox' = 'Google app and Assistant'
    'com.android.chrome' = 'Chrome browser (separate from Android System WebView)'
    'com.google.android.feedback' = 'Google Feedback'
    'com.google.android.printservice.recommendation' = 'Google print service recommendations'
    'com.google.android.syncadapters.calendar' = 'Google Calendar sync'
    'com.google.android.gms.location.history' = 'Google Location History opt-in app'
    'com.samsung.android.app.reminder' = 'Samsung Reminder'
    'com.samsung.android.calendar' = 'Samsung Calendar'
    'com.sec.android.daemonapp' = 'Samsung Weather'
    'com.sec.android.app.fm' = 'Samsung FM radio'
    'com.samsung.android.rubin.app' = 'Samsung Customization Service'
    'com.samsung.android.drivelink.stub' = 'Samsung DriveLink stub'
    'com.sec.android.widgetapp.webmanual' = 'Samsung web user manual'
    'com.samsung.android.app.camera.sticker.facear.preload' = 'Camera face sticker preload'
    'com.samsung.android.app.camera.sticker.stamp.preload' = 'Camera stamp sticker preload'
    'com.samsung.android.app.dofviewer' = 'Gallery depth viewer'
    'com.samsung.android.app.siofviewer' = 'Gallery shot viewer'
    'com.samsung.android.emojiupdater' = 'Samsung emoji updater'
    'com.samsung.android.allshare.service.fileshare' = 'Samsung AllShare file sharing'
    'com.samsung.android.allshare.service.mediashare' = 'Samsung AllShare media sharing'
    'com.samsung.android.video' = 'Samsung Video Player'
    'com.samsung.app.newtrim' = 'Samsung video trimmer'
    'com.samsung.storyservice' = 'Gallery story generator'
    'com.samsung.android.game.gametools' = 'Samsung Game Tools'
}
if ($Package -and !$allowed.Contains($Package)) { throw 'This package is outside the reviewed Galaxy A20 allowlist.' }
$firmware = (Invoke-PocketAdb shell getprop ro.build.fingerprint).Trim()
if ($firmware -ne 'samsung/a20dd/a20:10/QP1A.190711.020/A205FXXU7BTD3:user/release-keys') {
    throw 'The package allowlist is scoped to the investigated SM-A205F firmware.'
}
if ((Invoke-PocketAdb shell am get-current-user).Trim() -ne '0') { throw 'Switch to the owner profile first.' }

function Read-PackageState([string]$Name) {
    $ownerFilter = @'
awk '/^Hidden system packages:/{hidden=1} !hidden && /User 0:/{print}' | grep -Eo 'installed=(true|false)|enabled=[0-4]+'
'@
    $lines = @(Invoke-PocketShell "dumpsys package $Name | $ownerFilter")
    if ($lines.Count -ne 2 -or $lines[0] -ne 'installed=true' -or $lines[1] -notmatch '^enabled=([0-4])$') {
        throw "Cannot resolve a unique installed owner state for $Name."
    }
    [int]$Matches[1]
}

if ($Action -eq 'Review') {
    foreach ($name in $allowed.Keys) {
        [pscustomobject]@{Package=$name; Feature=$allowed[$name]; OwnerState=(Read-PackageState $name)}
    }
    return
}
if (!$Package) { throw 'Choose one approved package with -Package.' }
$journalDir = Join-Path $PSScriptRoot '../.pocketos/packages'
$journal = Join-Path $journalDir "$Package.json"
$deviceKey = Get-PocketDeviceKey
$state = Read-PackageState $Package

if ($Action -eq 'Disable') {
    if (Test-Path -LiteralPath $journal) { throw 'A rollback record exists. Restore it before running this trial again.' }
    if ($state -notin 0,1) { throw 'The package is already restricted. No trial is needed.' }
    if (!$PSCmdlet.ShouldProcess($Package, 'Disable for Android owner user 0')) { return }
    New-Item -ItemType Directory -Force $journalDir | Out-Null
    $record = @{Package=$Package; DeviceKey=$deviceKey; Firmware=$firmware; PriorState=$state; TrialState=3}
    # CreateNew prevents two invocations from overwriting the same rollback record.
    $stream = [IO.File]::Open($journal, 'CreateNew', 'Write', 'None')
    try {
        $bytes = [Text.Encoding]::UTF8.GetBytes(($record | ConvertTo-Json))
        $stream.Write($bytes, 0, $bytes.Length)
        $stream.Flush($true)
    } finally { $stream.Dispose() }
    Invoke-PocketAdb shell pm disable-user --user 0 $Package | Out-Null
    if ((Read-PackageState $Package) -ne 3) { throw 'Disable was not verified. The rollback record is retained.' }
    "Disabled $Package for user 0. Restore can reapply state $state."
    return
}

if (!(Test-Path -LiteralPath $journal)) { throw 'No recorded trial exists for that package.' }
$record = Get-Content -Raw -LiteralPath $journal | ConvertFrom-Json
if ($record.DeviceKey -ne $deviceKey -or $record.Firmware -ne $firmware -or $record.Package -ne $Package -or
    $record.PriorState -notin 0,1 -or $record.TrialState -ne 3) { throw 'The rollback record does not match this phone and package.' }
if ($state -ne $record.TrialState -and $state -ne $record.PriorState) { throw 'Package state changed after the trial. Inspect it before restoring.' }
if (!$PSCmdlet.ShouldProcess($Package, "Restore Android owner state $($record.PriorState)")) { return }
if ($state -ne $record.PriorState) {
    $verb = if ($record.PriorState -eq 0) { 'default-state' } else { 'enable' }
    Invoke-PocketAdb shell pm $verb --user 0 $Package | Out-Null
    if ((Read-PackageState $Package) -ne $record.PriorState) { throw 'Restore was not verified. The rollback record is retained.' }
}
Remove-Item -LiteralPath $journal
"Restored $Package to state $($record.PriorState)."
