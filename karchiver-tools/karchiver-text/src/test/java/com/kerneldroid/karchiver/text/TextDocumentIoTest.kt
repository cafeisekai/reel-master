package com.kerneldroid.karchiver.text

import com.kerneldroid.karchiver.text.api.*
import com.kerneldroid.karchiver.text.ui.OverwriteRequired
import com.kerneldroid.karchiver.text.ui.RetainedEditorView
import com.kerneldroid.karchiver.text.ui.SaveAsRequest
import com.kerneldroid.karchiver.text.ui.SaveConflict
import com.kerneldroid.karchiver.text.ui.TextSaveOperation
import com.kerneldroid.karchiver.text.ui.loadDecoded
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.charset.UnsupportedCharsetException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class TextDocumentIoTest {
    private val directory = "/synthetic/doc-" + System.nanoTime()
    private val file = TextDocumentSource.LocalFile("$directory/one.txt", TextAccessMode.LOCAL_WRITABLE)
    private val archive = TextDocumentSource.ArchiveEntry("$directory/a.zip", "one.md", true, true)
    private val copy = SaveAsRequest(directory, "two.json", closeAfter = true)
    private val copyKey = "local:" + File(directory, copy.fileName).canonicalPath

    private fun session(source: TextDocumentSource = file, text: String = "draft") = TextEditorSession(
        source.sessionKey, source, TextAccessMode.LOCAL_WRITABLE, TextFormat.PLAIN,
        text = text, originalText = "base", charsetName = "UTF-8", lineEnding = LineEnding.LF,
        isEncryptedArchive = source is TextDocumentSource.ArchiveEntry,
        baseline = TextSessionStore.newBaseline(source.sessionKey)
    )

    private class Backend : TextDocumentBackend {
        var writes = 0
        var stamp = 0L
        var exists = false
        var inCheckFailure = false
        var writeFailure = false
        var readFailure = false
        var readBytes = byteArrayOf(65, 66, 67)
        var bytes = byteArrayOf()
        var writeGate: CompletableDeferred<Unit>? = null
        val writing = CompletableDeferred<Unit>()

        override suspend fun loadDocument(source: TextDocumentSource, passwordChars: CharArray?): Result<LoadedTextDocument> {
            if (readFailure) throw IOException("read error")
            return Result.success(LoadedTextDocument(source, readBytes, TextAccessMode.LOCAL_WRITABLE))
        }

        override suspend fun getSourceModifiedMillis(source: TextDocumentSource) = stamp

        override suspend fun saveDocument(
            source: TextDocumentSource, bytes: ByteArray, passwordChars: CharArray?
        ): Result<TextAccessMode> {
            this.bytes = bytes.copyOf()
            writes++
            writing.complete(Unit)
            writeGate?.await()
            if (writeFailure) throw IOException("failed during write")
            stamp++
            return Result.success(
                if (source is TextDocumentSource.ArchiveEntry) TextAccessMode.ARCHIVE_EDITABLE
                else TextAccessMode.LOCAL_WRITABLE
            )
        }

        override suspend fun saveAsLocal(
            suggestedName: String, bytes: ByteArray, targetDir: String, overwrite: Boolean
        ): Result<TextDocumentSource.LocalFile> {
            val dest = TextDocumentSource.LocalFile(
                File(targetDir, suggestedName).canonicalPath, TextAccessMode.LOCAL_WRITABLE
            )
            if (exists) check(overwrite)
            return saveDocument(dest, bytes).map { dest }
        }

        override suspend fun checkLocalFileExists(dirPath: String, fileName: String): Boolean {
            if (inCheckFailure) throw IOException("check failed")
            return exists
        }

        override suspend fun listDirectory(dirPath: String?): Result<Pair<String, List<DirectoryEntry>>> =
            Result.success("" to emptyList())
    }

    private suspend fun TextSaveOperation.receipt(): TextSaveOperation.Outcome {
        val done = withTimeout(5_000) { outcome.filterNotNull().first() }
        assertSame(done, consume())
        assertNull(consume())
        assertFalse(isBusy)
        return done
    }

    @Test
    fun exportAdoptsDestinationButPreservesEditsCursorAndFormatChanges() = runBlocking {
        val initial = session(archive)
        val editor = RetainedEditorView().apply { publish(initial) }
        val backend = Backend().apply { writeGate = CompletableDeferred() }
        val op = TextSaveOperation(this)
        var archiveUpdated = false
        assertTrue(op.start(backend, initial, saveAs = copy) { archiveUpdated = true })
        withTimeout(5_000) { backend.writing.await() }
        editor.publish(initial.copy(text = "draft!", cursorStart = 6, cursorEnd = 3, lineEnding = LineEnding.CRLF))
        assertFalse(op.start(backend, initial))
        assertFalse(op.start(backend, initial, saveAs = copy))
        backend.writeGate!!.complete(Unit)
        val receipt = op.receipt()
        val saved = editor.applyOutcome(receipt)!!
        assertFalse(archiveUpdated)
        assertFalse(receipt.isArchiveSave)
        assertEquals(copyKey, saved.key)
        assertEquals(TextFormat.JSON, saved.format)
        assertFalse(saved.isEncryptedArchive)
        assertEquals("draft", saved.originalText)
        assertEquals("draft!", saved.text)
        assertEquals(LineEnding.CRLF, saved.lineEnding)
        assertEquals(LineEnding.LF, saved.originalLineEnding)
        assertEquals(6, saved.cursorStart)
        assertEquals(3, saved.cursorEnd)
        assertEquals("draft", backend.bytes.decodeToString())
        assertTrue(saved.isDirty)
        assertFalse(editor.closeRequested)
        assertTrue(TextSessionStore.isCurrent(initial))
        assertTrue(op.start(backend, saved, closeAfter = true))
        editor.applyOutcome(op.receipt())
        assertTrue(editor.closeRequested)
        assertEquals("draft!", backend.bytes.decodeToString())
    }

    @Test
    fun copyPreflightFailureKeepsOriginalAndReleasesTarget() = runBlocking {
        val backend = Backend().apply { inCheckFailure = true }
        val op = TextSaveOperation(this)
        val draft = session()
        val editor = RetainedEditorView().apply { publish(draft) }
        assertTrue(op.start(backend, draft, saveAs = copy))
        assertEquals(draft, editor.applyOutcome(op.receipt()))
        assertEquals(0, backend.writes)
        assertFalse(editor.closeRequested)
        backend.inCheckFailure = false
        assertTrue(op.start(backend, draft, saveAs = copy))
        assertEquals(copyKey, editor.applyOutcome(op.receipt())!!.key)
        assertTrue(editor.closeRequested)
    }

    @Test
    fun failedCopyNeverRetargetsSourceAndInvalidatesOnlyTheDestination() = runBlocking {
        val backend = Backend().apply { writeFailure = true }
        val op = TextSaveOperation(this)
        val draft = session()
        val oldTicket = TextSessionStore.loadTicket(copyKey)
        val editor = RetainedEditorView().apply { publish(draft) }
        assertTrue(op.start(backend, draft, saveAs = copy))
        val result = op.receipt()
        assertTrue(result.result.isFailure)
        assertEquals(draft, editor.applyOutcome(result))
        assertFalse(editor.closeRequested)
        assertTrue(TextSessionStore.isCurrent(draft))
        assertNull(TextSessionStore.completeLoad(copyKey, oldTicket))
        backend.writeFailure = false
        assertTrue(op.start(backend, draft))
        assertTrue(op.receipt().result.isSuccess)
    }

    @Test
    fun overwriteRequiresConfirmationAndRechecksTheExistingFile() = runBlocking {
        val backend = Backend().apply { exists = true; stamp = 78L }
        val op = TextSaveOperation(this)
        val draft = session()
        assertTrue(op.start(backend, draft, saveAs = copy))
        val prompt = op.receipt().result.exceptionOrNull() as OverwriteRequired
        assertEquals(0, backend.writes)
        backend.stamp++
        assertTrue(op.start(backend, draft, saveAs = prompt.request))
        assertTrue(op.receipt().result.exceptionOrNull() is SaveConflict)
        assertEquals(0, backend.writes)
        assertTrue(op.start(backend, draft, saveAs = copy))
        val second = op.receipt().result.exceptionOrNull() as OverwriteRequired
        assertTrue(op.start(backend, draft, saveAs = second.request))
        val receipt = op.receipt()
        assertTrue(receipt.result.isSuccess)
        assertTrue(receipt.closeAfter)
        assertEquals(1, backend.writes)
    }

    @Test
    fun staleViewCanSaveANewCopyButCannotReuseTheSourceOrEvictItsNewerDraft() = runBlocking {
        val backend = Backend()
        val op = TextSaveOperation(this)
        val stale = session()
        val newer = session(text = "newer")
        TextSessionStore.put(newer)
        try {
            TextSessionStore.publishIfCurrent(stale)
            TextSessionStore.release(stale)
            assertSame(newer, TextSessionStore.get(file.sessionKey))
            assertFalse(op.start(backend, stale))
            assertTrue(op.start(backend, stale, saveAs = copy.copy(fileName = file.displayName, overwrite = true)))
            assertTrue(op.receipt().result.exceptionOrNull() is SaveConflict)
            assertEquals(0, backend.writes)
            assertTrue(op.start(backend, stale, saveAs = copy))
            assertTrue(op.receipt().result.isSuccess)
            assertTrue(TextSessionStore.isCurrent(newer))
            assertEquals(1, backend.writes)
        } finally {
            TextSessionStore.remove(file.sessionKey)
        }
    }

    @Test
    fun copyNeverOverwritesAnOpenDirtyTarget() = runBlocking {
        val backend = Backend()
        val op = TextSaveOperation(this)
        val target = session(file.copy(path = copyKey.removePrefix("local:")), "other draft")
        TextSessionStore.put(target)
        try {
            assertTrue(op.start(backend, session(), saveAs = copy.copy(overwrite = true)))
            assertTrue(op.receipt().result.exceptionOrNull() is SaveConflict)
            assertEquals(0, backend.writes)
            assertSame(target, TextSessionStore.get(copyKey))
        } finally {
            TextSessionStore.remove(copyKey)
        }
    }

    @Test
    fun knownFileAndArchiveChangesOrDeletionRefuseSaveWithoutLosingTheDraft() = runBlocking {
        for (source in listOf(file, archive)) {
            val backend = Backend()
            val draft = session(source).copy(sourceModifiedMillis = 100L)
            val op = TextSaveOperation(this)
            val editor = RetainedEditorView().apply { publish(draft) }
            for (stamp in listOf(99L, 101L, 0L)) {
                backend.stamp = stamp
                assertTrue(op.start(backend, draft, closeAfter = true))
                val receipt = op.receipt()
                assertTrue(receipt.result.exceptionOrNull() is SaveConflict)
                assertEquals(draft, editor.applyOutcome(receipt))
                assertTrue(TextSessionStore.isCurrent(draft))
                assertFalse(editor.closeRequested)
                assertEquals(0, backend.writes)
            }
            backend.stamp = 100L
            assertTrue(op.start(backend, draft))
            val refresh = editor.applyOutcome(op.receipt())!!
            assertEquals(101L, refresh.sourceModifiedMillis)
            assertFalse(refresh.isDirty)
        }
    }

    @Test
    fun separateEntriesOfTheSameArchiveCannotRewriteItConcurrently() = runBlocking {
        val backend = Backend().apply { writeGate = CompletableDeferred() }
        val first = TextSaveOperation(this)
        val second = TextSaveOperation(this)
        val a = session(archive)
        val b = session(archive.copy(entryPath = "two.txt"))
        assertTrue(first.start(backend, a))
        withTimeout(5_000) { backend.writing.await() }
        assertFalse(second.start(backend, b))
        backend.writeGate!!.complete(Unit)
        assertTrue(first.receipt().result.isSuccess)
        assertTrue(second.start(backend, b))
        assertTrue(second.receipt().result.isSuccess)
    }

    @Test
    fun lossyEncodingAndBadSurrogatesNeverReachTheBackend() = runBlocking {
        val backend = Backend()
        val op = TextSaveOperation(this)
        for ((charset, text) in listOf("ISO-8859-1" to "кириллица", "Windows-1251" to "🙂", "UTF-8" to "\uD800")) {
            val draft = session(text = text).copy(charsetName = charset)
            assertTrue(op.start(backend, draft))
            assertTrue(op.receipt().result.exceptionOrNull() is CharacterCodingException)
            assertTrue(TextSessionStore.isCurrent(draft))
            assertTrue(op.start(backend, draft, saveAs = copy))
            assertTrue(op.receipt().result.exceptionOrNull() is CharacterCodingException)
            assertEquals(0, backend.writes)
        }
        assertThrows(UnsupportedCharsetException::class.java) { encodeTextWithBom("x", "not-a-codec", false) }
        assertTrue(op.start(backend, session(text = "Привет 🙂")))
        assertTrue(op.receipt().result.isSuccess)
        assertEquals("Привет 🙂", backend.bytes.decodeToString())
    }

    @Test
    fun pastedWindowsLinesAreNotDoubledAndUnicodeRoundTrips() {
        for (charset in listOf("UTF-8", "UTF-16LE", "UTF-16BE", "Windows-1251")) {
            val draft = session(text = "я\r\nБ\nв\rг").copy(
                charsetName = charset, lineEnding = LineEnding.CRLF, hasBom = true
            )
            val encoded = encodeForSave(draft)
            val skip = when (charset) {
                "UTF-8" -> 3
                "Windows-1251" -> 0
                else -> 2
            }
            assertEquals("я\r\nБ\r\nв\rг", String(encoded, skip, encoded.size - skip, java.nio.charset.Charset.forName(charset)))
            val document = LoadedTextDocument(file, encoded, draft.accessMode, charset, bomLength = skip)
            assertEquals("я\nБ\nв\rг", document.decodeText().text)
        }
    }

    @Test
    fun loadUsesALosslessFallbackAndDoesNotReplaceMalformedSequences() {
        val original = byteArrayOf(0xC0.toByte(), 0xFF.toByte(), 0x98.toByte(), 0x41)
        val document = LoadedTextDocument(file, original, TextAccessMode.LOCAL_WRITABLE)
        val decoded = document.decodeText()
        assertTrue(decoded.usedFallback)
        assertArrayEquals(original, encodeTextWithBom(decoded.text, decoded.charset, false))
        assertThrows(CharacterCodingException::class.java) { document.decodeText("UTF-8") }
        val broken = document.copy(bytes = byteArrayOf(-1, -2, 1), bomLength = 2, charsetName = "UTF-16LE")
        assertThrows(CharacterCodingException::class.java) { broken.decodeText() }
    }

    @Test
    fun loadClearsBuffersAndConvertsThrownReadErrorsToResults() = runBlocking {
        val backend = Backend()
        assertEquals("ABC", backend.loadDecoded(file, null).getOrThrow().content.text)
        assertArrayEquals(ByteArray(3), backend.readBytes)
        backend.readBytes = byteArrayOf(-1)
        assertTrue(backend.loadDecoded(file, null, "UTF-8").isFailure)
        assertArrayEquals(ByteArray(1), backend.readBytes)
        backend.readFailure = true
        assertTrue(backend.loadDecoded(file, null).exceptionOrNull() is IOException)
    }

    @Test
    fun sizeLimitCountsBomLineExpansionAndEncodingBeforeWriting() = runBlocking {
        val exact = session(text = "a".repeat(MAX_DOCUMENT_BYTES))
        assertEquals(MAX_DOCUMENT_BYTES, encodeForSave(exact).size)
        val backend = Backend()
        val op = TextSaveOperation(this)
        for (draft in listOf(
            exact.copy(hasBom = true),
            exact.copy(text = "a".repeat(MAX_DOCUMENT_BYTES - 1) + "\n", lineEnding = LineEnding.CRLF),
            exact.copy(text = "я".repeat(MAX_DOCUMENT_BYTES / 2 + 1)),
            exact.copy(text = "a".repeat(MAX_DOCUMENT_BYTES / 2), charsetName = "UTF-16BE")
        )) {
            assertTrue(op.start(backend, draft))
            assertTrue(op.receipt().result.exceptionOrNull() is DocumentTooLarge)
            assertTrue(TextSessionStore.isCurrent(draft))
        }
        assertEquals(0, backend.writes)
    }
}
