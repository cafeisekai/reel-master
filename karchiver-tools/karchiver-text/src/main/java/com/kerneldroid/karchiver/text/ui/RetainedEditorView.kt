package com.kerneldroid.karchiver.text.ui

import com.kerneldroid.karchiver.text.api.TextEditorSession
import com.kerneldroid.karchiver.text.format.detectTextFormat

internal class RetainedEditorView {

    var session: TextEditorSession? = null
        private set

    var closeRequested: Boolean = false
        private set

    fun publish(session: TextEditorSession?) {
        if (closeRequested && (session == null || this.session?.hasSameEditableContent(session) != true)) {
            closeRequested = false
        }
        this.session = session
    }

    fun owns(done: TextSaveOperation.Outcome): Boolean {
        val current = session ?: return false
        return current.key == done.session.key && current.baseline == done.session.baseline
    }

    fun applyOutcome(done: TextSaveOperation.Outcome): TextEditorSession? {
        val current = session ?: return null
        if (!owns(done)) return null
        val saved = done.session
        val updated = done.result.fold(
            onSuccess = { newMode ->
                val local = done.savedAs
                current.copy(
                    key = local?.sessionKey ?: current.key,
                    source = local ?: current.source,
                    format = local?.let { detectTextFormat(it.displayName) } ?: current.format,
                    isEncryptedArchive = local == null && current.isEncryptedArchive,
                    baseline = done.baseline,
                    originalText = saved.text,
                    originalCharsetName = saved.charsetName,
                    originalLineEnding = saved.lineEnding,
                    accessMode = newMode,
                    sourceModifiedMillis = done.modifiedMillis,
                    updatedAtMillis = System.currentTimeMillis()
                )
            },
            onFailure = { current.copy(baseline = done.baseline) }
        )
        session = updated
        closeRequested = done.result.isSuccess && done.closeAfter && current.hasSameEditableContent(saved)
        return updated
    }

    fun takeCloseRequest(): TextEditorSession? {
        if (!closeRequested) return null
        closeRequested = false
        return session
    }

    private fun TextEditorSession.hasSameEditableContent(other: TextEditorSession): Boolean =
        key == other.key && text == other.text && charsetName == other.charsetName &&
            lineEnding == other.lineEnding && hasBom == other.hasBom
}
