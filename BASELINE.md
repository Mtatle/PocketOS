# PocketOS device baseline

**30 November 2026 · Samsung Galaxy A20 SM-A205F · USB ADB**

The best starting point for PocketOS is the Samsung firmware already running on the phone. It exposes live Samsung IMS, carrier entitlement, SMS and tethering services. Build the PocketOS interface above that stack and use repeated unplugged measurements to decide which background activity to reduce. The retained battery window puts modem and Wi-Fi activity ahead of CPU tuning.

## Device and firmware

| Item | Observed on the phone |
| --- | --- |
| Model and board | Samsung `SM-A205F`, device `a20`, product `a20dd`, Exynos `exynos7884B`, platform `universal7884B` |
| Android and One UI | Android 10, API 29. Samsung identifies this build as the One UI 2 update. |
| Firmware and bootloader | `QP1A.190711.020.A205FXXU7BTD3`, bootloader `A205FXXU7BTD3` (binary 7), fingerprint `samsung/a20dd/a20:10/QP1A.190711.020/A205FXXU7BTD3:user/release-keys` |
| Baseband and region | `A205FDDU7BTD1` in both reported slots. Sales CSC `TUR`. Dual-SIM standby configured, with one loaded SIM and the other slot absent. |
| Security and boot | Patch `2020-04-01`, SELinux enforcing, verified boot state `orange`, `ro.boot.flash.locked=0`, and Knox warranty-bit property `1`. |
| Kernel and partitions | Linux `4.4.177-18310171`, SMP PREEMPT, built 7 April 2020, `aarch64`. System-as-root is enabled. Team Win documents an A-only layout and recovery-based Magisk for this model. The actual patched partition and recovery image on this handset still need verification. |
| Root | Magisk/MagiskSU **20.4 (20400)**, `/sbin/magisk`, `/sbin/su`, running `magiskd`. The ADB shell was UID 2000. Root authorization and the privileged module store were outside the scope of this collection. |

