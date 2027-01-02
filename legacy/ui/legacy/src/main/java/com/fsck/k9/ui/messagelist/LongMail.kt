package com.fsck.k9.ui.messagelist

/** Cuts a mail too long for the AI: in parts read one after the other, or only the passages that matter. No Android code. */
internal object LongMail {
    private const val PASSAGE = 500

    /** Parts of at most [size] characters, cut between two paragraphs or two sentences when possible. */
    fun parts(text: String, size: Int): List<String> {
        val parts = mutableListOf<String>()
        var left = text.trim()
        while (left.length > size) {
            val window = left.cut(size)
            val at = listOf("\n\n", "\n", ". ", " ").firstNotNullOfOrNull { mark -> window.lastIndexOf(mark).takeIf { it > size / 2 }?.plus(mark.length) } ?: window.length
            parts += left.substring(0, at).trim()
            left = left.substring(at).trim()
        }
        return (parts + left).filter { it.isNotEmpty() }
    }

    /** The beginning, the end, and the passages that hold the most of [words], in their order, [size] characters at most. */
    fun passages(text: String, words: List<String>, size: Int): String {
        if (text.length <= size) return text
        val all = parts(text, PASSAGE)
        val scores = all.map { part ->
            val tokens = TodoRules.plain(part).split(Regex("[^\\p{L}\\p{N}]+"))
            words.count { word -> tokens.any { AssistantFigures.startsLike(it, word) } }
        }
        val order = listOf(0) + all.indices.filter { scores[it] > 0 }.sortedByDescending { scores[it] } + all.lastIndex + all.indices
        val kept = sortedSetOf<Int>()
        var length = 0
        order.distinct().forEach { index ->
            if (length + all[index].length + 2 <= size) {
                kept += index
                length += all[index].length + 2
            }
        }
        var last = -1
        return buildString {
            kept.forEach { index ->
                if (last >= 0) append(if (index == last + 1) "\n" else "\n[…]\n")
                append(all[index])
                last = index
            }
            if (last < all.lastIndex) append("\n[…]")
        }
    }
}
