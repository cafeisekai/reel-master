package com.kerneldroid.karchiver.text.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.yield

/**
 * The outer scrollable measures the field at document height. Its focus target must be the caret,
 * not that entire (usually already visible) rectangle, when the IME shrinks the viewport.
 * Syntax highlighting preserves offsets. Never mix a new selection with an old text layout.
 */
internal fun TextLayoutResult.caretFor(value: TextFieldValue): Rect? =
    if (layoutInput.text.text == value.text) getCursorRect(value.selection.end) else null

internal fun Modifier.editorCaret(bounds: () -> Rect?): Modifier =
    then(CaretElement(bounds)).focusProperties { bounds()?.let { focusRect = it } }

private data class CaretElement(val bounds: () -> Rect?) : ModifierNodeElement<CaretNode>() {
    override fun create() = CaretNode(bounds)
    override fun update(node: CaretNode) { node.bounds = bounds }
    override fun InspectorInfo.inspectableProperties() { name = "editorCaret" }
}

private class CaretNode(var bounds: () -> Rect?) : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        // Legacy BasicTextField requests focus *before* updating the selection in the same tap.
        // Let that callback finish, then read the live state. No scrolling to the old cursor and
        // no frame-count-based retries that mask the IME or override a subsequent user drag.
        yield()
        if (!isAttached || !childCoordinates.isAttached || bounds() == null) return
        bringIntoView { bounds() }
    }
}

/**
 * Popup handles are not descendants of the editor's pointer input. Follow the endpoint actually
 * moved by the field, including reversed selections. Do not guess a drag lifetime from a timer:
 * only a new movement can request another reveal.
 */
internal data class SelectionMove(val range: TextRange, val offset: Int, val forward: Boolean) {
    fun revealBounds(caret: Rect, viewportHeight: Int): Rect {
        // Ask for up to one more line in the direction of travel. A short viewport must still
        // have room for the active line, and a reversal should not pull the old edge back.
        val extra = caret.height.coerceAtMost((viewportHeight - caret.height).coerceAtLeast(0f) / 2f)
        return if (forward) caret.copy(bottom = caret.bottom + extra)
        else caret.copy(top = caret.top - extra)
    }

    companion object {
        fun between(previous: TextFieldValue, next: TextFieldValue): SelectionMove? {
            val old = previous.selection
            val now = next.selection
            if (previous.text != next.text || old.collapsed || now.collapsed || old == now) return null
            if (now.min == 0 && now.max == next.text.length) return null // Select All
            return when {
                old.start == now.start -> SelectionMove(now, now.end, now.end > old.end)
                old.end == now.end -> SelectionMove(now, now.start, now.start > old.start)
                else -> null
            }
        }
    }
}
