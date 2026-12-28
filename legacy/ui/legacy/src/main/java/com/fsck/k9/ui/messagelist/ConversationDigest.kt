package com.fsck.k9.ui.messagelist

/** One mail of a conversation, with its whole text. */
internal data class ConversationMail(val id: String, val sender: String, val date: Long, val text: String)

/** The conversation as the AI reads it. [read] mails out of [total] fit in it. */
internal data class Digest(val text: String, val read: Int, val total: Int)

/**
 * Puts a conversation in one text for the AI: oldest mail first, each mail without the mails it quotes. When all of it
 * does not fit, the first mail and the latest ones are kept. No Android code here, so it can be tested.
 */
internal object ConversationDigest {
    private const val MAX_CHARS = 12_000
    private const val MAX_PER_MAIL = 3_000
    private const val MIN_OWN = 2

    fun of(mails: List<ConversationMail>, day: (Long) -> String, maxChars: Int = MAX_CHARS): Digest {
        val ordered = mails.sortedBy { it.date }.distinctBy { it.id }
        val blocks = ordered.map { "De : ${it.sender}, le ${day(it.date)}\n${own(it.text)}" }
        val kept = mutableListOf<Int>()
        var size = 0
        for (index in listOf(0) + blocks.indices.reversed().filter { it != 0 }) {
            val length = blocks.getOrNull(index)?.length ?: break
            if (kept.isNotEmpty() && size + length > maxChars) break
            kept += index
            size += length
        }
        return Digest(kept.sorted().joinToString("\n\n---\n\n") { blocks[it] }, kept.size, blocks.size)
    }

    private fun own(raw: String): String {
        val typed = StyleProfile.ownText(raw)
        val text = if (typed.length >= MIN_OWN) typed else raw
        return text.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim().cut(MAX_PER_MAIL)
    }
}
