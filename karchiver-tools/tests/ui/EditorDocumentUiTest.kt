package com.kerneldroid.karchiver.text

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.kerneldroid.karchiver.text.api.*
import com.kerneldroid.karchiver.text.ui.KArchiverTextActivity
import com.kerneldroid.karchiver.text.ui.KArchiverTextViewModel
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Exercise the real activity, launch token, ViewModel and Compose screen against synthetic files. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w430dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorDocumentUiTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val local = TextDocumentSource.LocalFile("/synthetic/notes.txt", TextAccessMode.LOCAL_WRITABLE)
    private val archive = TextDocumentSource.ArchiveEntry("/synthetic/files.zip", "one.md", true, false)
    private val scratch = TextDocumentSource.Scratch()
    private val backend = Files()
    private val field get() = rule.onNode(hasSetTextAction())
    private fun title(id: Int) = context.getString(id)
    private fun text() = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
    private fun selection() = field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private fun waitFor(condition: () -> Boolean) {
        rule.waitUntil(8_000) {
            rule.waitForIdle()
            condition()
        }
    }

    private fun launch(source: TextDocumentSource): ActivityScenario<KArchiverTextActivity> {
        KArchiverTextRuntime.backend = backend
        return ActivityScenario.launch(KArchiverTextRuntime.createLaunchIntent(context, source))
    }

    private fun ActivityScenario<KArchiverTextActivity>.editor(): KArchiverTextViewModel {
        lateinit var vm: KArchiverTextViewModel
        onActivity { vm = ViewModelProvider(it)[KArchiverTextViewModel::class.java] }
        return vm
    }

    private fun clickSave() = rule.onNodeWithContentDescription(title(R.string.kt_save)).performClick()

    @After
    fun tearDown() {
        backend.gate.complete(Unit)
        backend.readGate.complete(Unit)
        for (source in listOf(local, archive, scratch)) TextSessionStore.remove(source.sessionKey)
        KArchiverTextRuntime.backend = null
    }

    @Test
    fun selectionOnlySurvivesActivityRecreation() {
        launch(local).use { activity ->
            waitFor { TextSessionStore.get(local.sessionKey) != null }
            field.performTextInputSelection(TextRange(4, 1))
            val original = selection()
            assertFalse(original.collapsed)
            activity.recreate()
            rule.waitForIdle()
            assertEquals(original, selection())
            assertEquals("before", text())
            assertEquals(1, backend.reads)
        }
    }

    @Test
    fun scratchSaveAsSurvivesRecreationWhileWritingAndRetainsSubsequentEdits() {
        launch(scratch).use { activity ->
            val vm = activity.editor()
            field.performTextInput("draft")
            clickSave()
            rule.onNodeWithText(title(R.string.kt_save)).performClick()
            waitFor { backend.writes == 1 }
            field.performTextInput("+late")
            activity.recreate()
            assertSame(vm, activity.editor())
            assertTrue(vm.saveOperation.isBusy)
            assertEquals("draft+late", text())
            backend.gate.complete(Unit)
            waitFor { !vm.saveOperation.isBusy }
            assertEquals("draft", backend.lastWrite)
            assertEquals(local, vm.resolvedSource)
            assertEquals("draft+late", text())
            assertTrue(vm.retainedView.session!!.isDirty)
            assertNull(TextSessionStore.get(scratch.sessionKey))
            activity.recreate()
            assertEquals("draft+late", text())
            clickSave()
            waitFor { !vm.saveOperation.isBusy }
            assertEquals(2, backend.writes)
            assertEquals("draft+late", backend.lastWrite)
            assertFalse(vm.retainedView.session!!.isDirty)
        }
    }

    @Test
    fun archiveSaveAfterRecreationStillNotifiesHostOnce() {
        launch(archive).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            field.performTextReplacement("edited")
            clickSave()
            waitFor { backend.writes == 1 }
            activity.recreate()
            backend.gate.complete(Unit)
            waitFor { !vm.saveOperation.isBusy }
            assertTrue(activity.editor().archiveSaved)
            assertEquals(1, backend.writes)
            assertEquals("edited", text())
            assertFalse(vm.retainedView.session!!.isDirty)
        }
    }

    @Test
    fun changedOnDiskKeepsDraftOnScreenAfterRecreation() {
        launch(local).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            field.performTextReplacement("mine")
            backend.stamp++
            backend.gate.complete(Unit)
            clickSave()
            waitFor { !vm.saveOperation.isBusy }
            assertEquals(0, backend.writes)
            activity.recreate()
            assertEquals("mine", text())
            assertTrue(vm.retainedView.session!!.isDirty)
            assertEquals(1, backend.reads)
        }
    }

    @Test
    fun thrownReadExceptionDisplaysAnErrorInsteadOfRemainingBusy() {
        backend.failRead = true
        launch(local).use {
            waitFor { rule.onAllNodesWithText("failed to read", substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(title(R.string.kt_cancel)).assertExists()
            assertEquals(0, backend.writes)
        }
    }

    @Test
    fun pickerNameAndOverwriteConfirmationSurviveTwoRecreations() {
        backend.exists = true
        launch(scratch).use { activity ->
            val vm = activity.editor()
            field.performTextInput("draft")
            clickSave()
            rule.onNode(hasSetTextAction() and hasText(scratch.displayName)).performTextReplacement("notes.txt")
            activity.recreate()
            rule.onNode(hasSetTextAction() and hasText("notes.txt")).assertExists()
            rule.onNodeWithText(title(R.string.kt_save)).performClick()
            waitFor { vm.overwriteRequest != null }
            assertEquals(0, backend.writes)
            activity.recreate()
            rule.onNodeWithText(title(R.string.kt_overwrite)).performClick()
            waitFor { backend.writes == 1 }
            backend.gate.complete(Unit)
            waitFor { !vm.saveOperation.isBusy }
            assertEquals("draft", backend.lastWrite)
            assertEquals(1, backend.writes)
            assertFalse(vm.retainedView.session!!.isDirty)
        }
    }

    @Test
    fun unrepresentableEditsAreNotWrittenOrMarkedSaved() {
        backend.content = byteArrayOf(0xE0.toByte())
        backend.gate.complete(Unit)
        launch(local).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            assertEquals("ISO-8859-1", vm.retainedView.session!!.charsetName)
            assertEquals("à", text())
            field.performTextReplacement("🙂")
            clickSave()
            waitFor { !vm.saveOperation.isBusy }
            assertTrue(vm.retainedView.session!!.isDirty)
            assertEquals(0, backend.writes)
            assertEquals("🙂", text())
        }
    }

    @Test
    fun recreationCancelsAnUnfinishedReadAndUsesTheNewActivity() {
        backend.pauseReadNumber = 1
        launch(local).use { activity ->
            val vm = activity.editor()
            waitFor { backend.reads == 1 }
            activity.recreate()
            waitFor { vm.retainedView.session != null }
            assertEquals(2, backend.reads)
            backend.readGate.complete(Unit)
            rule.waitForIdle()
            assertEquals("before", text())
            assertEquals(0, backend.writes)
        }
    }

    @Test
    fun aLateEncodingReloadCannotReplaceANewerDraft() {
        backend.pauseReadNumber = 2
        launch(local).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            rule.onNodeWithContentDescription(title(R.string.kt_tools)).performClick()
            rule.onNode(hasScrollAction() and hasAnyDescendant(hasText(title(R.string.kt_tools))))
                .performScrollToNode(hasText("UTF-16LE"))
            rule.onNodeWithText("UTF-16LE").performClick()
            waitFor { backend.reads == 2 }
            field.performTextReplacement("late edit")
            backend.readGate.complete(Unit)
            waitFor { backend.finishedReads == 2 }
            rule.waitForIdle()
            activity.recreate()
            assertEquals("late edit", text())
            assertEquals("UTF-8", vm.retainedView.session!!.charsetName)
            assertTrue(vm.retainedView.session!!.isDirty)
        }
    }

    @Test
    fun localErrorTextMustNotOpenAnArchivePrompt() {
        backend.failRead = true
        backend.readError = "failed to read /synthetic/password.txt"
        launch(local.copy(path = "/synthetic/password.txt")).use {
            waitFor {
                rule.onAllNodesWithText("failed to read", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                    rule.onAllNodesWithText(title(R.string.kt_password_title)).fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithText(title(R.string.kt_password_title)).assertDoesNotExist()
            rule.onNodeWithText("failed to read", substring = true).assertIsDisplayed()
            assertEquals(0, backend.writes)
        }
    }

    @Test
    fun localWriteFailureContainingEncryptedKeepsDraftWithoutArchivePrompt() {
        backend.writeError = "Cannot write /synthetic/encrypted notes.txt"
        backend.gate.complete(Unit)
        launch(local).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            field.performTextReplacement("new draft")
            clickSave()
            waitFor { !vm.saveOperation.isBusy }
            rule.onNodeWithText(title(R.string.kt_password_title)).assertDoesNotExist()
            assertTrue(vm.retainedView.session!!.isDirty)
            assertEquals("new draft", text())
        }
    }

    @Test
    fun realArchiveSavePromptSurvivesRecreationAndCanBeCancelled() {
        backend.writeError = "archive password required"
        backend.gate.complete(Unit)
        launch(archive).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            field.performTextReplacement("draft")
            clickSave()
            waitFor { !vm.saveOperation.isBusy }
            rule.onNodeWithText(title(R.string.kt_password_title)).assertIsDisplayed()
            activity.recreate()
            rule.onNodeWithText(title(R.string.kt_password_title)).assertIsDisplayed()
            rule.onNodeWithText(title(R.string.kt_cancel)).performClick()
            assertTrue(vm.retainedView.session!!.isDirty)
            assertFalse(vm.archiveSaved)
            assertEquals(1, backend.writes)
        }
    }

    @Test
    fun archiveExportFailureRemainsALocalSaveAsFailure() {
        backend.writeError = "Cannot write /synthetic/password.txt"
        backend.gate.complete(Unit)
        launch(archive).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            field.performTextReplacement("draft")
            activity.onActivity { vm.saveAsCloseAfter = false }
            rule.onNodeWithText(title(R.string.kt_save)).performClick()
            waitFor { backend.writes == 1 && !vm.saveOperation.isBusy }
            rule.onNodeWithText(title(R.string.kt_password_title)).assertDoesNotExist()
            assertEquals(archive, vm.resolvedSource)
            assertTrue(vm.retainedView.session!!.isDirty)
            assertEquals("draft", text())
            assertFalse(vm.archiveSaved)
        }
    }

    @Test
    fun archiveOpenPromptSurvivesRecreationWithoutRepeatingRead() {
        backend.failRead = true
        backend.readError = "archive password required"
        launch(archive).use { activity ->
            val vm = activity.editor()
            waitFor { vm.archivePrompt != null }
            rule.onNodeWithText(title(R.string.kt_password_title)).assertIsDisplayed()
            activity.recreate()
            rule.onNodeWithText(title(R.string.kt_password_title)).assertIsDisplayed()
            assertEquals(1, backend.reads)
            assertEquals(0, backend.writes)
            rule.onNodeWithText(title(R.string.kt_cancel)).performClick()
        }
    }

    @Test
    fun closeConfirmationSurvivesRecreationAndCancelKeepsDraft() {
        launch(scratch).use { activity ->
            field.performTextInput("draft")
            activity.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            rule.onNodeWithText(title(R.string.kt_unsaved_title)).assertIsDisplayed()
            activity.recreate()
            rule.onNodeWithText(title(R.string.kt_unsaved_title)).assertIsDisplayed()
            rule.onNodeWithText(title(R.string.kt_cancel)).performClick()
            assertEquals("draft", text())
            assertEquals(0, backend.writes)
        }
    }

    @Test
    fun cancelledMetadataProbeRereadsAnOtherwiseReadableDocument() {
        val key = local.sessionKey
        TextSessionStore.put(
            TextEditorSession(
                key, local, local.accessMode, TextFormat.PLAIN, "cached", "cached", "UTF-8", LineEnding.LF,
                sourceModifiedMillis = backend.stamp, baseline = TextSessionStore.newBaseline(key)
            )
        )
        backend.cancelMetadata = true
        launch(local).use { activity ->
            val vm = activity.editor()
            waitFor { vm.retainedView.session != null }
            assertEquals(1, backend.reads)
            assertEquals("before", text())
            assertFalse(vm.retainedView.session!!.isDirty)
        }
    }

    @Test
    fun documentInfoCountsASupplementaryCharacterOnce() {
        launch(scratch).use {
            field.performTextInput("\uD83D\uDC38")
            rule.onNodeWithContentDescription(title(R.string.kt_tools)).performClick()
            rule.onNodeWithText(context.getString(R.string.kt_stats_summary, 1, 1, 1)).assertIsDisplayed()
        }
    }

    private inner class Files : TextDocumentBackend {
        val gate = CompletableDeferred<Unit>()
        @Volatile var reads = 0
        @Volatile var writes = 0
        val readGate = CompletableDeferred<Unit>()
        @Volatile var finishedReads = 0
        var pauseReadNumber = -1
        var exists = false
        var content = "before".toByteArray()
        var failRead = false
        var readError = "failed to read"
        var writeError: String? = null
        var cancelMetadata = false
        var stamp = 10L
        var lastWrite = ""

        override suspend fun loadDocument(source: TextDocumentSource, passwordChars: CharArray?): Result<LoadedTextDocument> {
            reads++
            if (failRead) throw IOException(readError)
            if (reads == pauseReadNumber) readGate.await()
            finishedReads++
            val mode = if (source is TextDocumentSource.ArchiveEntry) TextAccessMode.ARCHIVE_EDITABLE
            else TextAccessMode.LOCAL_WRITABLE
            return Result.success(LoadedTextDocument(source, content.copyOf(), mode, lastModifiedMillis = stamp))
        }

        override suspend fun checkLocalFileExists(dirPath: String, fileName: String) = exists

        override suspend fun getSourceModifiedMillis(source: TextDocumentSource): Long {
            if (cancelMetadata) throw kotlinx.coroutines.CancellationException("metadata unavailable")
            return stamp
        }

        override suspend fun saveDocument(
            source: TextDocumentSource, bytes: ByteArray, passwordChars: CharArray?
        ): Result<TextAccessMode> {
            lastWrite = bytes.decodeToString()
            writes++
            gate.await()
            writeError?.let { return Result.failure(IOException(it)) }
            stamp++
            return Result.success(
                if (source is TextDocumentSource.ArchiveEntry) TextAccessMode.ARCHIVE_EDITABLE
                else TextAccessMode.LOCAL_WRITABLE
            )
        }

        override suspend fun saveAsLocal(
            suggestedName: String, bytes: ByteArray, targetDir: String, overwrite: Boolean
        ): Result<TextDocumentSource.LocalFile> = saveDocument(local, bytes).map { local }

        override suspend fun listDirectory(dirPath: String?): Result<Pair<String, List<DirectoryEntry>>> =
            Result.success("/synthetic" to emptyList())
    }
}
