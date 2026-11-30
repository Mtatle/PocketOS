# PocketOS

**Give your old phone a second life.**

PocketOS is a simple Android launcher for repurposing old phones. It keeps hotspot, calls, messages, and USB tethering close by.

<table align="center">
  <tr>
    <td><img src="docs/screenshots/hotspot-off.png" width="250" alt="PocketOS home screen with the hotspot off"></td>
    <td><img src="docs/screenshots/hotspot-on.png" width="250" alt="PocketOS home screen with the hotspot on"></td>
  </tr>
  <tr>
    <td align="center">Hotspot off</td>
    <td align="center">Hotspot on</td>
  </tr>
</table>

## Compatibility

The **Samsung Galaxy A20 (SM-A205F)** on **Android 10** firmware **A205FXXU7BTD3** is the only tested device. Direct hotspot control and Trusted Places automation require Magisk on that build. [Device portability](docs/compatibility.md)

## Install

1. Download [PocketOS 0.3.1](https://github.com/Mtatle/PocketOS/releases/tag/v0.3.1).
2. On a compatible phone, enable USB debugging, connect it, and run `adb install -r PocketOS-0.3.1.apk`.
3. Open PocketOS and choose **PocketOS options → Choose home app**. For direct hotspot control, approve the Magisk request on first use.

## Roadmap

- [ ] **Universal mode** — core features on more Android devices, without root.
- [ ] **Enhanced mode** — root-powered hotspot controls and automation across supported devices.
- [ ] **Device profiles** — optional, device-specific debloating and power optimization.

[Using PocketOS](docs/usage.md) · [Build from source](docs/build.md) · [Recovery](docs/recovery.md) · [Credits](docs/credits.md)
