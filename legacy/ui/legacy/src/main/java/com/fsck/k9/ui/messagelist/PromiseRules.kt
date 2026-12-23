package com.fsck.k9.ui.messagelist

import java.util.Calendar

/** A mail the person sent. [to] holds the addresses in lower case; [ref] finds the mail again. */
internal data class SentLetter(val ref: String, val to: List<String>, val name: String, val subject: String, val text: String, val date: Long)

/** The mails received, without their text: who, about what, when. */
internal data class ReceivedLetter(val from: String, val subject: String, val date: Long)

/** Something between the person and someone else that is still open. [quote] is the sentence of the sent mail. */
internal data class Pledge(val kind: Kind, val letter: SentLetter, val quote: String, val due: Long) {
    enum class Kind { PROMISE, NO_ANSWER }

    val key: String get() = "${kind.name}:${letter.ref}"
}

/**
 * What the AI found in one sent mail, each time a sentence of that mail or nothing. [day] is the day it understood
 * for the promise.
 */
internal data class LetterReading(val promise: String?, val day: Long?, val question: String?)

/**
 * « Parole donnée »: what the person promised in the mails they sent, and the questions nobody answered. A promise is
 * over as soon as another mail leaves for the same person. No Android code here, so it can be tested.
 */
internal object PromiseRules {
    private const val MAX_AGE_DAYS = 45
    private const val SILENCE_DAYS = 5
    private const val VAGUE_DAYS = 3
    private const val WEEK_DAYS = 5
    private const val NEXT_WEEK_DAYS = 11
    private const val MAX_PEOPLE = 3
    private const val MAX_QUOTE = 160
    private const val DAYS_IN_WEEK = 7

    private const val DO = "envoie|enverrai|transmets|transmettrai|rappelle|rappellerai|ramene|ramenerai|apporte|apporterai|" +
        "donne|donnerai|renvoie|renverrai|rembourse|rembourserai|redis|redirai|dis|dirai|confirme|confirmerai|" +
        "tiens au courant|tiendrai au courant|reponds|repondrai|prepare|preparerai|fais|ferai|paie|paierai|vire|virerai|" +
        "appelle|appellerai|depose|deposerai|poste|posterai"
    private val promise = Regex(
        "\\bje (te|t.|vous|le|la|les|l.) ?((le|la|les|l.|en|y) ?)?($DO)\\b|" +
            "\\bje (m.en occupe(rai)?|m.occupe(rai)? de|reviens vers|reviendrai vers|vais (te|t.|vous|m.en|m.occuper|le|la|les|l.) ?\\w+)|" +
            "\\bje (ferai|passerai|enverrai|rappellerai|apporterai|appellerai|reglerai|paierai|preparerai) ",
    )
    private val sure = Regex("\\b\\w+rai\\b|m.en occupe|reviens vers|\\bje vais\\b")
    private val soon = Regex("des que (possible|je peux|j.ai)|bientot|rapidement|au plus vite|dans la journee|tout a l.heure")
    private val weekend = Regex("(ce|le) week-?end")
    private val thisWeek = Regex("(cette|dans la|courant|fin de) semaine")
    private val weekdays = listOf("dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi")
    private val nextWeek = Regex("(la )?semaine prochaine|debut de semaine")
    private val weekday = Regex("\\b(dimanche|lundi|mardi|mercredi|jeudi|vendredi|samedi)\\b")
    private val tonight = Regex("ce soir|cet apres-midi|aujourd.hui")

