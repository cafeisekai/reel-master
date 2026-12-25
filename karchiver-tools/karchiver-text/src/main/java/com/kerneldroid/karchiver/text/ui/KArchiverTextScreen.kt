package com.kerneldroid.karchiver.text.ui

import android.content.Context
import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kerneldroid.karchiver.text.R
import com.kerneldroid.karchiver.text.api.KArchiverTextRuntime
import com.kerneldroid.karchiver.text.api.LineEnding
import com.kerneldroid.karchiver.text.api.MAX_DOCUMENT_BYTES
import com.kerneldroid.karchiver.text.api.DocumentTooLarge
import com.kerneldroid.karchiver.text.api.TextAccessMode
import com.kerneldroid.karchiver.text.api.TextDocumentSource
import com.kerneldroid.karchiver.text.api.TextEditorSession
import com.kerneldroid.karchiver.text.api.TextFormat
import com.kerneldroid.karchiver.text.api.TextSessionStore
import com.kerneldroid.karchiver.text.format.JsonTools
import com.kerneldroid.karchiver.text.format.SyntaxHighlightVisualTransformation
import com.kerneldroid.karchiver.text.format.TextPreviewPane
import com.kerneldroid.karchiver.text.format.detectTextFormat
import com.kerneldroid.karchiver.text.theme.LocalTextAppearance
import java.nio.charset.CharacterCodingException
import java.nio.charset.IllegalCharsetNameException
import java.nio.charset.UnsupportedCharsetException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val TopCornerRadius = 32.dp
private val WideScreenThreshold = 840.dp
private val WideContentMaxWidth = 840.dp
private const val BAR_TINT_MILLIS = 600
private const val MAX_UNDO_STEPS = 200
private const val MAX_UNDO_DELTA_CHARS = 2_000_000
private const val UNDO_COALESCE_WINDOW_MS = 800L
private const val LOAD_ATTEMPTS = 20
private const val LOAD_RETRY_DELAY_MS = 250L
private const val PREFS_NAME = "karchiver_text_prefs"
private const val PREF_LINE_NUMBERS = "show_line_numbers"
private const val PREF_WORD_WRAP = "word_wrap"
private const val PREF_SYMBOL_BAR = "show_symbol_bar"
private const val PREF_MONOSPACE = "monospace"
private const val PREF_FONT_SIZE = "font_size_sp"

// Older archive backends signal a password request in an exception message.
// Never infer one from a local/URI path or from a failed "Save as" export.
private fun String.requestsArchivePassword(): Boolean =
    contains("password", ignoreCase = true) || contains("encrypted", ignoreCase = true)

private fun String.indicatesWrongPassword(): Boolean =
    contains("incorrect", ignoreCase = true) || contains("wrong", ignoreCase = true)

private fun computeUndoPatch(before: TextFieldValue, after: TextFieldValue): UndoPatch {
    val a = before.text
    val b = after.text
    val minLen = minOf(a.length, b.length)
    var prefix = 0
    while (prefix < minLen && a[prefix] == b[prefix]) {
        prefix++
    }
    var suffix = 0
    while (suffix < minLen - prefix && a[a.length - 1 - suffix] == b[b.length - 1 - suffix]) {
        suffix++
    }
    return UndoPatch(
        offset = prefix,
        removed = a.substring(prefix, a.length - suffix),
        added = b.substring(prefix, b.length - suffix),
        selBefore = before.selection,
        selAfter = after.selection
    )
}

