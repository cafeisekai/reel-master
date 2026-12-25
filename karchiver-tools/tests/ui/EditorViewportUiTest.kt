package com.kerneldroid.karchiver.text

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.kerneldroid.karchiver.text.api.*
import com.kerneldroid.karchiver.text.ui.KArchiverTextScreen
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35, 37], qualifiers = "w430dp-h840dp-mdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class EditorViewportUiTest {
    @get:Rule val rule = createComposeRule()
    private val source = TextDocumentSource.Scratch()
    private val height = mutableStateOf(680.dp)
    private val field get() = rule.onNode(hasSetTextAction())
    private val viewport get() = rule.onNode(hasScrollAction() and hasAnyDescendant(hasSetTextAction()))
    private fun position(): Float = viewport.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
    private fun selection(): TextRange = field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    @Before
    fun openLongDocument() {
        val text = "abcdefghij\n".repeat(320)
        TextSessionStore.put(TextEditorSession(source.sessionKey, source, TextAccessMode.LOCAL_WRITABLE,
            TextFormat.PLAIN, text, text, "UTF-8", LineEnding.LF))
        rule.setContent {
            MaterialTheme {
                Box(Modifier.height(height.value)) {
                    KArchiverTextScreen(initialSource = source, onExit = {})
                }
            }
        }
        viewport.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1000f) }
        rule.waitForIdle()
        assertTrue(position() > 950f)
    }

    @After
    fun close() = TextSessionStore.remove(source.sessionKey)

    @Test
    fun noTransientFirstTapScrollOnAnyFrame() {
        val before = position()
        rule.mainClock.autoAdvance = false
        try {
            field.performTouchInput { click(Offset(20f, centerY)) }
            repeat(16) { i ->
                rule.mainClock.advanceTimeByFrame()
                assertEquals("frame $i", before, position(), 1f)
            }
        } finally {
            rule.mainClock.autoAdvance = true
        }
        rule.waitForIdle()
        assertTrue(selection().end > 400)
    }

    @Test
    fun firstTapScrolledDownDoesNotJumpAndShrinkFollowsCaret() {
        val before = position()
        field.performTouchInput { click(Offset(20f, height * 0.85f)) }
        rule.waitForIdle()
        assertEquals(before, position(), 1f)
        assertTrue(selection().end > 400)
        rule.runOnIdle { height.value = 390.dp }
        rule.waitForIdle()
        assertTrue(position() > before + 100f)
        assertTrue(position() < before + 300f)
    }

    @Test
    fun visibleCaretStaysStillAndManualScrollRemainsAvailable() {
        val before = position()
        field.performTouchInput { click(Offset(20f, 45f)) }
        rule.waitForIdle()
        rule.runOnIdle { height.value = 390.dp }
        rule.waitForIdle()
        assertEquals(before, position(), 1f)
        viewport.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 120f) }
        rule.waitForIdle()
        assertEquals(before + 120f, position(), 1f)
    }

    @Test
    fun movingOnlyOneEndScrollsInThatDirectionAndStops() {
        field.performTouchInput { click(Offset(20f, centerY)) }
        rule.waitForIdle()
        val offset = selection().end
        val before = position()
        field.performTextInputSelection(TextRange(offset, offset + 3))
        field.performTextInputSelection(TextRange(offset, offset + 17 * 11))
        rule.waitForIdle()
        val after = position()
        assertTrue(after > before)
        rule.mainClock.advanceTimeBy(900)
        assertEquals(after, position(), 1f)
        field.performTextInputSelection(TextRange(offset - 17 * 11, offset + 17 * 11))
        rule.waitForIdle()
        assertTrue(position() < before)
    }

    // Robolectric API 35 crashes inside the emulated Android Magnifier on long press.
    // Exercise real Compose popup events on API 37; semantic movement is covered on both SDKs.
    @Config(sdk = [37])
    @Test
    fun draggingTheActualHandleAtTheBottomScrollsAndStops() {
        field.performTouchInput { longClick(Offset(35f, centerY)) }
        rule.waitForIdle()
        val handles = rule.onAllNodes(isPopup(), useUnmergedTree = true)
        val popups = handles.fetchSemanticsNodes()
        assertEquals(2, popups.size)
        val initial = position()
        val range = selection()
        val distance = field.fetchSemanticsNode().boundsInRoot.height / 2 - 12f
        handles[1].performTouchInput {
            down(center)
            moveBy(Offset(0f, 35f), 100)
            moveBy(Offset(0f, distance - 35f), 100)
            up()
        }
        rule.waitForIdle()
        assertTrue(selection().max > range.max)
        assertTrue(position() > initial)
        val finalPosition = position()
        rule.mainClock.advanceTimeBy(900)
        assertEquals(finalPosition, position(), 1f)
    }

    @Config(sdk = [37])
    @Test
    fun cancellingAStartHandleDragAtTheTopDoesNotKeepScrolling() {
        field.performTouchInput { longClick(Offset(35f, centerY)) }
        rule.waitForIdle()
        val handles = rule.onAllNodes(isPopup(), useUnmergedTree = true)
        assertEquals(2, handles.fetchSemanticsNodes().size)
        val initial = position()
        val range = selection()
        val distance = field.fetchSemanticsNode().boundsInRoot.height / 2 - 5f
        handles[0].performTouchInput {
            down(center)
            moveBy(Offset(0f, -35f), 100)
            moveBy(Offset(0f, 35f - distance), 100)
            cancel()
        }
        rule.waitForIdle()
        assertTrue(selection().min < range.min)
        assertTrue(position() < initial)
        val finalPosition = position()
        rule.mainClock.advanceTimeBy(900)
        assertEquals(finalPosition, position(), 1f)
    }
}
