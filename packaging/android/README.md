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

Use `build-family.sh /path/to/checkouts /path/to/apks` to build all six sequentially with a fresh Cargo target directory for each editor. Append editor names to retry a subset. Each attempt writes a separate log and removes its generated Cargo target directory. Use the single-app script when incremental caching is useful. Run `smoke-device.sh SERIAL path/to/editor-arm64.apk` to verify installation, activity start, process survival and a resumed editor activity for each package. The build script performs a locked cross-build, verifies the two activity exports, bundles launcher resources and repository notices, aligns the package and checks its signature. The packaging test checks manifests and launcher icons. The APK verifier also checks the packaged AArch64 ELF for 16 KiB segment alignment.

## Device verification

Use a Galaxy S21 if available and include a second ARM64 device with a different GPU or Android release. On each device, check launch, background and foreground transitions, menu reachability and embedded floating panels. Verify touch, hardware keyboard, mouse and stylus as available. Use a copy of a known desktop project for file workflows. Verify export, interruption during save, recovery after process death and a round trip to desktop with linked assets. Exercise DeX separately when supported by the device.

Measure startup, peak memory and the time needed for a representative playback, preview or export workload. For SoundCraft, measure input and output latency separately on each tested route. Record Android version, hardware, app commit and test-project characteristics with the measurements.


## Android Files

The shared activity bridge builds with JDK 17 or newer and the Android SDK's D8 tool. On a host with a Java runtime only, set `ARTCRAFT_ECJ_JAR` to the absolute path of an Eclipse Java compiler JAR. The bridge is packaged into each editor's APK. Editor UI, file commands and codecs remain in Rust.

In an Open or Import dialog, **Browse Android Files…** opens the system picker. Files are copied to the app's private workspace on a worker thread and passed to the same loader as local files. Changes are saved to the app's workspace. In a file dialog, expand **Copy a workspace file to Android Files**, then select a completed file from the workspace root to choose its destination. Copying leaves the workspace file in place. Supported Save As and Export commands can publish to a provider through the workflow below.

On an Android device, open a document from Downloads and import a second fixture from a document provider. Test cancelling the picker and selecting an unsupported type. Confirm duplicate names do not replace earlier imports. Also verify multiple audio or media selection and relink any project media referenced outside the imported file.


Use **Import Android folder…** to open projects that store media beside the project file or in subfolders. Select their common folder, then select the project from the matching files. The importer preserves names and directory structure, with a limit of 2,048 entries and 24 nested levels. Absolute desktop paths and references outside the folder still require relinking. This picker imports a private copy and does not select a provider directory for export.


### Save and export to Android Files

Open the editor's Save As or supported single-file Export dialog and select **Save to Android Files…**. For an export with a separate render or confirmation button, start the export after choosing the destination workflow. SoundCraft’s session option publishes a portable `.scraftz` bundle with session audio.

The encoder writes a recovery file to the private workspace before the Android destination picker appears. Cancelling the picker or a provider write failure leaves that file in **Android Exports**. Use **Copy a workspace file to Android Files** to retry. Save As remembers the selected document when the provider grants persistent write access. Regular Save refreshes the local recovery file before updating that document. If access is missing or revoked, Android asks for a new destination. Copy always asks for a new destination.

The folder picker publishes completed LightCraft photo batches, FilmCraft image sequences and multi-file renders, EffectCraft image sequences, PhotoCraft multi-layer or video exports, and VectorCraft batch exports. Each publication creates a new subfolder. EffectCraft output modules configured with separate paths retain separate destinations.

Device acceptance should include saving each app's native document and one supported export, cancelling and retrying, and choosing a provider that refuses a write. Verify both the provider output and the recoverable local file.
