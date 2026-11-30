# PocketOS

A quiet home screen for the Galaxy A20. One tap for hotspot, with calls, messages, and USB tethering close by.

<table align="center">
  <tr>
    <td><img src="docs/screenshots/hotspot-off.png" width="250" alt="PocketOS on a Galaxy A20 with the hotspot off"></td>
    <td><img src="docs/screenshots/hotspot-on.png" width="250" alt="PocketOS on a Galaxy A20 with the hotspot on"></td>
  </tr>
  <tr>
    <td align="center">Hotspot off</td>
    <td align="center">Hotspot on</td>
  </tr>
</table>

## Install

Use a Galaxy A20 **SM-A205F** running **Android 10**, firmware **A205FXXU7BTD3**. Direct hotspot control requires Magisk.

1. Download [PocketOS 0.3.1](https://github.com/Mtatle/PocketOS/releases/tag/v0.3.1).
2. With USB debugging enabled and the phone connected, run `adb install -r PocketOS-0.3.1.apk`.
3. Open PocketOS, then choose **PocketOS options → Choose home app**. Approve the Magisk request when you first use the hotspot switch.

[Using PocketOS](docs/usage.md) · [Build from source](docs/build.md) · [Recovery](docs/recovery.md) · [Credits](docs/credits.md)
