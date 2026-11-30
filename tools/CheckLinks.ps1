[CmdletBinding()]
param([string]$AdbPath, [switch]$ProbeInternet)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/Adb.ps1"
Initialize-PocketAdb $AdbPath
Invoke-PocketShell @'
echo USB_FUNCTIONS
getprop sys.usb.state
echo RADIO
getprop gsm.network.type
echo OFFLOAD_SETTING
settings get global tether_offload_disabled
echo TETHERING
dumpsys -t 4 connectivity tethering | grep -oEi '(rndis[0-9]+|usb[0-9]+|wlan[0-9]+|swlan[0-9]+) - (available|tethered|unavailable|localonly)|Upstream wanted: (true|false)|lastError = [0-9]+|Offload disabled|Offload HALs (not )?started|Current upstream interface\(s\): (\[[a-z_0-9, ]+\]|null)' | sort -u
dumpsys -t 4 wifi | grep -oE 'mWifiApState[:= ]+[0-9]+' | sort -u
echo DEFAULT_ROUTE_INTERFACE
ip route get 1.1.1.1 | grep -oE 'dev (rmnet[0-9]+|wlan[0-9]+|swlan[0-9]+)' | head -1
'@

if ($ProbeInternet) {
    'PHONE_IPV4_PROBE'
    Invoke-PocketShell 'ping -c 2 -W 2 1.1.1.1 | grep -oE "[0-9]+ packets transmitted, [0-9]+ received"'
}

$adapters = @(Get-NetAdapter -IncludeHidden | Where-Object { $_.InterfaceDescription -match 'RNDIS|Remote NDIS' })
if (!$adapters.Count) { 'Windows RNDIS adapter not enumerated.' }
foreach ($adapter in $adapters) {
    "Windows RNDIS link: $($adapter.Status)"
    if ($adapter.Status -ne 'Up') { continue }
    $network = Get-NetIPConfiguration -InterfaceIndex $adapter.ifIndex
    $hasAddress = [bool]$network.IPv4Address
    $hasGateway = [bool]$network.IPv4DefaultGateway
    "IPv4 address assigned: $hasAddress. Default gateway assigned: $hasGateway."
    if ($ProbeInternet -and $hasAddress -and $hasGateway) {
        $address = $network.IPv4Address[0].IPAddress
        $code = curl.exe --interface $address --noproxy '*' --connect-timeout 5 --max-time 8 -s -o NUL -w '%{http_code}' 'https://connectivitycheck.gstatic.com/generate_204'
        "USB source-bound HTTPS result: $code (curl exit $LASTEXITCODE)."
    }
}
