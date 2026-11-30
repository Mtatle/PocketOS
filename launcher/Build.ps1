[CmdletBinding()]
param([string]$AndroidJar, [string]$BuildTools, [string]$Jdk)

$ErrorActionPreference = 'Stop'
$toolchain = Join-Path $env:LOCALAPPDATA 'PocketOS/toolchain'
if (!$AndroidJar) { $AndroidJar = Join-Path $toolchain 'android-10/android.jar' }
if (!$BuildTools) { $BuildTools = Join-Path $toolchain 'android-15' }
if (!$Jdk) { $Jdk = (Get-ChildItem $toolchain -Directory -Filter 'jdk-17*' | Select-Object -First 1).FullName }
if (!$Jdk -or !(Test-Path -LiteralPath $AndroidJar) -or !(Test-Path -LiteralPath $BuildTools)) {
    throw 'Provide -Jdk, -AndroidJar (API 29), and -BuildTools (Android build-tools 35.0.0).'
}
$env:JAVA_HOME = (Resolve-Path -LiteralPath $Jdk).Path
$src = Join-Path $PSScriptRoot 'src/main'
[xml]$manifest = Get-Content -Raw -LiteralPath "$src/AndroidManifest.xml"
$version = $manifest.DocumentElement.GetAttribute('versionName', 'http://schemas.android.com/apk/res/android')
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Expected a numeric major.minor.patch version in AndroidManifest.xml.' }
$apkName = "PocketOS-$version.apk"
$out = Join-Path $PSScriptRoot '../out'
$scratch = Join-Path $out ([guid]::NewGuid().ToString('N'))
$classes = Join-Path $scratch 'classes'
$dex = Join-Path $scratch 'dex'
$generated = Join-Path $scratch 'generated'
New-Item -ItemType Directory -Force $classes,$dex,$generated | Out-Null

function Run-Tool([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$(Split-Path -Leaf $Program) exited with code $LASTEXITCODE." }
}

$resources = Join-Path $scratch 'res.zip'
$unsigned = Join-Path $scratch 'unsigned.apk'
$aligned = Join-Path $scratch 'aligned.apk'
$signed = Join-Path $scratch $apkName
$keystore = Join-Path $toolchain 'pocketos-dev.jks'
try {
    Run-Tool "$BuildTools/aapt2.exe" @('compile','--dir',"$src/res",'-o',$resources)
    Run-Tool "$BuildTools/aapt2.exe" @('link','-I',$AndroidJar,'--manifest',"$src/AndroidManifest.xml",'--java',$generated,'-o',$unsigned,$resources)
    $sourceFiles = @(Get-ChildItem "$src/java",$generated -Recurse -Filter '*.java' | ForEach-Object FullName)
    Run-Tool "$Jdk/bin/javac.exe" (@('--release','8','-encoding','UTF-8','-classpath',$AndroidJar,'-d',$classes) + $sourceFiles)
    $compiled = @(Get-ChildItem $classes -Recurse -Filter '*.class' | ForEach-Object FullName)
    Run-Tool "$BuildTools/d8.bat" (@('--lib',$AndroidJar,'--min-api','29','--output',$dex) + $compiled)
    Run-Tool "$Jdk/bin/jar.exe" @('uf',$unsigned,'-C',$dex,'classes.dex')
    Run-Tool "$BuildTools/zipalign.exe" @('-f','4',$unsigned,$aligned)
    if (!(Test-Path -LiteralPath $keystore)) {
        New-Item -ItemType Directory -Force $toolchain | Out-Null
        Run-Tool "$Jdk/bin/keytool.exe" @('-genkeypair','-keystore',$keystore,'-storepass','android','-keypass','android','-alias','pocketosdev','-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=PocketOS Local Development')
    }
    Run-Tool "$BuildTools/apksigner.bat" @('sign','--ks',$keystore,'--ks-pass','pass:android','--key-pass','pass:android','--out',$signed,$aligned)
    Run-Tool "$BuildTools/apksigner.bat" @('verify','--verbose',$signed)
    Run-Tool "$BuildTools/zipalign.exe" @('-c','4',$signed)
    $outputApk = Join-Path $out $apkName
    Copy-Item -LiteralPath $signed -Destination $outputApk -Force
    Get-Item -LiteralPath $outputApk | Select-Object FullName,Length
} finally {
    $resolvedOut = (Resolve-Path -LiteralPath $out).Path
    $resolvedScratch = (Resolve-Path -LiteralPath $scratch).Path
    if ((Split-Path -Parent $resolvedScratch) -eq $resolvedOut) {
        Remove-Item -LiteralPath $resolvedScratch -Recurse -Force
    }
}
