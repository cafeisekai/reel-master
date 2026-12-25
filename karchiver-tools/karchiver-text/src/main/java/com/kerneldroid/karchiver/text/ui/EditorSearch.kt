package com.kerneldroid.karchiver.text.ui

import com.kerneldroid.karchiver.text.api.DocumentTooLarge
import com.kerneldroid.karchiver.text.api.MAX_DOCUMENT_BYTES
import java.util.BitSet
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class SearchInput(val text: String, val query: String, val caseSensitive: Boolean)

/**
 * One bit per offset, not an IntRange object per hit. Only the visual scrollbar
 * markers are sampled. Counts, previous/next and replacement cover the full file.
 */
internal class EditorSearch private constructor(
    val input: SearchInput,
    private val positions: BitSet
) {
    val count: Int = positions.cardinality()
    private fun range(start: Int) = start until (start + input.query.length)

    val markers: List<IntRange> = buildList {
        val step = if (count > 512) (input.text.length / 512).coerceAtLeast(1) else 1
        var i = positions.nextSetBit(0)
        while (i >= 0) {
            add(range(i))
            i = positions.nextSetBit(i + step)
        }
    }

    fun rank(start: Int, end: Int): Int {
        if (end - start != input.query.length || start < 0 || !positions[start]) return -1
        return positions.get(0, start).cardinality()
    }

    fun navigate(from: Int, forward: Boolean): IntRange? {
        if (count == 0) return null
        val position = if (forward) {
            val next = positions.nextSetBit(from.coerceAtLeast(0))
            if (next < 0) positions.nextSetBit(0) else next
        } else {
            val previous = positions.previousSetBit(from.coerceAtLeast(-1))
            if (previous < 0) positions.length() - 1 else previous
        }
        return range(position)
    }

    suspend fun replaceAll(replacement: String): String {
        val (text, query) = input
        if (count == 0) return text
        // A short query can expand a small document by many orders of magnitude.
        val target = text.length.toLong() + count.toLong() * (replacement.length - query.length)
        if (target > MAX_DOCUMENT_BYTES) throw DocumentTooLarge()
        val result = StringBuilder(target.toInt())
        val context = currentCoroutineContext()
        var previous = 0
        var i = positions.nextSetBit(0)
        var changes = 0
        while (i >= 0) {
            if ((changes++ and 0x1fff) == 0) context.ensureActive()
            result.append(text, previous, i)
            result.append(replacement)
            previous = i + query.length
            i = positions.nextSetBit(previous)
        }
        return result.append(text, previous, text.length).toString()
    }

    companion object {
        suspend fun find(input: SearchInput): EditorSearch {
            val (text, query, caseSensitive) = input
            val starts = BitSet()
            if (query.isEmpty() || query.length > text.length) return EditorSearch(input, starts)
            val context = currentCoroutineContext()
            // A prefix table prevents repeated near-matches from turning a long
            // pasted query into a quadratic scan. Reset after each non-overlapping hit.
            val prefix = IntArray(query.length)
            fun advance(matched: Int, ch: Char): Int {
                var j = matched
                while (j > 0 && !query[j].equals(ch, ignoreCase = !caseSensitive)) j = prefix[j - 1]
                return if (query[j].equals(ch, ignoreCase = !caseSensitive)) j + 1 else 0
            }
            for (i in 1 until query.length) {
                if ((i and 0x1fff) == 0) context.ensureActive()
                prefix[i] = advance(prefix[i - 1], query[i])
            }
            var matched = 0
            for (i in text.indices) {
                if ((i and 0x1fff) == 0) context.ensureActive()
                matched = advance(matched, text[i])
                if (matched == query.length) {
                    starts.set(i + 1 - matched)
                    matched = 0
                }
            }
            return EditorSearch(input, starts)
        }
    }
}
