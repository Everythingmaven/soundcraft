# SoundCraft Android engineering audit

## Repository baseline

Source commit `2bde8b9dbc9546e81978a146f411c74f4a955fc8` from `Everythingmaven/soundcraft`. Cargo workspace in Rust 2024 edition with Rust 1.95 declared. Code is MIT OR Apache-2.0. Keep the notices and attribution for bundled assets and dependencies with a distributed package. The launcher uses the app’s existing icon under `assets/app-icon`.

The SoundApp edit and mixer workspaces are under `crates/ui-egui`. The desktop host wraps per-frame logic in the UI guard and injects file dialogs, audio settings, device playback and recovery paths.

The engine and model manage tracks, edits, routing and session state. The playback crate uses CPAL, and media readers use Symphonia. CLAP and desktop audio backends have their own host crates.

The existing desktop executable enters through `apps/soundcraft/src/main.rs`. The Android entry point is `apps/soundcraft-android/src/lib.rs`. The existing desktop executable remains in place. A desktop build exposed a stale audio-format reference in the multi-file import dialog. Both desktop audio pickers now use the existing `craft_audio::DECODE_EXTENSIONS` list. The pinned egui/eframe and winit forks include NativeActivity support and wgpu surface lifecycle handling. Android uses a single activity with egui viewports embedded. The initial package targets ARM64 and declares minimum API 28 and target API 36. Those SDK values are initial engineering choices pending device testing.

## Project compatibility and data safety

The `.scraft` session is JSON, with managed assets in the sibling `Audio Files` directory. A provider-aware import must preserve the relationship between session and media. The native host uses the existing autosave code with an app-private location. This change leaves the format schema intact. Verify provider copies and interrupted saves against temporary copies of desktop projects before handling originals.

## Build and installation

Use the shared `packaging/android/build-android.sh` in the Everythingmaven SoundCraft fork with the Rust ARM64 Android target, NDK r28c, Android platform 36 and build-tools 36. The installer is applicable when a signed APK has passed the script. Install with `adb -s SERIAL install -r soundcraft-arm64.apk` and launch SoundCraft from the launcher. This host has a separate application ID of `com.everythingmaven.soundcraft`.

Existing tests include audio device UI, recovery and session-format mutation coverage. Verify arm64 output first, then monitor playback, capture with runtime microphone permission, interruptions, routing, and round-trip a session with relative media paths.

## Limitations and remaining work

Add Storage Access Framework open, save and directory handling. Verify the CPAL Android stream and app suspend behavior. Port recording permission, device selection, audio focus and buffer configuration before measuring latency. Desktop plug-in binaries and desktop-specific drivers need platform-specific checks.

The first manifest requests landscape. Portrait panel handling, touch sizing, gestures, external input and DeX still require verification or implementation. The app’s existing layout is the source of the Android workspace. Phone-sized menu and panel reachability require device tests. Startup, GPU, memory, battery and thermal measurements remain pending.

## Verification evidence

- Baseline Cargo dependency resolution passed on the recorded commit.
- ARM64 Android compilation status is **linked**.
- APK build and signing status is **signed and verified (43.4 MiB)**.
- Manifest and launcher resource check status is **passed**.
- Existing Linux library test status is **64 passed, 0 failed**.
- Workspace formatting passed `cargo fmt --all --check`.
- Existing architecture check status is **passed**.
- Linux desktop compilation status is **check passed**.
- Android device testing remains pending.
- Logs in the workspace root under `soundcraft.android-*.log`, `soundcraft.apk-build.log`, `soundcraft.format-test.log` and `packaging-test.log`. The Android dependency license inventory is in `soundcraft.android-licenses.log`.
