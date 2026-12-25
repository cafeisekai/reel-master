package com.kerneldroid.karchiver.text

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.kerneldroid.karchiver.text.ui.SelectionMove
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditorViewportTest {
    private val text = "one\ntwo\nthree\nfour\nfive"
    private val line = Rect(7f, 100f, 8f, 120f)

    private fun at(start: Int, end: Int) = TextFieldValue(text, TextRange(start, end))

    @Test
    fun eitherHandleCanMoveInEitherDirection() {
        val selected = at(4, 14)
        assertEquals(SelectionMove(TextRange(2, 14), 2, false), SelectionMove.between(selected, at(2, 14)))
        assertEquals(SelectionMove(TextRange(6, 14), 6, true), SelectionMove.between(selected, at(6, 14)))
        assertEquals(SelectionMove(TextRange(4, 19), 19, true), SelectionMove.between(selected, at(4, 19)))
        assertEquals(SelectionMove(TextRange(4, 8), 8, false), SelectionMove.between(selected, at(4, 8)))
    }

    @Test
    fun crossingAnAnchorDoesNotSwitchToTheStationaryEndpoint() {
        val selected = at(4, 14)
        assertEquals(SelectionMove(TextRange(19, 14), 19, true), SelectionMove.between(selected, at(19, 14)))
        assertEquals(SelectionMove(TextRange(19, 8), 8, false), SelectionMove.between(at(19, 14), at(19, 8)))
    }

    @Test
    fun typingCaretTapsAndBulkSelectionDoNotStartAutoscroll() {
        val selected = at(4, 14)
        assertNull(SelectionMove.between(at(4, 4), selected))
        assertNull(SelectionMove.between(selected, at(4, 4)))
        assertNull(SelectionMove.between(selected, selected))
        assertNull(SelectionMove.between(selected, at(6, 15)))
        assertNull(SelectionMove.between(at(0, 4), at(0, text.length)))
        assertNull(SelectionMove.between(selected, TextFieldValue(text + "!", TextRange(4, 15))))
    }

    @Test
    fun edgeRequestsExtendOneLineOnlyTowardsTheDrag() {
        val up = SelectionMove.between(at(4, 14), at(2, 14))!!
        val down = SelectionMove.between(at(4, 14), at(4, 19))!!
        assertEquals(Rect(7f, 80f, 8f, 120f), up.revealBounds(line, 300))
        assertEquals(Rect(7f, 100f, 8f, 140f), down.revealBounds(line, 300))
    }

    @Test
    fun veryShortViewportPrioritizesTheSelectedLine() {
        val down = SelectionMove.between(at(4, 14), at(4, 19))!!
        assertEquals(Rect(7f, 100f, 8f, 125f), down.revealBounds(line, 30))
        assertEquals(line, down.revealBounds(line, 20))
        assertEquals(line, down.revealBounds(line, 0))
    }
}