Samsung's Turkish changelog also lists Android 11 build `A205FXXSBCWC4` with a March 2023 patch. It uses a higher bootloader revision than the installed build. Samsung's rollback fuses can prevent a return to an earlier bootloader, which makes that update unsuitable for the reversible PocketOS plan. [Samsung SM-A205F firmware history](https://doc.samsungmobile.com/SM-A205F/007513190626/tur.html) · [Samsung Knox rollback protection](https://docs.samsungknox.com/admin/fundamentals/whitepaper/samsung-knox-mobile-security/system-security/hw-backed-security/) · [Team Win Galaxy A20 notes](https://twrp.me/samsung/samsunggalaxya20.html)

The shell-visible Magisk tree contains `luckypatcher` v1.0 with a `system` directory and no visible `disable` or `skip_mount` marker. It contains six 32-bit and 64-bit ART boot artifacts (`boot.art`, `boot.oat`, `boot.vdex`). The shell mount table shows all six corresponding framework paths mounted individually. Treat the current runtime as firmware with an existing framework overlay. Its effects on performance and stability are unknown. [Magisk 20.4 module layout](https://github.com/topjohnwu/Magisk/blob/v20.4/docs/guides.md#magisk-modules)

## Battery and background activity

**USB snapshot.** The battery was at 60%, 3.812 V and 22.8 °C, with Android reporting `Good` and `Charging`. The charge counter was about 2,428 mAh at that moment. The firmware reports 4,000 mAh typical and uses 3,900 mAh for its power model. The charge counter is remaining charge at the current state of charge. Measured full-charge capacity, state of health, cycle count and instantaneous current remain unknown. Samsung's saved ASOC field was `-1`, and the shell could see the S2MU106 fuel-gauge device without reading useful full-charge or current fields. [Samsung Galaxy A20 battery specification](https://image-us.samsung.com/SamsungUS/samsungbusiness/products/mobile/phones/galaxy-a/galaxy-a20/pdf/HHP-SPR-GALAXYA20DSHT-JUL19T-Final-7-19-19.pdf)

### Retained stats since last charge

| Metric | Retained window |
| --- | --- |
| Elapsed time on battery | 18 h 19 min 34 s, including 18 h 6 min screen-off |
| Charge-counter discharge | 1,588 mAh total and 1,540 mAh screen-off. Roughly 87 mAh/h overall and 85 mAh/h screen-off across this uncontrolled window. |
| Screen and suspend | 13 min 26 s screen-on. Screen-off CPU uptime was 2 h 14 min, about 12% of screen-off elapsed time. Android reported 13 h 47 min in full idling. |
| Radios | Mobile radio active for about 3 h 37 min, or 20% of on-battery time. Wi-Fi was enabled for essentially the entire window. The two strongest signal bins accounted for about 96% of recorded time, with zero recorded scanning time. |
| Android power model | 1,067 mAh computed, with 454 mAh unaccounted against its 1,521–1,560 mAh discharge estimate. Cell standby was 134 mAh, idle 126 mAh, root UID 83 mAh and shared Google Play services/GSF UID 49 mAh. |

The window is mainly screen-off, with an unknown workload. The rates describe that window. Establish a controlled standby rate before using it to judge a change. Android's modeled per-UID values can help prioritize investigations. Shared UIDs, radio attribution and the unaccounted drain limit how precisely a package can be blamed. [Android battery diagnostics](https://developer.android.com/tools/dumpsys#battery)

| Leading kernel wakelock | Time | Count |
| --- | ---: | ---: |
| `rmnet0` | 65 min 31 s | 4,156 |
| `wlan_to` | 55 min 34 s | 5,039 |
| `mmc1_detect` | 44 min 26 s | 3,794 |
| `hip4_wake_lock` | 33 min 59 s | 213,286 |
| `umts_ipc0` | 18 min 10 s | 1,950 |
| `PowerManagerService.WakeLocks` | 16 min 19 s | 1,740 |
| `sec-battery-monitor` | 11 min 58 s | 3,720 |

Wakelock times can overlap. The names suggest modem/network, wireless and storage or device-driver paths worth correlating with workload. `mmc1_detect` deserves a driver mapping before assigning it to any specific hardware. Framework partial-wakelock entries totaled about 339 s for shared system UID 1000, 247 s for shared telephony UID 1001, and 244 s for shared `com.google.android.gms` / `com.google.android.gsf`. At the USB snapshot, the display held a suspend blocker and the active framework wakelock list was empty. Raw kernel wakeup and suspend counters were unavailable to the shell.

### Memory and scheduling

- The package manager listed **344 system and 18 third-party packages** for the current owner profile, with **355 enabled and 7 disabled**. Separately installed user apps are outside the candidate list. Samsung Game Launcher and the Samsung Bixby service were already disabled. `com.sec.android.emergencylauncher` was also already disabled, while Android Emergency Info and a Telecom emergency-call handler were present.
- The kernel showed **2.66 GiB RAM**, about **1.02 GiB available** and **677 MiB swap in use** out of 1.50 GiB. Android reported normal memory pressure at the snapshot. The swap backend was inaccessible to the shell.
- Selected process PSS values were about **328 MiB combined** for two Google Play services processes, **251 MiB combined** for two Google app processes, **152 MiB** for System UI, **92 MiB** for Samsung Home, **53 MiB** for Samsung IMS and **42 MiB** for the phone process. Samsung Device Care, Find My Mobile and Game Optimizing Service were also resident. Play Store appeared in the RSS list. These figures describe memory residency, with power attribution measured separately.
- Background services included Google fused location, Nearby, scheduling/push and emergency-related services, plus Samsung's Network Stack, IMS `VolteService2`, `SmsService`, entitlement configuration and NSDS. Service presence shows what was running or bound at the time. It gives no direct duty-cycle measurement.
- CPU policy 0 (cores 0–5) used `interactive` at **449–1,352 MHz**. Policy 6 (cores 6–7) used `interactive` at **936–1,560 MHz**. Both exposed `userspace`, `interactive` and `performance`. The sampling interval reported 15% aggregate CPU and both clusters briefly showed their maximum frequency while connected and under inspection. Frequency residency and sustained idle load remain unmeasured.

## Communications dependencies

| Path | On-device evidence and dependencies to retain |
| --- | --- |
| Calls and in-call UI | Samsung Dialer `com.samsung.android.dialer` holds the dialer role. Keep `com.samsung.android.incallui`, `com.samsung.android.app.telephonyui`, `com.android.server.telecom`, `com.android.phone` (`TeleService`), related audio routing and call/contacts providers, Samsung carrier/CSC configuration, Radio HAL, modem and both running RIL daemons. `com.sec.phone` maps to `SecFactoryPhoneTest.apk` here, shares the phone UID and is a dependency-review item rather than the core phone service. |
| IMS and VoLTE | `secims`, `ims6`, `ImsBase`, `imsd`, `com.sec.imsservice` and `com.sec.ims` were live. The IMS dump showed a true registration flag in the VoLTE module and references to `mmtel` and `smsip`. Voice and data radio technologies reported LTE for the loaded SIM. Keep the Samsung IMS/framework integration, entitlement/NSDS, carrier config, Samsung RCS/continuity-adjacent packages pending audit, ePDG/Wi-Fi Calling and related vendor components. A registration flag gives no proof of an actual LTE voice session or SMS over IMS on this SIM. |
| SMS, MMS and SIM | `com.samsung.android.messaging` holds the SMS role. Keep `com.android.providers.telephony`, `com.android.mms.service`, the phone process and `isms`/`imms` services, IMS SMS, carrier/APN config and STK/SIM dialogs. Telecom, the dialer and SMS components have distinct responsibilities. |
| Emergency calling and alerts | Android resolves its privileged emergency-call intent to Telecom's `EmergencyCallActivity`. Keep the stock dialer, emergency services and settings, carrier emergency routing, System UI/keyguard, emergency location providers and Google Play services while ELS is in scope. Samsung Messages resolved as the receiver for both emergency and regular cell-broadcast actions. The pre-existing disabled state of Samsung Emergency Launcher does not establish emergency-call or alert success. |
| Shared tethering path | Android 10 `connectivity` and its tethering state machine, `com.android.networkstack.inprocess`, `netd`, cellular upstream and carrier entitlement/provisioning, with Settings' `TetherProvisioningActivity`. Keep routing, NAT/DHCP, DNS, the network permission config, captive portal components and vendor connectivity. The scan found no separate `com.android.tethering` APEX. |
| Wi-Fi hotspot | Samsung Settings exposes tether, Wi-Fi hotspot and Smart Tether entries. Keep Wi-Fi HAL and framework, `wificond`, `hostapd`, the Wi-Fi firmware, and `com.sec.mhs.smarttethering` pending testing. That Samsung app shares system UID and holds tethering permissions. Its presence does not establish that manual hotspot requires it. Soft AP was off (`mWifiApState=11`), `hostapd` stopped, and Connectivity reported no requested upstream. |
| USB tethering | Keep Settings, Android UsbManager and vendor USB HAL, USB gadget negotiation, `com.sec.usbsettings`, Samsung USB/MTP integration pending audit, and the Windows network driver. The live USB mode was `mtp,adb`. Verify the actual Ethernet gadget function and ADB recovery behavior when USB tethering is enabled. |

`tether_offload_disabled=1` was already set. Android 10 uses this setting to skip attempting hardware offload. The origin of the value, supporting HAL and reliability with offload enabled are open questions. `tether_dun_required` and `soft_ap_timeout_enabled` were unset, which leaves carrier and Samsung defaults or other implementation paths in play. The public tether-settings intent did not resolve, while the Wireless Settings intent did. Calls, SMS, emergency routing, hotspot sessions and USB data transfer were not exercised in this pass. [AOSP IMS integration](https://source.android.com/docs/core/connect/ims) · [Android 10 tethering service](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android10-c2f2-release/services/core/java/com/android/server/ConnectivityService.java) · [Android 10 settings definitions](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android10-dev/core/java/android/provider/Settings.java) · [Android emergency dialer behavior](https://developer.android.com/reference/android/telecom/InCallService) · [Android Emergency Location Service](https://www.android.com/safety/emergency-help/emergency-location-service/)

## Disable candidates for later testing

This is a shortlist for this firmware and owner profile. Treat the first group as low-risk only when the associated feature is unused and a communications test passes. Package names and separate UIDs narrow the review. Manifest and runtime checks establish the actual behavior.

| Priority | Observed packages and trade-offs |
| --- | --- |
| Low-risk first trials | Google YouTube `com.google.android.youtube`, Gmail `com.google.android.gm`, Duo/Meet `com.google.android.apps.tachyon`, Maps `com.google.android.apps.maps`, and Android Auto `com.google.android.projection.gearhead`. Confirm the owner does not rely on the relevant app, navigation or in-car functions. |
| Low-risk first trials | Netflix activation `com.netflix.partner.activation` (Netflix itself was already disabled), Facebook preload services `com.facebook.appmanager`, `com.facebook.system`, `com.facebook.services`, and Samsung watch manager stub `com.samsung.android.app.watchmanagerstub`. Test the Facebook group one package at a time and verify any used Meta apps or wearable pairing. Facebook App Manager had recorded wake activity. |
| Higher expected responsiveness gain, review first | The Google app `com.google.android.googlequicksearchbox` had about 251 MiB of sampled PSS and recorded background activity. Check Assist, voice entry, home search/widgets and any key binding before a trial. Samsung Galaxy Finder `com.samsung.android.app.galaxyfinder` integrates with Samsung home search. Review it after the home-screen change. |
| Later, feature-dependent | Samsung Game Tools `com.samsung.android.game.gametools` and Game Optimizing Service `com.samsung.android.game.gos` need gaming, performance and thermal regression checks. Smart Switch Agent `com.sec.android.easyMover.Agent` is relevant to device migration and restore. Keep its shared-system-UID companion `com.samsung.android.smartswitchassistant` pending deeper review. Chrome `com.android.chrome` can be reviewed as a browser after checking default handlers and captive portals. The active WebView provider is `com.google.android.webview`, which should be retained. |
| Retain for the initial build | Play services/GSF and Play Store (`com.google.android.gms`, `com.google.android.gsf`, `com.android.vending`), Google Permission Controller and Mainline components, Samsung account/Push/Find My Mobile, health/thermal and device-management components, setup/CSC/update components, and the entire communications path above. Play services showed emergency-related services. Review each optional feature and recovery dependency before changing this group. |

## Collection scope and diagnostic side effect

ADB collected package and process metadata, selected battery counters, settings reads and allowlisted service fields. Device-side filters omitted message and contact content, phone and SIM identifiers, Wi-Fi identities, passwords, credentials and raw call or radio logs. The workspace contains these findings and the plan, with no raw diagnostic export. Google's Windows Platform-Tools were downloaded to a temporary host directory because `adb` was absent from PATH. No packages, firmware or system settings were changed, no phone root grant was requested, and no calls were placed.

An initial `batterystats --checkin` diagnostic returned a separate ~43-hour record. On this build the help text and Android 10 source show that `--checkin` consumes an earlier completed check-in record when present. Its disappearance from later results indicates the archived diagnostic record was cleared by that command. The current ~18-hour stats window remained available, and all reported metrics use that window. Use `batterystats --charged -c` for future machine-readable snapshots and apply field filters on the phone. [Android 10 BatteryStatsService check-in handling](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android-10.0.0_r36/services/core/java/com/android/server/am/BatteryStatsService.java)
