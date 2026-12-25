package com.kerneldroid.karchiver.text.ui

import com.kerneldroid.karchiver.text.api.TextAccessMode
import com.kerneldroid.karchiver.text.api.TextDocumentBackend
import com.kerneldroid.karchiver.text.api.TextDocumentSource
import com.kerneldroid.karchiver.text.api.TextEditorSession
import com.kerneldroid.karchiver.text.api.TextSessionStore
import com.kerneldroid.karchiver.text.api.encodeForSave
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class SaveAsRequest(
    val directory: String,
    val fileName: String,
    val closeAfter: Boolean,
    val overwrite: Boolean = false,
    val expectedModified: Long = 0L
)

internal class OverwriteRequired(val request: SaveAsRequest) : Exception()
internal class SaveConflict : Exception()

/**
 * Own both kinds of writes in the retained ViewModel. The snapshot is immutable;
 * RetainedEditorView merges the receipt with any edits made while IO was running.
 */
internal class TextSaveOperation(private val scope: CoroutineScope) {
    class Outcome(
        val session: TextEditorSession,
        val baseline: Long,
        val result: Result<TextAccessMode>,
        val modifiedMillis: Long,
        val notice: String?,
        val closeAfter: Boolean,
        val fromPasswordPrompt: Boolean,
        val savedAs: TextDocumentSource.LocalFile?,
        val isArchiveWrite: Boolean
    ) {
        val isArchiveSave: Boolean
            get() = result.isSuccess && isArchiveWrite
    }

    private val _pending = MutableStateFlow<TextEditorSession?>(null)
    val pending: StateFlow<TextEditorSession?> = _pending.asStateFlow()

    private val _outcome = MutableStateFlow<Outcome?>(null)
    val outcome: StateFlow<Outcome?> = _outcome.asStateFlow()

    val isBusy: Boolean
        get() = synchronized(this) { _pending.value != null || _outcome.value != null }

    // Once accepted, even a save cancelled before dispatch must release the
    // claim and wipe its buffers. ATOMIC guarantees entry into that finally.
    @OptIn(DelicateCoroutinesApi::class)
    fun start(
        backend: TextDocumentBackend,
        session: TextEditorSession,
        bytes: ByteArray? = null,
        password: CharArray? = null,
        closeAfter: Boolean = false,
        fromPasswordPrompt: Boolean = false,
        saveAs: SaveAsRequest? = null,
        onArchiveSaved: () -> Unit = {}
    ): Boolean {
        var claimKey = session.key
        var claim: Long? = null
        synchronized(this) {
            if (!isBusy && saveAs == null) claim = TextSessionStore.tryBeginDocumentSave(session)
            if (isBusy || (saveAs == null && claim == null)) {
                bytes?.fill(0)
                password?.fill('\u0000')
                return false
            }
            _pending.value = session
        }
        scope.launch(start = CoroutineStart.ATOMIC) {
            withContext(NonCancellable) {
                var result: Result<TextAccessMode> = Result.failure(IllegalStateException("Save interrupted"))
                var modified = 0L
                var notice: String? = null
                var savedAs: TextDocumentSource.LocalFile? = null
                var writeStarted = false
                var payload = bytes
                try {
                    val target = if (saveAs == null) session.source else {
                        val path = withContext(Dispatchers.IO) {
                            File(saveAs.directory, saveAs.fileName.trim()).canonicalPath
                        }
                        val local = TextDocumentSource.LocalFile(path, TextAccessMode.LOCAL_WRITABLE)
                        if (local.sessionKey != session.source.sessionKey) claimKey = local.sessionKey
                        claim = TextSessionStore.tryBeginSaveAs(claimKey, session) ?: throw SaveConflict()
                        if (!saveAs.overwrite && backend.checkLocalFileExists(saveAs.directory, saveAs.fileName)) {
                            val stamp = backend.getSourceModifiedMillis(local)
                            throw OverwriteRequired(saveAs.copy(overwrite = true, expectedModified = stamp))
                        }
                        local
                    }
                    val data = bytes ?: withContext(Dispatchers.Default) { encodeForSave(session) }
                    payload = data
                    val expected = if (claimKey == session.key) session.sourceModifiedMillis
                    else saveAs?.expectedModified ?: 0L
                    // A known timestamp becoming unavailable also merits caution:
                    // the source may have been deleted or renamed since opening.
                    if (expected > 0L && backend.getSourceModifiedMillis(target) != expected) throw SaveConflict()
                    writeStarted = true
                    if (saveAs == null) {
                        result = backend.saveDocument(session.source, data, password)
                        notice = runCatching { backend.consumeLastSaveNotice() }.getOrNull()
                    } else {
                        val local = backend.saveAsLocal(saveAs.fileName, data, saveAs.directory, saveAs.overwrite)
                        savedAs = local.getOrNull()
                        result = local.map { it.accessMode }
                    }
                    if (result.isSuccess) {
                        modified = runCatching { backend.getSourceModifiedMillis(savedAs ?: target) }.getOrDefault(0L)
                    }
                } catch (e: CancellationException) {
                    result = Result.failure(e)
                    throw e
                } catch (e: Exception) {
                    result = Result.failure(e)
                } finally {
                    payload?.fill(0)
                    password?.fill('\u0000')
                    var next = session.baseline
                    claim?.let { token ->
                        if (writeStarted) {
                            // A failed backend may already have written. Invalidate the
                            // destination's previous generation, never an unrelated source.
                            val advanced = TextSessionStore.finishSave(claimKey, token)
                            if (claimKey == session.key || savedAs != null) next = advanced ?: next
                            savedAs?.takeIf { it.sessionKey != claimKey }?.let {
                                next = TextSessionStore.newBaseline(it.sessionKey)
                            }
                        } else {
                            TextSessionStore.abandonSave(claimKey, token)
                        }
                    }
                    val done = Outcome(
                        session, next, result, modified, notice,
                        saveAs?.closeAfter ?: closeAfter, fromPasswordPrompt, savedAs,
                        saveAs == null && session.source is TextDocumentSource.ArchiveEntry
                    )
                    try {
                        if (done.isArchiveSave) onArchiveSaved()
                    } finally {
                        synchronized(this@TextSaveOperation) {
                            _pending.value = null
                            _outcome.value = done
                        }
                    }
                }
            }
        }
        return true
    }

    fun consume(): Outcome? {
        val done = _outcome.value ?: return null
        return if (_outcome.compareAndSet(done, null)) done else null
    }
}
