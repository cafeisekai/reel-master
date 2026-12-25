package com.kerneldroid.karchiver.text.api

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

// KArchiverTextBackend's load limit. Never write a file the host cannot reopen.
internal const val MAX_DOCUMENT_BYTES = 2 * 1024 * 1024

internal class DocumentTooLarge : Exception()

internal fun encodeForSave(session: TextEditorSession): ByteArray {
    val normalized = session.text.replace("\r\n", "\n")
    if (normalized.length > MAX_DOCUMENT_BYTES) throw DocumentTooLarge()
    val text = if (session.lineEnding == LineEnding.CRLF) normalized.replace("\n", "\r\n") else normalized
    if (text.length > MAX_DOCUMENT_BYTES) throw DocumentTooLarge()
    val bytes = encodeTextWithBom(text, session.charsetName, session.hasBom)
    if (bytes.size > MAX_DOCUMENT_BYTES) {
        bytes.fill(0)
        throw DocumentTooLarge()
    }
    return bytes
}

internal data class DecodedText(
    val text: String,
    val charset: String,
    val hasUtf8Bom: Boolean,
    val usedFallback: Boolean
)

/**
 * The host defaults every unmarked file to UTF-8. ISO-8859-1 maps all byte
 * values one-to-one; it is a reversible fallback, not a language guess.
 * Explicitly chosen encodings and a declared BOM must never decode lossily.
 */
internal fun LoadedTextDocument.decodeText(charsetOverride: String? = null): DecodedText {
    if (bytes.size > MAX_DOCUMENT_BYTES) throw DocumentTooLarge()
    val selected = charsetOverride ?: charsetName
    val charset = Charset.forName(selected)
    val offset = bomLength.coerceIn(0, bytes.size)
    val content = try {
        charset.newDecoder().decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    } catch (e: CharacterCodingException) {
        if (charsetOverride != null || offset != 0 || charset != Charsets.UTF_8) throw e
        return DecodedText(
            String(bytes, Charsets.ISO_8859_1).replace("\r\n", "\n"),
            "ISO-8859-1", hasUtf8Bom = false, usedFallback = true
        )
    }
    return DecodedText(
        content.replace("\r\n", "\n"), selected,
        hasUtf8Bom = offset > 0 && charset == Charsets.UTF_8 && charsetName.equals(selected, ignoreCase = true),
        usedFallback = false
    )
}
