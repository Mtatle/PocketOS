[CmdletBinding()]
param(
    [ValidateRange(1,5)][int]$Samples = 3,
    [ValidateRange(1,10)][int]$Megabytes = 5,
    [string]$AdbPath
)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/Adb.ps1"
Initialize-PocketAdb $AdbPath

$toolchain = Join-Path $env:LOCALAPPDATA 'PocketOS/toolchain'
$jdk = (Get-ChildItem $toolchain -Directory -Filter 'jdk-17*' | Select-Object -First 1).FullName
$androidJar = Join-Path $toolchain 'android-10/android.jar'
$d8 = Join-Path $toolchain 'android-15/d8.bat'
if (!$jdk -or !(Test-Path -LiteralPath $androidJar) -or !(Test-Path -LiteralPath $d8)) {
    throw 'Use the local JDK and Android toolchain from the launcher build.'
}

$checkRoute = @'
set -e
[ "$(settings get global wifi_on)" = 0 ] || { echo "Turn Wi-Fi off before measuring LTE."; exit 1; }
getprop gsm.network.type | grep -Eq '(^|,)LTE(,|$)' || { echo "LTE is not registered."; exit 1; }
route=$(ip route get 1.1.1.1 2>/dev/null) || { echo "No IPv4 route."; exit 1; }
printf '%s\n' "$route" | grep -oE 'dev rmnet[0-9]+' || { echo "The IPv4 route is not cellular."; exit 1; }
'@
$upstream = Invoke-PocketShell $checkRoute

$tempRoot = (Resolve-Path -LiteralPath $env:TEMP).Path
$token = 'pocketos-lte-' + [guid]::NewGuid().ToString('N')
$work = Join-Path $tempRoot $token
$remote = "/data/local/tmp/$token.dex"
$env:JAVA_HOME = $jdk
$null = New-Item -ItemType Directory -Path $work
try {
    $source = @'
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

public class LteProbe {
    public static void main(String[] args) {
        int size = Integer.parseInt(args[0]);
        try {
            run(size);
        } catch (Exception unavailable) {
            // Only report the failure type. No route, subscriber, or IP details.
            System.out.println("ERROR=" + unavailable.getClass().getSimpleName());
            System.exit(1);
        }
    }

    private static void run(int size) throws Exception {
        long start = System.nanoTime();
        URL url = new URL("https://speed.cloudflare.com/__down?bytes=" + size);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestProperty("Accept-Encoding", "identity");
            if (connection.getResponseCode() != 200) {
                throw new IllegalStateException("Unexpected response code");
            }
            int total = 0;
            byte[] buffer = new byte[65536];
            try (InputStream input = connection.getInputStream()) {
                while (total < size) {
                    if (System.nanoTime() - start > 25000000000L) {
                        throw new java.net.SocketTimeoutException();
                    }
                    int count = input.read(buffer, 0, Math.min(buffer.length, size - total));
                    if (count < 0) throw new java.io.EOFException();
                    total += count;
                }
            }
            double seconds = (System.nanoTime() - start) / 1e9;
            System.out.printf(Locale.ROOT, "%d,%.3f,%.2f%n", total, seconds, total * 8e-6 / seconds);
        } finally {
            connection.disconnect();
        }
    }
}
'@
    $source | Set-Content -LiteralPath "$work/LteProbe.java" -Encoding Ascii
    & "$jdk/bin/javac.exe" --release 8 -d $work "$work/LteProbe.java"
    if ($LASTEXITCODE -ne 0) { throw 'Could not compile LTE probe.' }
    & $d8 --lib $androidJar --min-api 29 --output $work "$work/LteProbe.class"
    if ($LASTEXITCODE -ne 0) { throw 'Could not build Android LTE probe.' }
    Invoke-PocketAdb push "$work/classes.dex" $remote | Out-Null
    for ($i = 1; $i -le $Samples; $i++) {
        if ((Invoke-PocketShell $checkRoute) -ne $upstream) { throw 'Cellular route changed during the test.' }
        $reply = @(& $script:PocketAdb -s $script:PocketSerial shell "CLASSPATH=$remote /system/bin/app_process /system/bin LteProbe $($Megabytes * 1000000)")
        if ($LASTEXITCODE -ne 0) {
            $failure = $reply | Where-Object { $_ -match '^ERROR=[A-Za-z]+$' } | Select-Object -Last 1
            throw "LTE download failed (ADB exit $LASTEXITCODE, $($failure -replace '^ERROR=', ''))."
        }
        if ((Invoke-PocketShell $checkRoute) -ne $upstream) { throw 'Cellular route changed during the test.' }
        $reading = $reply | Where-Object { $_ -match '^\d+,\d+\.\d+,\d+\.\d+$' } | Select-Object -Last 1
        if (!$reading) { throw 'The probe completed without a valid speed result.' }
        $fields = $reading.Split(',')
        $culture = [Globalization.CultureInfo]::InvariantCulture
        [pscustomobject]@{Sample=$i; Interface=$upstream -replace '^dev ', ''; Bytes=[long]$fields[0];
            Seconds=[double]::Parse($fields[1], $culture); DownloadMbps=[double]::Parse($fields[2], $culture)}
    }
} finally {
    try { Invoke-PocketAdb shell rm -f $remote | Out-Null }
    catch { Write-Warning "Unable to remove the temporary Android probe at $remote." }
    finally {
        $resolved = (Resolve-Path -LiteralPath $work).Path
        if ((Split-Path -Parent $resolved) -eq $tempRoot) { Remove-Item -LiteralPath $resolved -Recurse -Force }
    }
}
