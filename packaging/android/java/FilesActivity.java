package com.everythingmaven.artcraft;

import android.app.NativeActivity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.FileObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.provider.DocumentsContract;
import android.util.Log;
import android.widget.Toast;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Receives selected documents and makes local copies for the Rust filesystem APIs. */
public final class FilesActivity extends NativeActivity {
    private static final int OPEN = 91;
    private static final int CREATE = 92;
    private static final int TREE = 93;
    private static final int EXPORT_TREE = 94;
    private static final int MAX_TREE_ENTRIES = 2048;
    private static final int MAX_TREE_DEPTH = 24;
    private static final int MAX_FILES = 128;
    private final Handler main = new Handler(Looper.getMainLooper());
    private FileObserver observer;
    private Path mailbox;
    private boolean resumed;
    private String requestId;
    private String folder;
    private String copySource;
    private boolean rememberDestination;

    @Override public void onCreate(Bundle state) {
        mailbox = getFilesDir().toPath().resolve("AndroidFiles");
        try {
            Files.createDirectories(mailbox);
            if (state == null) Files.deleteIfExists(mailbox.resolve("request"));
            observer = new FileObserver(mailbox.toString(), FileObserver.MOVED_TO | FileObserver.CREATE) {
                @Override public void onEvent(int event, String name) {
                    if ("request".equals(name)) main.post(FilesActivity.this::launchIfReady);
                }
            };
            observer.startWatching();
        } catch (IOException error) {
            Log.e("ArtCraftFiles", "Could not initialize the document picker", error);
        }
        if (state != null) {
            requestId = state.getString("filesRequest");
            folder = state.getString("filesFolder");
            copySource = state.getString("filesCopySource");
            rememberDestination = state.getBoolean("rememberDestination");
        }
        super.onCreate(state);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("filesRequest", requestId);
        state.putString("filesFolder", folder);
        state.putString("filesCopySource", copySource);
        state.putBoolean("rememberDestination", rememberDestination);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        launchIfReady();
    }

    @Override protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override protected void onDestroy() {
        resumed = false;
        if (observer != null) observer.stopWatching();
        super.onDestroy();
    }