private fun tryCoalescePatch(prev: UndoPatch, next: UndoPatch, elapsedMs: Long): UndoPatch? {
    if (elapsedMs > UNDO_COALESCE_WINDOW_MS) return null
    if (prev.removed.isEmpty() && next.removed.isEmpty() && prev.added.isNotEmpty() && next.added.length == 1) {
        val ch = next.added[0]
        if (!ch.isWhitespace() && !prev.added.last().isWhitespace() && next.offset == prev.offset + prev.added.length) {
            return prev.copy(
                added = prev.added + next.added,
                selAfter = next.selAfter
            )
        }
    }
    if (prev.added.isEmpty() && next.added.isEmpty() && prev.removed.isNotEmpty() && next.removed.length == 1) {
        val ch = next.removed[0]
        if (!ch.isWhitespace() && !prev.removed.first().isWhitespace() && next.offset + next.removed.length == prev.offset) {
            return prev.copy(
                offset = next.offset,
                removed = next.removed + prev.removed,
                selAfter = next.selAfter
            )
        }
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KArchiverTextScreen(
    initialSource: TextDocumentSource?,
    viewModel: KArchiverTextViewModel = remember { KArchiverTextViewModel() },
    onArchiveSaved: () -> Unit = {},
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val resources = LocalResources.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val appearance = LocalTextAppearance.current
    val narrowHeader = with(density) { LocalWindowInfo.current.containerSize.width.toDp() } < 448.dp
    val backend = KArchiverTextRuntime.backend
    val colors = MaterialTheme.colorScheme
    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }

    val ownedAtEntry = remember { viewModel.retainedView.session }
    var currentSession by remember {
        mutableStateOf(ownedAtEntry?.takeIf { it.key == initialSource?.sessionKey })
    }
    fun ownSession(session: TextEditorSession?) {
        viewModel.retainedView.publish(session)
        currentSession = session
    }
    var loading by remember {
        mutableStateOf(initialSource != null && currentSession == null && viewModel.archivePrompt == null)
    }
    var encodingJob by remember { mutableStateOf<Job?>(null) }
    val savePending by viewModel.saveOperation.pending.collectAsState()
    val saveOutcome by viewModel.saveOperation.outcome.collectAsState()
    var transforming by remember { mutableStateOf(false) }
    val saving = transforming || savePending != null || saveOutcome != null
    var loadError by remember { mutableStateOf<String?>(null) }

    var showToolsSheet by remember { mutableStateOf(false) }
    var showGoToLineDialog by remember { mutableStateOf(false) }

    var showLineNumbers by remember { mutableStateOf(prefs.getBoolean(PREF_LINE_NUMBERS, true)) }
    var wordWrap by remember { mutableStateOf(prefs.getBoolean(PREF_WORD_WRAP, true)) }
    var showSymbolBar by remember { mutableStateOf(prefs.getBoolean(PREF_SYMBOL_BAR, true)) }
    var monospace by remember { mutableStateOf(prefs.getBoolean(PREF_MONOSPACE, true)) }
    var fontSizeSp by remember { mutableFloatStateOf(prefs.getFloat(PREF_FONT_SIZE, 14f).coerceIn(11f, 22f)) }

    val undoStack = viewModel.undoStack
    val redoStack = viewModel.redoStack
    val editorVScroll = rememberScrollState()
    val editorHScroll = rememberScrollState()
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    var fieldValue by remember {
        val s = currentSession
        mutableStateOf(
            TextFieldValue(
                text = s?.text.orEmpty(),
                selection = TextRange(
                    (s?.cursorStart ?: 0).coerceIn(0, (s?.text?.length ?: 0)),
                    (s?.cursorEnd ?: 0).coerceIn(0, (s?.text?.length ?: 0))
                )
            )
        )
    }

    var pendingReveal by remember { mutableStateOf<Int?>(null) }
    fun scrollToOffset(offset: Int) {
        val layout = textLayoutResult
        if (layout == null || layout.layoutInput.text.text != fieldValue.text) {
            pendingReveal = offset
            return
        }
        pendingReveal = null
        val safe = offset.coerceIn(0, layout.layoutInput.text.length)
        val rect = layout.getCursorRect(safe)
        val marginPx = with(density) { 96.dp.toPx() }
        val targetY = (rect.top - marginPx).coerceAtLeast(0f).roundToInt()
        val targetX = if (!wordWrap) (rect.left - marginPx).coerceAtLeast(0f).roundToInt() else null
        scope.launch {
            if (appearance.microAnimations) editorVScroll.animateScrollTo(targetY) else editorVScroll.scrollTo(targetY)
            if (targetX != null) {
                if (appearance.microAnimations) editorHScroll.animateScrollTo(targetX) else editorHScroll.scrollTo(targetX)
            }
        }
    }

    LaunchedEffect(textLayoutResult, pendingReveal) {
        val offset = pendingReveal ?: return@LaunchedEffect
        if (offset == fieldValue.selection.min && textLayoutResult?.layoutInput?.text?.text == fieldValue.text) {
            scrollToOffset(offset)
        } else if (offset != fieldValue.selection.min) {
            pendingReveal = null
        }
    }

    fun showNotice(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun documentError(error: Throwable, charset: String? = null): String = when (error) {
        is DocumentTooLarge -> resources.getString(R.string.kt_size_limit)
        is SaveConflict -> resources.getString(R.string.kt_save_conflict)
        is CharacterCodingException, is UnsupportedCharsetException, is IllegalCharsetNameException ->
            if (charset == null) resources.getString(R.string.kt_decode_failed)
            else resources.getString(R.string.kt_encode_failed, charset)
        else -> error.message.orEmpty().ifBlank { resources.getString(R.string.kt_io_error) }
    }

    fun openSource(
        source: TextDocumentSource,
        passwordChars: CharArray? = null,
        forceReload: Boolean = false,
        fromPasswordPrompt: Boolean = false
    ) {
        if (viewModel.saveOperation.isBusy) {
            passwordChars?.fill('\u0000')
            return
        }
        if (source is TextDocumentSource.Scratch) {
            passwordChars?.fill('\u0000')
            val existing = TextSessionStore.get(source.sessionKey)
            val session = existing ?: TextEditorSession(
                key = source.sessionKey,
                source = source,
                accessMode = TextAccessMode.LOCAL_WRITABLE,
                format = detectTextFormat(source.displayName),
                text = "",
                originalText = "",
                charsetName = "UTF-8",
                lineEnding = LineEnding.LF,
                baseline = TextSessionStore.newBaseline(source.sessionKey)
            ).also { TextSessionStore.put(it) }
            ownSession(session)
            fieldValue = TextFieldValue(
                text = session.text,
                selection = TextRange(
                    session.cursorStart.coerceIn(0, session.text.length),
                    session.cursorEnd.coerceIn(0, session.text.length)
                )
            )
            loading = false
            loadError = null
            return
        }

        val b = backend
        if (b == null) {
            passwordChars?.fill('\u0000')
            loading = false
            loadError = resources.getString(R.string.kt_backend_unavailable)
            return
        }

        loading = true
        loadError = null
        scope.launch {
            try {
                val existing = TextSessionStore.get(source.sessionKey)
                if (!forceReload && existing != null) {
                    // A failed metadata probe isn't a failed document read.
                    // If freshness is uncertain, load the actual content.
                    val diskMod = if (existing.isDirty) 0L else try {
                        b.getSourceModifiedMillis(source)
                    } catch (_: Exception) {
                        currentCoroutineContext().ensureActive()
                        0L
                    }
                    val isFresh = TextSessionStore.isCurrent(existing) && (
                        existing.isDirty || (if (diskMod > 0L) diskMod == existing.sourceModifiedMillis else viewModel.sessionLoadedInVm)
                    )
                    if (isFresh) {
                        if (passwordChars != null) {
                            TextSessionStore.setPassword(existing.key, passwordChars)
                        }
                        viewModel.sessionLoadedInVm = true
                        ownSession(existing)
                        fieldValue = TextFieldValue(
                            text = existing.text,
                            selection = TextRange(
                                existing.cursorStart.coerceIn(0, existing.text.length),
                                existing.cursorEnd.coerceIn(0, existing.text.length)
                            )
                        )
                        loading = false
                        loadError = null
                        return@launch
                    }
                }

                var res: Result<DecodedDocument>
                var installed: Long? = null
                var attempts = 0
                do {
                    if (attempts > 0) delay(LOAD_RETRY_DELAY_MS)
                    val ticket = TextSessionStore.loadTicket(source.sessionKey)
                    res = b.loadDecoded(source, passwordChars)
                    if (res.isFailure) break
                    installed = TextSessionStore.completeLoad(source.sessionKey, ticket)
                    attempts++
                } while (installed == null && attempts < LOAD_ATTEMPTS)
                loading = false
                if (res.isSuccess && installed == null) {
                    loadError = resources.getString(R.string.kt_changed_loading)
                    return@launch
                }
                res.onSuccess { (doc, content) ->
                    val normalized = content.text
                    if (content.usedFallback) {
                        showNotice(resources.getString(R.string.kt_encoding_fallback, content.charset))
                    }
                    if (passwordChars != null) {
                        TextSessionStore.setPassword(source.sessionKey, passwordChars)
                    }
                    val session = TextEditorSession(
                        key = source.sessionKey,
                        source = doc.source,
                        accessMode = doc.accessMode,
                        format = detectTextFormat(doc.source.displayName),
                        text = normalized,
                        originalText = normalized,
                        charsetName = content.charset,
                        lineEnding = doc.lineEnding,
                        hasBom = content.hasUtf8Bom,
                        isEncryptedArchive = (doc.source as? TextDocumentSource.ArchiveEntry)?.isEncrypted == true ||
                            passwordChars != null,
                        sourceModifiedMillis = doc.lastModifiedMillis,
                        baseline = installed!!
                    )
                    TextSessionStore.put(session)
                    viewModel.sessionLoadedInVm = true
                    ownSession(session)
                    fieldValue = TextFieldValue(normalized)
                    undoStack.clear()
                    redoStack.clear()
                    viewModel.previewMode = false
                }.onFailure { err ->
                    val msg = err.message.orEmpty()
                    if (source is TextDocumentSource.ArchiveEntry && msg.requestsArchivePassword()) {
                        viewModel.archivePrompt = ArchivePrompt(
                            source, PendingPasswordAction.OPEN,
                            incorrect = fromPasswordPrompt || msg.indicatesWrongPassword()
                        )
                    } else {
                        loadError = documentError(err)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                loading = false
                loadError = documentError(e)
            } finally {
                passwordChars?.fill('\u0000')
            }
        }
    }

    fun finishCloseIfRequested() {
        val session = viewModel.retainedView.takeCloseRequest() ?: return
        TextSessionStore.release(session)
        ownSession(null)
        onExit()
    }

    LaunchedEffect(Unit) {
        viewModel.saveOperation.outcome.collect { pending ->
            if (pending == null) return@collect
            val done = viewModel.saveOperation.consume() ?: return@collect
            val saved = done.session
            val previous = viewModel.retainedView.session
            val updated = viewModel.retainedView.applyOutcome(done)
            val mine = updated != null
            if (updated != null) {
                if (updated.key != saved.key || viewModel.retainedView.closeRequested) {
                    previous?.let(TextSessionStore::release)
                }
                if (done.savedAs != null) {
                    viewModel.resolvedSource = done.savedAs
                    if (!updated.format.supportsPreview) viewModel.previewMode = false
                }
                if (!viewModel.retainedView.closeRequested) TextSessionStore.publishIfCurrent(updated)
                currentSession = updated
            }
            done.result.onSuccess {
                if (done.isArchiveSave) {
                    onArchiveSaved()
                }
                if (!mine) return@onSuccess
                if (viewModel.retainedView.closeRequested) finishCloseIfRequested()
                else showNotice(done.notice ?: resources.getString(R.string.kt_saved))
            }.onFailure { err ->
                if (!mine) return@onFailure
                if (err is OverwriteRequired) {
                    viewModel.overwriteRequest = err.request
                    return@onFailure
                }
                val msg = err.message.orEmpty()
                if (done.isArchiveWrite && saved.source is TextDocumentSource.ArchiveEntry &&
                    msg.requestsArchivePassword()
                ) {
                    viewModel.archivePrompt = ArchivePrompt(
                        saved.source, PendingPasswordAction.SAVE, done.closeAfter,
                        incorrect = done.fromPasswordPrompt || msg.indicatesWrongPassword()
                    )
                } else {
                    showNotice(resources.getString(R.string.kt_save_failed, documentError(err, saved.charsetName)))
                }
            }
        }
    }

    LaunchedEffect(initialSource) {
        if (initialSource == null) {
            viewModel.consumeInitialPassword()?.fill('\u0000')
            onExit()
        } else if (viewModel.retainedView.closeRequested) {
            viewModel.consumeInitialPassword()?.fill('\u0000')
            finishCloseIfRequested()
        } else if (ownedAtEntry?.key == initialSource.sessionKey ||
            viewModel.archivePrompt?.target?.sessionKey == initialSource.sessionKey
        ) {
            viewModel.consumeInitialPassword()?.fill('\u0000')
        } else {
            openSource(initialSource, viewModel.consumeInitialPassword())
        }
    }

    fun pushUndoPatch(before: TextFieldValue, after: TextFieldValue) {
        val now = System.currentTimeMillis()
        val patch = computeUndoPatch(before, after)
        val merged = if (undoStack.isNotEmpty()) {
            tryCoalescePatch(undoStack.last(), patch, now - viewModel.lastUndoEditMillis)
        } else {
            null
        }
        if (merged != null) {
            undoStack[undoStack.lastIndex] = merged
        } else {
            undoStack.add(patch)
        }
        viewModel.lastUndoEditMillis = now
        var totalChars = undoStack.sumOf { it.costChars }
        while (undoStack.size > MAX_UNDO_STEPS || (undoStack.size > 1 && totalChars > MAX_UNDO_DELTA_CHARS)) {
            val removed = undoStack.removeAt(0)
            totalChars -= removed.costChars
        }
        redoStack.clear()
    }

    fun updateSessionText(newValue: TextFieldValue, recordUndo: Boolean = true) {
        // The outgoing BasicTextField deselects when its focus node detaches,
        // even after ON_DESTROY. Never publish that synthetic change to the next screen.
        if (lifecycle.currentState == Lifecycle.State.DESTROYED) return
        val s = currentSession ?: return
        if (newValue.text == fieldValue.text) {
            fieldValue = newValue
            val range = newValue.selection
            if (range.start != s.cursorStart || range.end != s.cursorEnd) {
                ownSession(s.copy(cursorStart = range.start, cursorEnd = range.end))
                viewModel.lastUndoEditMillis = 0L
            }
            return
        }
        if (s.accessMode.isReadOnly) return
        if (newValue.text.length > MAX_DOCUMENT_BYTES && newValue.text.length > s.text.length) {
            showNotice(resources.getString(R.string.kt_size_limit))
            return
        }
        if (recordUndo) {
            pushUndoPatch(fieldValue, newValue)
        }
        fieldValue = newValue
        val updated = s.copy(
            text = newValue.text,
            cursorStart = newValue.selection.start,
            cursorEnd = newValue.selection.end,
            updatedAtMillis = System.currentTimeMillis()
        )
        TextSessionStore.publishIfCurrent(updated)
        ownSession(updated)
    }

    fun performUndo() {
        if (undoStack.isEmpty()) return
        val patch = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(patch)
        val cur = fieldValue.text
        val end = (patch.offset + patch.added.length).coerceAtMost(cur.length)
        val start = patch.offset.coerceIn(0, end)
        val nextText = cur.replaceRange(start, end, patch.removed)
        val safeSel = TextRange(
            patch.selBefore.start.coerceIn(0, nextText.length),
            patch.selBefore.end.coerceIn(0, nextText.length)
        )
        updateSessionText(TextFieldValue(nextText, safeSel), recordUndo = false)
        scrollToOffset(safeSel.start)
    }

    fun performRedo() {
        if (redoStack.isEmpty()) return
        val patch = redoStack.removeAt(redoStack.lastIndex)
        undoStack.add(patch)
        val cur = fieldValue.text
        val end = (patch.offset + patch.removed.length).coerceAtMost(cur.length)
        val start = patch.offset.coerceIn(0, end)
        val nextText = cur.replaceRange(start, end, patch.added)
        val safeSel = TextRange(
            patch.selAfter.start.coerceIn(0, nextText.length),
            patch.selAfter.end.coerceIn(0, nextText.length)
        )
        updateSessionText(TextFieldValue(nextText, safeSel), recordUndo = false)
        scrollToOffset(safeSel.start)
    }

    fun performSave(
        closeAfter: Boolean = false,
        fromPasswordPrompt: Boolean = false,
        saveAs: SaveAsRequest? = null
    ) {
        val s = currentSession ?: return
        val b = backend ?: run {
            showNotice(resources.getString(R.string.kt_backend_unavailable))
            return
        }
        if (transforming || viewModel.saveOperation.isBusy || (saveAs == null && s.accessMode.isReadOnly)) return
        encodingJob?.cancel()
        if (saveAs == null && s.source is TextDocumentSource.Scratch) {
            viewModel.saveAsCloseAfter = closeAfter
            return
        }
        // Edits typed after Save should be independently undoable.
        viewModel.lastUndoEditMillis = 0L
        val started = viewModel.saveOperation.start(
            backend = b,
            session = s,
            password = if (saveAs == null) TextSessionStore.passwordCopy(s.key) else null,
            closeAfter = closeAfter,
            fromPasswordPrompt = fromPasswordPrompt,
            saveAs = saveAs,
            onArchiveSaved = { viewModel.archiveSaved = true }
        )
        if (!started) {
            showNotice(resources.getString(R.string.kt_save_failed, resources.getString(R.string.kt_save_stale_view)))
        }
    }

    fun selectCharset(cs: String) {
        val snapshot = currentSession ?: return
        if (viewModel.saveOperation.isBusy) return
        encodingJob?.cancel()
        if (snapshot.charsetName.equals(cs, ignoreCase = true)) return
        if (snapshot.isDirty || snapshot.source is TextDocumentSource.Scratch || backend == null) {
            if (!snapshot.accessMode.isReadOnly) {
                val updated = snapshot.copy(charsetName = cs)
                TextSessionStore.publishIfCurrent(updated)
                ownSession(updated)
            }
            return
        }
        encodingJob = scope.launch {
            val pw = TextSessionStore.passwordCopy(snapshot.key)
            val result = try {
                backend.loadDecoded(snapshot.source, pw, charsetOverride = cs)
            } finally {
                pw?.fill('\u0000')
            }
            // A late reload must never overwrite edits, a later choice, or a save.
            if (currentSession !== snapshot || viewModel.saveOperation.isBusy) return@launch
            result.onSuccess { (doc, content) ->
                val baseline = TextSessionStore.completeLoad(snapshot.key, snapshot.baseline)
                if (baseline == null) {
                    showNotice(resources.getString(R.string.kt_changed_loading))
                    return@onSuccess
                }
                val updated = snapshot.copy(
                    source = doc.source, accessMode = doc.accessMode, baseline = baseline,
                    sourceModifiedMillis = doc.lastModifiedMillis,
                    text = content.text, originalText = content.text,
                    charsetName = cs, originalCharsetName = cs,
                    lineEnding = doc.lineEnding, originalLineEnding = doc.lineEnding,
                    hasBom = content.hasUtf8Bom, cursorStart = 0, cursorEnd = 0
                )
                undoStack.clear()
                redoStack.clear()
                TextSessionStore.publishIfCurrent(updated)
                ownSession(updated)
                fieldValue = TextFieldValue(content.text)
            }.onFailure { showNotice(documentError(it)) }
        }
    }

    fun handleBack() {
        if (transforming || viewModel.saveOperation.isBusy) return
        val s = currentSession
        when {
            viewModel.showSearchBar -> {
                viewModel.showSearchBar = false
                viewModel.showReplaceRow = false
            }
            viewModel.previewMode -> viewModel.previewMode = false
            s == null -> onExit()
            s.isDirty && !s.accessMode.isReadOnly -> viewModel.showUnsavedDialog = true
            else -> {
                TextSessionStore.release(s)
                ownSession(null)
                onExit()
            }
        }
    }

    BackHandler(onBack = ::handleBack)

    val session = currentSession
    // Snapshot the text, query and flags together. produceState may still hold a
    // previous result during recomposition; never expose its offsets to new text.
    val request = if (!viewModel.showSearchBar || viewModel.searchQuery.isEmpty()) null else
        SearchInput(fieldValue.text, viewModel.searchQuery, viewModel.searchCaseSensitive)
    val completedSearch by produceState<EditorSearch?>(initialValue = null, request) {
        value = request?.let { withContext(Dispatchers.Default) { EditorSearch.find(it) } }
    }
    val search = completedSearch?.takeIf { it.input == request }
    val selection = fieldValue.selection
    val currentMatchIdx = remember(search, selection) { search?.rank(selection.min, selection.max) ?: -1 }
    val markers = search?.markers.orEmpty()
    val activeMarker = if (currentMatchIdx >= 0) selection.min until selection.max else null
    val markerIndex = if (activeMarker != null) markers.indexOf(activeMarker) else -1
    val appendMarker = activeMarker != null && markerIndex < 0
    var selectFirst by remember { mutableStateOf<SearchInput?>(null) }

    fun showMatch(range: IntRange?) {
        if (range == null) return
        updateSessionText(fieldValue.copy(selection = TextRange(range.first, range.last + 1), composition = null))
        scrollToOffset(range.first)
    }

    LaunchedEffect(search, selectFirst) {
        if (search != null && search.input == selectFirst) {
            selectFirst = null
            showMatch(search.navigate(0, forward = true))
        }
    }

    fun jumpToMatch(forward: Boolean) {
        val index = search ?: return
        val from = if (forward) fieldValue.selection.max else fieldValue.selection.min - 1
        showMatch(index.navigate(from, forward))
    }

    fun transformDocument(isJson: Boolean = false, edit: suspend (String) -> TextFieldValue) {
        val snapshot = currentSession ?: return
        if (snapshot.accessMode.isReadOnly || transforming || viewModel.saveOperation.isBusy) return
        transforming = true
        scope.launch {
            try {
                val change = withContext(Dispatchers.Default) { edit(snapshot.text) }
                if (currentSession !== snapshot) return@launch
                viewModel.lastUndoEditMillis = 0L
                updateSessionText(change)
                viewModel.lastUndoEditMillis = 0L
                scrollToOffset(change.selection.min)
                if (isJson) showToolsSheet = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isJson) showToolsSheet = false
                showNotice(
                    if (isJson && e !is DocumentTooLarge) resources.getString(R.string.kt_json_invalid, documentError(e))
                    else documentError(e)
                )
            } finally {
                transforming = false
            }
        }
    }

    fun changeJson(pretty: Boolean) = transformDocument(isJson = true) { text ->
        val changed = if (pretty) JsonTools.format(text) else JsonTools.minify(text)
        TextFieldValue(changed.getOrThrow(), TextRange(0))
    }

    fun replaceText(all: Boolean) {
        val index = search ?: return
        if (index.input.text != fieldValue.text || index.input.query != viewModel.searchQuery ||
            index.input.caseSensitive != viewModel.searchCaseSensitive
        ) return
        val start = fieldValue.selection.min
        val end = fieldValue.selection.max
        if (!all && index.rank(start, end) < 0) {
            jumpToMatch(forward = true)
            return
        }
        val replacement = viewModel.replaceQuery
        transformDocument { text ->
            if (all) {
                TextFieldValue(index.replaceAll(replacement), TextRange(0))
            } else {
                if (text.length.toLong() - (end - start) + replacement.length > MAX_DOCUMENT_BYTES) {
                    throw DocumentTooLarge()
                }
                val next = text.replaceRange(start, end, replacement)
                val after = start + replacement.length
                val nextMatch = EditorSearch.find(index.input.copy(text = next)).navigate(after, forward = true)
                val range = nextMatch?.let { TextRange(it.first, it.last + 1) } ?: TextRange(after)
                TextFieldValue(next, range)
            }
        }
    }

    val bandColor by animateColorAsState(
        targetValue = if (appearance.barLifted) colors.surfaceContainer else colors.surface,
        animationSpec = if (appearance.microAnimations) tween(BAR_TINT_MILLIS) else snap(),
        label = "textBarBand"
    )

    Scaffold(
        containerColor = bandColor,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            KtDismissibleSnackbarHost(
                snackbar,
                Modifier.navigationBarsPadding().imePadding()
            )
        },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = ::handleBack) {
                        Icon(KtIcons.ArrowBack, contentDescription = stringResource(R.string.kt_back))
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = session?.source?.displayName ?: stringResource(R.string.karchiver_text_app_name),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (session != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = session.format.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.primary
                                )
                                if (session.isEncryptedArchive) {
                                    Text(
                                        text = "· ${stringResource(R.string.kt_encrypted_archive)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.tertiary
                                    )
                                }
                                if (session.accessMode == TextAccessMode.SHIZUKU_WRITABLE) {
                                    Text(
                                        text = "· ${stringResource(R.string.kt_shizuku_mode)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.secondary
                                    )
                                }
                                if (session.isDirty) {
                                    Text(
                                        text = "· ${stringResource(R.string.kt_modified_badge)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.error
                                    )
                                }
                            }
                        }
                    }

                    if (session != null) {
                        if (!viewModel.previewMode && !session.accessMode.isReadOnly && !showSymbolBar && !narrowHeader) {
                            IconButton(
                                onClick = ::performUndo,
                                enabled = undoStack.isNotEmpty()
                            ) {
                                Icon(
                                    KtIcons.Undo,
                                    contentDescription = stringResource(R.string.kt_undo)
                                )
                            }
                            IconButton(
                                onClick = ::performRedo,
                                enabled = redoStack.isNotEmpty()
                            ) {
                                Icon(
                                    KtIcons.Redo,
                                    contentDescription = stringResource(R.string.kt_redo)
                                )
                            }
                        }
                        if (session.format.supportsPreview) {
                            IconButton(onClick = { viewModel.previewMode = !viewModel.previewMode }) {
                                Icon(
                                    imageVector = if (viewModel.previewMode) KtIcons.Edit else KtIcons.Visibility,
                                    contentDescription = stringResource(
                                        if (viewModel.previewMode) R.string.kt_edit else R.string.kt_preview
                                    )
                                )
                            }
                        }
                        if (!viewModel.previewMode) {
                            IconButton(
                                onClick = {
                                    viewModel.showSearchBar = !viewModel.showSearchBar
                                    if (!viewModel.showSearchBar) viewModel.showReplaceRow = false
                                }
                            ) {
                                Icon(KtIcons.Search, contentDescription = stringResource(R.string.kt_search))
                            }
                        }
                        if (!session.accessMode.isReadOnly) {
                            FilledTonalIconButton(
                                onClick = { performSave(closeAfter = false) },
                                enabled = !saving && (session.isDirty || session.source is TextDocumentSource.Scratch)
                            ) {
                                if (saving) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(KtIcons.Save, contentDescription = stringResource(R.string.kt_save))
                                }
                            }
                        }
                        IconButton(onClick = { showToolsSheet = true }) {
                            Icon(KtIcons.MoreVert, contentDescription = stringResource(R.string.kt_tools))
                        }
                    }
                }

                AnimatedVisibility(
                    visible = session != null && viewModel.showSearchBar && !viewModel.previewMode,
                    enter = if (appearance.microAnimations) expandVertically(tween(150)) + fadeIn(tween(120)) else EnterTransition.None,
                    exit = if (appearance.microAnimations) shrinkVertically(tween(140)) + fadeOut(tween(100)) else ExitTransition.None
                ) {
                    FindReplaceBar(
                        query = viewModel.searchQuery,
                        onQueryChange = { q ->
                            viewModel.searchQuery = q
                            selectFirst = q.takeIf { it.isNotEmpty() }?.let {
                                SearchInput(fieldValue.text, it, viewModel.searchCaseSensitive)
                            }
                        },
                        replaceQuery = viewModel.replaceQuery,
                        onReplaceChange = { viewModel.replaceQuery = it },
                        caseSensitive = viewModel.searchCaseSensitive,
                        onToggleCase = {
                            viewModel.searchCaseSensitive = !viewModel.searchCaseSensitive
                            selectFirst = request?.copy(caseSensitive = viewModel.searchCaseSensitive)
                        },
                        showReplace = viewModel.showReplaceRow && session?.accessMode?.isReadOnly != true,
                        onToggleReplace = { viewModel.showReplaceRow = !viewModel.showReplaceRow },
                        matchCount = search?.count ?: 0,
                        currentMatchIndex = currentMatchIdx,
                        onFindPrev = { jumpToMatch(forward = false) },
                        onFindNext = { jumpToMatch(forward = true) },
                        onReplaceOne = { replaceText(all = false) },
                        onReplaceAll = { replaceText(all = true) },
                        onClose = {
                            viewModel.showSearchBar = false
                            viewModel.showReplaceRow = false
                        },
                        readOnly = session?.accessMode?.isReadOnly == true
                    )
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            val maxContentWidth: Dp =
                if (maxWidth >= WideScreenThreshold) WideContentMaxWidth else Dp.Unspecified
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(max = maxContentWidth)
                        .fillMaxSize(),
                    shape = RoundedCornerShape(topStart = TopCornerRadius, topEnd = TopCornerRadius),
                    color = colors.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        if (session != null && session.accessMode.isReadOnly) {
                            val badgeText = when (session.accessMode) {
                                TextAccessMode.ROOT_READ_ONLY -> stringResource(R.string.kt_read_only_root)
                                TextAccessMode.ARCHIVE_READ_ONLY -> stringResource(R.string.kt_read_only_archive)
                                else -> stringResource(R.string.kt_read_only_saf)
                            }
                            Surface(
                                color = colors.secondaryContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = KtIcons.Shield,
                                        contentDescription = null,
                                        tint = colors.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.onSecondaryContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { viewModel.saveAsCloseAfter = false },
                                        enabled = !saving,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text(stringResource(R.string.kt_save_as))
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when {
                                loading -> {
                                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                                }
                                loadError != null && session == null -> {
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.kt_load_failed, loadError.orEmpty()),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = colors.error
                                        )
                                        FilledTonalButton(onClick = onExit) {
                                            Text(stringResource(R.string.kt_cancel))
                                        }
                                    }
                                }
                                session == null -> {
                                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                                }
                                viewModel.previewMode -> {
                                    TextPreviewPane(
                                        text = fieldValue.text,
                                        format = session.format,
                                        modifier = Modifier.fillMaxSize(),
                                        onFormatJson = if (session.format == TextFormat.JSON && !session.accessMode.isReadOnly) {
                                            { changeJson(pretty = true) }
                                        } else null,
                                        onMinifyJson = if (session.format == TextFormat.JSON && !session.accessMode.isReadOnly) {
                                            { changeJson(pretty = false) }
                                        } else null
                                    )
                                }
                                else -> {
                                    EditorCanvas(
                                        value = fieldValue,
                                        onValueChange = { updateSessionText(it) },
                                        format = session.format,
                                        readOnly = session.accessMode.isReadOnly,
                                        showLineNumbers = showLineNumbers,
                                        wordWrap = wordWrap,
                                        monospace = monospace,
                                        fontSizeSp = fontSizeSp,
                                        searchQuery = if (viewModel.showSearchBar) viewModel.searchQuery else "",
                                        searchCaseSensitive = viewModel.searchCaseSensitive,
                                        searchMatches = if (appendMarker) markers + listOfNotNull(activeMarker) else markers,
                                        currentMatchIndex = if (appendMarker) markers.size else markerIndex,
                                        vScroll = editorVScroll,
                                        hScroll = editorHScroll,
                                        textLayoutResult = textLayoutResult,
                                        caretBounds = { textLayoutResult?.caretFor(fieldValue) },
                                        onTextLayout = { textLayoutResult = it }
                                    )
                                }
                            }
                        }

                        if (session != null && !viewModel.previewMode && !session.accessMode.isReadOnly && showSymbolBar) {
                            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.35f))
                            Surface(
                                color = colors.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = ::performUndo,
                                        enabled = undoStack.isNotEmpty()
                                    ) {
                                        Icon(
                                            KtIcons.Undo,
                                            contentDescription = stringResource(R.string.kt_undo),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = ::performRedo,
                                        enabled = redoStack.isNotEmpty()
                                    ) {
                                        Icon(
                                            KtIcons.Redo,
                                            contentDescription = stringResource(R.string.kt_redo),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    val symbols = remember(session.format) {
                                        when (session.format) {
                                            TextFormat.MARKDOWN -> listOf("#", "*", "`", "-", ">", "[", "]", "(", ")")
                                            TextFormat.LATEX -> listOf("\\", "{", "}", "$", "%", "_", "^", "[", "]")
                                            TextFormat.JSON -> listOf("{", "}", "[", "]", "\"", ":", ",")
                                            else -> listOf("  ", "{", "}", "(", ")", "[", "]", "\"", "=", ";")
                                        }
                                    }
                                    for (sym in symbols) {
                                        TextButton(
                                            onClick = {
                                                val start = fieldValue.selection.min
                                                val end = fieldValue.selection.max
                                                val next = fieldValue.text.replaceRange(start, end, sym)
                                                updateSessionText(
                                                    TextFieldValue(next, TextRange(start + sym.length))
                                                )
                                            },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Text(
                                                text = if (sym == "  ") "Tab" else sym,
                                                fontFamily = FontFamily.Monospace,
                                                style = MaterialTheme.typography.labelLarge
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val pendingPw = viewModel.archivePrompt
    if (pendingPw != null) {
        val (target, action) = pendingPw
        val passwordState = remember(pendingPw) { TextFieldState() }
        val passwordError = if (pendingPw.incorrect) stringResource(R.string.kt_password_incorrect) else null
        fun dismissPrompt() {
            viewModel.archivePrompt = null
            passwordState.edit { replace(0, length, "") }
            if (session == null) onExit()
        }
        AlertDialog(
            onDismissRequest = ::dismissPrompt,
            icon = { Icon(KtIcons.Lock, contentDescription = null) },
            title = { Text(stringResource(R.string.kt_password_title)) },
            text = {
                OutlinedSecureTextField(
                    state = passwordState,
                    label = { Text(stringResource(R.string.kt_password_hint)) },
                    isError = passwordError != null,
                    supportingText = passwordError?.let { err -> { Text(err) } },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        val seq = passwordState.text
                        val chars = CharArray(seq.length) { i -> seq[i] }
                        passwordState.edit { replace(0, length, "") }
                        viewModel.archivePrompt = null
                        when (action) {
                            PendingPasswordAction.OPEN -> openSource(target, chars, forceReload = true, fromPasswordPrompt = true)
                            PendingPasswordAction.SAVE -> {
                                TextSessionStore.setPassword(target.sessionKey, chars)
                                chars.fill('\u0000')
                                performSave(closeAfter = pendingPw.closeAfter, fromPasswordPrompt = true)
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.kt_unlock))
                }
            },
            dismissButton = {
                TextButton(onClick = ::dismissPrompt) {
                    Text(stringResource(R.string.kt_cancel))
                }
            }
        )
    }

    if (viewModel.showUnsavedDialog && session != null) {
        AlertDialog(
            onDismissRequest = { viewModel.showUnsavedDialog = false },
            title = { Text(stringResource(R.string.kt_unsaved_title)) },
            text = { Text(stringResource(R.string.kt_unsaved_message)) },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        viewModel.showUnsavedDialog = false
                        performSave(closeAfter = true)
                    }
                ) {
                    Text(stringResource(R.string.kt_save))
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            viewModel.showUnsavedDialog = false
                            TextSessionStore.release(session)
                            ownSession(null)
                            onExit()
                        }
                    ) {
                        Text(stringResource(R.string.kt_discard))
                    }
                    TextButton(
                        onClick = { viewModel.showUnsavedDialog = false }
                    ) {
                        Text(stringResource(R.string.kt_cancel))
                    }
                }
            }
        )
    }

    if (showToolsSheet && session != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val linesCount = remember(fieldValue.text) { fieldValue.text.count { it == '\n' } + 1 }
        // Count Unicode code points, not UTF-16 storage units (e.g. one emoji ≠ two).
        val charsCount = remember(fieldValue.text) { fieldValue.text.codePointCount(0, fieldValue.text.length) }
        val wordsCount = remember(fieldValue.text) {
            var count = 0
            var inWord = false
            for (ch in fieldValue.text) {
                if (ch.isWhitespace()) {
                    inWord = false
                } else if (!inWord) {
                    inWord = true
                    count++
                }
            }
            count
        }
        ModalBottomSheet(
            onDismissRequest = { showToolsSheet = false },
            sheetState = sheetState,
            containerColor = colors.surfaceContainerLow,
            modifier = Modifier
                .statusBarsPadding()
                .padding(top = 48.dp)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(stringResource(R.string.kt_tools), style = MaterialTheme.typography.titleLarge)
                }
                item {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = colors.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(stringResource(R.string.kt_stats), style = MaterialTheme.typography.labelLarge, color = colors.primary)
                            Text(
                                text = stringResource(R.string.kt_stats_summary, linesCount, wordsCount, charsCount),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                if (narrowHeader && !showSymbolBar && !session.accessMode.isReadOnly) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = ::performUndo, enabled = undoStack.isNotEmpty(), modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.kt_undo))
                            }
                            OutlinedButton(onClick = ::performRedo, enabled = redoStack.isNotEmpty(), modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.kt_redo))
                            }
                        }
                    }
                }

                if (session.format == TextFormat.JSON && !session.accessMode.isReadOnly) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { changeJson(pretty = true) },
                                enabled = !saving,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.kt_json_format))
                            }
                            OutlinedButton(
                                onClick = { changeJson(pretty = false) },
                                enabled = !saving,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(stringResource(R.string.kt_json_minify))
                            }
                        }
                    }
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(TextFormat.entries) { fmt ->
                            FilterChip(
                                selected = session.format == fmt,
                                onClick = {
                                    val updated = session.copy(format = fmt)
                                    TextSessionStore.publishIfCurrent(updated)
                                    ownSession(updated)
                                    if (!fmt.supportsPreview && viewModel.previewMode) {
                                        viewModel.previewMode = false
                                    }
                                },
                                label = { Text(fmt.label) }
                            )
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    sheetState.hide()
                                    showToolsSheet = false
                                    showGoToLineDialog = true
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.kt_go_to_line))
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    sheetState.hide()
                                    showToolsSheet = false
                                    if (!viewModel.saveOperation.isBusy) viewModel.saveAsCloseAfter = false
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.kt_save_as))
                        }
                    }
                }

                item {
                    ToolSwitchRow(stringResource(R.string.kt_line_numbers), showLineNumbers) {
                        showLineNumbers = it
                        prefs.edit { putBoolean(PREF_LINE_NUMBERS, it) }
                    }
                }
                item {
                    ToolSwitchRow(stringResource(R.string.kt_word_wrap), wordWrap) {
                        wordWrap = it
                        prefs.edit { putBoolean(PREF_WORD_WRAP, it) }
                    }
                }
                item {
                    ToolSwitchRow(stringResource(R.string.kt_symbol_bar), showSymbolBar) {
                        showSymbolBar = it
                        prefs.edit { putBoolean(PREF_SYMBOL_BAR, it) }
                    }
                }
                item {
                    ToolSwitchRow(stringResource(R.string.kt_monospace), monospace) {
                        monospace = it
                        prefs.edit { putBoolean(PREF_MONOSPACE, it) }
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${stringResource(R.string.kt_font_size)}: ${fontSizeSp.roundToInt()}sp", style = MaterialTheme.typography.labelLarge)
                        Slider(
                            value = fontSizeSp,
                            onValueChange = {
                                fontSizeSp = it
                                prefs.edit { putFloat(PREF_FONT_SIZE, it) }
                            },
                            valueRange = 11f..22f,
                            steps = 10
                        )
                    }
                }

                item {
                    Text(stringResource(R.string.kt_encoding), style = MaterialTheme.typography.labelLarge)
                    Text(
                        stringResource(
                            if (session.isDirty || session.source is TextDocumentSource.Scratch) R.string.kt_encoding_save
                            else R.string.kt_encoding_open
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listOf("UTF-8", "UTF-16LE", "UTF-16BE", "Windows-1251", "ISO-8859-1")) { cs ->
                            FilterChip(
                                selected = session.charsetName.equals(cs, ignoreCase = true),
                                enabled = !saving,
                                onClick = { selectCharset(cs) },
                                label = { Text(cs) }
                            )
                        }
                    }
                }

                item {
                    Text(stringResource(R.string.kt_line_endings), style = MaterialTheme.typography.labelLarge)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LineEnding.entries.forEach { le ->
                            FilterChip(
                                selected = session.lineEnding == le,
                                enabled = !session.accessMode.isReadOnly,
                                onClick = {
                                    if (!session.accessMode.isReadOnly) {
                                        val updated = session.copy(lineEnding = le)
                                        TextSessionStore.publishIfCurrent(updated)
                                        ownSession(updated)
                                    }
                                },
                                label = { Text(le.label) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showGoToLineDialog) {
        val totalLines = remember(fieldValue.text) { fieldValue.text.count { it == '\n' } + 1 }
        var lineInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showGoToLineDialog = false },
            title = { Text(stringResource(R.string.kt_go_to_line)) },
            text = {
                OutlinedTextField(
                    value = lineInput,
                    onValueChange = { lineInput = it.filter { ch -> ch.isDigit() } },
                    label = { Text(stringResource(R.string.kt_line_number_hint, totalLines)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        val target = (lineInput.toIntOrNull() ?: 1).coerceIn(1, totalLines)
                        var offset = 0
                        var curLine = 1
                        val text = fieldValue.text
                        while (curLine < target && offset < text.length) {
                            if (text[offset] == '\n') curLine++
                            offset++
                        }
                        updateSessionText(fieldValue.copy(selection = TextRange(offset)))
                        scrollToOffset(offset)
                        showGoToLineDialog = false
                    }
                ) {
                    Text(stringResource(R.string.kt_go))
                }
            },
            dismissButton = {
                TextButton(onClick = { showGoToLineDialog = false }) {
                    Text(stringResource(R.string.kt_cancel))
                }
            }
        )
    }

    val saveAsCloseAfter = viewModel.saveAsCloseAfter
    if (saveAsCloseAfter != null && backend != null && session != null) {
        val startDir = remember(session.source) {
            (session.source as? TextDocumentSource.LocalFile)?.path
                ?.takeIf { !session.accessMode.isReadOnly }
                ?.substringBeforeLast('/', "")?.takeIf { it.isNotEmpty() }
                ?: Environment.getExternalStorageDirectory().absolutePath
        }
        KArchiverFolderPickerDialog(
            startPath = startDir,
            title = stringResource(R.string.kt_select_folder),
            confirmLabel = stringResource(R.string.kt_save),
            cancelLabel = stringResource(R.string.kt_cancel),
            emptyLabel = stringResource(R.string.kt_empty_dir),
            upContentDescription = stringResource(R.string.kt_parent_folder),
            initialFileName = session.source.displayName,
            fileNameLabel = stringResource(R.string.kt_file_name),
            listSubfolders = { path ->
                backend.listDirectory(path).getOrThrow().second
                    .filter { it.isDirectory && it.path != path }
                    .map { FolderPickerItem(it.path, it.name) }
            },
            onDismiss = { viewModel.saveAsCloseAfter = null },
            onPick = { dirPath, fileName ->
                viewModel.saveAsCloseAfter = null
                performSave(saveAs = SaveAsRequest(dirPath, fileName, saveAsCloseAfter))
            }
        )
    }

    val overwriteTarget = viewModel.overwriteRequest
    if (overwriteTarget != null) {
        AlertDialog(
            onDismissRequest = { viewModel.overwriteRequest = null },
            title = { Text(stringResource(R.string.kt_overwrite_title)) },
            text = { Text(stringResource(R.string.kt_overwrite_message, overwriteTarget.fileName)) },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        viewModel.overwriteRequest = null
                        performSave(saveAs = overwriteTarget)
                    }
                ) {
                    Text(stringResource(R.string.kt_overwrite))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.overwriteRequest = null }) {
                    Text(stringResource(R.string.kt_cancel))
                }
            }
        )
    }
}

