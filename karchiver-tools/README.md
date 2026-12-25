# karchiver-tools

Modular Android companion tools embedded in [KArchiver](https://github.com/sysrv64/KArchiver).

## Modules

- **`karchiver-text`** (`com.kerneldroid.karchiver.text`): Offline Jetpack Compose (Material 3 Expressive) text editor and viewer with syntax highlighting, Markdown/JSON preview, BOM/encoding handling, search, undo/redo, and save-back hooks for files inside archives.

## Saving and editing

- **Save** and **Save as…** write the snapshot captured when the operation starts. Edits made during the write remain in the editor as a newer draft.
- **Save & close** closes only when that snapshot still matches the editable contents. Moving the cursor alone does not count as an edit.
- If another window has saved or reloaded the document, the older window cannot overwrite it. Use **Save as…** to keep your draft before reloading.
- Android grants access to external documents. If a provider allows reading but not writing, use **Save as…** to create a copy. Saving back into an archive also depends on the host KArchiver app and the archive format.
- The editor follows the caret when the viewport shrinks and scrolls while selection handles move. Holding a handle still at an edge does not continuously scroll.

The optional [Android UI regression suite](tests/ui/README.md) uses synthetic local documents and a simulated keyboard resize. It does not replace testing a real keyboard, storage provider, or archive.

## Building & Testing Standalone

Prerequisites: JDK 17, Android SDK (`compileSdk 37.2`, `build-tools 37.0.0`), Python 3.

```bash
# Run Python hygiene, localization parity, and DevOps config checks
python3 -m unittest discover -s tests -p "test_*.py" -v

# Run unit tests, Android Lint, and build debug/release AARs
./gradlew :karchiver-text:testDebugUnitTest :karchiver-text:lintDebug :karchiver-text:assembleDebug :karchiver-text:assembleRelease
```

## Integration with KArchiver

`KArchiver/settings.gradle.kts` includes `:karchiver-text` from `karchiver-tools/karchiver-text` (or `../karchiver-tools/karchiver-text`). Keep dependency aliases in `gradle/libs.versions.toml` aligned with `KArchiver/gradle/libs.versions.toml`.
