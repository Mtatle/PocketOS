function Initialize-PocketAdb([string]$Path) {
    $ErrorActionPreference = 'Continue'
    if (!$Path) {
        $command = Get-Command adb.exe -ErrorAction SilentlyContinue
        if ($command) { $Path = $command.Source }
        else {
            $Path = Join-Path $env:LOCALAPPDATA 'PocketOS\toolchain\platform-tools\adb.exe'
        }
    }
    if (!(Test-Path -LiteralPath $Path -PathType Leaf)) {
        throw 'Install Android Platform Tools, add adb.exe to PATH, or pass -AdbPath.'
    }
    $script:PocketAdb = (Resolve-Path -LiteralPath $Path -ErrorAction Stop).Path
    $targets = @(& $script:PocketAdb -d get-serialno 2>$null)
    if ($LASTEXITCODE -ne 0 -or $targets.Count -ne 1 -or $targets[0] -notmatch '^\S+$' -or $targets[0] -eq 'unknown') {
        throw 'Connect exactly one authorized Android device over USB.'
    }
    $script:PocketSerial = $targets[0]
}

function Invoke-PocketAdb {
    $result = & $script:PocketAdb -s $script:PocketSerial @args
    if ($LASTEXITCODE -ne 0) { throw "ADB failed (exit $LASTEXITCODE)." }
    $result
}

function Invoke-PocketShell([string]$Command) {
    # Keep POSIX quoting intact through Windows PowerShell and adb.exe.
    $encoded = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($Command))
    Invoke-PocketAdb shell "echo $encoded | base64 -d | sh"
}

function Get-PocketDeviceKey {
    $sha = [Security.Cryptography.SHA256]::Create()
    try { [Convert]::ToBase64String($sha.ComputeHash([Text.Encoding]::UTF8.GetBytes($script:PocketSerial))) }
    finally { $sha.Dispose() }
}
