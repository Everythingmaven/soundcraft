#![cfg(target_os = "android")]
#![deny(clippy::unwrap_used, clippy::expect_used, clippy::panic, clippy::unimplemented, clippy::todo, clippy::unreachable)]

use soundcraft_engine::Engine;
use soundcraft_ui_egui::{Services, SoundApp};
use winit::platform::android::activity::AndroidApp;

use eframe::egui;

struct Workstation(SoundApp);

impl eframe::App for Workstation {
    fn logic(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.0.guarded(|app| app.logic(ctx));
    }

    fn raw_input_hook(&mut self, ctx: &egui::Context, input: &mut egui::RawInput) {
        self.0.raw_input_hook(ctx, input);
    }

    fn ui(&mut self, ui: &mut egui::Ui, _frame: &mut eframe::Frame) {
        self.0.guarded(|app| app.ui(ui));
    }
}

// android-activity calls this Rust symbol from the NativeActivity thread.
#[allow(unsafe_code, reason = "android-activity requires an unmangled entry symbol")]
#[unsafe(no_mangle)]
fn android_main(activity: AndroidApp) {
    let data_dir = activity.internal_data_path();
    let options = eframe::NativeOptions { android_app: Some(activity), ..Default::default() };

    let result = eframe::run_native(
        "SoundCraft",
        options,
        Box::new(move |_cc| {
            let engine = Engine::default();
            let player = soundcraft_playback::Player::new(std::sync::Arc::new(engine.session().clone()));
            let mut app = SoundApp::new(engine, Some(player), Services::default());
            app.autosave_dir = data_dir.as_ref().map(|dir| dir.join("Autosave"));
            app.leftovers = app.autosave_dir.as_deref().map(soundcraft_engine::autosave::leftovers).unwrap_or_default();
            Ok(Box::new(Workstation(app)))
        }),
    );

    if let Err(error) = result {
        log::error!("SoundCraft Android startup failed: {error}");
    }
}
