package com.fsck.k9.ui.messagelist

/** The card of one mail: what it says in one sentence of the AI, and the sums and dates written in it. */
internal data class MailCard(
    val sentence: String,
    val amounts: List<String> = emptyList(),
    val dates: List<String> = emptyList(),
    /** File, customer or parcel numbers. Null in the cards written before they were kept. */
    val numbers: List<String>? = null,
    /** The drawer this mail was put in, and what was kept of it. Null in the cards written before the drawers. */
    val conclusion: Conclusion? = null,
) {
    /** The figures of the card, in a few words, for the AI. */
    val figures: String
        get() = listOf("montants" to amounts, "dates" to dates, "numéros" to numbers.orEmpty()).filter { it.second.isNotEmpty() }
            .joinToString(" ; ") { (name, list) -> "$name : ${list.take(MAX_SHOWN).joinToString(", ")}" }
            .let { all -> listOfNotNull(conclusion?.takeIf { it.drawer.isMoney }?.told, all.ifEmpty { null }).joinToString(" ; ") }

    /** Every word is in the card, accents ignored. */
    fun holds(words: List<String>): Boolean {
        val tokens = FileTerms.fold("$sentence ${amounts.joinToString(" ")} ${dates.joinToString(" ")} ${numbers.orEmpty().joinToString(" ")}").split(notWord)
        return words.all { word -> tokens.any { AssistantFigures.startsLike(it, word) } }
    }

    private companion object {
        const val MAX_SHOWN = 3
        val notWord = Regex("[^\\p{L}\\p{N}]+")
    }
}
