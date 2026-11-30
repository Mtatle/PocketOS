[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateRange(10, 2100000000)][int]$VersionCode,
    [string]$Keystore
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$signer = '3c87c94eb409cb97f09f46f45cd36ecf289751c2af8c24bf46cf873403d2db6c'

& "$root/launcher/Build.ps1" `
    -SourceDirectory (Join-Path $PSScriptRoot 'launcher/src/main') `
    -VersionCode $VersionCode -Keystore $Keystore -ExpectedSigner $signer
