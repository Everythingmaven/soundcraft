# ArtCraft Mobile

The six Cargo workspaces each contain their own `apps/<editor>-android` host. Each host calls the original egui workstation and engine through eframe’s winit NativeActivity integration. Wgpu presents into the Android activity, with floating egui viewports embedded where the existing UI supports it. There is no shared editor or shared project store.

The current hosts are the first integration pass. They need Android document-provider services, application-specific lifecycle coverage and device tests before production use. For source evidence, format details and individual limitations, see the `AUDIT.md` next to each Android manifest.

## Build on Linux

Install Rust 1.95 and its ARM64 Android target, a JDK, Android SDK platform 36, build-tools 36.0.0, NDK 28.2.13676358, and zip. Install the Android SDK packages through `sdkmanager` on a configured SDK host.

```sh
rustup target add aarch64-linux-android --toolchain 1.95.0
sdkmanager 'platforms;android-36' 'build-tools;36.0.0' 'ndk;28.2.13676358' 'platform-tools'
export ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/28.2.13676358"
export ANDROID_PLATFORM_JAR="$ANDROID_SDK_ROOT/platforms/android-36/android.jar"
export ANDROID_BUILD_TOOLS="$ANDROID_SDK_ROOT/build-tools/36.0.0"
```

Set `ARTCRAFT_KEYSTORE`, `ARTCRAFT_KEY_ALIAS` and `ARTCRAFT_KEYSTORE_PASSWORD_FILE` to a local signing identity and a protected password file. Keep keys and passwords out of repository history. For the initial QA build, a debug keystore is sufficient.

```sh
./packaging/android/check-packaging.sh /path/to/checkouts
./packaging/android/build-android.sh /path/to/checkouts/soundcraft /path/to/apks
./packaging/android/check-apk.sh /path/to/apks/soundcraft-arm64.apk
adb devices -l
adb -s SERIAL install -r /path/to/apks/soundcraft-arm64.apk
adb -s SERIAL shell am start -W -n com.everythingmaven.soundcraft/android.app.NativeActivity
```

For a localized build, set `CRAFT_FONTS_DIR` to the app’s pinned Craft fonts checkout where supported and include the corresponding font notices. PhotoCraft also uses `CRAFT_I18N_DIR` with the revision in its `craft-i18n.rev`.

Use `build-family.sh /path/to/checkouts /path/to/apks` to build all six sequentially with a fresh Cargo target directory for each editor. Append editor names to retry a subset. Each attempt writes a separate log and removes its generated Cargo target directory. Use the single-app script when incremental caching is useful. Run `smoke-device.sh SERIAL path/to/editor-arm64.apk` to verify installation, activity start and a running process for each package. The build script performs a locked cross-build, verifies the two activity exports, bundles launcher resources and repository notices, aligns the package and checks its signature. The packaging test checks manifests and launcher icons. The APK verifier also checks the packaged AArch64 ELF for 16 KiB segment alignment.

## Device verification

Use a Galaxy S21 if available and include a second ARM64 device with a different GPU or Android release. On each device, check launch, background and foreground transitions, menu reachability and embedded floating panels. Verify touch, hardware keyboard, mouse and stylus as available. Use a copy of a known desktop project for file workflows. Verify export, interruption during save, recovery after process death and a round trip to desktop with linked assets. Exercise DeX separately when supported by the device.

Measure startup, peak memory and the time needed for a representative playback, preview or export workload. For SoundCraft, measure input and output latency separately on each tested route. Record Android version, hardware, app commit and test-project characteristics with the measurements.
