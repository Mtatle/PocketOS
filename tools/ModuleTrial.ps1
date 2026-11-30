[CmdletBinding(SupportsShouldProcess, ConfirmImpact='High')]
param([ValidateSet('Review','Disable','Restore')][string]$Action = 'Review', [string]$AdbPath)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/Adb.ps1"
Initialize-PocketAdb $AdbPath
$firmware = (Invoke-PocketAdb shell getprop ro.build.fingerprint).Trim()
$magisk = (Invoke-PocketAdb shell magisk -v).Trim()
if ($firmware -ne 'samsung/a20dd/a20:10/QP1A.190711.020/A205FXXU7BTD3:user/release-keys' -or $magisk -ne '20.4:MAGISK') {
    throw 'This module trial is scoped to the investigated firmware and Magisk version.'
}

function Read-Module {
    $lines = @(Invoke-PocketShell @'
d=/sbin/.magisk/modules/luckypatcher
[ -x "$d" ] && grep -qx 'id=luckypatcher' "$d/module.prop" || exit 5
grep -E '^(id|name|version)=' "$d/module.prop"
if [ -e "$d/disable" ]; then echo disabled=1; else echo disabled=0; fi
if [ -e "$d/remove" ] || [ -e "$d/update" ] || [ -e "$d/skip_mount" ]; then echo pending=1; fi
'@)
    if ($lines -notcontains 'version=1.0' -or $lines -contains 'pending=1') { throw 'Module state is different from the reviewed overlay.' }
    $lines
}

$module = @(Read-Module)
if ($Action -eq 'Review') { $module; return }
$dir = Join-Path $PSScriptRoot '../.pocketos/modules'
$journal = Join-Path $dir 'luckypatcher.json'
$deviceKey = Get-PocketDeviceKey

if ($Action -eq 'Disable') {
    if ($module -notcontains 'disabled=0' -or (Test-Path -LiteralPath $journal)) { throw 'The module is already disabled or a trial is pending.' }
    if (!$PSCmdlet.ShouldProcess('luckypatcher', 'Schedule disabling this module on the next boot')) { return }
    New-Item -ItemType Directory -Force $dir | Out-Null
    $record = @{Module='luckypatcher'; Version='1.0'; DeviceKey=$deviceKey; Firmware=$firmware; PriorDisabled=$false}
    $stream = [IO.File]::Open($journal, 'CreateNew', 'Write', 'None')
    try {
        $bytes = [Text.Encoding]::UTF8.GetBytes(($record | ConvertTo-Json))
        $stream.Write($bytes, 0, $bytes.Length)
        $stream.Flush($true)
    } finally { $stream.Dispose() }
    Invoke-PocketShell @'
/sbin/su -c 'd=/data/adb/modules/luckypatcher; grep -qx id=luckypatcher "$d/module.prop" && grep -qx version=1.0 "$d/module.prop" && [ ! -e "$d/remove" ] && [ ! -e "$d/update" ] && [ ! -e "$d/skip_mount" ] || exit 5; set -C; : > "$d/disable"'
'@ | Out-Null
    if ((Read-Module) -notcontains 'disabled=1') { throw 'The marker was not verified. The rollback journal is retained.' }
    'Scheduled disabling on the next boot. The phone was not rebooted.'
    return
}

if (!(Test-Path -LiteralPath $journal)) { throw 'No recorded module trial exists.' }
$record = Get-Content -Raw -LiteralPath $journal | ConvertFrom-Json
if ($record.DeviceKey -ne $deviceKey -or $record.Firmware -ne $firmware -or $record.Module -ne 'luckypatcher' -or
    $record.Version -ne '1.0' -or $record.PriorDisabled -ne $false) { throw 'The rollback record does not match this module and phone.' }
if (!$PSCmdlet.ShouldProcess('luckypatcher', 'Restore the original module-enabled state')) { return }
if ($module -contains 'disabled=1') {
    Invoke-PocketShell @'
/sbin/su -c 'd=/data/adb/modules/luckypatcher; grep -qx id=luckypatcher "$d/module.prop" && grep -qx version=1.0 "$d/module.prop" && [ ! -e "$d/remove" ] && [ ! -e "$d/update" ] && [ ! -e "$d/skip_mount" ] || exit 5; rm -f "$d/disable"'
'@ | Out-Null
    if ((Read-Module) -notcontains 'disabled=0') { throw 'Restore could not be verified. The rollback journal is retained.' }
}
Remove-Item -LiteralPath $journal
'Restored the original module-enabled state for the next boot.'
