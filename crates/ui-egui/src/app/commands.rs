use super::{SoundApp, Value, bounce, menus};

impl SoundApp {
    /// Run a command; errors go to the status line. Returns the result.
    pub fn run(&mut self, id: &str, params: Value) -> Result<Value, String> {
        if matches!(id, "session.new" | "session.open" | "session.close" | "session.revert") && bounce::refuses_session_switch(self) {
            return Err(self.ui.status.clone());
        }
        if let Some(r) = menus::run_ui_command(self, id, &params) {
            return r;
        }
        if id.starts_with("session.save") || id.starts_with("file.bounce") || id == "track.save_preset" {
            // Third-party plugins keep state the session can't see: store it first.
            self.capture_plugin_states();
        }
        #[cfg(target_os = "android")]
        if id == "session.save"
            && let Some(path) = self.dialogs.android_bundle.clone()
        {
            let result = (|| -> Result<Value, String> {
                let timestamp = std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH).map_err(|error| error.to_string())?.as_nanos();
                let stage = path.with_file_name(format!(".session-update-{:x}-{timestamp:x}.tmp", std::process::id()));
                soundcraft_engine::io::write_session_bundle_file(self.engine.session(), &stage).map_err(|error| error.to_string())?;
                if let Err(error) = std::fs::rename(&stage, &path) {
                    let _ = std::fs::remove_file(stage);
                    return Err(error.to_string());
                }
                self.engine.mark_clean();
                self.release_autosave(false);
                crate::dialogs::files_bridge::provider_save_finished(&path).map_err(|error| error.to_string())?;
                Ok(serde_json::json!({ "path": path }))
            })();
            if let Err(error) = &result {
                self.ui.status = error.clone();
            }
            return result;
        }
        let replacing = matches!(id, "session.new" | "session.open" | "session.close" | "session.revert");
        match self.engine.execute(id, &params) {
            Ok(v) => {
                #[cfg(target_os = "android")]
                if id == "session.save_as" {
                    self.dialogs.android_bundle = None;
                }
                if replacing {
                    // Note indices and gestures belong to the old session's clips (#443).
                    self.document_replaced();
                    #[cfg(target_os = "android")]
                    if id == "session.open"
                        && let Some(path) = params.get("path").and_then(Value::as_str).map(std::path::Path::new)
                        && path
                            .extension()
                            .and_then(std::ffi::OsStr::to_str)
                            .is_some_and(|ext| ext.eq_ignore_ascii_case(soundcraft_engine::io::BUNDLE_EXTENSION))
                        && crate::dialogs::files_bridge::is_completed_provider_file(path)
                    {
                        self.dialogs.android_bundle = Some(path.to_owned());
                    }
                }
                if replacing || (id.starts_with("session.save") && !self.engine.is_dirty()) {
                    self.release_autosave(false);
                }
                if id == "app.quit" {
                    self.quit_requested = true;
                }
                if id == "options.scrolling" {
                    // Re-selecting a scrolling mode resumes the playhead follow.
                    self.edit_layout.follow_hold = false;
                }
                if id == "view.zoom_toggle_cancel" && v["canceled"] == true {
                    self.edit_layout.forget_zoom_back();
                }
                if id == "track.clear_clip_indicators" {
                    self.meters.values_mut().chain([&mut self.main_meter]).for_each(|m| m.clip = false);
                }
                Ok(v)
            }
            Err(e) => {
                self.ui.status = e.to_string();
                log::warn!("{id}: {e}");
                Err(e.to_string())
            }
        }
    }
}
