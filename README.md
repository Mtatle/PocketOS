# PocketOS 0.1

PocketOS is an optional Android 10 home app for the Galaxy A20. It brings hotspot, calls, messages and USB tethering to one screen and uses Samsung's existing apps and services for those actions.

## Run the launcher

The signed development APK is [`out/PocketOS-0.1.3.apk`](out/PocketOS-0.1.3.apk). To rebuild on Windows, run `./launcher/Build.ps1` with JDK 17, the Android 29 `android.jar` and Android Build Tools 35.0.0. The script accepts `-Jdk`, `-AndroidJar` and `-BuildTools` for a different SDK layout. The local signing key stays outside the repository.

Open PocketOS like a regular app before choosing it as Home. Its options menu has **Choose home app**, **Appearance** and **Power settings**. To undo, select Samsung Home, revoke any PocketOS Magisk grant, and uninstall the app.

The dashboard runs on the Galaxy A20 with a hotspot switch, live battery and mobile data readings. Calls, Messages and USB tethering open their Samsung apps or Settings screens. Samsung Home is the default launcher.

The **Mobile hotspot** switch uses Samsung's tethering service on firmware `A205FXXU7BTD3`. The first change requires Magisk approval. The helper leaves carrier provisioning enabled and checks the actual hotspot state after each request. The switch moves only when Android reports the new state. The refresh icon in **Device status** updates mobile traffic since boot and reads the client count and hotspot interface byte counters when available. The interface counters can include local traffic. A dash indicates an unavailable reading. USB opens Samsung tethering settings. Efficiency profiles are for a later release. [Android 10 ConnectivityService](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android10-release/services/core/java/com/android/server/ConnectivityService.java) · [Android traffic counters](https://developer.android.com/reference/android/net/TrafficStats)

