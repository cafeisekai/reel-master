package com.kerneldroid.karchiver.text

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kerneldroid.karchiver.text.api.*
import com.kerneldroid.karchiver.text.ui.FolderPickerItem
import com.kerneldroid.karchiver.text.ui.KArchiverFolderPickerDialog
import com.kerneldroid.karchiver.text.ui.KArchiverTextScreen
import com.kerneldroid.karchiver.text.ui.KArchiverTextViewModel
import java.io.IOException
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], qualifiers = "w320dp-h720dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorControlsUiTest {
    @get:Rule val rule = createComposeRule()
    private val source = TextDocumentSource.Scratch()
    private val vm = KArchiverTextViewModel()
    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun waitFor(condition: () -> Boolean) {
        rule.waitUntil(8_000) {
            rule.waitForIdle()
            condition()
        }
    }

    private fun waitForText(text: String) {
        waitFor { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun show(text: String, query: String, replacement: String) {
        TextSessionStore.put(
            TextEditorSession(
                source.sessionKey, source, TextAccessMode.LOCAL_WRITABLE, TextFormat.PLAIN,
                text, text, "UTF-8", LineEnding.LF
            )
        )
        vm.showSearchBar = true
        vm.showReplaceRow = true
        vm.searchQuery = query
        vm.replaceQuery = replacement
        rule.setContent { MaterialTheme { KArchiverTextScreen(source, vm, onExit = {}) } }
    }

    @After fun close() = TextSessionStore.remove(source.sessionKey)

    @Test fun narrowSearchControlsAreLabeledAndDoNotOverlap() {
        show("A a A z", "a", "new")
        waitForText("0/3")
        val ids = listOf(
            R.string.kt_case_sensitive, R.string.kt_find_prev, R.string.kt_find_next,
            R.string.kt_show_replace, R.string.kt_close_find
        )
        var lastRight = 0f
        for (id in ids) {
            val button = rule.onNodeWithContentDescription(label(id)).assertIsDisplayed()
            // Material can draw a smaller icon surface inside its touch target.
            val bounds = button.fetchSemanticsNode().touchBoundsInRoot
            assertTrue(label(id) + " " + bounds, bounds.left >= lastRight)
            assertTrue(label(id) + " " + bounds, bounds.width >= 48f && bounds.height >= 48f)
            lastRight = bounds.right
        }
        rule.onNodeWithContentDescription(label(R.string.kt_find_next)).performClick()
        waitForText("1/3")
        rule.onNodeWithContentDescription(label(R.string.kt_case_sensitive)).performClick()
        waitForText("1/1")
        assertEquals(2, vm.retainedView.session!!.cursorStart)
        assertEquals(3, vm.retainedView.session!!.cursorEnd)
    }

    @Test fun lastMatchAndReplaceAllIncludeOffsetsBeyondTheOldLimit() {
        val original = "Ab ".repeat(2_501)
        show(original, "ab", "c")
        waitForText("0/2501")
        rule.onNodeWithContentDescription(label(R.string.kt_find_prev)).performClick()
        waitForText("2501/2501")
        assertEquals(7_500, vm.retainedView.session!!.cursorStart)
        rule.onNodeWithText(label(R.string.kt_replace_all)).performClick()
        waitFor { vm.retainedView.session?.text == "c ".repeat(2_501) }
        assertTrue(vm.retainedView.session!!.isDirty)
        rule.onNodeWithContentDescription(label(R.string.kt_undo)).performClick()
        waitFor { vm.retainedView.session?.text == original }
        assertFalse(vm.retainedView.session!!.isDirty)
    }

    @Test fun expansionBeyondLimitLeavesTheDraftAndUndoStackAlone() {
        val text = "a".repeat(2_500)
        show(text, "a", "b".repeat(1_000))
        waitForText("0/2500")
        rule.onNodeWithText(label(R.string.kt_replace_all)).performClick()
        waitForText(label(R.string.kt_size_limit))
        assertEquals(text, vm.retainedView.session!!.text)
        assertFalse(vm.retainedView.session!!.isDirty)
        assertTrue(vm.undoStack.isEmpty())
    }

    @Test fun failedListingCannotBeMistakenForAnEmptyFolderAndCanRetry() {
        var attempts = 0
        var picked: String? = null
        rule.setContent {
            MaterialTheme {
                KArchiverFolderPickerDialog(
                    startPath = "/synthetic", title = "Choose", confirmLabel = "Save", cancelLabel = "Cancel",
                    emptyLabel = "No folders", upContentDescription = "Up", initialFileName = "note.txt",
                    fileNameLabel = "Name",
                    listSubfolders = {
                        if (attempts++ == 0) throw IOException("unavailable")
                        listOf(FolderPickerItem("/synthetic/sub", "sub"), FolderPickerItem("/synthetic/sub", "sub"))
                    },
                    onPick = { path, name -> picked = "$path/$name" },
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithText(label(R.string.kt_folder_failed)).assertIsDisplayed()
        rule.onNodeWithText("No folders").assertDoesNotExist()
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText(label(R.string.kt_retry)).performClick()
        rule.onNodeWithText("sub").assertIsDisplayed()
        rule.onNodeWithText("Save").assertIsEnabled().performClick()
        assertEquals("/synthetic/note.txt", picked)
        assertEquals(2, attempts)
    }
}
