package com.fsck.k9.ui.messagelist

import java.text.Normalizer
import java.util.Calendar

/**
 * What is looked for in the attachments: words, and maybe a month or a year. « juin 2006 » is found when it is
 * written in the file (« juin 2006 », « 12/06/2006 », « 2006-06 »…) or when the mail came at that time.
 */
internal class FileTerms(
    /** Words without accents. */
    val words: List<String>,
    /** What is shown to the person, with the accents they wrote. */
    val label: String,
    private val date: Regex?,
    private val start: Long?,
    private val end: Long?,
    private val pdfOnly: Boolean,
) {
    private val wordRegexes = words.map { Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(stemOf(it))) }
    private val phrase = if (words.size > 1) {
        Regex(
            "(^|[^\\p{L}\\p{N}])" + words.joinToString("[^\\p{L}\\p{N}]+") { Regex.escape(it) } + "($|[^\\p{L}\\p{N}])",
        )
    } else {
        null
    }
    private val hasPeriod = start != null || end != null

    private fun inPeriod(at: Long) = hasPeriod && (start == null || at >= start) && (end == null || at < end)

    fun acceptsType(name: String, mime: String) =
        !pdfOnly || mime.contains("pdf", ignoreCase = true) || name.endsWith(".pdf", ignoreCase = true)

    /** A mail: every word in its text, and the date written in it or the mail received at that time. */
    fun matchesMail(foldedText: String, receivedAt: Long): Boolean =
        wordRegexes.all { it.containsMatchIn(foldedText) } &&
            (!hasPeriod || inPeriod(receivedAt) || date?.containsMatchIn(foldedText) == true)

    class Match(
        val complete: Boolean,
        /** At least one thing was found in the file itself, not only in the mail that brought it. */
        val own: Boolean,
        val score: Int,
        /** Share of what was asked that is in the file itself, from 0 to 1. */
        val ownShare: Float,
        val snippet: String,
    )

    /** [mail] is the sender and the subject of the mail that brought the file. */
    fun match(name: String, content: String, mail: String, receivedAt: Long): Match? {
        val foldedName = fold(name)
        val foldedContent = fold(content)
        val foldedMail = fold(mail)
        var score = 0
        var found = 0
        var own = 0
        var at = -1
        for (regex in wordRegexes) {
            val inContent = regex.find(foldedContent)
            when {
                regex.containsMatchIn(foldedName) -> { score += 4; own++; found++ }
                inContent != null -> { score += 2; own++; found++ }
                regex.containsMatchIn(foldedMail) -> { score += 1; found++ }
            }
            if (at < 0 && inContent != null) at = inContent.range.first
        }
        var asked = words.size
        if (hasPeriod) {
            asked++
            val inContent = date?.find(foldedContent)
            when {
                date?.containsMatchIn(foldedName) == true -> { score += 6; own++; found++ }
                inContent != null -> { score += 5; own++; found++ }
                inPeriod(receivedAt) -> { score += 1; found++ }
            }
            if (inContent != null && (at < 0 || words.isEmpty())) at = inContent.range.first
        }
        if (phrase != null) {
            if (phrase.containsMatchIn(foldedName)) score += 20
            phrase.find(foldedContent)?.let {
                score += 12
                at = it.range.first
            }
        }
        if (found == 0) return null
        return Match(found == asked, own > 0, score, own.toFloat() / asked, if (at < 0) "" else snippet(content, at))
    }

    private fun snippet(content: String, at: Int): String {
        var from = (at - SNIPPET_BEFORE).coerceAtLeast(0)
        var to = (at + SNIPPET_AFTER).coerceAtMost(content.length)
        // On ne coupe pas les mots en deux.
        while (from > 0 && from < at && content[from - 1] != ' ') from++
        while (to < content.length && to > at + 1 && content[to] != ' ') to--
        return (if (from > 0) "…" else "") + content.substring(from, to).trim() + (if (to < content.length) "…" else "")
    }

    companion object {
        private const val SNIPPET_BEFORE = 50
        private const val SNIPPET_AFTER = 90

        private val months = listOf(
            "janvier", "fevrier", "mars", "avril", "mai", "juin",
            "juillet", "aout", "septembre", "octobre", "novembre", "decembre",
        )

        /** Words of the request itself, that are not what is looked for. */
        private val requestWords = setOf(
            "comment", "ca", "cela", "peux", "peut", "pouvez", "peus", "pas", "fouille", "fouiller", "fouilles", "fouillez",
            "recherche", "recherches", "rechercher", "cherches", "cherchez", "trouves", "trouvez", "regarde", "regarder",
            "contient", "contiennent", "contenant", "contenu", "contenus", "parle", "parlent", "parlant", "dedans",
            "interieur", "ou", "mot", "mots", "texte", "date", "dates", "datant", "annee", "an", "quel", "quelle", "quels",
            "quelles", "combien", "liste", "lister", "veux", "voudrais", "faut", "faudrait", "dois", "doit", "etre", "avoir",
            "stp", "svp", "plait", "merci", "bonjour", "salut", "aussi", "encore", "meme", "si", "oui", "non", "ok", "alors",
            "donc", "mais", "car", "ne", "n", "c", "s", "t", "m", "qu", "se", "te", "lui", "fait", "fais", "faire", "aller",
            "va", "vas", "jointe", "jointes", "joint", "joints", "piece", "pieces", "ouvre", "ouvrir", "lis", "lire", "lit",
            "resume", "resumer", "sais", "sait", "savoir", "acceder", "acces", "directement", "chaque", "toute", "autre",
            "autres", "boite", "assistant", "pourquoi", "nom", "nomme", "appelle", "scan", "scans", "doc", "docs", "la",
        )

        private val mention = Regex(
            "\\b(pieces?[ -]?jointes?|pj|pdf|fichiers?|documents?|docs?|attachements?|scans?)\\b",
        )
        private val otherWork = Regex(
            "supprim|effac|archiv|marqu|filtr|\\bregles?\\b|\\b(ranger?|classer|trier?)\\b|desabonn|poubelle|corbeille|nettoy|nettoi",
        )
        private val searchVerb = Regex("cherch|trouv|fouill|montre|\\bou (est|sont)\\b")

        /** The question is about what is in the attachments (and asks for nothing else, such as deleting). */
        fun isAboutFiles(question: String): Boolean {
            val q = fold(question)
            return mention.containsMatchIn(q) && !otherWork.containsMatchIn(q)
        }

        private val content = Regex(
            "\\b(resume|dit|disent|dis moi|contient|parle|explique|combien|quand|quels?|quelles?|qui|quoi|pourquoi|comment|est ce|montant|lis|lire|traduis)\\b",
        )

        /** « Que dit le PDF de la mairie ? » : the person wants the answer, not the list of the files. */
        fun asksContent(question: String): Boolean {
            val q = fold(question).replace('-', ' ')
            return isAboutFiles(question) && !searchVerb.containsMatchIn(q) && !canDo.containsMatchIn(q) && content.containsMatchIn(q)
        }

        // « Comment ça, tu peux pas fouiller en pièce jointe ? », « quels fichiers parlent de juin 2006 ? »
        private val canDo = Regex("\\btu (ne )?(peux|sais)\\b|\\b(quels?|quelles?|combien (de|d.|j.ai de)) (sont les |mes )?(pieces?|pj|pdf|fichiers?|documents?|docs?)\\b")

        fun asksOtherWork(question: String) = otherWork.containsMatchIn(fold(question))

        /** An earlier question whose words can be used again (« et dans les pièces jointes ? »). */
        fun isSearch(question: String): Boolean {
            val q = fold(question)
            return !otherWork.containsMatchIn(q) &&
                (searchVerb.containsMatchIn(q) || Regex("\\b(19|20)\\d\\d\\b").containsMatchIn(q))
        }

        /** Reads what is looked for in a sentence; null when it says nothing to look for. */
        fun of(question: String): FileTerms? {
            var text = fold(question).replace(Regex("pieces?[ -]?jointes?"), " pj ")
            // « 12/06/2006 » et « 06/2006 » deviennent « 12 juin 2006 » et « juin 2006 ».
            text = Regex("(?<![\\d/.])(?:(\\d{1,2})[/.\\-])?(\\d{1,2})[/.\\-](20\\d\\d)(?!\\d)").replace(text) { m ->
                val month = m.groupValues[2].toInt()
                if (month in 1..12) "${m.groupValues[1]} ${months[month - 1]} ${m.groupValues[3]}" else m.value
            }
            // Un point ou un tiret collé à la fin d'un mot n'en fait pas partie.
            text = text.replace(Regex("[.\\-]+(?=[^a-z0-9]|$)"), " ").replace('_', ' ')
            val query = SmartSearch.parse(text)
            val words = query.words.filter { it !in requestWords && it != "pj" }
            if (words.isEmpty() && query.start == null) return null

            val explicitYear = Regex("\\b20\\d\\d\\b").containsMatchIn(text)
            val startAt = query.start?.let { Calendar.getInstance().apply { timeInMillis = it } }
            val year = startAt?.get(Calendar.YEAR)
            val month = query.monthWord?.let { months.indexOf(it) + 1 }
            val date = when {
                year == null -> null
                month != null -> monthRegex(month, year, explicitYear)
                explicitYear -> Regex("(^|\\D)$year(\\D|$)")
                else -> null
            }
            val period = when {
                month == null && explicitYear -> year.toString()
                month != null -> frenchMonth(month) + if (explicitYear) " $year" else ""
                else -> query.periodLabel
            }
            val written = Regex("[\\p{L}\\p{N}@.\\-]+").findAll(question).map { it.value.trim('.', '-') }
                .associateBy { fold(it) }
            val label = (words.map { written[it] ?: it } + listOfNotNull(period)).joinToString(" ")
            return FileTerms(
                words = words,
                label = label,
                date = date,
                start = query.start,
                end = query.end,
                pdfOnly = Regex("\\bpdf\\b").containsMatchIn(text),
            )
        }

        private fun frenchMonth(month: Int) = when (month) {
            2 -> "février"
            8 -> "août"
            12 -> "décembre"
            else -> months[month - 1]
        }

        private fun monthRegex(month: Int, year: Int, explicitYear: Boolean): Regex {
            val name = months[month - 1]
            val short = "%02d".format(year % 100)
            val forms = mutableListOf(
                "$name[\\s._/\\-]*$year",
                "(^|\\D)0?$month[/._\\-]$year(\\D|$)",
                "(^|\\D)$year[/._\\-]0?$month(\\D|$)",
                "(^|\\D)\\d{1,2}[/.\\-]0?$month[/.\\-]$short(\\D|$)",
            )
            // « la facture de novembre » : le nom du mois suffit quand l'année n'est pas dite.
            if (!explicitYear) forms += "(^|[^\\p{L}])$name($|[^\\p{L}])"
            return Regex(forms.joinToString("|"))
        }

        private fun stemOf(word: String) = if (word.length > 4) word.trimEnd('s', 'x') else word

        /** Lower case without accents, keeping the same length so that positions stay valid in the original. */
        fun fold(text: String): String {
            val out = CharArray(text.length)
            for (i in text.indices) {
                val c = text[i]
                out[i] = if (c.code < 128) {
                    c.lowercaseChar()
                } else {
                    Normalizer.normalize(c.toString(), Normalizer.Form.NFD).first().lowercaseChar()
                }
            }
            return String(out)
        }
    }
}
