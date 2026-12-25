package com.kerneldroid.karchiver.text.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kerneldroid.karchiver.text.api.TextDocumentSource
import com.kerneldroid.karchiver.text.api.TextSessionStore

internal enum class PendingPasswordAction { OPEN, SAVE }

// Keep only the intent across configuration changes. Typed characters
// belong to the current dialog and are never part of the saved state.
internal data class ArchivePrompt(
    val target: TextDocumentSource.ArchiveEntry,
    val action: PendingPasswordAction,
    val closeAfter: Boolean = false,
    val incorrect: Boolean = false
)

internal data class UndoPatch(
    val offset: Int,
    val removed: String,
    val added: String,
    val selBefore: TextRange,
    val selAfter: TextRange
) {
    val costChars: Int get() = removed.length + added.length
}

class KArchiverTextViewModel : ViewModel() {
    var resolvedSource: TextDocumentSource? = null
    private var initialPassword: CharArray? = null
    var archiveSaved: Boolean = false
    var sessionLoadedInVm: Boolean = false

    internal val retainedView = RetainedEditorView()

    internal val saveOperation = TextSaveOperation(viewModelScope)
    // null = picker hidden. Otherwise remember whether a successful clean save should also exit.
    internal var saveAsCloseAfter by mutableStateOf<Boolean?>(null)
    internal var overwriteRequest by mutableStateOf<SaveAsRequest?>(null)
    internal var archivePrompt by mutableStateOf<ArchivePrompt?>(null)
    internal var showUnsavedDialog by mutableStateOf(false)

    internal val undoStack = mutableStateListOf<UndoPatch>()
    internal val redoStack = mutableStateListOf<UndoPatch>()
    internal var lastUndoEditMillis: Long = 0L

    var previewMode by mutableStateOf(false)
    var showSearchBar by mutableStateOf(false)
    var showReplaceRow by mutableStateOf(false)
    var searchQuery by mutableStateOf("")
    var replaceQuery by mutableStateOf("")
    var searchCaseSensitive by mutableStateOf(false)

    fun setInitialPassword(chars: CharArray?) {
        initialPassword?.fill('\u0000')
        initialPassword = chars
    }

    fun consumeInitialPassword(): CharArray? {
        val out = initialPassword
        initialPassword = null
        return out
    }

    override fun onCleared() {
        retainedView.session?.let(TextSessionStore::release)
        initialPassword?.fill('\u0000')
        initialPassword = null
    }
}