@Composable
private fun EditorCanvas(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    format: TextFormat,
    readOnly: Boolean,
    showLineNumbers: Boolean,
    wordWrap: Boolean,
    monospace: Boolean,
    fontSizeSp: Float,
    searchQuery: String,
    searchCaseSensitive: Boolean,
    searchMatches: List<IntRange>,
    currentMatchIndex: Int,
    vScroll: ScrollState,
    hScroll: ScrollState,
    textLayoutResult: TextLayoutResult?,
    caretBounds: () -> Rect?,
    onTextLayout: (TextLayoutResult) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val visual = remember(format, colors, searchQuery, searchCaseSensitive) {
        SyntaxHighlightVisualTransformation(format, colors, searchQuery, searchCaseSensitive)
    }
    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        fontFamily = if (monospace) FontFamily.Monospace else FontFamily.SansSerif,
        fontSize = fontSizeSp.sp,
        lineHeight = (fontSizeSp * 1.45f).sp,
        color = colors.onSurface
    )

    val selectionRequester = remember { BringIntoViewRequester() }
    var movement by remember { mutableStateOf<SelectionMove?>(null) }
    LaunchedEffect(movement, value.selection, value.text) {
        val move = movement ?: return@LaunchedEffect
        val layout = textLayoutResult
        if (move.range != value.selection || layout == null || layout.layoutInput.text.text != value.text) {
            movement = null // Do not replay a previous drag when search or undo changes the selection.
            return@LaunchedEffect
        }
        selectionRequester.bringIntoView(
            move.revealBounds(layout.getCursorRect(move.offset), vScroll.viewportSize)
        )
    }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val minFieldHeight = (maxHeight - 24.dp).coerceAtLeast(120.dp)
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .verticalScroll(vScroll)
                .padding(vertical = 12.dp)
        ) {
            if (showLineNumbers) {
                val gutterText = remember(value.text, textLayoutResult, wordWrap) {
                    buildGutterText(value.text, if (wordWrap) textLayoutResult else null)
                }
                Text(
                    text = gutterText,
                    style = textStyle.copy(
                        fontFamily = FontFamily.Monospace,
                        color = colors.onSurfaceVariant.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .widthIn(min = 38.dp)
                        .padding(start = 10.dp, end = 8.dp)
                )
            }
            val fieldModifier = Modifier
                .weight(1f)
                .heightIn(min = minFieldHeight)
                .padding(start = 10.dp, end = 14.dp)
                .let { if (wordWrap) it else it.horizontalScroll(hScroll) }
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    movement = SelectionMove.between(value, next)
                    onValueChange(next)
                },
                readOnly = readOnly,
                textStyle = textStyle,
                cursorBrush = SolidColor(colors.primary),
                visualTransformation = visual,
                onTextLayout = onTextLayout,
                modifier = fieldModifier
                    .bringIntoViewRequester(selectionRequester)
                    .editorCaret(caretBounds)
            )
        }
        KtSmartEditorScrollbar(
            scrollState = vScroll,
            text = value.text,
            textLayoutResult = textLayoutResult,
            searchMatches = searchMatches,
            currentMatchIndex = currentMatchIndex,
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun buildGutterText(text: String, layout: TextLayoutResult?): String {
    if (layout == null || layout.layoutInput.text.text != text) {
        val lineCount = text.count { it == '\n' } + 1
        return (1..lineCount).joinToString("\n")
    }
    val sb = StringBuilder()
    var lineNum = 1
    var pos = 0
    val len = text.length
    val totalVisualLines = layout.lineCount
    while (true) {
        val nextNl = text.indexOf('\n', pos)
        val lineEnd = if (nextNl >= 0) nextNl else len
        val startVisual = layout.getLineForOffset(pos.coerceIn(0, len))
        val endVisual = if (nextNl >= 0 && lineEnd + 1 <= len) {
            (layout.getLineForOffset(lineEnd + 1) - 1).coerceAtLeast(startVisual)
        } else {
            (totalVisualLines - 1).coerceAtLeast(startVisual)
        }
        if (lineNum > 1) sb.append('\n')
        sb.append(lineNum)
        val extraVisual = (endVisual - startVisual).coerceAtLeast(0)
        repeat(extraVisual) { sb.append('\n') }
        if (nextNl < 0) break
        lineNum++
        pos = nextNl + 1
    }
    return sb.toString()
}

@Composable
private fun FindReplaceBar(
    query: String,
    onQueryChange: (String) -> Unit,
    replaceQuery: String,
    onReplaceChange: (String) -> Unit,
    caseSensitive: Boolean,
    onToggleCase: () -> Unit,
    showReplace: Boolean,
    onToggleReplace: () -> Unit,
    matchCount: Int,
    currentMatchIndex: Int,
    onFindPrev: () -> Unit,
    onFindNext: () -> Unit,
    onReplaceOne: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
    readOnly: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val animated = LocalTextAppearance.current.microAnimations
    val findHint = stringResource(R.string.kt_find_hint)
    val caseHint = stringResource(R.string.kt_case_sensitive)
    val replaceHint = stringResource(R.string.kt_show_replace)
    val controls: @Composable () -> Unit = {
        IconToggleButton(
            checked = caseSensitive,
            onCheckedChange = { onToggleCase() },
            modifier = Modifier.semantics { contentDescription = caseHint }
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (caseSensitive) colors.secondaryContainer else colors.surface.copy(alpha = 0f)
            ) {
                Text(
                    text = "Aa",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (caseSensitive) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
        IconButton(onClick = onFindPrev, enabled = matchCount > 0) {
            Icon(KtIcons.KeyboardArrowUp, contentDescription = stringResource(R.string.kt_find_prev))
        }
        IconButton(onClick = onFindNext, enabled = matchCount > 0) {
            Icon(KtIcons.KeyboardArrowDown, contentDescription = stringResource(R.string.kt_find_next))
        }
        if (!readOnly) {
            IconToggleButton(
                checked = showReplace,
                onCheckedChange = { onToggleReplace() },
                modifier = Modifier.semantics { contentDescription = replaceHint }
            ) {
                Icon(KtIcons.FindReplace, contentDescription = null, tint = if (showReplace) colors.primary else colors.onSurfaceVariant)
            }
        }
        IconButton(onClick = onClose) {
            Icon(KtIcons.Close, contentDescription = stringResource(R.string.kt_close_find))
        }
    }
    val counter = if (query.isEmpty()) null else "${currentMatchIndex + 1}/$matchCount"
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth < 460.dp) {
                Column {
                    SearchTextField(query, onQueryChange, findHint, counter, onFindNext, Modifier.fillMaxWidth())
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) { controls() }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SearchTextField(query, onQueryChange, findHint, counter, onFindNext, Modifier.weight(1f))
                    controls()
                }
            }
        }
        AnimatedVisibility(
            visible = showReplace && !readOnly,
            enter = if (animated) expandVertically(tween(150)) + fadeIn(tween(120)) else EnterTransition.None,
            exit = if (animated) shrinkVertically(tween(140)) + fadeOut(tween(100)) else ExitTransition.None
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SearchTextField(
                    replaceQuery, onReplaceChange, stringResource(R.string.kt_replace_hint),
                    null, onReplaceOne, Modifier.weight(1f)
                )
                TextButton(
                    onClick = onReplaceOne,
                    enabled = matchCount > 0,
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) { Text(stringResource(R.string.kt_replace)) }
                TextButton(
                    onClick = onReplaceAll,
                    enabled = matchCount > 0,
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) { Text(stringResource(R.string.kt_replace_all)) }
            }
        }
    }
}

@Composable
private fun SearchTextField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    counter: String?,
    onSubmit: () -> Unit,
    modifier: Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerHigh,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                modifier = Modifier.weight(1f).semantics { contentDescription = hint },
                decorationBox = { inner ->
                    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                hint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        inner()
                    }
                }
            )
            if (counter != null) {
                Text(
                    counter,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (counter == "0/0") colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ToolSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
