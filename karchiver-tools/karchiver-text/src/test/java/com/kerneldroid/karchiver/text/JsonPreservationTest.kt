package com.kerneldroid.karchiver.text

import com.kerneldroid.karchiver.text.format.JsonTools
import org.junit.Assert.*
import org.junit.Test

class JsonPreservationTest {
    @Test fun formattingChangesWhitespaceOnly() {
        val compact = """{"z":1.2300,"a":-0,"b":[2.40E+010,9007199254740993123456789012,"a\/b \u0061","\t\r\n"]}"""
        val pretty = JsonTools.format(compact).getOrThrow()
        assertTrue(pretty.contains("\n  \"z\": 1.2300"))
        assertEquals(compact, JsonTools.minify(pretty).getOrThrow())
        assertEquals(pretty, JsonTools.format(pretty).getOrThrow())
    }

    @Test fun duplicateMembersAreNeverLostOrReordered() {
        val input = """{"title":"one","title":"two","nested":{"title":"three","title":"four"}}"""
        val formatted = JsonTools.format(input).getOrThrow()
        assertEquals(input, JsonTools.minify(formatted).getOrThrow())
    }

    @Test fun invalidSyntaxIsRejectedRatherThanSilentlyRewritten() {
        for (raw in listOf(
            "{unquoted:1}", "{'x':1}", "{/* comment */\"x\":1}", "[,]", "[1,]",
            "[true,]", "{\"x\":1,}", "{}[]", "[]\u0000", "[]\u00A0", "1", "null", "",
            "[00]", "[-01]", "[+1]", "[1e]", "[.1]", "[1.]", "[1e+]", "[truee]",
            "[\"\\z\"]", "[\"\\u00A\"]", "[\"a\nb\"]", "[\"a\u0001b\"]", "[[1]]x"
        )) {
            assertNotNull("validate: $raw", JsonTools.validate(raw))
            assertTrue("format: $raw", JsonTools.format(raw).isFailure)
            assertTrue("minify: $raw", JsonTools.minify(raw).isFailure)
        }
    }

    @Test fun whitespaceInsideStringsAndEscapedQuotesArePreserved() {
        val raw = """ [ "  a, ] : b  " , { "key" : "quote \" and \\ slash" } , [], {}, true , false , null ] """
        val compact = """["  a, ] : b  ",{"key":"quote \" and \\ slash"},[],{},true,false,null]"""
        assertEquals(compact, JsonTools.minify(raw).getOrThrow())
        assertEquals(compact, JsonTools.minify(JsonTools.format(raw, 4).getOrThrow()).getOrThrow())
        assertNull(JsonTools.validate(raw))
    }

    @Test fun nestingAndWhitespaceExpansionHaveExplicitBounds() {
        val nested = "[".repeat(256) + "true" + "]".repeat(256)
        assertEquals(nested, JsonTools.minify(nested).getOrThrow())
        val tooDeep = "[$nested]"
        assertTrue(JsonTools.format(tooDeep).isFailure)
        assertNotNull(JsonTools.validate(tooDeep))
        val wide = "[".repeat(128) + "1,".repeat(9_000) + "1" + "]".repeat(128)
        assertNull(JsonTools.validate(wide))
        assertTrue(JsonTools.format(wide).exceptionOrNull() is com.kerneldroid.karchiver.text.api.DocumentTooLarge)
        assertEquals(wide, JsonTools.minify(wide).getOrThrow())
        assertTrue(JsonTools.format("[]", Int.MAX_VALUE).isFailure)
    }

    @Test fun compactCorpusRoundTripsWithoutRenamingKeysOrCoercingNumbers() {
        val random = kotlin.random.Random(181)
        fun generate(depth: Int): String {
            val atom = listOf("null", "false", "true", "-0.0", "1e-23", "1234.567890000", "\"ключ🙂\"")
            if (depth <= 0) return atom.random(random)
            val size = random.nextInt(0, 6)
            return if (random.nextBoolean()) {
                (0 until size).joinToString(",", "[", "]") { generate(depth - 1) }
            } else {
                (0 until size).joinToString(",", "{", "}") { "\"k$it\":" + generate(depth - 1) }
            }
        }
        repeat(150) {
            val compact = generate(4)
            val pretty = JsonTools.format(compact, random.nextInt(0, 7)).getOrThrow()
            assertNull(JsonTools.validate(pretty))
            assertEquals(compact, JsonTools.minify(pretty).getOrThrow())
            // Independent parser for this subset only; it must not rewrite the editor text.
            org.json.JSONTokener(pretty).nextValue()
        }
    }
}
