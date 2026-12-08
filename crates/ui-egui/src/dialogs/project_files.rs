pub(crate) fn project_files(root: &std::path::Path, extensions: &[&str]) -> Result<Vec<String>, String> {
    let list = || -> std::io::Result<Vec<String>> {
        let mut files = Vec::new();
        for entry in root.read_dir()? {
            let entry = entry?;
            match entry.file_type() {
                Ok(kind) if kind.is_file() => {}
                Ok(_) => continue,
                Err(error) if error.kind() == std::io::ErrorKind::NotFound => continue,
                Err(error) => return Err(error),
            }
            let Ok(name) = entry.file_name().into_string() else { continue };
            if name.starts_with('.') || name.chars().any(char::is_control) {
                continue;
            }
            let ext = std::path::Path::new(&name).extension().and_then(std::ffi::OsStr::to_str);
            if ext.is_some_and(|ext| extensions.iter().any(|allowed| ext.eq_ignore_ascii_case(allowed))) {
                files.push(name);
            }
        }
        files.sort_unstable();
        Ok(files)
    };
    list().map_err(|error| format!("Could not read SoundCraft Projects: {error}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn project_browser_lists_matching_regular_files() {
        let root = std::env::temp_dir().join(format!("soundcraft-project-list-{}", std::process::id()));
        std::fs::create_dir(&root).unwrap();
        std::fs::write(root.join("Track.SCRAFT"), []).unwrap();
        std::fs::write(root.join(".hidden.scraft"), []).unwrap();
        std::fs::write(root.join("Recording.wav"), []).unwrap();
        std::fs::create_dir(root.join("folder.scraft")).unwrap();
        #[cfg(unix)]
        std::os::unix::fs::symlink(root.join("Track.SCRAFT"), root.join("Link.scraft")).unwrap();

        let files = project_files(&root, &["scraft"]);
        std::fs::remove_dir_all(&root).unwrap();
        assert_eq!(files.unwrap(), ["Track.SCRAFT"]);
    }
}
