package com.kerneldroid.karchiver.text.format

import com.kerneldroid.karchiver.text.api.DocumentTooLarge
import com.kerneldroid.karchiver.text.api.MAX_DOCUMENT_BYTES

/**
 * Change insignificant JSON whitespace, not the data. Building a JSONObject
 * first discards duplicate keys, can reorder members and converts numeric
 * tokens through platform-specific number types. Android's JSONTokener also
 * accepts non-JSON input. This scanner copies each original token verbatim.
 *
 * The editor has always required an object or array as the root.
 */
object JsonTools {
    fun validate(raw: String): String? = try {
        Scanner(raw, indent = 0, output = null).parse()
        null
    } catch (e: IllegalArgumentException) {
        e.message ?: "Invalid JSON"
    }

    fun format(raw: String, indentSpaces: Int = 2): Result<String> {
        return try {
            require(indentSpaces in 0..16) { "Indentation must be between 0 and 16 spaces" }
            val out = StringBuilder(raw.length.coerceAtMost(MAX_DOCUMENT_BYTES))
            Scanner(raw, indentSpaces, out).parse()
            Result.success(out.toString())
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun minify(raw: String): Result<String> = format(raw, indentSpaces = 0)

    private class Scanner(
        private val raw: String,
        private val indent: Int,
        private val output: StringBuilder?
    ) {
        private var index = 0
        private val closers = CharArray(256)
        private var depth = 0

        private fun invalid(reason: String): Nothing =
            throw IllegalArgumentException("$reason at position " + (index + 1))

        private fun peek(): Char = raw.getOrNull(index) ?: '\u0000'

        private fun skipSpace() {
            while (true) {
                when (peek()) {
                    ' ', '\n', '\r', '\t' -> index++
                    else -> return
                }
            }
        }

        private fun copyFrom(start: Int) {
            val out = output ?: return
            if (index - start > MAX_DOCUMENT_BYTES - out.length) throw DocumentTooLarge()
            out.append(raw, start, index)
        }

        private fun punctuation(expected: Char) {
            if (peek() != expected) invalid("Expected '$expected'")
            index++
            copyFrom(index - 1)
        }

        private fun lineBreak() {
            val out = output ?: return
            if (indent == 0) return
            val spaces = depth * indent
            if (spaces + 1 > MAX_DOCUMENT_BYTES - out.length) throw DocumentTooLarge()
            out.append('\n')
            repeat(spaces) { out.append(' ') }
        }

        private fun quoted() {
            if (peek() != '"') invalid("Expected a quoted string")
            val start = index++
            while (index < raw.length) {
                when (raw[index++]) {
                    '"' -> {
                        copyFrom(start)
                        return
                    }
                    '\\' -> when (peek()) {
                        '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> index++
                        'u' -> {
                            index++
                            repeat(4) {
                                when (peek()) {
                                    in '0'..'9', in 'a'..'f', in 'A'..'F' -> index++
                                    else -> invalid("Invalid Unicode escape")
                                }
                            }
                        }
                        else -> invalid("Invalid escape")
                    }
                    in '\u0000'..'\u001f' -> invalid("Unescaped control character")
                }
            }
            invalid("Unterminated string")
        }

        private fun digits() {
            if (peek() !in '0'..'9') invalid("Expected a digit")
            while (peek() in '0'..'9') index++
        }

        private fun number() {
            val start = index
            if (peek() == '-') index++
            if (peek() == '0') index++ else digits()
            if (peek() == '.') {
                index++
                digits()
            }
            if (peek() == 'e' || peek() == 'E') {
                index++
                if (peek() == '+' || peek() == '-') index++
                digits()
            }
            copyFrom(start)
        }

        private fun literal(word: String) {
            if (!raw.startsWith(word, index)) invalid("Expected $word")
            index += word.length
            copyFrom(index - word.length)
        }

        private fun beginMember() {
            lineBreak()
            skipSpace()
            if (closers[depth - 1] == '}') {
                quoted()
                skipSpace()
                punctuation(':')
                if (indent != 0) {
                    if (output?.length == MAX_DOCUMENT_BYTES) throw DocumentTooLarge()
                    output?.append(' ')
                }
                skipSpace()
            }
        }

        fun parse() {
            skipSpace()
            if (peek() != '[' && peek() != '{') invalid("Root must be a JSON object or array")
            while (true) {
                when (val ch = peek()) {
                    '{', '[' -> {
                        if (depth == closers.size) invalid("JSON nesting limit exceeded")
                        val closer = if (ch == '{') '}' else ']'
                        punctuation(ch)
                        skipSpace()
                        if (peek() != closer) {
                            closers[depth++] = closer
                            beginMember()
                            continue
                        }
                        punctuation(closer)
                    }
                    '"' -> quoted()
                    '-', in '0'..'9' -> number()
                    't' -> literal("true")
                    'f' -> literal("false")
                    'n' -> literal("null")
                    else -> invalid("Expected a JSON value")
                }
                // A completed value can end several nested containers. Iteration
                // keeps even deeply nested documents off the call stack.
                skipSpace()
                while (depth > 0 && peek() == closers[depth - 1]) {
                    val closer = closers[--depth]
                    lineBreak()
                    punctuation(closer)
                    skipSpace()
                }
                if (depth == 0) {
                    if (index != raw.length) invalid("Unexpected trailing characters")
                    return
                }
                punctuation(',')
                beginMember()
            }
        }
    }
}
