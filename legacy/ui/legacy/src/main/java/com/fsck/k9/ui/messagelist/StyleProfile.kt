package com.fsck.k9.ui.messagelist

/** A mail the person sent: who received it, its subject and its text. */
internal data class SentMail(val to: Set<String>, val subject: String, val text: String)

/**
 * How the person writes, worked out from the mails they sent, without the AI. It gives the AI a few habits (greeting,
 * closing, length, "tu" or "vous") and a few of their own mails to imitate. No Android code here, so it can be tested.
 */
internal class StyleProfile private constructor(
    /** The mails really used: written by the person, long enough, without quotes nor signature. */
    val mails: List<SentMail>,
    val greeting: String?,
    val closing: String?,
    val signsWith: String?,
    val medianWords: Int,
    val usesEmoji: Boolean,
) {
    val isEmpty: Boolean get() = mails.isEmpty()

    fun sentTo(address: String): List<SentMail> = mails.filter { address.lowercase() in it.to }

    /** The habits in plain French, for the AI and for the person. */
    fun habits(): List<String> = buildList {
        greeting?.let { add("Commence souvent par « $it »") }
        closing?.let { add("Finit souvent par « $it »") }
        signsWith?.let { add("Signe « $it »") }
        add("Écrit environ $medianWords mots par mail")
        add(if (usesEmoji) "Met parfois des emojis" else "Ne met presque jamais d'emojis")
    }

    /**
     * What is added to the instructions of the AI to answer [address]. The mails already sent to this person come
     * first, then those with the same "tu" or "vous" as the mail received.
     */
    fun prompt(address: String, received: String): String {
        if (isEmpty) return ""
        val same = sentTo(address)
        val own = if (same.isEmpty()) this else of(same, signsWith)
        val register = same.map { register(it.text) }.firstOrNull { it != 0 } ?: register(received)
        val others = (mails - same.toSet()).sortedByDescending { register != 0 && register(it.text) == register }
        val examples = same.take(MAX_SAME).map { it.text } +
            others.take(MAX_EXAMPLES - minOf(same.size, MAX_SAME)).map { withoutGreetedName(it.text) }
        return buildString {
            appendLine("Écris comme cette personne écrit d'habitude, pas comme un assistant. Ses habitudes :")
            own.habits().forEach { appendLine("- $it") }
            when {
                register > 0 -> appendLine("- Tutoie la personne à qui elle répond")
                register < 0 -> appendLine("- Vouvoie la personne à qui elle répond")
            }
            appendLine("Voici des mails qu'elle a écrits. Imite leur ton, leurs mots, leur longueur et leur ponctuation.")
            appendLine("Ils servent seulement pour le style : n'en reprends aucun nom, aucune date, aucun fait.")
            examples.forEach { appendLine("<exemple>\n${it.take(EXAMPLE_CHARS)}\n</exemple>") }
        }.trim()
    }

    companion object {
        private const val MIN_WORDS = 4
        private const val MAX_SAME = 3
        private const val MAX_EXAMPLES = 4
        private const val EXAMPLE_CHARS = 500
        private const val SHORT_LINE = 45

        private val icase = RegexOption.IGNORE_CASE
        private val greetings = Regex(
            "^(bonjour|bonsoir|salut|coucou|hello|hey|cher|chère|madame|monsieur)(?=[\\s,!.]|$)( à tous| à toutes| tout le monde)?",
            icase,
        )
        private val closings = Regex(
            "(bisou|bises|\\bbise\\b|\\bbizz?\\b|embrasse|à plus|a\\+|à\\+|à bientôt|à demain|à tout|à très|cordialement|" +
                "\\bcdlt\\b|\\bcdt\\b|bien à |amicalement|amitiés|bonne journée|bonne soirée|bon week|belle journée|" +
                "merci|\\bciao\\b|tchao|salutations)",
            icase,
        )
        private val informal = Regex("(?<!\\p{L})(?:(?:tu|toi|ton|ta|tes|te)(?!\\p{L})|t['’](?=\\p{L}))", icase)
        private val formal = Regex("(?<!\\p{L})(vous|votre|vos)(?!\\p{L})", icase)
        private val emoji = Regex("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]|[:;]-?[)D(P]")
        private val notWritten = Regex("^\\s*(tr|fwd?|wg)\\s*:|unsubscribe|désabonn|desabonn|désinscri", icase)

        // Où commence ce que la personne n'a pas écrit : mail cité, mail transféré, signature automatique.
        private val cuts = listOf(
            Regex("^--\\s*$", RegexOption.MULTILINE),
            Regex("^>", RegexOption.MULTILINE),
            Regex("^\\s*[-_]{5,}", RegexOption.MULTILINE),
            Regex("^(le|on)\\s[^\\n]{4,200}(\\n[^\\n]{0,150})?\\s?(a écrit|wrote)\\s*:", setOf(icase, RegexOption.MULTILINE)),
            Regex(
                "^\\W{0,2}(de|from)\\s?:[^\\n]+\\n+(\\W{0,2}(envoyé|sent|date|à|to|objet|subject)\\s?:)",
                setOf(icase, RegexOption.MULTILINE),
            ),
            Regex(
                "^(envoyé (de|depuis|à partir)|sent from|obtenir outlook|télécharger outlook)",
                setOf(icase, RegexOption.MULTILINE),
            ),
        )

        /** Only what the person typed: no quoted mail, no signature. */
        fun ownText(raw: String, signature: String = ""): String {
            var text = raw.replace("\r\n", "\n").replace('\r', '\n').replace('\u00A0', ' ')
            val mark = signature.replace("\r\n", "\n").trim()
            if (mark.length > 2) text = text.substringBefore(mark)
            val end = cuts.mapNotNull { it.find(text)?.range?.first }.minOrNull() ?: text.length
            return text.substring(0, end).lines().joinToString("\n") { it.trim() }
                .replace(Regex("\\n{3,}"), "\n\n").trim()
        }

        /** Above 0 for a text that says "tu", below 0 for "vous", 0 when it cannot be known. */
        fun register(text: String): Int = informal.findAll(text).count().compareTo(formal.findAll(text).count())

        /** Numbers of the draft found neither in the mail nor in the idea: the person should check them. */
        fun unknownNumbers(draft: String, known: String): List<String> {
            val number = Regex("\\d+")
            val given = number.findAll(known).map { it.value.trimStart('0') }.toSet()
            return number.findAll(draft).map { it.value }.distinct().filter { it.trimStart('0') !in given }.toList()
        }

        /** [sent] is newest first; its texts come from [ownText]. [name] is the name of the person, if known. */
        fun of(sent: List<SentMail>, name: String?): StyleProfile {
            val mails = sent.filter {
                words(it.text) >= MIN_WORDS && !notWritten.containsMatchIn(it.subject) &&
                    !notWritten.containsMatchIn(it.text)
            }.distinctBy { it.text }
            val names = name.orEmpty().lowercase().split(' ', '-').filter { it.length > 1 }.toSet()
            val ends = mails.map { ending(it.text, names) }
            return StyleProfile(
                mails = mails,
                greeting = usual(mails.map { greetings.find(it.text)?.value }),
                closing = usual(ends.map { it.first }),
                signsWith = usual(ends.map { it.second }),
                medianWords = mails.map { words(it.text) }.sorted().let { if (it.isEmpty()) 0 else it[it.size / 2] },
                usesEmoji = mails.count { emoji.containsMatchIn(it.text) } * 4 >= maxOf(mails.size, 1),
            )
        }

        private fun words(text: String) = text.split(Regex("\\s+")).count { it.isNotBlank() }

        /** The most frequent value, when it is there in at least a third of the mails. */
        private fun usual(values: List<String?>): String? {
            val best = values.filterNotNull().groupBy { it.lowercase() }.maxByOrNull { it.value.size } ?: return null
            return best.value.first().takeIf { best.value.size * 3 >= values.size }
        }

        /** The closing and the name written at the end of a mail. */
        private fun ending(text: String, names: Set<String>): Pair<String?, String?> {
            val lines = text.lines().filter { it.isNotBlank() }
            if (lines.size < 2) return null to null
            val last = lines.last()
            val isName = last.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotBlank() }
                .let { it.isNotEmpty() && it.size <= 3 && it.any { word -> word in names } }
            val closing = (if (isName) lines[lines.size - 2] else last)
                .takeIf { it.length <= SHORT_LINE && !it.endsWith('?') && closings.containsMatchIn(it) }
            return closing?.trimEnd(',', '.', ' ') to last.takeIf { isName }
        }

        /** « Salut Paul, » devient « Salut, » : l'IA ne doit pas saluer Paul dans un mail pour quelqu'un d'autre. */
        private fun withoutGreetedName(text: String): String {
            val first = text.lineSequence().first()
            val hello = greetings.find(first) ?: return text
            return if (first.length <= SHORT_LINE) hello.value + "," + text.removePrefix(first) else text
        }
    }
}
