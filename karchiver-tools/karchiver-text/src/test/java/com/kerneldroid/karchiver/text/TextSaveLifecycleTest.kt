package com.kerneldroid.karchiver.text

import com.kerneldroid.karchiver.text.api.DirectoryEntry
import com.kerneldroid.karchiver.text.api.LineEnding
import com.kerneldroid.karchiver.text.api.LoadedTextDocument
import com.kerneldroid.karchiver.text.api.TextAccessMode
import com.kerneldroid.karchiver.text.api.TextDocumentBackend
import com.kerneldroid.karchiver.text.api.TextDocumentSource
import com.kerneldroid.karchiver.text.api.TextEditorSession
import com.kerneldroid.karchiver.text.api.TextFormat
import com.kerneldroid.karchiver.text.api.TextSessionStore
import com.kerneldroid.karchiver.text.ui.RetainedEditorView
import com.kerneldroid.karchiver.text.ui.TextSaveOperation
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSaveLifecycleTest {

    private class SyntheticBackend(initial: String) : TextDocumentBackend {
        @Volatile var bytes: ByteArray = initial.toByteArray()
        val saveStarted = CompletableDeferred<Unit>()
        @Volatile var gate: CompletableDeferred<Unit>? = null
        @Volatile var writeThenFail: Throwable? = null
        @Volatile var refuseWithPassword = false
        val saves = AtomicInteger()

        override suspend fun loadDocument(source: TextDocumentSource, passwordChars: CharArray?): Result<LoadedTextDocument> =
            Result.success(LoadedTextDocument(source, bytes.copyOf(), TextAccessMode.LOCAL_WRITABLE))

        override suspend fun saveDocument(
            source: TextDocumentSource,
            bytes: ByteArray,
            passwordChars: CharArray?
        ): Result<TextAccessMode> {
            saves.incrementAndGet()
            saveStarted.complete(Unit)
            if (refuseWithPassword && passwordChars == null) {
                return Result.failure(IllegalStateException("password required"))
            }
            this.bytes = bytes.copyOf()
            gate?.await()
            writeThenFail?.let { failure ->
                if (failure is RuntimeException) throw failure
                return Result.failure(failure)
            }
            return Result.success(TextAccessMode.LOCAL_WRITABLE)
        }

        override suspend fun saveAsLocal(
            suggestedName: String,
            bytes: ByteArray,
            targetDir: String,
            overwrite: Boolean
        ): Result<TextDocumentSource.LocalFile> = Result.failure(UnsupportedOperationException())

        override suspend fun listDirectory(dirPath: String?): Result<Pair<String, List<DirectoryEntry>>> =
            Result.failure(UnsupportedOperationException())
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())
    private val key = "file:/synthetic/lifecycle-${System.nanoTime()}.txt"
    private val source = TextDocumentSource.LocalFile("/synthetic/lifecycle.txt", TextAccessMode.LOCAL_WRITABLE)

    @After
    fun tearDown() {
        scope.cancel()
        executor.shutdownNow()
    }

    private fun session(text: String, baseline: Long) = TextEditorSession(
        key = key,
        source = source,
        accessMode = TextAccessMode.LOCAL_WRITABLE,
        format = TextFormat.PLAIN,
        text = text,
        originalText = "base",
        charsetName = "UTF-8",
        lineEnding = LineEnding.LF,
        baseline = baseline
    )

    private fun awaitOutcome(op: TextSaveOperation): TextSaveOperation.Outcome = runBlocking {
        withTimeout(5_000) { op.outcome.first { it != null } }
        assertFalse(op.pending.value != null)
        val done = op.consume()
        assertNotNull(done)
        assertNull("an outcome is delivered once", op.consume())
        done!!
    }

    private fun save(op: TextSaveOperation, backend: SyntheticBackend, view: TextEditorSession, password: CharArray? = null) =
        op.start(backend, view, view.text.toByteArray(), password)

    @Test
    fun claimIsReleasedOnceAndCannotClearAnotherClaim() {
        val loaded = TextSessionStore.newBaseline(key)
        val claim = TextSessionStore.tryBeginSave(key, loaded)
        assertNotNull(claim)
        assertNull("one save at a time", TextSessionStore.tryBeginSave(key, loaded))
        assertNull("a foreign claim does not release", TextSessionStore.finishSave(key, claim!! + 1000))
        assertNull("still claimed", TextSessionStore.tryBeginSave(key, loaded))
        val next = TextSessionStore.finishSave(key, claim)
        assertNotNull(next)
        assertNull("released exactly once", TextSessionStore.finishSave(key, claim))
        assertNull("the old baseline is stale", TextSessionStore.tryBeginSave(key, loaded))
        val again = TextSessionStore.tryBeginSave(key, next!!)
        assertNotNull(again)
        assertNull("a late release of the first claim leaves the second", TextSessionStore.finishSave(key, claim))
        assertNotNull(TextSessionStore.finishSave(key, again!!))

        val other = "$key-other"
        assertNotNull("documents are independent", TextSessionStore.tryBeginSave(other, TextSessionStore.newBaseline(other)))
    }

    @Test
    fun loadThatCapturedBytesBeforeAPeerSaveIsNotInstalled() {
        val loaded = TextSessionStore.newBaseline(key)
        val ticket = TextSessionStore.loadTicket(key)
        val claim = TextSessionStore.tryBeginSave(key, loaded)!!
        assertNull("no load installs while a save runs", TextSessionStore.completeLoad(key, ticket))
        TextSessionStore.finishSave(key, claim)
        assertNull("no load installs over a committed save", TextSessionStore.completeLoad(key, ticket))
        val fresh = TextSessionStore.loadTicket(key)
        val installed = TextSessionStore.completeLoad(key, fresh)
        assertNotNull(installed)
        assertNotNull(TextSessionStore.tryBeginSave(key, installed!!))
    }

    @Test
    fun saveStartedThenCancelledBeforeItRunsStillReleasesTheClaim() {
        val backend = SyntheticBackend("base")
        val op = TextSaveOperation(scope)
        val view = session("edited", TextSessionStore.newBaseline(key))
        val blocker = CountDownLatch(1)
        executor.execute { blocker.await(5, TimeUnit.SECONDS) }

        assertTrue(save(op, backend, view))
        scope.cancel()
        blocker.countDown()

        val done = awaitOutcome(op)
        assertTrue(done.result.isSuccess)
        assertEquals(1, backend.saves.get())
        assertNull("the cancelled view's peer stays stale", TextSessionStore.tryBeginSave(key, view.baseline))
        assertNotNull("the claim was released", TextSessionStore.tryBeginSave(key, done.baseline))
    }

    @Test
    fun saveHeldAcrossRecreationIsBusyAndDeliversOnce() {
        for (failing in listOf(false, true)) {
            val backend = SyntheticBackend("base").apply {
                gate = CompletableDeferred()
                if (failing) writeThenFail = IllegalStateException("io failure after write")
            }
            val op = TextSaveOperation(scope)
            val baseline = TextSessionStore.newBaseline(key)
            val view = session("edited $failing", baseline)
            assertTrue(save(op, backend, view))
            runBlocking { withTimeout(5_000) { backend.saveStarted.await() } }

            assertTrue("the retained operation is busy", op.isBusy)
            assertEquals(view, op.pending.value)
            assertFalse("no second save or save-as while busy", save(op, backend, view.copy(text = "other")))
            assertNull("a peer cannot claim", TextSessionStore.tryBeginSave(key, baseline))

            backend.gate!!.complete(Unit)
            val done = awaitOutcome(op)
            assertEquals(failing, done.result.isFailure)
            assertEquals(view, done.session)
            assertEquals(1, backend.saves.get())
            assertFalse(op.isBusy)
        }
    }

    @Test
    fun writeThenFailureMakesPeersStaleAndKeepsTheDraftSavable() {
        for (failure in listOf<Throwable>(IllegalStateException("thrown"), java.io.IOException("returned"))) {
            val backend = SyntheticBackend("base").apply { writeThenFail = failure }
            val op = TextSaveOperation(scope)
            val baseline = TextSessionStore.newBaseline(key)
            val writer = session("partial write", baseline)
            val peer = session("peer edits", baseline)

            assertTrue(save(op, backend, writer))
            val done = awaitOutcome(op)
            assertTrue(done.result.isFailure)
            assertArrayEquals("partial write".toByteArray(), backend.bytes)

            assertFalse("the peer cannot save over a possible write", save(op, backend, peer))
            assertEquals("the draft is kept", "partial write", done.session.text)
            backend.writeThenFail = null
            assertTrue(save(op, backend, writer.copy(baseline = done.baseline)))
            assertTrue(awaitOutcome(op).result.isSuccess)
        }
    }

    @Test
    fun passwordRefusalBeforeWritingCanBeRetried() {
        val backend = SyntheticBackend("base").apply { refuseWithPassword = true }
        val op = TextSaveOperation(scope)
        val view = session("secret edit", TextSessionStore.newBaseline(key))

        assertTrue(save(op, backend, view))
        val refused = awaitOutcome(op)
        assertTrue(refused.result.exceptionOrNull()!!.message!!.contains("password"))
        assertArrayEquals("base".toByteArray(), backend.bytes)

        val retry = view.copy(baseline = refused.baseline)
        assertTrue(save(op, backend, retry, "synthetic".toCharArray()))
        val done = awaitOutcome(op)
        assertTrue(done.result.isSuccess)
        assertArrayEquals("secret edit".toByteArray(), backend.bytes)
    }

    @Test
    fun archiveSaveReportsToTheHostEvenWithoutAView() {
        val backend = SyntheticBackend("base").apply { gate = CompletableDeferred() }
        val op = TextSaveOperation(scope)
        val archive = TextDocumentSource.ArchiveEntry("/synthetic/a.zip", "x.txt", editable = true, isEncrypted = true)
        val view = session("archive edit", TextSessionStore.newBaseline(key)).copy(source = archive)
        val reported = AtomicInteger()

        assertTrue(op.start(backend, view, view.text.toByteArray(), "synthetic".toCharArray()) { reported.incrementAndGet() })
        runBlocking { withTimeout(5_000) { backend.saveStarted.await() } }
        assertEquals(0, reported.get())
        backend.gate!!.complete(Unit)
        val done = awaitOutcome(op)
        assertTrue(done.isArchiveSave)
        assertEquals(1, reported.get())
    }

    @Test
    fun publishedDraftIsWhatARecreatedViewRestores() {
        val retained = RetainedEditorView()
        val loaded = session("base", TextSessionStore.newBaseline(key))
        retained.publish(loaded)
        val draft = loaded.copy(text = "draft typed just before recreation", cursorStart = 5, cursorEnd = 5)
        retained.publish(draft)

        val restored = retained.session
        assertEquals(draft, restored)
        assertEquals(loaded.baseline, restored!!.baseline)
        assertFalse(retained.closeRequested)
    }

    @Test
    fun matchingOutcomeIsRetainedWhenConsumedAndForeignOutcomesAreNot() {
        val backend = SyntheticBackend("base").apply { gate = CompletableDeferred() }
        val op = TextSaveOperation(scope)
        val retained = RetainedEditorView()
        val view = session("saved text", TextSessionStore.newBaseline(key))
        retained.publish(view)
        assertTrue(save(op, backend, view))
        runBlocking { withTimeout(5_000) { backend.saveStarted.await() } }
        retained.publish(view.copy(text = "typed while saving"))
        backend.gate!!.complete(Unit)
        val done = awaitOutcome(op)

        val updated = retained.applyOutcome(done)
        assertNotNull(updated)
        val restored = retained.session!!
        assertEquals(done.baseline, restored.baseline)
        assertEquals("typed while saving", restored.text)
        assertEquals("saved text", restored.originalText)
        assertNull("delivered once", op.consume())
        assertNull("applied once", retained.applyOutcome(done))

        val foreign = RetainedEditorView().apply { publish(view.copy(key = "$key-other")) }
        assertNull(foreign.applyOutcome(done))
        assertEquals("$key-other", foreign.session!!.key)

        assertTrue("the restored generation can save", save(op, backend, restored))
        assertTrue(awaitOutcome(op).result.isSuccess)
    }

    @Test
    fun saveAndCloseIntentIsRetainedWhenTheOutcomeIsApplied() {
        val op = TextSaveOperation(scope)
        val failing = SyntheticBackend("base").apply { writeThenFail = IllegalStateException("io") }
        val retained = RetainedEditorView()
        val view = session("close me", TextSessionStore.newBaseline(key))
        retained.publish(view)
        assertTrue(op.start(failing, view, view.text.toByteArray(), null, closeAfter = true))
        val failed = awaitOutcome(op)
        assertNotNull(retained.applyOutcome(failed))
        assertFalse("a failed save does not close", retained.closeRequested)

        val retry = retained.session!!
        assertTrue(op.start(SyntheticBackend("base"), retry, retry.text.toByteArray(), null, closeAfter = true))
        assertNotNull(retained.applyOutcome(awaitOutcome(op)))
        assertTrue(retained.closeRequested)
        val saved = retained.session!!
        retained.publish(saved.copy(cursorStart = 1, cursorEnd = 1))
        assertNotNull(retained.takeCloseRequest())
        assertNull(retained.takeCloseRequest())
    }

    @Test
    fun saveAndCloseDoesNotCloseOverANewerDirtyDraft() {
        val backend = SyntheticBackend("base").apply { gate = CompletableDeferred() }
        val op = TextSaveOperation(scope)
        val retained = RetainedEditorView()
        val captured = session("captured", TextSessionStore.newBaseline(key))
        retained.publish(captured)
        try {
            assertTrue(op.start(backend, captured, captured.text.toByteArray(), null, closeAfter = true))
            runBlocking { withTimeout(5000) { backend.saveStarted.await() } }
            retained.publish(captured.copy(text = "captured + newer input"))
            backend.gate!!.complete(Unit)
            val updated = retained.applyOutcome(awaitOutcome(op))!!
            assertEquals("captured", backend.bytes.decodeToString())
            assertEquals("captured + newer input", updated.text)
            assertTrue(updated.isDirty)
            assertNull(retained.takeCloseRequest())
        } finally {
            backend.gate!!.complete(Unit)
        }
    }

    @Test
    fun editWhileSaveConfirmationIsVisibleCancelsClose() {
        val op = TextSaveOperation(scope)
        val retained = RetainedEditorView()
        val view = session("saved", TextSessionStore.newBaseline(key))
        retained.publish(view)
        assertTrue(op.start(SyntheticBackend("base"), view, view.text.toByteArray(), null, closeAfter = true))
        val saved = retained.applyOutcome(awaitOutcome(op))!!
        assertTrue(retained.closeRequested)

        retained.publish(saved.copy(text = "late input"))
        assertNull(retained.takeCloseRequest())
        assertEquals("late input", retained.session!!.text)
        assertTrue(retained.session!!.isDirty)
    }

    @Test
    fun saveAndCloseKeepsNewerEditsOpen() {
        val backend = SyntheticBackend("base").apply { gate = CompletableDeferred() }
        val op = TextSaveOperation(scope)
        val retained = RetainedEditorView()
        val view = session("saved snapshot", TextSessionStore.newBaseline(key))
        retained.publish(view)
        assertTrue(op.start(backend, view, view.text.toByteArray(), null, closeAfter = true))
        runBlocking { withTimeout(5_000) { backend.saveStarted.await() } }
        retained.publish(view.copy(text = "newer draft"))
        backend.gate!!.complete(Unit)
        val updated = retained.applyOutcome(awaitOutcome(op))!!
        assertArrayEquals("saved snapshot".toByteArray(), backend.bytes)
        assertEquals("newer draft", updated.text)
        assertTrue(updated.isDirty)
        assertFalse("a save of older bytes cannot close a newer draft", retained.closeRequested)
    }
}
