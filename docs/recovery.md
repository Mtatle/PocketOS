# Recovery

## Return to the stock launcher

Open **PocketOS options → Choose home app** and select your previous launcher. If you applied a PocketOS lock wallpaper, restore it from **Lock screen** before uninstalling. Turn off Trusted Places automation and revoke PocketOS’s Magisk grant if you’re removing the app.

## Install 0.1.7 over 0.3.1

Turn off **Automatic hotspot** and restore the previous lock wallpaper if needed. Build the preserved 0.1.7 source with the original release keystore and an Android version code greater than the one installed. Version code 13 is sufficient over 0.3.1.

```powershell
./rollback/PocketOS-0.1.7/Build-Rollback.ps1 -VersionCode 13
adb -d install -r out/PocketOS-0.1.7-v13.apk
```

The script verifies the original signing certificate before writing the APK. An in-place install preserves the launcher’s preferences and Home selection. Before upgrading again, build a release with a version code higher than the installed rollback.

## Undo device changes

Device tools keep rollback journals under `.pocketos/`. Keep that directory local and backed up. Use the corresponding **Restore** command in the [device tools guide](tools.md).
