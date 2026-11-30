# Build PocketOS

On Windows, install JDK 17, Android SDK Platform 29, and Android Build Tools 35.0.0. Install Android Platform Tools for ADB if you want to install or test the APK.

```powershell
./launcher/Build.ps1 -Jdk 'C:\path\to\jdk-17' -AndroidJar 'C:\path\to\sdk\platforms\android-29\android.jar' -BuildTools 'C:\path\to\sdk\build-tools\35.0.0'
```

The script compiles Java and resources, then aligns, signs, and verifies the APK in `out/`. The [manifest](../launcher/src/main/AndroidManifest.xml) sets the release version and SDK levels. Check the [tested device](../README.md#compatibility) before installing.

The default local toolchain directory is `%LOCALAPPDATA%\PocketOS\toolchain`. The script looks for `jdk-17*`, `android-10/android.jar`, and `android-15/` there when paths are omitted.

## Signing

The build uses `pocketos-dev.jks` in the local toolchain folder, or the file passed to `-Keystore`. It prompts for the store password and creates a local key on the first build if needed. The default key alias is `pocketosdev`. Use `-KeyAlias` for a different alias.

For unattended builds, supply `POCKETOS_KEYSTORE_PASSWORD` in the environment. Set `POCKETOS_KEY_PASSWORD` if the key password differs. Keep the keystore and passwords outside Git. An in-place update needs the certificate used by the installed APK.

## Layout

- [launcher/](../launcher/) contains the native Android app and build entry point.
- [tools/](../tools/) contains device diagnostics and reversible maintenance commands. See the [device tools guide](tools.md).
- [rollback/](../rollback/) contains the preserved 0.1.7 source and the in-place recovery build script.
