package com.kerneldroid.karchiver.text

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kerneldroid.karchiver.text.api.*
import com.kerneldroid.karchiver.text.ui.KArchiverTextScreen
import com.kerneldroid.karchiver.text.ui.KArchiverTextViewModel
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w430dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SaveAuditUiTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val scratch = TextDocumentSource.Scratch()
    private val saved = TextDocumentSource.LocalFile("/synthetic/untitled.txt", TextAccessMode.LOCAL_WRITABLE)
    private val backend = RecordingBackend()
    private val vm = KArchiverTextViewModel()
    private var exits = 0

    @After fun clean() {
        TextSessionStore.remove(scratch.sessionKey)
        TextSessionStore.remove(saved.sessionKey)
        KArchiverTextRuntime.backend = null
    }

    private fun label(id: Int): String = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun open() {
        KArchiverTextRuntime.backend = backend
        rule.setContent { MaterialTheme { KArchiverTextScreen(scratch, vm, onExit = { exits++ }) } }
        rule.onNode(hasSetTextAction()).performTextInput("draft")
    }

    private fun confirmSave() {
        rule.onNodeWithText(label(R.string.kt_select_folder)).assertExists()
        rule.onNodeWithText(label(R.string.kt_save)).performClick()
        rule.waitUntil(5000) { rule.waitForIdle(); backend.bytes != null }
    }

    @Test fun scratchSaveFromCloseActuallyExits() {
        open()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        rule.onNodeWithText(label(R.string.kt_save)).performClick()
        confirmSave()
        backend.finish.complete(Unit)
        rule.waitForIdle()
        assertEquals("draft", backend.bytes!!.decodeToString())
        assertEquals(1, exits)
    }

    @Test fun aLateSaveAsDoesNotDropNewerKeystrokes() {
        open()
        rule.onNodeWithContentDescription(label(R.string.kt_save)).performClick()
        confirmSave()
        rule.onNode(hasSetTextAction()).performTextInput(" plus later edit")
        backend.finish.complete(Unit)
        rule.waitForIdle()
        assertEquals("draft", backend.bytes!!.decodeToString())
        val session = TextSessionStore.get(saved.sessionKey)!!
        assertEquals("draft plus later edit", session.text)
        assertTrue(session.isDirty)
        assertEquals(0, exits)
    }

    private inner class RecordingBackend : TextDocumentBackend {
        val finish = CompletableDeferred<Unit>()
        @Volatile var bytes: ByteArray? = null
        override suspend fun loadDocument(source: TextDocumentSource, passwordChars: CharArray?): Result<LoadedTextDocument> =
            error("No file read expected")
        override suspend fun saveDocument(source: TextDocumentSource, bytes: ByteArray, passwordChars: CharArray?): Result<TextAccessMode> =
            error("Scratch takes Save As")
        override suspend fun saveAsLocal(suggestedName: String, bytes: ByteArray, targetDir: String, overwrite: Boolean): Result<TextDocumentSource.LocalFile> {
            this.bytes = bytes.copyOf()
            finish.await()
            return Result.success(saved)
        }
        override suspend fun listDirectory(dirPath: String?): Result<Pair<String, List<DirectoryEntry>>> =
            Result.success("/synthetic" to emptyList())
    }
}
