# KArchiver Text: optional Android UI regression suite

These tests run the real Compose screen and, for document lifecycle checks, the
real `KArchiverTextActivity`. Storage uses deterministic in-memory documents;
the suite does **not** require access to a user's files or a running emulator.
No test dependencies are included in the shipping module.

## Reproduce

Use a **disposable copy** of the karchiver-tools source tree, outside the main
app. The tested toolchain was JDK 21, Gradle 9.9.3, compile SDK 37.2, Android
Build Tools 36.0.0/37.0.0 and Robolectric 4.18.1. Set `ANDROID_HOME` first.
Robolectric resolves the matching Android runtimes on its first run.

From the root of that disposable copy, run these commands **once** to include
the tests and opt-in dependencies:

```sh
cp tests/ui/*.kt karchiver-text/src/test/java/com/kerneldroid/karchiver/text/
cat >> karchiver-text/build.gradle.kts <<'KOTLIN'

android.testOptions.unitTests.isIncludeAndroidResources = true
dependencies {
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
tasks.withType<Test>().configureEach {
    maxHeapSize = "512m"
    System.getProperty("robolectric.dependency.dir")?.let {
        systemProperty("robolectric.dependency.dir", it)
    }
}
KOTLIN

./gradlew --max-workers=1 :karchiver-text:testDebugUnitTest
```

For UI checks only, append `--tests '*UiTest*'`. For an offline run with a
warmed Gradle cache, pass `--offline -Drobolectric.dependency.dir=...` using a
directory containing the matching instrumented Android runtime JARs.

## What the checks mean

- **SaveAuditUiTest** verifies Back → Save on a new scratch document, and a
  second edit typed while Save As is still writing the first snapshot.
- **EditorDocumentUiTest** launches the actual activity through the host
  contract, recreates it during reads, writes and overwrite prompts, and
  checks cursor/selection retention, save receipts, stale encodings, changed
  file timestamps, unavailable metadata, unsupported characters and Unicode
  counts. It also separates actual archive prompts from local I/O failures
  and checks that an unsaved-changes prompt survives recreation.
- **EditorControlsUiTest** verifies non-overlapping 48dp touch targets at a
  320dp width, navigation and replacement beyond 2,000 hits, undo, oversize
  expansion rejection, and retry after folder listing failures.
- **EditorScaleUiTest** exercises a 14,000-line log and a 38,000-character
  unwrapped line. These are representative layouts, not a latency benchmark.
- **EditorViewportUiTest** tests first-tap stability frame by frame, a viewport
  shrink, manual scroll and selection movement on API 35 and 37. The actual
  popup-handle drag/release and drag/cancel cases run only on API 37; the
  API 35 emulated Magnifier does not implement the required surface.

The viewport shrink simulates space taken by a keyboard. Test a real IME,
different keyboards, orientations, OEM storage providers and actual archive
writes in the host separately. Selection scrolling follows **movement**;
the suite does not claim continuous scrolling while a finger is held still.
Activity recreation is not process-death recovery, and the editor does not
persist unsaved file contents to a state bundle.
