package com.fsck.k9.ui.messagelist

/** What the AI wrote for a new mail: its subject, when it gave one, and its text. */
internal data class WrittenMail(val subject: String?, val text: String)

/** The checks made on a text written or corrected by the AI. No Android code here, so it can be tested. */
internal object WritingRules {
    private const val MAX_WORDS = 1_500
    private const val MUCH_SHORTER = 0.6
    private val subjectLine = Regex("^\\W*(?:objet|sujet)\\s*:\\s*([^\\n]+)\\n*", RegexOption.IGNORE_CASE)
    private val tags = Regex("</?texte>", RegexOption.IGNORE_CASE)
    private val word = Regex("\\S+")

    /** Splits the answer of the AI, whose first line is « Objet : … ». */
    fun mail(reply: String): WrittenMail {
        val clean = reply.trim()
        val found = subjectLine.find(clean) ?: return WrittenMail(null, clean)
        val subject = found.groupValues[1].trim().trim('*', '«', '»', '"').trim()
        return WrittenMail(subject.ifEmpty { null }, clean.substring(found.range.last + 1).trim('*', ' ', '\n'))
    }

    /** The corrected text alone: the marks around the text that was sent are taken out. */
    fun corrected(reply: String): String = reply.replace(tags, "").trim()

    /** Where the words of [after] that are not in [before] stand, to show what changed. */
    fun changes(before: String, after: String): List<IntRange> {
        val old = word.findAll(before).map { it.value }.toList()
        val new = word.findAll(after).toList()
        if (old.size > MAX_WORDS || new.size > MAX_WORDS) return emptyList()
        // Plus longue suite de mots communs, dans l'ordre.
        val common = Array(old.size + 1) { IntArray(new.size + 1) }
        for (i in old.indices.reversed()) {
            for (j in new.indices.reversed()) {
                common[i][j] = if (old[i] == new[j].value) {
                    common[i + 1][j + 1] + 1
                } else {
                    maxOf(common[i + 1][j], common[i][j + 1])
                }
            }
        }
        val result = mutableListOf<IntRange>()
        var i = 0
        var j = 0
        while (j < new.size) {
            when {
                i < old.size && old[i] == new[j].value -> {
                    i++
                    j++
                }
                i < old.size && common[i + 1][j] >= common[i][j + 1] -> i++
                else -> result += new[j++].range
            }
        }
        return result
    }

    /** What the person must check before taking [after] in place of [before]. [isFix] : only mistakes were to change. */
    fun warnings(before: String, after: String, known: String, isFix: Boolean): List<String> = buildList {
        val added = StyleProfile.unknownNumbers(after, "$before\n$known")
        if (added.isNotEmpty()) add("Chiffres que tu n'as pas donnés : ${added.joinToString(", ")}")
        val lost = StyleProfile.unknownNumbers(before, after)
        if (lost.isNotEmpty()) add("Chiffres disparus de ton texte : ${lost.joinToString(", ")}")
        if (isFix && after.length < before.length * MUCH_SHORTER) add("Une partie de ton texte a disparu")
        if (before.any { it.isSurrogate() }) add("Les emojis de ton texte sont retirés")
    }
}