    // « Je t'envoie ci-joint », « je te dis merci », « si tu veux » : rien n'est promis.
    private val notPromise = Regex(
        "ci[- ]joint|piece jointe|\\ben pj\\b|\\bvoici\\b|\\bsi (tu|vous|besoin|jamais)\\b|\\bne [^.]{0,20}\\b(pas|plus|rien)\\b|\\bn.[^.]{0,20}\\b(pas|plus|rien)\\b|" +
            "dis (merci|bravo|que|pas)|fais (confiance|de gros|un gros|des|plein)|envoie (des|de gros|plein de|mille) (bisous|bises|baisers|calins)|" +
            "je (te|vous) (appelle|confirme) (que|avoir|ma|mon|la|le|bien)|rappelle que|\\?$",
    )
    private val offer = Regex("\\bsi (tu|vous|besoin|jamais|ca t|ca v)|\\?\\s*$")
    private val request = Regex(
        "\\b(peux|pourrais|veux)[- ]tu|(pouvez|pourriez|voulez)[- ]vous|j.attends (ta|votre|de tes|de vos)|dans l.attente de|" +
            "merci de (me|nous|bien vouloir)|dis[- ]moi|dites[- ]moi|tiens[- ]moi|tenez[- ]moi",
    )
    private val politeQuestion = Regex("^((salut|bonjour|coucou|hello)[^?]{0,20}[,!] ?)?(comment )?((tu|vous) )?(ca|vas|allez|va)[^?]{0,20}\\?$|^(n.est[- ]ce pas|non|d.accord|ok|hein) ?\\?$")
    private val noReply = Regex("no-?reply|ne-?pas-?repondre|donotreply|mailer-daemon")
    private val bigHosts = Regex(
        "gmail|googlemail|orange|wanadoo|free|laposte|sfr|neuf|bbox|outlook|hotmail|live|msn|yahoo|icloud|me|gmx|proton(mail)?|numericable",
    )
    private val prefix = Regex("^((re|tr|fwd?|fw|rep) ?: ?)+")

    /** The sent mails that may still leave something open: the last one to each person. */
    fun candidates(sent: List<SentLetter>, now: Long): List<SentLetter> {
        val recent = sent.filter { now - it.date <= MAX_AGE_DAYS * TodoRules.DAY_MS && it.date <= now }.sortedByDescending { it.date }
        return recent.filter { letter ->
            letter.to.size in 1..MAX_PEOPLE && letter.to.none { noReply.containsMatchIn(it) } &&
                // Un autre mail est parti depuis vers la même personne : l'histoire a continué.
                recent.none { it.date > letter.date && it.to.any(letter.to::contains) }
        }
    }

    /** [read] holds what the AI found in the mails it has read; the words of the rules serve only for the others. */
    fun find(
        sent: List<SentLetter>,
        received: List<ReceivedLetter>,
        now: Long,
        read: Map<String, LetterReading> = emptyMap(),
    ): List<Pledge> = candidates(sent, now).mapNotNull { letter ->
        val reading = read[letter.ref]
        val promise = if (reading == null) promiseOf(letter) else promiseOf(letter, reading)
        promise?.takeIf { it.due <= now } ?: silenceOf(letter, received, now, reading)
    }

    private fun promiseOf(letter: SentLetter, reading: LetterReading): Pledge? {
        // Une offre (« si tu veux ») ou une question n'engage à rien, même si l'IA y a vu une promesse.
        val quote = reading.promise?.takeUnless { offer.containsMatchIn(TodoRules.plain(it)) } ?: return null
        val due = reading.day?.takeIf { it >= TodoRules.startOfDay(letter.date) }
            ?: dueOf(TodoRules.plain(quote), letter.date)
            ?: (letter.date + VAGUE_DAYS * TodoRules.DAY_MS)
        return Pledge(Pledge.Kind.PROMISE, letter, quote.take(MAX_QUOTE), due)
    }

    /**
     * Reads « PROMESSE: … », « POUR: … » and « QUESTION: … ». A sentence that is not in the mail is thrown away.
     * Null when the answer has none of these lines.
     */
    fun parse(reply: String, letter: SentLetter): LetterReading? {
        fun line(name: String) = reply.lines().map { it.replace("*", "").trim() }
            .firstOrNull { TodoRules.plain(it).startsWith("$name:") || TodoRules.plain(it).startsWith("$name :") }
            ?.substringAfter(':')?.trim()?.trim('"', '«', '»', ' ', '\u00a0')
        fun squeeze(text: String) = TodoRules.plain(text).filter { it.isLetterOrDigit() }
        val body = squeeze(letter.text)
        fun quoted(value: String?) = value?.takeIf { squeeze(it).let { said -> said.length >= MIN_QUOTE && said in body } }
        val promise = line("promesse")
        val question = line("question")
        if (promise == null && question == null) return null
        val day = line("pour")?.let { TodoRules.dates(TodoRules.plain(it), letter.date).firstOrNull()?.at }
        return LetterReading(quoted(promise), day?.let(TodoRules::startOfDay), quoted(question))
    }

