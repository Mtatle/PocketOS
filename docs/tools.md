# Device tools

The PowerShell tools use one authorized ADB device over USB. Use them on the [tested firmware](../README.md#compatibility). Diagnostics depend on the firmware’s output and interface names. Package, module, and power-profile changes are guarded by firmware checks. Verify stock calls, messaging, and tethering before trying changes.

| Tool | Use |
| --- | --- |
| [CheckLinks.ps1](../tools/CheckLinks.ps1) | Check Android and Windows network paths. Add `-ProbeInternet` for a small connectivity probe. |
| [MeasureLte.ps1](../tools/MeasureLte.ps1) | Measure a few single-stream downloads over verified cellular data. |
| [BatteryTest.ps1](../tools/BatteryTest.ps1) | Record an unplugged run in Daily, Standby, HotspotIdle, or HotspotLoad mode. |
| [PowerProfile.ps1](../tools/PowerProfile.ps1) | Review or apply a screen-timeout profile. Use `-Action Restore` to restore the saved value. |
| [PackageTrial.ps1](../tools/PackageTrial.ps1) | Review or disable an allowlisted package. Use `-Action Restore -Package <id>` to restore its prior state. |
| [ModuleTrial.ps1](../tools/ModuleTrial.ps1) | Review or reverse the old Lucky Patcher disable trial on a phone that still has that module. |

Use `-WhatIf` when applying a power profile or changing package state. After a change, check normal calls and SMS both ways, mobile data, and hotspot with a connected client. Open the lock-screen emergency dialer and back out without placing a call.

For a battery comparison, use `-Action Start -Mode Daily -Run baseline` before unplugging, then `-Action Finish -Mode Daily -Run baseline` after reconnecting. Compare similar days. For hotspot measurements, check that a client stayed associated for the run. Results live under `.pocketos/battery/`.
