package com.kerneldroid.karchiver.text

import com.kerneldroid.karchiver.text.api.DocumentTooLarge
import com.kerneldroid.karchiver.text.api.MAX_DOCUMENT_BYTES
import com.kerneldroid.karchiver.text.ui.EditorSearch
import com.kerneldroid.karchiver.text.ui.SearchInput
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class EditorSearchTest {
    @Test fun countAndNavigationAreNotTruncatedAtTwoThousand() = runBlocking {
        val text = "ab".repeat(100_000)
        val found = EditorSearch.find(SearchInput(text, "AB", false))
        assertEquals(100_000, found.count)
        assertTrue(found.markers.size <= 514)
        assertEquals(96_002, found.rank(192_004, 192_006))
        assertEquals(0..1, found.navigate(text.length, forward = true))
        assertEquals(199_998..199_999, found.navigate(-1, forward = false))
        assertEquals(104_002..104_003, found.navigate(104_001, forward = true))
        assertEquals(104_000..104_001, found.navigate(104_001, forward = false))
        assertEquals("c".repeat(100_000), found.replaceAll("c"))
    }

    @Test fun replacementExpansionUsesLongAndFailsBeforeAllocation() = runBlocking {
        val original = "x".repeat(65_536)
        val found = EditorSearch.find(SearchInput(original, "x", true))
        assertEquals(MAX_DOCUMENT_BYTES, found.replaceAll("a".repeat(32)).length)
        for (replacement in listOf("b".repeat(33), "x".repeat(65_536))) {
            val failure = runCatching { found.replaceAll(replacement) }.exceptionOrNull()
            assertTrue(failure is DocumentTooLarge)
        }
        assertEquals(original, found.input.text)
        assertEquals("", found.replaceAll(""))
    }

    @Test fun selectedRangeMustExactlyMatchANonOverlappingHit() = runBlocking {
        val found = EditorSearch.find(SearchInput("aaaaa", "aa", true))
        assertEquals(2, found.count)
        assertEquals(-1, found.rank(1, 3))
        assertEquals(-1, found.rank(2, 3))
        assertEquals(1, found.rank(2, 4))
        assertEquals("XXa", found.replaceAll("X"))
        val blank = EditorSearch.find(SearchInput("hello", "", true))
        assertEquals(0, blank.count)
        assertNull(blank.navigate(0, true))
        assertEquals("hello", blank.replaceAll("X"))
    }

    @Test fun repeatedPrefixesAndLongMissesAreHandled() = runBlocking {
        val text = "a".repeat(500_000) + "b"
        val query = "a".repeat(90_000) + "b"
        val hit = EditorSearch.find(SearchInput(text, query, true))
        assertEquals(1, hit.count)
        assertEquals(410_000..500_000, hit.navigate(0, true))
        val miss = EditorSearch.find(SearchInput(text, query + "c", true))
        assertEquals(0, miss.count)
    }

    @Test fun seededMultilingualCasesAgreeWithLiteralStringReplacement() = runBlocking {
        val random = kotlin.random.Random(73)
        val alphabet = listOf("a", "A", "б", "Б", "і", "I", "ß", "Ω", "ω", "中", "🙂", "\n")
        fun sample(n: Int) = buildString { repeat(n) { append(alphabet.random(random)) } }
        repeat(500) {
            val text = sample(random.nextInt(1, 90))
            val query = sample(random.nextInt(1, 5))
            val sensitive = random.nextBoolean()
            val replacement = sample(random.nextInt(5))
            val found = EditorSearch.find(SearchInput(text, query, sensitive))
            val expected = text.replace(query, replacement, ignoreCase = !sensitive)
            assertEquals(expected, found.replaceAll(replacement))
            var start = 0
            var number = 0
            while (true) {
                val offset = text.indexOf(query, start, ignoreCase = !sensitive)
                if (offset < 0) break
                assertEquals(number++, found.rank(offset, offset + query.length))
                start = offset + query.length
            }
            assertEquals(number, found.count)
        }
    }
}
