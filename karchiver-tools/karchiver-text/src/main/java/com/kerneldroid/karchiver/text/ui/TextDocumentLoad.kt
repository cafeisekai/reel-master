package com.kerneldroid.karchiver.text.ui

import com.kerneldroid.karchiver.text.api.DecodedText
import com.kerneldroid.karchiver.text.api.LoadedTextDocument
import com.kerneldroid.karchiver.text.api.TextDocumentBackend
import com.kerneldroid.karchiver.text.api.TextDocumentSource
import com.kerneldroid.karchiver.text.api.decodeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class DecodedDocument(val metadata: LoadedTextDocument, val content: DecodedText)

/** A backend is allowed to throw or return Result.failure. Never publish a cancelled read. */
internal suspend fun TextDocumentBackend.loadDecoded(
    source: TextDocumentSource,
    password: CharArray?,
    charsetOverride: String? = null
): Result<DecodedDocument> {
    return try {
        val doc = loadDocument(source, password).getOrThrow()
        try {
            currentCoroutineContext().ensureActive()
            val content = withContext(Dispatchers.Default) { doc.decodeText(charsetOverride) }
            Result.success(DecodedDocument(doc.copy(bytes = byteArrayOf()), content))
        } finally {
            doc.bytes.fill(0)
        }
    } catch (e: Exception) {
        // Propagate cancellation of this screen. A backend that cancelled only
        // its own read should produce an error instead of an endless spinner.
        currentCoroutineContext().ensureActive()
        Result.failure(e)
    }
}