    private fun sentences(text: String) = TodoRules.ownText(text).split(Regex("(?<=[.!?])\\s+|\\n+"))
        .map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }

    /** The first promise of a sent mail. Its [Pledge.due] is when it should have been kept. */
    fun promiseOf(letter: SentLetter): Pledge? = sentences(letter.text).firstNotNullOfOrNull { sentence ->
        val plain = TodoRules.plain(sentence)
        if (!promise.containsMatchIn(plain) || notPromise.containsMatchIn(plain)) return@firstNotNullOfOrNull null
        val due = dueOf(plain, letter.date) ?: return@firstNotNullOfOrNull null
        Pledge(Pledge.Kind.PROMISE, letter, sentence.take(MAX_QUOTE), due)
    }

    private fun dueOf(plain: String, sent: Long): Long? {
        fun after(days: Int) = Calendar.getInstance().apply {
            timeInMillis = TodoRules.startOfDay(sent)
            add(Calendar.DAY_OF_YEAR, days)
        }.timeInMillis
        val date = TodoRules.dates(plain, sent).firstOrNull { it.at >= TodoRules.startOfDay(sent) }
        return when {
            date != null -> TodoRules.startOfDay(date.at)
            weekend.containsMatchIn(plain) -> after(daysTo(Calendar.MONDAY, sent))
            nextWeek.containsMatchIn(plain) -> after(NEXT_WEEK_DAYS)
            thisWeek.containsMatchIn(plain) -> after(WEEK_DAYS)
            weekday.containsMatchIn(plain) -> after(daysTo(weekdays.indexOf(weekday.find(plain)?.value) + 1, sent))
            tonight.containsMatchIn(plain) -> after(1)
            soon.containsMatchIn(plain) || sure.containsMatchIn(plain) -> after(VAGUE_DAYS)
            // « Je t'envoie le plan » sans aucune date : c'est peut-être déjà fait.
            else -> null
        }
    }

    /** Days until the next [wanted] day of the week, a full week when it is today. */
    private fun daysTo(wanted: Int, at: Long): Int {
        val day = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.DAY_OF_WEEK)
        return ((wanted - day + DAYS_IN_WEEK) % DAYS_IN_WEEK).let { if (it == 0) DAYS_IN_WEEK else it }
    }

    private fun silenceOf(letter: SentLetter, received: List<ReceivedLetter>, now: Long, reading: LetterReading?): Pledge? {
        if (now - letter.date < SILENCE_DAYS * TodoRules.DAY_MS) return null
        val asked = if (reading != null) reading.question else sentences(letter.text).let { all ->
            all.firstOrNull { it.endsWith("?") && !politeQuestion.matches(TodoRules.plain(it)) && "http" !in it }
                ?: all.firstOrNull { request.containsMatchIn(TodoRules.plain(it)) }
        }
        if (asked == null) return null
        val subject = topic(letter.subject)
        val hosts = letter.to.map { it.substringAfter('@') }.filterNot { bigHosts.matches(it.substringBeforeLast('.')) }
        val isAnswered = received.any {
            it.date > letter.date && (it.from in letter.to || it.from.substringAfter('@') in hosts ||
                (subject.length > MIN_TOPIC && topic(it.subject) == subject))
        }
        return if (isAnswered) null else Pledge(Pledge.Kind.NO_ANSWER, letter, asked.take(MAX_QUOTE), letter.date)
    }

    private fun topic(subject: String) = TodoRules.plain(subject).trim().replace(prefix, "").trim()

    /** True for a mail written with « vous ». */
    fun isFormal(text: String): Boolean {
        val plain = TodoRules.plain(text)
        return Regex("\\b(vous|votre|vos)\\b").findAll(plain).count() > Regex("\\b(tu|te|toi|ton|ta|tes)\\b|\\bt'").findAll(plain).count()
    }

    fun days(from: Long, now: Long): Int = ((now - from) / TodoRules.DAY_MS).toInt()

    private const val MIN_TOPIC = 5
    private const val MIN_QUOTE = 8
}
