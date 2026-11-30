[CmdletBinding()]
param(
    [string]$AndroidJar,
    [string]$BuildTools,
    [string]$Jdk,
    [string]$SourceDirectory = (Join-Path $PSScriptRoot 'src/main'),
    [string]$OutputDirectory = (Join-Path $PSScriptRoot '../out'),
    [string]$Keystore,
    [string]$KeyAlias = 'pocketosdev',
    [ValidateRange(1, 2100000000)][int]$VersionCode,
    [ValidatePattern('^[a-fA-F0-9]{64}$')][string]$ExpectedSigner
)

$ErrorActionPreference = 'Stop'
$toolchain = Join-Path $env:LOCALAPPDATA 'PocketOS/toolchain'
if (!$AndroidJar) { $AndroidJar = Join-Path $toolchain 'android-10/android.jar' }
if (!$BuildTools) { $BuildTools = Join-Path $toolchain 'android-15' }
if (!$Jdk) { $Jdk = (Get-ChildItem $toolchain -Directory -Filter 'jdk-17*' | Select-Object -First 1).FullName }
if (!$Jdk -or !(Test-Path -LiteralPath $AndroidJar) -or !(Test-Path -LiteralPath $BuildTools)) {
    throw 'Provide -Jdk, -AndroidJar (API 29), and -BuildTools (Android build-tools 35.0.0).'
}
$env:JAVA_HOME = (Resolve-Path -LiteralPath $Jdk).Path
$src = (Resolve-Path -LiteralPath $SourceDirectory).Path
[xml]$manifest = Get-Content -Raw -LiteralPath "$src/AndroidManifest.xml"
$version = $manifest.DocumentElement.GetAttribute('versionName', 'http://schemas.android.com/apk/res/android')
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Expected a numeric major.minor.patch version in AndroidManifest.xml.' }
$apkName = "PocketOS-$version.apk"
if ($VersionCode) { $apkName = "PocketOS-$version-v$VersionCode.apk" }
$out = $OutputDirectory
if (!$Keystore) { $Keystore = Join-Path $toolchain 'pocketos-dev.jks' }
$hasKeystore = Test-Path -LiteralPath $Keystore -PathType Leaf
if ($ExpectedSigner -and !$hasKeystore) {
    throw 'Use the original PocketOS keystore to build an update with the expected signer.'
}
$previousPassword = $env:POCKETOS_KEYSTORE_PASSWORD
$previousKeyPassword = $env:POCKETOS_KEY_PASSWORD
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
try {
    Run-Tool "$BuildTools/aapt2.exe" @('compile','--dir',"$src/res",'-o',$resources)
    $linkArgs = @('link','-I',$AndroidJar,'--manifest',"$src/AndroidManifest.xml",'--java',$generated,'-o',$unsigned)
    if ($VersionCode) { $linkArgs += @('--replace-version','--version-code',"$VersionCode") }
    Run-Tool "$BuildTools/aapt2.exe" ($linkArgs + $resources)
    $sourceFiles = @(Get-ChildItem "$src/java",$generated -Recurse -Filter '*.java' | ForEach-Object FullName)
    Run-Tool "$Jdk/bin/javac.exe" (@('--release','8','-encoding','UTF-8','-classpath',$AndroidJar,'-d',$classes) + $sourceFiles)
    $compiled = @(Get-ChildItem $classes -Recurse -Filter '*.class' | ForEach-Object FullName)
    Run-Tool "$BuildTools/d8.bat" (@('--lib',$AndroidJar,'--min-api','29','--output',$dex) + $compiled)
    Run-Tool "$Jdk/bin/jar.exe" @('uf',$unsigned,'-C',$dex,'classes.dex')
    Run-Tool "$BuildTools/zipalign.exe" @('-f','4',$unsigned,$aligned)
    if (!$env:POCKETOS_KEYSTORE_PASSWORD) {
        $prompt = if ($hasKeystore) { 'PocketOS keystore password' } else { 'Choose a PocketOS keystore password' }
        $password = Read-Host $prompt -AsSecureString
        $buffer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($password)
        try { $env:POCKETOS_KEYSTORE_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($buffer) }
        finally {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($buffer)
            $password.Dispose()
        }
    }
    if (!$env:POCKETOS_KEYSTORE_PASSWORD) { throw 'A keystore password is required to sign the APK.' }
    if (!$env:POCKETOS_KEY_PASSWORD) { $env:POCKETOS_KEY_PASSWORD = $env:POCKETOS_KEYSTORE_PASSWORD }
    if (!$hasKeystore) {
        $parent = Split-Path -Parent $Keystore
        if ($parent) { New-Item -ItemType Directory -Force -Path $parent | Out-Null }
        Run-Tool "$Jdk/bin/keytool.exe" @('-genkeypair','-keystore',$Keystore,'-storetype','JKS',
            '-storepass:env','POCKETOS_KEYSTORE_PASSWORD','-keypass:env','POCKETOS_KEY_PASSWORD',
            '-alias',$KeyAlias,'-keyalg','RSA','-keysize','2048','-validity','3650','-dname','CN=PocketOS Local Development')
    }
    Run-Tool "$BuildTools/apksigner.bat" @('sign','--ks',$Keystore,'--ks-key-alias',$KeyAlias,
        '--ks-pass','env:POCKETOS_KEYSTORE_PASSWORD','--key-pass','env:POCKETOS_KEY_PASSWORD','--out',$signed,$aligned)
    Run-Tool "$BuildTools/apksigner.bat" @('verify','--verbose',$signed)
    if ($ExpectedSigner) {
        $certificates = & "$BuildTools/apksigner.bat" verify --print-certs $signed
        if ($LASTEXITCODE -ne 0 -or $certificates -notcontains "Signer #1 certificate SHA-256 digest: $ExpectedSigner") {
            throw 'The APK signer does not match the expected PocketOS certificate.'
        }
    }
    Run-Tool "$BuildTools/zipalign.exe" @('-c','4',$signed)
    $outputApk = Join-Path $out $apkName
    Copy-Item -LiteralPath $signed -Destination $outputApk -Force
    Get-Item -LiteralPath $outputApk | Select-Object FullName,Length
} finally {
    $env:POCKETOS_KEYSTORE_PASSWORD = $previousPassword
    $env:POCKETOS_KEY_PASSWORD = $previousKeyPassword
    $resolvedOut = (Resolve-Path -LiteralPath $out).Path
    $resolvedScratch = (Resolve-Path -LiteralPath $scratch).Path
    if ((Split-Path -Parent $resolvedScratch) -eq $resolvedOut) {
        Remove-Item -LiteralPath $resolvedScratch -Recurse -Force
    }
}