This SM-A205F supports 2.4 GHz Wi-Fi and up to 4G LTE. Samsung Settings had saved the unsupported 5 GHz hotspot band, which the driver rejected. Selecting **2.4 GHz Band** under **Mobile Hotspot → Advanced → AP Band** restored startup. Samsung Settings and PocketOS 0.1.2 both turned the hotspot on and off successfully. Android reported `swlan0` as tethered but had no cellular upstream during the 0.1.2 check, so hotspot throughput remains unmeasured. [Samsung SM-A205F specifications](https://www.samsung.com/ru/smartphones/galaxy-a/galaxy-a20-black-32gb-sm-a205fzkvser/)

## Device checks and battery measurement

Run `./tools/CheckLinks.ps1` while the phone is connected. Add `-ProbeInternet` to issue small connectivity probes. A positive USB check needs Windows link Up, an address and gateway, and a successful request bound to the RNDIS adapter. A positive Wi-Fi hotspot check needs a client that can reach the internet over the phone's cellular connection. Test ordinary calls and plain SMS in both directions with a second phone under your control. Log pass/fail only. For emergency access, open the lock-screen emergency dialer and back out without dialing.

| Check | A20 result |
| --- | --- |
| Mobile data | Passed. Two of two IPv4 probes returned over `rmnet0` on LTE. |
| Mobile hotspot | Passed. Samsung reported `swlan0` tethered with no Android-side error, and a connected client loaded a page. |
| USB tethering | Android reported `rndis0` tethered with no Android-side error. Windows saw the Remote NDIS device but reported the network adapter as unavailable, so the Windows internet check did not pass. |
| Incoming/outgoing calls and SMS | Awaiting a two-phone test. Samsung Dialer and Messages resolve on the A20. |

Run each battery condition separately using the same location, SIM, signal and similar starting charge. Use at least 60 minutes for `Standby` and 20 minutes for `HotspotIdle` (one associated but idle client) or `HotspotLoad` (reproduce a known client workload). Close apps, switch off USB tethering and leave mobile data in service. Allow the phone to sleep after unplugging. When comparing hotspot with standby, keep client Wi-Fi on the phone off in both conditions so that the cellular upstream is comparable.

```powershell
./tools/BatteryTest.ps1 -Action Start  -Mode Standby -Run 01
# Unplug USB promptly. At the end, reconnect without changing the workload first.
./tools/BatteryTest.ps1 -Action Finish -Mode Standby -Run 01
```

Repeat with `HotspotIdle` or `HotspotLoad`. For a hotspot run, confirm that the access point and client stayed connected. The scripts use `batterystats --charged -c`, record on-battery discharge and screen-off time, and flag insufficient duration or plugged-in coverage. On the A20, they also check tethered Soft AP events for a hotspot shutdown or a drop to zero clients during the run. Results are saved under `.pocketos/battery/`. For the first hotspot run, the AP-on state was confirmed independently just before starting the script. An initial parser missed the state in that saved start sample and has since been corrected.

The first hotspot attempt used **44 mAh over 23.8 minutes on battery**, with the screen off for 99.4% of that time. The phone's tethered Soft AP events show one connected client for about 18 seconds, followed by about 20 minutes 43 seconds with zero clients before the hotspot went down. The hotspot was off at the end sample. This measures a mixed window and is excluded from the sustained-hotspot comparison. For the repeat, keep the client associated and confirm it stays on the A20's network throughout the run. [Raw result](.pocketos/battery/HotspotIdle-01.result.json) · [Android Soft AP event definitions](https://android.googlesource.com/platform/frameworks/base/+/be09219f61213f9fb600220e487120bd0a612ff4/proto/src/wifi.proto)

## Reversible trials and recovery

The existing Magisk module is **Patches to Android (Lucky Patcher Module)**, ID `luckypatcher`, version 1.0. It overlays six ART boot files for 32-bit and 64-bit apps onto the running framework. Its metadata warns that mismatched firmware can bootloop. The module appears intended to alter runtime framework behavior. The installed files establish the overlay mechanism, with the exact individual patches unverified. Treat any comparison with the module disabled as a separate experiment.

The approved first package review covers Netflix activation, the Galaxy Watch setup stub and Google Duo / Meet after the live checks. The package script checks the exact firmware and owner profile and limits changes to one package per invocation. It records the old state before applying a change. All three were at their manifest default when reviewed. Use `-WhatIf` to preview a change once USB is connected.

```powershell
./tools/PackageTrial.ps1
./tools/PackageTrial.ps1 -Action Disable -Package com.netflix.partner.activation -WhatIf
# After the owner approves that exact package and the pre-change checks are complete:
./tools/PackageTrial.ps1 -Action Disable -Package com.netflix.partner.activation
./tools/PackageTrial.ps1 -Action Restore -Package com.netflix.partner.activation
```

If a future trial affects communications, stop the trial and run **Restore** with the affected package. It restores the exact recorded state, including manifest defaults. Keep the per-device journal in `.pocketos/packages/` until the trial is undone. Recheck calls, SMS, mobile data and both tethering paths afterward. Telephony, IMS, carrier, emergency and core networking packages are outside the script's allowlist.

For a separately approved test of the existing Magisk module, `./tools/ModuleTrial.ps1` shows its state. `-Action Disable -WhatIf` previews the change. The actual `Disable` and `Restore` operations use Magisk's documented `disable` marker, request root if necessary, and leave the reboot to the owner. Use **Magisk Manager → Modules** if the shell is unavailable. Reboot and test communications after either change.

Verify the handset's normal and Magisk boot entry paths before the module trial. Team Win and Magisk 20.4 document recovery-based Magisk for this model, where a normal power-up can boot Android without Magisk. If that path boots, prioritize stock calls and controls. Recover the module state through a previously authorized rooted shell or an already-installed recovery that can decrypt `/data`. The narrow recovery is creating the `disable` marker under `/data/adb/modules/luckypatcher/` for the next boot. Re-enable through Magisk Manager after recovering. If those paths are unavailable, stop at recovery or Download Mode and preserve data. The current recovery entry and decryption remain untested. [Magisk 20.4 recovery behavior](https://github.com/topjohnwu/Magisk/blob/v20.4/docs/install.md#magisk-in-recovery) · [Magisk 20.4 module flags](https://github.com/topjohnwu/Magisk/blob/v20.4/docs/guides.md#magisk-modules) · [Team Win A20 recovery notes](https://twrp.me/samsung/samsunggalaxya20.html)