    private void launchIfReady() {
        if (!resumed || requestId != null) return;
        Path request = mailbox.resolve("request");
        if (!Files.isRegularFile(request)) return;
        try {
            List<String> parts = Files.readAllLines(request, StandardCharsets.UTF_8);
            Files.delete(request);
            if (parts.size() < 3 || !parts.get(0).matches("[0-9a-f-]{1,64}")
                    || !(parts.get(1).equals("Projects") || parts.get(1).equals("Photos"))) return;
            requestId = parts.get(0);
            folder = parts.get(1);
            rememberDestination = false;
            if (parts.size() == 4 && (parts.get(2).equals("copy") || parts.get(2).equals("save"))) {
                Path source = workspaceFile(folder, parts.get(3));
                copySource = parts.get(3);
                rememberDestination = parts.get(2).equals("save");
                Uri saved = rememberDestination ? savedDestination(folder, copySource) : null;
                if (saved != null) {
                    writeDocument(folder, copySource, saved, true);
                    return;
                }
                Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                picker.addCategory(Intent.CATEGORY_OPENABLE);
                picker.setType("application/octet-stream");
                picker.putExtra(Intent.EXTRA_TITLE, source.getFileName().toString());
                startActivityForResult(picker, CREATE);
            } else if (parts.size() == 4 && parts.get(2).equals("publish-folder")) {
                workspaceExport(folder, parts.get(3));
                copySource = parts.get(3);
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), EXPORT_TREE);
            } else if (parts.size() == 3 && parts.get(2).equals("tree")) {
                copySource = null;
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), TREE);
            } else if (parts.size() == 3 && (parts.get(2).equals("one") || parts.get(2).equals("many"))) {
                copySource = null;
                Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                picker.addCategory(Intent.CATEGORY_OPENABLE);
                picker.setType("*/*");
                picker.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, parts.get(2).equals("many"));
                startActivityForResult(picker, OPEN);
            } else {
                requestId = null;
            }
        } catch (IOException | RuntimeException error) {
            Log.e("ArtCraftFiles", "Could not open the document picker", error);
            if (requestId != null && copySource == null) publish(requestId, Collections.emptyList());
            copySource = null;
            requestId = null;
            Toast.makeText(this, "Could not open Android Files.", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (requestId == null) return;
        if (code == CREATE) {
            String source = copySource;
            String workspace = folder;
            Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
            if (uri == null || source == null || !"content".equals(uri.getScheme())) {
                finishRequest();
            } else {
                boolean retain = false;
                if (rememberDestination && (data.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION) != 0) {
                    try {
                        getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                        retain = true;
                    } catch (RuntimeException error) {
                        Log.w("ArtCraftFiles", "The provider did not grant future access to this document", error);
                    }
                }
                writeDocument(workspace, source, uri, retain);
            }
            return;
        }
        if (code == EXPORT_TREE) {
            String source = copySource;
            String workspace = folder;
            Uri tree = result == RESULT_OK && data != null ? data.getData() : null;
            if (source == null || tree == null || !DocumentsContract.isTreeUri(tree)) {
                finishRequest();
            } else {
                new Thread(() -> publishFolder(tree, workspace, source), "artcraft-files-export-folder").start();
            }
            return;
        }
        if (code == TREE) {
            Uri tree = result == RESULT_OK && data != null ? data.getData() : null;
            String id = requestId;
            String workspace = folder;
            if (tree == null || !DocumentsContract.isTreeUri(tree)) {
                publish(id, Collections.emptyList());
                finishRequest();
            } else {
                new Thread(() -> importTree(tree, id, workspace), "artcraft-files-tree").start();
            }
            return;
        }
        if (code != OPEN) return;
        String id = requestId;
        String destination = folder;
        // Leave the request active until the worker has published its answer.
        List<Uri> selections = new ArrayList<>();
        if (result == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                if (count > MAX_FILES) {
                    Toast.makeText(this, "Select at most 128 files at a time.", Toast.LENGTH_LONG).show();
                } else {
                    for (int i = 0; i < count; i++) selections.add(data.getClipData().getItemAt(i).getUri());
                }
            } else if (data.getData() != null) {
                selections.add(data.getData());
            }
        }
        new Thread(() -> {
            List<String> copied = new ArrayList<>();
            try {
                Path target = getFilesDir().toPath().resolve(destination).resolve(".imports").resolve(id);
                for (Uri uri : selections) {
                    if (uri == null || !"content".equals(uri.getScheme())) continue;
                    Path file = copyDocument(uri, target.resolve(Integer.toString(copied.size())));
                    copied.add(file.toString());
                }
            } catch (IOException | RuntimeException error) {
                Log.e("ArtCraftFiles", "Could not copy all selected documents", error);
                main.post(() -> Toast.makeText(this, "Could not copy all selected files.", Toast.LENGTH_LONG).show());
            } finally {
                publish(id, copied);
                main.post(this::finishRequest);
            }
        }, "artcraft-files").start();
    }

    private void importTree(Uri tree, String id, String workspace) {
        Path target = getFilesDir().toPath().resolve(workspace).resolve(".imports").resolve(id);
        List<String> copied = new ArrayList<>();
        boolean created = false;
        try {
            Files.createDirectories(target.getParent());
            Files.createDirectory(target);
            created = true;
            copyTree(tree, DocumentsContract.getTreeDocumentId(tree), target, 0, new int[] {0}, copied);
        } catch (IOException | RuntimeException error) {
            Log.e("ArtCraftFiles", "Could not import selected folder", error);
            copied.clear();
            // This is the private directory reserved for this request. The provider tree is read-only.
            if (created) {
                try (java.util.stream.Stream<Path> paths = Files.walk(target)) {
                    List<Path> children = new ArrayList<>();
                    paths.forEach(children::add);
                    children.sort(java.util.Comparator.reverseOrder());
                    for (Path child : children) Files.deleteIfExists(child);
                } catch (IOException | RuntimeException cleanupError) {
                    Log.w("ArtCraftFiles", "Could not remove the incomplete import", cleanupError);
                }
            }
            main.post(() -> Toast.makeText(this, "Could not import the selected folder.", Toast.LENGTH_LONG).show());
        } finally {
            publish(id, copied);
            main.post(this::finishRequest);
        }
    }

    private void copyTree(Uri tree, String parentId, Path target, int depth, int[] entries, List<String> copied)
            throws IOException {
        if (depth > MAX_TREE_DEPTH) throw new IOException("The selected folder is nested too deeply");
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        String[] columns = {DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE};
        // Close each cursor before descending so nested folders do not accumulate provider handles.
        List<String[]> rows = new ArrayList<>();
        try (Cursor cursor = getContentResolver().query(children, columns, null, null, null)) {
            if (cursor == null) throw new IOException("The provider could not list the folder");
            while (cursor.moveToNext()) {
                if (++entries[0] > MAX_TREE_ENTRIES) throw new IOException("The folder contains too many entries");
                rows.add(new String[] {cursor.getString(0), cursor.getString(1), cursor.getString(2)});
            }
        }
        for (String[] row : rows) {
            String name = row[1];
            if (name == null || name.isEmpty() || name.equals(".") || name.equals("..")
                    || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.chars().anyMatch(Character::isISOControl)) {
                throw new IOException("The provider supplied an invalid filename");
            }
            Path entry = target.resolve(name);
            if (DocumentsContract.Document.MIME_TYPE_DIR.equals(row[2])) {
                Files.createDirectory(entry);
                copyTree(tree, row[0], entry, depth + 1, entries, copied);
            } else {
                Uri file = DocumentsContract.buildDocumentUriUsingTree(tree, row[0]);
                try (InputStream input = getContentResolver().openInputStream(file)) {
                    if (input == null) throw new IOException("The provider could not open a file");
                    Files.copy(input, entry);
                }
                copied.add(entry.toString());
            }
        }
    }

    private String destinationKey(String workspace, String source) {
        return "write:" + workspace + "/" + source;
    }

    private Uri savedDestination(String workspace, String source) {
        String key = destinationKey(workspace, source);
        String stored = getPreferences(MODE_PRIVATE).getString(key, null);
        if (stored == null) return null;
        Uri uri = Uri.parse(stored);
        for (android.content.UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            if (permission.isWritePermission() && permission.getUri().equals(uri)) return uri;
        }
        getPreferences(MODE_PRIVATE).edit().remove(key).apply();
        return null;
    }

    private void writeDocument(String workspace, String source, Uri uri, boolean retain) {
        new Thread(() -> {
            try {
                Path file = workspaceFile(workspace, source);
                try (OutputStream output = getContentResolver().openOutputStream(uri, "wt")) {
                    if (output == null) throw new IOException("The provider could not open the destination");
                    Files.copy(file, output);
                }
                if (retain) {
                    getPreferences(MODE_PRIVATE).edit().putString(destinationKey(workspace, source), uri.toString()).commit();
                }
                main.post(() -> Toast.makeText(this, "Saved in Android Files.", Toast.LENGTH_SHORT).show());
            } catch (IOException | RuntimeException error) {
                Log.e("ArtCraftFiles", "Could not write the selected destination", error);
                if (error instanceof java.io.FileNotFoundException || error instanceof SecurityException) {
                    getPreferences(MODE_PRIVATE).edit().remove(destinationKey(workspace, source)).apply();
                }
                main.post(() -> Toast.makeText(this, "Android Files could not save the document. The completed local file is available for retry.", Toast.LENGTH_LONG).show());
            } finally {
                main.post(this::finishRequest);
            }
        }, "artcraft-files-copy").start();
    }

    private Path workspaceExport(String workspace, String id) throws IOException {
        if (!id.matches("[0-9a-f-]{1,64}")) throw new IOException("Invalid export directory");
        Path root = getFilesDir().toPath().resolve(workspace).toRealPath();
        Path directory = root.resolve("Android Exports").resolve(id);
        if (!directory.toRealPath().equals(directory) || !Files.isDirectory(directory)) {
            throw new IOException("Export directory is outside the workspace");
        }
        return directory;
    }

    private void publishFolder(Uri tree, String workspace, String id) {
        try {
            Path source = workspaceExport(workspace, id);
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree));
            Uri destination = DocumentsContract.createDocument(getContentResolver(), parent,
                    DocumentsContract.Document.MIME_TYPE_DIR, "ArtCraft Export " + id);
            if (destination == null) throw new IOException("The provider could not create the export folder");
            publishFolderContents(source, destination, 0, new int[] {0});
            main.post(() -> Toast.makeText(this, "Export folder saved in Android Files.", Toast.LENGTH_SHORT).show());
        } catch (IOException | RuntimeException error) {
            Log.e("ArtCraftFiles", "Could not write the export folder", error);
            main.post(() -> Toast.makeText(this, "Folder export failed. The complete local files are still available.", Toast.LENGTH_LONG).show());
        } finally {
            main.post(this::finishRequest);
        }
    }

    private void publishFolderContents(Path source, Uri destination, int depth, int[] count) throws IOException {
        if (depth > MAX_TREE_DEPTH) throw new IOException("Export folder nested too deeply");
        try (java.nio.file.DirectoryStream<Path> entries = Files.newDirectoryStream(source)) {
            for (Path entry : entries) {
                String name = entry.getFileName().toString();
                if (name.startsWith(".")) continue;
                if (++count[0] > MAX_TREE_ENTRIES) throw new IOException("Too many exported files");
                if (Files.isDirectory(entry, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    Uri child = DocumentsContract.createDocument(getContentResolver(), destination, DocumentsContract.Document.MIME_TYPE_DIR, name);
                    if (child == null) throw new IOException("The provider could not create a subfolder");
                    publishFolderContents(entry, child, depth + 1, count);
                } else if (Files.isRegularFile(entry, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    int dot = name.lastIndexOf('.');
                    String extension = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
                    String mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
                    Uri child = DocumentsContract.createDocument(getContentResolver(), destination,
                            mime == null ? "application/octet-stream" : mime, name);
                    if (child == null) throw new IOException("The provider could not create an output file");
                    try (OutputStream output = getContentResolver().openOutputStream(child, "wt")) {
                        if (output == null) throw new IOException("The provider could not open an output file");
                        Files.copy(entry, output);
                    }
                }
            }
        }
    }

    private void finishRequest() {
        requestId = null;
        copySource = null;
        launchIfReady();
    }

    private Path workspaceFile(String workspace, String name) throws IOException {
        Path root = getFilesDir().toPath().resolve(workspace).toRealPath();
        Path relative = java.nio.file.Paths.get(name);
        Path entry = root.resolve(relative);
        boolean local = !relative.isAbsolute() && (relative.getNameCount() == 1
                || (relative.getNameCount() == 3 && relative.getName(0).toString().equals("Android Exports")
                    && relative.getName(1).toString().matches("[0-9a-f-]{1,64}")));
        if (!local || !entry.normalize().startsWith(root) || !entry.toRealPath().equals(entry)
                || !Files.isRegularFile(entry, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Copy source is not a regular workspace file");
        }
        return entry;
    }

    private Path copyDocument(Uri uri, Path directory) throws IOException {
        String name = null;
        try (Cursor cursor = getContentResolver().query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) name = cursor.getString(0);
        }
        if (name == null || name.isEmpty() || name.startsWith(".") || name.indexOf('/') >= 0
                || name.indexOf('\\') >= 0 || name.chars().anyMatch(Character::isISOControl)) {
            throw new IOException("The provider supplied an invalid filename");
        }
        Files.createDirectories(directory);
        Path output = directory.resolve(name);
        Path temporary = Files.createTempFile(directory, "copy-", ".tmp");
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new IOException("The provider could not open the document");
            Files.copy(stream, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary, output);
        } finally {
            Files.deleteIfExists(temporary);
        }
        return output;
    }

    private void publish(String id, List<String> paths) {
        try {
            Path result = Files.createTempFile(mailbox, "reply-", ".tmp");
            try {
                Files.write(result, paths, StandardCharsets.UTF_8);
                Files.move(result, mailbox.resolve(id + ".result"), StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(result);
            }
        } catch (IOException error) {
            Log.e("ArtCraftFiles", "Could not deliver the document picker result", error);
        }
    }
}
