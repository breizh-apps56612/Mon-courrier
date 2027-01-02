package com.fsck.k9.ui.messagelist

/**
 * The questions the app answers alone, at once and without a mistake: counting mails, opening a screen, a calculation, the
 * date. Everything else goes to the AI: when one word is not understood here, this does not answer.
 */
internal object AssistantRouter {
    sealed interface Way {
        class Count(val request: AssistantMailFacts.Request) : Way
        class Screen(val card: ProposedAction) : Way
        class Say(val text: String) : Way
    }

    private val count = Regex("^(?:dis moi )?(?:combien|nombre)\\b.*\\b(?:mails?|messages?|courriels?)\\b")
    private val unread = Regex("\\b(non|pas|pas encore) lus?\\b")
    private val countWords = setOf(
        "dis", "moi", "combien", "nombre", "j", "ai", "je", "ai", "de", "d", "mail", "mails", "message", "messages", "courriel", "courriels", "non", "pas",
        "encore", "lu", "lus", "il", "y", "a", "t", "est", "ce", "que", "qu", "en", "tout", "au", "total", "sont", "reste", "recu", "recus", "ma", "boite", "dans", "stp",
    )
    private val open = Regex("^(?:ouvre|ouvrir|affiche|va dans|emmene moi dans)(?: moi)? (?:(?:les|la|le|l|mes|ma|mon) )?(.+)$")
    private val sum = Regex("^(?:combien (?:font|fait)|calcule|ca fait combien)?[ :]*([\\d ,.()+*x×/÷-]+)[ =?]*$")
    private val today = Regex("^(?:on est |nous sommes )?(?:quel jour(?: on est| sommes nous| est on)?|quelle date(?: on est| sommes nous)?|on est quel jour|on est le combien|quelle est la date(?: du jour| d aujourd hui)?)(?: aujourd hui)?$")
    private val whichDay = Regex("\\b(?:on (?:est|sera|etait) le combien|(?:c est|ca fait|ca tombe) (?:le combien|quelle date|quel jour|quand)|quelle date|quel jour|le combien)\\b")
    private val dayWords = setOf("c", "est", "on", "sera", "etait", "ca", "tombe", "fait", "a", "la", "le", "et", "serons", "nous", "de", "du")
    private val iso = Regex(" \\(\\d{4}-\\d{2}-\\d{2}\\)")
    private val separator = Regex("[^\\p{L}\\p{N}]+")

    /** Null when the AI must answer. [from] gives the sender named in a question, see [AssistantMailFacts.fromQuestion]. */
    fun of(question: String, from: (String) -> AssistantMailFacts.Request?, screen: (String) -> ProposedAction?, now: Long = System.currentTimeMillis()): Way? {
        val plain = TodoRules.plain(question).trim()
        val words = plain.split(separator).filter { it.isNotEmpty() }
        val flat = words.joinToString(" ")
        if (today.matches(flat)) {
            return Way.Say("Nous sommes le ${java.text.SimpleDateFormat("EEEE d MMMM yyyy", java.util.Locale.FRENCH).format(java.util.Date(now))}.")
        }
        sum.matchEntire(plain)?.groupValues?.get(1)?.trim()?.takeIf { Regex("\\d\\s*[+*x×/÷-]\\s*[\\d(]").containsMatchIn(it) }?.let { written ->
            val asked = written.replace(Regex("[x×]"), "*").replace('÷', '/')
            ExactMath.compute(asked)?.let { return Way.Say("$written = ${ExactMath.write(it)}") }
        }
        // « Mardi prochain, on est le combien ? » : rien d'autre que le jour et la question.
        if (whichDay.containsMatchIn(flat)) AssistantDates.told(question, now).takeIf { it.isNotEmpty() && '\n' !in it }?.let { told ->
            val moment = told.substringAfter("« ").substringBefore(" »")
            if (whichDay.replace(flat, " ").replace(TodoRules.plain(moment).split(separator).joinToString(" "), " ").split(' ').all { it.isBlank() || it in dayWords }) {
                val date = told.substringAfter("» : ").replace(iso, "")
                return Way.Say("${moment.replaceFirstChar { it.uppercase() }}, c'est ${if (date.startsWith("du ")) "" else "le "}$date.")
            }
        }
        if (count.containsMatchIn(flat)) {
            val isUnread = unread.containsMatchIn(flat)
            val rest = words.filter { it !in countWords }
            if (rest.isEmpty()) return if (isUnread) Way.Count(AssistantMailFacts.Request(unread = true)) else null
            // Un nom et rien d'autre : « combien de mails de Sophie ? ».
            val request = from(question)?.takeIf { it.from.isNotEmpty() } ?: return null
            val named = TodoRules.plain(request.from).split(separator)
            return if (rest.all { it in named }) Way.Count(request.copy(unread = isUnread)) else null
        }
        open.matchEntire(flat)?.groupValues?.get(1)?.let { name -> screen(name)?.let { return Way.Screen(it) } }
        return null
    }
}
