package com.fsck.k9.ui.messagelist

/** Les nombres en lettres : l'IA écrit parfois « vingt-six mails » au lieu de « 26 mails ». */
internal object FrenchNumbers {
    private val small = listOf(
        "zero", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix", "onze", "douze", "treize",
        "quatorze", "quinze", "seize",
    )
    private val tens = mapOf(2 to "vingt", 3 to "trente", 4 to "quarante", 5 to "cinquante", 6 to "soixante")

    /** From 0 to 99, without accents and with hyphens everywhere. Null above. */
    fun write(n: Int): String? = when {
        n < 0 || n > 99 -> null
        n <= 16 -> small[n]
        n < 20 -> "dix-${small[n - 10]}"
        n == 80 -> "quatre-vingts"
        n > 80 -> "quatre-vingt-${write(n - 80)}"
        n >= 70 -> if (n == 71) "soixante-et-onze" else "soixante-${write(n - 60)}"
        n % 10 == 0 -> tens[n / 10]
        n % 10 == 1 -> "${tens[n / 10]}-et-un"
        else -> "${tens[n / 10]}-${small[n % 10]}"
    }

    /** The text in small letters, without accents, « vingt et un » written « vingt-et-un ». */
    fun plain(text: String): String = text.lowercase().replace(Regex("[éè]"), "e").replace(Regex("\\s+et\\s+(?=un\\b|onze\\b)"), "-et-")
}
