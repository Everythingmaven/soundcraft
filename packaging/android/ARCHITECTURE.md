# ArtCraft Mobile architecture

## Reuse the existing workstation

Each repository owns its Android application entry, launcher manifest and dependency lock. Its host creates the same egui app and engine used by the desktop entry. The pinned eframe renderer creates the Android surface through winit and wgpu. Embedded viewports allow the existing floating panel logic to present inside the activity. The desktop binaries continue to use their existing hosts and renderer setup.

The shared scripts select the ARM64 NDK linker and package a repository’s native activity library with its launcher resources. The scripts also verify the launcher symbols, package alignment and signature. Editor state, commands, rendering algorithms and file formats remain inside the individual repositories.

## Host services

The first hosts use NativeActivity because the pinned eframe fork already supplies it. AccessKit on this fork requires GameActivity on Android. Evaluate GameActivity with an Android screen reader before choosing the production activity. EffectCraft, FilmCraft and PhotoCraft gate AccessKit on Android during the NativeActivity stage and retain their existing feature selection elsewhere.

Keep file selection asynchronous. The Android activity can use the Storage Access Framework to request documents and directories, deliver results back to the native event loop and retain the grants needed for reopening. Use each editor’s existing file-dialog hook or extend its host service to receive a deferred result. The picker may suspend the rendering surface during selection.

Keep linked-media references in each editor’s original model. When a decoder requires a filesystem path, map the granted document to a bounded app-private cache or managed project folder. Keep URI grants, identities and cache records in Android host settings. The original serializer should continue to write desktop-compatible project data. Project tests should cover moving files, expiring grants, missing media, provider cancellation and reopening a project on desktop.

Stage writes using the editor’s existing atomic writer before copying to a document provider. When the provider can safely replace a document, publish the completed staged file in a provider operation. Use a new document for Save As when the provider cannot offer safe replacement. Report failures through the existing UI and retain the recovery copy until the write succeeds.

LightCraft’s catalog remains in private local storage so its existing journal and locking can operate on a filesystem. Other editors keep their existing autosave or recovery format. Private storage for recovery and settings does not grant access to user documents.

## Display, input and lifecycle

Retain each editor’s landscape workspace and its existing UI scaling controls. Verify effective menu, toolbar, inspector and timeline sizes on the phone, including insets and display cutouts. For portrait, use the existing panel controls to manage visibility and provide temporary scrolling or overlays. Persist saved workspace settings separately from temporary changes made for rotation.

Winit passes touch phases, pressure and keyboard events into the existing UI framework. Confirm each editor’s gesture arbitration before introducing new bindings. Check that two-finger navigation does not start an edit and that long-press context menus do not interfere with drag or selection. Verify mouse, trackpad, stylus and hardware keyboard shortcuts through the same desktop command paths. DeX can use the same editor host and layouts when Android supplies a larger window and external input.

Eframe owns the Android render surface. Test backgrounding, surface recreation and process death as separate cases. Keep document and UI state independent of the render surface and route Android memory pressure to existing cache controls. Acquire and release audio focus around playback and recording. SoundCraft, FilmCraft and EffectCraft reuse their existing CPAL integrations for playback or preview, with capture and foreground behavior requiring device validation and Android permission handling.

## Acceptance evidence

Treat source compatibility, cross-compilation, APK packaging, device launch, editor workflow and format round-trip as distinct results. Use the Galaxy S21 for the initial hardware pass if available, and use other ARM64 devices for GPU and OS coverage. Measure startup, resident memory and representative editing or media workloads. Measure SoundCraft latency on named hardware routes with a loopback setup. Capture the real device and project conditions for each result.
