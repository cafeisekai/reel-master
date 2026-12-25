package com.kerneldroid.karchiver.text

import com.kerneldroid.karchiver.text.api.LaunchTokenStore
import com.kerneldroid.karchiver.text.api.LineEnding
import com.kerneldroid.karchiver.text.api.OwnProviderLaunchRegistry
import com.kerneldroid.karchiver.text.api.PendingArchiveAuthStore
import com.kerneldroid.karchiver.text.api.TextAccessMode
import com.kerneldroid.karchiver.text.api.TextDocumentSource
import com.kerneldroid.karchiver.text.api.TextEditorSession
import com.kerneldroid.karchiver.text.api.TextFormat
import com.kerneldroid.karchiver.text.api.TextSessionStore
import com.kerneldroid.karchiver.text.api.encodeTextWithBom
import com.kerneldroid.karchiver.text.format.JsonTools
import com.kerneldroid.karchiver.text.format.detectTextFormat
import com.kerneldroid.karchiver.text.format.extractBraceArg
import com.kerneldroid.karchiver.text.ui.bucketSearchMatchFractions
import com.kerneldroid.karchiver.text.ui.buildLineStarts
import com.kerneldroid.karchiver.text.ui.computeScrollbarMetrics
import com.kerneldroid.karchiver.text.ui.computeSearchMatchFractions
import com.kerneldroid.karchiver.text.ui.estimateLogicalLineAtScroll
import com.kerneldroid.karchiver.text.ui.logicalLineForCharOffset
import com.kerneldroid.karchiver.text.ui.scrollTargetForDrag
import com.kerneldroid.karchiver.text.ui.scrollTargetForTrackTap
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KArchiverTextUnitTest {

    @Test
    fun detectTextFormat_recognizesExpectedFormats() {
        assertEquals(TextFormat.MARKDOWN, detectTextFormat("README.md"))
        assertEquals(TextFormat.LATEX, detectTextFormat("paper.tex"))
        assertEquals(TextFormat.JSON, detectTextFormat("config.json"))
        assertEquals(TextFormat.PLAIN, detectTextFormat("events.jsonl"))
        assertEquals(TextFormat.CODE, detectTextFormat("config.json5"))
        assertEquals(TextFormat.CODE, detectTextFormat("build.gradle"))
        assertEquals(TextFormat.XML_HTML, detectTextFormat("AndroidManifest.xml"))
        assertEquals(TextFormat.YAML_INI, detectTextFormat("Cargo.toml"))
        assertEquals(TextFormat.CODE, detectTextFormat("lib.rs"))
        assertEquals(TextFormat.PLAIN, detectTextFormat("notes.txt"))
    }

    @Test
    fun textAccessMode_readOnlyFlagsMatchPolicy() {
        assertTrue(TextAccessMode.ROOT_READ_ONLY.isReadOnly)
        assertTrue(TextAccessMode.ARCHIVE_READ_ONLY.isReadOnly)
        assertTrue(TextAccessMode.SAF_READ_ONLY.isReadOnly)
        assertFalse(TextAccessMode.LOCAL_WRITABLE.isReadOnly)
        assertFalse(TextAccessMode.SHIZUKU_WRITABLE.isReadOnly)
        assertFalse(TextAccessMode.ARCHIVE_EDITABLE.isReadOnly)
    }

    @Test
    fun pendingArchiveAuthStore_takesAndWipesPassword() {
        val secret = charArrayOf('p', 'a', 's', 's', '1', '2', '3')
        val key = "archive:/tmp/test.7z::notes.txt"
        PendingArchiveAuthStore.put(key, secret)
        val taken = PendingArchiveAuthStore.take(key)
        assertArrayEquals("pass123".toCharArray(), taken)
        assertNull(PendingArchiveAuthStore.take(key))
        taken?.fill('\u0000')
    }

    @Test
    fun launchTokenStore_issuesOneTimeToken() {
        val src = TextDocumentSource.LocalFile("/tmp/demo.txt", TextAccessMode.LOCAL_WRITABLE)
        val token = LaunchTokenStore.issue(src)
        assertEquals(src, LaunchTokenStore.take(token))
        assertNull(LaunchTokenStore.take(token))
        assertNull(LaunchTokenStore.take("invalid-token"))
    }

    @Test
    fun ownProviderLaunchRegistry_resolvesRegisteredOnceAndRejectsUnknown() {
        val uri = "content://com.kerneldroid.karchiver.provider/external/Download/notes.txt"
        val src = TextDocumentSource.LocalFile("/sdcard/Download/notes.txt", TextAccessMode.LOCAL_WRITABLE)
        OwnProviderLaunchRegistry.register(uri, src)
        assertEquals(src, OwnProviderLaunchRegistry.take(uri))
        assertNull(OwnProviderLaunchRegistry.take(uri))
        assertNull(OwnProviderLaunchRegistry.take("content://com.kerneldroid.karchiver.provider/root/data/data/secret"))

        val archiveUri = "content://com.kerneldroid.karchiver.provider/cache/open/note.txt"
        val archiveSrc = TextDocumentSource.ArchiveEntry(
            archivePath = "/sdcard/secret.7z",
            entryPath = "note.txt",
            editable = true,
            isEncrypted = true
        )
        val pw = charArrayOf('k', 'e', 'y')
        OwnProviderLaunchRegistry.register(archiveUri, archiveSrc, pw)
        pw.fill('\u0000')
        assertEquals(archiveSrc, OwnProviderLaunchRegistry.take(archiveUri))
        val takenPw = PendingArchiveAuthStore.take(archiveSrc.sessionKey)
        assertArrayEquals("key".toCharArray(), takenPw)
        takenPw?.fill('\u0000')
    }

    @Test
    fun textSessionStore_tracksDirtyAndIsolatesWipesPassword() {
        val source = TextDocumentSource.ArchiveEntry(
            archivePath = "/tmp/test.7z",
            entryPath = "docs/note.md",
            editable = true,
            isEncrypted = true
        )
        val pw = charArrayOf('s', 'e', 'c', 'r', 'e', 't')
        val clean = TextEditorSession(
            key = source.sessionKey,
            source = source,
            accessMode = TextAccessMode.ARCHIVE_EDITABLE,
            format = TextFormat.MARKDOWN,
            text = "hello",
            originalText = "hello",
            charsetName = "UTF-8",
            lineEnding = LineEnding.LF,
            isEncryptedArchive = true
        )
        assertFalse(clean.isDirty)

        val dirty = clean.copy(text = "hello world")
        assertTrue(dirty.isDirty)

        TextSessionStore.put(dirty)
        TextSessionStore.setPassword(source.sessionKey, pw)
        pw.fill('\u0000')
        assertTrue(TextSessionStore.hasPassword(source.sessionKey))
        val copy = TextSessionStore.passwordCopy(source.sessionKey)
        assertArrayEquals("secret".toCharArray(), copy)
        copy?.fill('\u0000')
        assertNotNull(TextSessionStore.get(source.sessionKey))

        TextSessionStore.remove(source.sessionKey)
        assertNull(TextSessionStore.get(source.sessionKey))
        assertFalse(TextSessionStore.hasPassword(source.sessionKey))
        assertNull(TextSessionStore.passwordCopy(source.sessionKey))
    }

    @Test
    fun jsonTools_rejectsTrailingGarbage() {
        assertTrue(JsonTools.format("{\"a\":1}").isSuccess)
        assertTrue(JsonTools.format("{\"a\":1} trailing").isFailure)
        assertTrue(JsonTools.minify("[1, 2, 3] extra").isFailure)
    }

    @Test
    fun encodeTextWithBom_preservesBomForUtf16AndUtf8() {
        val utf16le = encodeTextWithBom("Hi", "UTF-16LE", hasBom = false)
        assertEquals(0xFF.toByte(), utf16le[0])
        assertEquals(0xFE.toByte(), utf16le[1])

        val utf16be = encodeTextWithBom("Hi", "UTF-16BE", hasBom = false)
        assertEquals(0xFE.toByte(), utf16be[0])
        assertEquals(0xFF.toByte(), utf16be[1])

        val utf8Bom = encodeTextWithBom("Hi", "UTF-8", hasBom = true)
        assertEquals(0xEF.toByte(), utf8Bom[0])
        assertEquals(0xBB.toByte(), utf8Bom[1])
        assertEquals(0xBF.toByte(), utf8Bom[2])

        val utf8NoBom = encodeTextWithBom("Hi", "UTF-8", hasBom = false)
        assertArrayEquals("Hi".toByteArray(Charsets.UTF_8), utf8NoBom)
    }

    @Test
    fun extractBraceArg_stopsAtMatchingBrace() {
        assertEquals("Intro", extractBraceArg("\\section{Intro} \\label{sec:intro}"))
        assertEquals("Nested title", extractBraceArg("\\section{Nested \\textbf{title}} \\label{x}"))
    }

    @Test
    fun smartScrollbar_metricsClampThumbAndProgress() {
        val none = computeScrollbarMetrics(
            scrollOffsetPx = 0f,
            maxScrollPx = 0f,
            viewportHeightPx = 500f,
            trackHeightPx = 480f,
            minThumbPx = 44f
        )
        assertEquals(0f, none.thumbHeightPx, 0.001f)

        val mid = computeScrollbarMetrics(
            scrollOffsetPx = 500f,
            maxScrollPx = 1000f,
            viewportHeightPx = 500f,
            trackHeightPx = 600f,
            minThumbPx = 44f
        )
        assertEquals(200f, mid.thumbHeightPx, 0.01f)
        assertEquals(0.5f, mid.progress, 0.001f)
        assertEquals(200f, mid.thumbTopPx, 0.01f)

        val hugeDoc = computeScrollbarMetrics(
            scrollOffsetPx = 100_000f,
            maxScrollPx = 100_000f,
            viewportHeightPx = 500f,
            trackHeightPx = 600f,
            minThumbPx = 44f
        )
        assertEquals(44f, hugeDoc.thumbHeightPx, 0.01f)
        assertEquals(1f, hugeDoc.progress, 0.001f)
        assertEquals(556f, hugeDoc.thumbTopPx, 0.01f)
    }

    @Test
    fun smartScrollbar_dragAndTapMapAcrossFullRange() {
        assertEquals(0, scrollTargetForDrag(0f, 0f, 500f, 100f, 1000f))
        assertEquals(500, scrollTargetForDrag(250f, 50f, 500f, 100f, 1000f))
        assertEquals(1000, scrollTargetForDrag(600f, 50f, 500f, 100f, 1000f))
        assertEquals(500, scrollTargetForTrackTap(250f, 500f, 100f, 1000f))
        assertEquals(0, scrollTargetForTrackTap(10f, 500f, 100f, 1000f))
        assertEquals(1000, scrollTargetForTrackTap(490f, 500f, 100f, 1000f))
    }

    @Test
    fun smartScrollbar_lineLookupAndMatchBucketingWork() {
        val text = "line1\nline2\nline3\nline4\nline5"
        val starts = buildLineStarts(text)
        assertEquals(5, starts.size)
        assertEquals(1, logicalLineForCharOffset(starts, 0))
        assertEquals(2, logicalLineForCharOffset(starts, 6))
        assertEquals(5, logicalLineForCharOffset(starts, text.length))
        assertEquals(1, estimateLogicalLineAtScroll(starts, null, 0f, 1000f, 0f))
        assertEquals(3, estimateLogicalLineAtScroll(starts, null, 500f, 1000f, 0f))
        assertEquals(5, estimateLogicalLineAtScroll(starts, null, 1000f, 1000f, 0f))

        val rawFractions = computeSearchMatchFractions(
            matches = listOf(0..2, 1..3, 14..16, 25..28),
            textLength = text.length,
            layout = null
        )
        assertEquals(4, rawFractions.size)
        val bucketed = bucketSearchMatchFractions(listOf(0.0f, 0.001f, 0.5f, 0.5001f, 1.0f), bucketCount = 50)
        assertEquals(3, bucketed.size)
        assertEquals(0f, bucketed.first(), 0.001f)
        assertEquals(1f, bucketed.last(), 0.001f)
    }
}
