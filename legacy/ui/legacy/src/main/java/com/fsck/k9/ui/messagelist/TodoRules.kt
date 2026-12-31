package com.fsck.k9.ui.messagelist

import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

/** The three kinds of things to do that a mail can ask for. [code] is the word the AI writes. */
internal enum class TodoKind(val label: String, val code: String) {
    PAY("À payer", "PAYER"),
    MEETING("Rendez-vous", "RDV"),
    REPLY("Réponse attendue", "REPONDRE"),
}

/** One thing to do: a deadline or a time ([due], `null` when the mail gives none), an amount, and what is asked. */
internal data class TodoFact(
    val kind: TodoKind,
    val due: Long? = null,
    val hasTime: Boolean = false,
    val amount: String = "",
    val what: String = "",
)

/** What is known of the mail itself, besides its text. */
internal data class TodoSource(
    val subject: String,
    val text: String,
    val sent: Long,
    /** Written by a real person (category « Personnes »). */
    val isPerson: Boolean,
    /** An advert or a social network. */
    val isAd: Boolean,
    /** Sent by an address that cannot be answered. */
    val isNoReply: Boolean,
)

/**
 * Finds what a mail asks for, from its words: a bill to pay, an appointment, an answer someone waits for. No Android
 * code here, and no AI: the AI only checks and completes what is found (see [MailTodo]).
 */
internal object TodoRules {
    const val DAY_MS = 86_400_000L
    private const val REPLY_DAYS = 30
    private const val UNDATED_BILL_DAYS = 45
    private const val LATE_BILL_DAYS = 10
    private const val NEAR = 120
    private const val EXCERPT_START = 600
    private const val EXCERPT_AROUND = 200

    private val accents = Regex("\\p{Mn}+")

    private val months = listOf(
        "janvier", "fevrier", "mars", "avril", "mai", "juin",
        "juillet", "aout", "septembre", "octobre", "novembre", "decembre",
    )
    private val weekdays = listOf("dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi")

    private val alreadyPaid = Regex(
        "(sera|seront|est|sont|a ete|ete) (automatiquement )?prelevee?s?|prelevement (automatique|aura lieu|sera)|" +
            "recu de (votre |ton )?paiement|" +
            "(paiement|reglement) (a (bien )?ete |est )?(bien )?(recu|accepte|effectue|confirme|valide)|" +
            "acquittee?|deja (ete )?(payee?|reglee?)|merci pour (votre|ton) (paiement|reglement)|" +
            "rien a (payer|regler)",
    )
    private val payslip = Regex("(bulletin|fiche|feuille)s? de (paie|paye|salaire)|(votre|ton) salaire|salaire net")
    private val toPay = Regex(
        "(reste|net|montant|somme|solde|facture|total)( ttc)? a (payer|regler)|a (payer|regler) (avant|d.ici|au plus tard|pour le|sous)|" +
            "merci de (bien vouloir )?(regler|payer|proceder au (reglement|paiement))|" +
            "(payer|regler|reglement|paiement)[^.!?]{0,60}(avant le|au plus tard|d.ici le)|" +
            "(date limite|echeance) d[eu] (paiement|reglement)|date d.echeance|" +
            "(facture|loyer|cotisation)[^.!?]{0,30}impayee?|(en )?attente de (votre |ton )?(paiement|reglement)|" +
            "relance (de |pour )?(la |votre )?(facture|paiement)",
    )
    private val deadline = Regex("avant le|au plus tard|d.ici|date limite|echeance|pour le")
    private val meeting = Regex(
        "(?<!prendre )(?<!prenez )(?<!prendre un )(?<!prise de )(rendez[- ]vous|\\brdv\\b)|convocation|convoquee?|" +
            "\\breunion\\b|consultation|entretien|on se (retrouve|voit)|assemblee generale|vous attend(ons|rons)?",
    )
    private val sureMeeting = Regex("(votre|ton|rappel d[eu]) (rendez[- ]vous|rdv)|convocation")
    private val cancelled = Regex("(rendez[- ]vous|rdv|reunion)[^.!?]{0,40}annulee?")
    private val request = Regex(
        "(peux|pourrais|veux|voudrais)[- ]tu|(pouvez|pourriez|voulez)[- ]vous|tu (peux|pourrais) |vous pouvez me |" +
            "dis[- ]moi|dites[- ]moi|tiens[- ]moi au courant|tenez[- ]moi au courant|" +
            "j.attends (ta|votre|de tes|de vos)|(dans l.)?attente de (ta|votre) (reponse|retour)|" +
            "merci de (me |nous )?(repondre|confirmer|dire|renvoyer|retourner)|reponds[- ]moi|repondez[- ]moi",
    )
    private val smallTalk = Regex("^((salut|bonjour|coucou|hello)[^?]{0,20}[,!]? )?(comment )?((tu|vous) )?(ca|va|vas|allez|allez-vous|ca va)( bien| va)?( tu| vous)? ?\\?$")
    private val quoted = Regex(
        "(?m)^>.*$|\\ble [^\\n]{5,120} a ecrit ?:|-{2,} ?(message d.origine|original message|message transfere)",
    )

    private val written = Regex("\\b(\\d{1,2})(?:er)? (${months.joinToString("|")})\\b(?: (\\d{4}))?")
    private val numeric = Regex("(?<![\\d./,])(\\d{1,2})([/.])(\\d{1,2})(?:\\2(\\d{4}|\\d{2}))?(?![\\d/]|[.,]\\d| ?(?:€|eur))")
    private val dayAtTime = Regex("\\ble (\\d{1,2}) (?=a \\d{1,2} ?h)")
    private val relative = Regex("\\b(apres[- ]demain|demain)\\b")
    private val weekday = Regex("\\b(${weekdays.joinToString("|")})\\b(?! \\d)(?= prochain| a \\d| matin| soir| apres| midi)")
    private val time = Regex("(?<!\\d)([01]?\\d|2[0-3]) ?(?:h|:) ?([0-5]\\d)?(?![a-z\\d])")
    private val amount = Regex("(\\d{1,3}(?:[ .\\u00a0\\u202f]\\d{3})+(?:,\\d{2})?|\\d+(?:[.,]\\d{2})?) ?(?:€|eur\\b|euros?\\b)")
    private val vagueDay = Regex("\\b(demain|${weekdays.joinToString("|")}|semaine|week-end|le \\d{1,2})\\b")

    /** A day (at midnight) found in a text, with its time when one stands beside it. */
    internal data class FoundDate(val start: Int, val end: Int, val at: Long, val hasTime: Boolean)

    /** Lower case without accents, every letter at the same place as in the original. */
    fun plain(text: String): String {
        val clean = Normalizer.normalize(text, Normalizer.Form.NFC).replace('\u2019', '\'').replace('\u00a0', ' ')
            .replace('\u202f', ' ')
        return Normalizer.normalize(clean.lowercase(Locale.FRENCH), Normalizer.Form.NFD).replace(accents, "")
    }

    /** The text the person who wrote added: the mail being answered, quoted below, is left out. */
    fun ownText(text: String): String {
        val clean = Normalizer.normalize(text, Normalizer.Form.NFC)
        val cut = quoted.find(plain(clean))?.range?.first ?: return clean
        return clean.take(cut)
    }

    fun find(source: TodoSource): List<TodoFact> {
        val own = ownText(source.text)
        val text = plain(own)
        val all = plain(source.subject) + ".\n" + text
        val dates = dates(all, source.sent)
        return listOfNotNull(
            bill(source, all, dates),
            appointment(source, all, dates),
            answer(source, own, all),
        )
    }

    private fun bill(source: TodoSource, all: String, dates: List<FoundDate>): TodoFact? {
        // « Net à payer » dans une fiche de paie : c'est de l'argent reçu, pas une facture.
        if (payslip.containsMatchIn(all)) return null
        if (source.isAd || alreadyPaid.containsMatchIn(all)) return null
        val match = toPay.find(all) ?: return null
        val limit = deadline.findAll(all)
            .firstNotNullOfOrNull { word -> dates.firstOrNull { it.start in word.range.first..word.range.last + LIMIT_CHARS } }
        val due = limit ?: dates.firstOrNull { it.start in match.range.first..match.range.last + NEAR }
        return TodoFact(TodoKind.PAY, due = due?.at?.let(::startOfDay), amount = amountOf(all, match.range))
    }

    private fun appointment(source: TodoSource, all: String, dates: List<FoundDate>): TodoFact? {
        if (cancelled.containsMatchIn(all)) return null
        val words = if (source.isAd) sureMeeting else meeting
        val found = words.findAll(all).firstNotNullOfOrNull { word ->
            // La date suit le plus souvent le mot : « rendez-vous le 5 janvier à 14 h ».
            dates.firstOrNull { it.start in word.range.last..word.range.last + NEAR }
                ?: dates.lastOrNull { it.end in word.range.first - NEAR..word.range.first }
        } ?: return null
        return TodoFact(TodoKind.MEETING, due = found.at, hasTime = found.hasTime)
    }

    private fun answer(source: TodoSource, own: String, all: String): TodoFact? {
        if (!source.isPerson || source.isNoReply) return null
        val sentences = own.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        val question = sentences.firstOrNull {
            val sentence = plain(it)
            sentence.endsWith("?") && "http" !in sentence && !smallTalk.matches(sentence)
        }
        val asked = question ?: sentences.firstOrNull { request.containsMatchIn(plain(it)) }
        if (asked == null && !request.containsMatchIn(all)) return null
        return TodoFact(TodoKind.REPLY, what = asked.orEmpty().cut(WHAT_CHARS))
    }

    /** The amount after the words « à payer », or the only one of the mail. */
    private fun amountOf(text: String, near: IntRange): String {
        val amounts = amount.findAll(text).toList()
        val best = amounts.firstOrNull { it.range.first in near.first..near.last + NEAR }
            ?: amounts.singleOrNull()
            ?: amounts.lastOrNull { it.range.last in near.first - NEAR..near.first }
        return best?.let { "${it.groupValues[1].trim()} €" }.orEmpty()
    }

    /** Every date of a text already made [plain], in its order. */
    fun dates(text: String, sent: Long): List<FoundDate> {
        val found = mutableListOf<FoundDate>()
        fun add(range: IntRange, day: Calendar?) {
            if (day == null || found.any { it.start <= range.last && range.first < it.end }) return
            val clock = timeBeside(text, range)
            if (clock != null) {
                day.set(Calendar.HOUR_OF_DAY, clock.first)
                day.set(Calendar.MINUTE, clock.second)
            }
            found += FoundDate(range.first, range.last + 1, day.timeInMillis, clock != null)
        }
        written.findAll(text).forEach { m ->
            add(m.range, day(m.groupValues[1].toInt(), months.indexOf(m.groupValues[2]), m.groupValues[3].toIntOrNull(), sent))
        }
        numeric.findAll(text).forEach { m ->
            val year = m.groupValues[4].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            // « 12.10 » sans année est plus souvent un nombre qu'une date, et « 24/7 » n'en est jamais une.
            if ((year != null || m.groupValues[2] == "/") && m.value != "24/7") {
                add(m.range, day(m.groupValues[1].toInt(), m.groupValues[3].toInt() - 1, year, sent))
            }
        }
        dayAtTime.findAll(text).forEach { m -> add(m.range, dayOfMonth(m.groupValues[1].toInt(), sent)) }
        relative.findAll(text).forEach { m ->
            add(m.range, midnight(sent).apply { add(Calendar.DAY_OF_YEAR, if (m.value == "demain") 1 else 2) })
        }
        weekday.findAll(text).forEach { m ->
            val wanted = weekdays.indexOf(m.groupValues[1]) + 1
            val day = midnight(sent)
            val ahead = (wanted - day.get(Calendar.DAY_OF_WEEK) + DAYS_IN_WEEK) % DAYS_IN_WEEK
            add(m.range, day.apply { add(Calendar.DAY_OF_YEAR, if (ahead == 0) DAYS_IN_WEEK else ahead) })
        }
        return found.sortedBy { it.start }
    }

    private fun timeBeside(text: String, range: IntRange): Pair<Int, Int>? {
        val after = text.drop(range.last + 1).take(TIME_CHARS)
        val before = text.take(range.first).takeLast(TIME_CHARS)
        val match = time.find(after) ?: time.findAll(before).lastOrNull() ?: return null
        return match.groupValues[1].toInt() to (match.groupValues[2].toIntOrNull() ?: 0)
    }

    private fun day(day: Int, month: Int, year: Int?, sent: Long): Calendar? {
        if (month !in 0..11 || day < 1) return null
        val calendar = midnight(sent)
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        calendar.set(Calendar.MONTH, month)
        if (year != null) calendar.set(Calendar.YEAR, year)
        if (day > calendar.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
        calendar.set(Calendar.DAY_OF_MONTH, day)
        // Sans année, une date bien avant l'envoi est celle de l'année suivante (mail de décembre pour janvier).
        if (year == null && calendar.timeInMillis < sent - MONTH_MS) calendar.add(Calendar.YEAR, 1)
        return calendar
    }

    /** « le 24 à 19 h »: the next 24th. */
    private fun dayOfMonth(day: Int, sent: Long): Calendar? {
        val calendar = midnight(sent)
        if (day < calendar.get(Calendar.DAY_OF_MONTH)) {
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            calendar.add(Calendar.MONTH, 1)
        }
        if (day !in 1..calendar.getActualMaximum(Calendar.DAY_OF_MONTH)) return null
        calendar.set(Calendar.DAY_OF_MONTH, day)
        return calendar
    }

    private fun midnight(at: Long): Calendar = Calendar.getInstance().apply {
        timeInMillis = at
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    fun startOfDay(at: Long): Long = midnight(at).timeInMillis

    /** False once the thing to do is behind us: past appointment, old question, bill due long ago. */
    fun isCurrent(fact: TodoFact, sent: Long, now: Long): Boolean = when (fact.kind) {
        TodoKind.REPLY -> now - sent <= REPLY_DAYS * DAY_MS
        TodoKind.PAY -> if (fact.due == null) {
            now - sent <= UNDATED_BILL_DAYS * DAY_MS
        } else {
            fact.due >= startOfDay(now) - LATE_BILL_DAYS * DAY_MS
        }
        TodoKind.MEETING -> fact.due != null && fact.due >= if (fact.hasTime) now else startOfDay(now)
    }

    /** The reminder offered: 3 days before a deadline, the evening before an appointment, tomorrow for an answer. */
    fun suggestReminder(fact: TodoFact, now: Long): Long? {
        fun at(base: Long, days: Int, hour: Int) = midnight(base).apply {
            add(Calendar.DAY_OF_YEAR, days)
            set(Calendar.HOUR_OF_DAY, hour)
        }.timeInMillis
        val tomorrow = at(now, 1, MORNING)
        val due = fact.due
        return when {
            due == null || fact.kind == TodoKind.REPLY -> tomorrow
            fact.kind == TodoKind.PAY ->
                listOf(at(due, -PAY_DAYS_BEFORE, MORNING), at(due, -1, MORNING), at(due, 0, MORNING))
                    .firstOrNull { it > now } ?: tomorrow
            else -> listOfNotNull(
                at(due, -1, EVENING),
                if (fact.hasTime) due - 2 * HOUR_MS else at(due, 0, MORNING - 1),
            ).firstOrNull { it > now }
        }
    }

    /** What the AI reads of a long mail: its start, and what stands around the words that matter. */
    fun excerpt(text: String): String {
        val own = ownText(text).replace(Regex("\\s+"), " ").trim()
        if (own.length <= EXCERPT_START) return own
        val rest = plain(own)
        val word = listOf(toPay, meeting, request).mapNotNull { it.find(rest, EXCERPT_START) }.minByOrNull { it.range.first }
            ?: return own.take(EXCERPT_START)
        val from = (word.range.first - EXCERPT_AROUND).coerceIn(EXCERPT_START, own.length)
        return own.take(EXCERPT_START) + " … " + own.substring(from, (word.range.last + EXCERPT_AROUND).coerceAtMost(own.length))
    }

    fun mentionsBill(text: String): Boolean = plain(text).let { "facture" in it || toPay.containsMatchIn(it) }

    /**
     * Puts together what the words gave ([rules]) and what the AI answered ([ai], empty when it found nothing to do).
     * The AI can take away a question or a bill without a date, never a written deadline or appointment: forgetting
     * those costs more than showing one too many. A date or an amount of the AI counts only if the mail holds it.
     */
    fun merge(source: TodoSource, rules: List<TodoFact>, ai: List<TodoFact>): List<TodoFact> {
        val text = plain(source.subject + "\n" + ownText(source.text))
        val known = dates(text, source.sent)
        val checked = ai.mapNotNull { fact -> check(source, fact, text, known, rules.firstOrNull { it.kind == fact.kind }) }
        val kept = rules.filter { rule -> checked.none { it.kind == rule.kind } && rule.kind != TodoKind.REPLY && rule.due != null }
        return (checked + kept).distinctBy { it.kind }
    }

    private fun check(source: TodoSource, fact: TodoFact, text: String, known: List<FoundDate>, rule: TodoFact?): TodoFact? {
        when (fact.kind) {
            TodoKind.REPLY -> return fact.takeIf { !source.isNoReply && !source.isAd }
                ?.copy(due = null, hasTime = false, amount = "", what = rule?.what.orEmpty().ifBlank { fact.what })
            TodoKind.PAY -> if (source.isAd || alreadyPaid.containsMatchIn(text)) return null
            TodoKind.MEETING -> if (cancelled.containsMatchIn(text)) return null
        }
        val sameDay = known.firstOrNull { fact.due != null && startOfDay(it.at) == startOfDay(fact.due) }
        val isPlausible = fact.due != null && vagueDay.containsMatchIn(text) &&
            fact.due in source.sent - DAY_MS..source.sent + VAGUE_DAYS * DAY_MS
        val withDate = when {
            rule?.due != null -> fact.copy(due = rule.due, hasTime = rule.hasTime)
            sameDay != null -> fact.copy(due = sameDay.at, hasTime = sameDay.hasTime)
            isPlausible -> fact
            else -> fact.copy(due = null, hasTime = false)
        }
        if (fact.kind == TodoKind.MEETING) return withDate.takeIf { it.due != null }?.copy(amount = "")
        val digits = fact.amount.filter { it.isDigit() }
        val isInMail = digits.isNotEmpty() && amount.findAll(text).any { m -> m.groupValues[1].filter { it.isDigit() } == digits }
        val dueDay = withDate.due?.let(::startOfDay)
        return withDate.copy(
            due = dueDay,
            hasTime = false,
            amount = rule?.amount.orEmpty().ifBlank { if (isInMail) fact.amount else "" },
        )
    }

    private val answerLine = Regex("^\\W*(\\d+)\\s*\\|\\s*([A-Za-zÉé]+)\\s*(?:\\|(.*))?$")

    /**
     * Reads the lines « n|TYPE|JJ/MM/AAAA|HH:MM|montant|quoi » of the AI: one list for each mail, or `null` for a mail
     * it left out.
     */
    fun parseAnswer(reply: String, sent: List<Long>): List<List<TodoFact>?> {
        val result = arrayOfNulls<MutableList<TodoFact>>(sent.size)
        reply.lines().forEach { line ->
            val match = answerLine.find(line.replace("*", "").trim()) ?: return@forEach
            val index = match.groupValues[1].toInt() - 1
            if (index !in sent.indices) return@forEach
            val code = plain(match.groupValues[2]).uppercase(Locale.ROOT)
            val kind = TodoKind.entries.firstOrNull { it.code == code }
            if (kind == null && code != "RIEN") return@forEach
            val facts = result[index] ?: mutableListOf<TodoFact>().also { result[index] = it }
            if (kind == null) return@forEach
            val parts = match.groupValues[3].split('|').map { it.trim() }
            val date = dates(plain(parts.getOrNull(0).orEmpty()), sent[index]).firstOrNull()
            val clock = time.find(parts.getOrNull(1).orEmpty().lowercase())
            val at = date?.let {
                midnight(it.at).apply {
                    if (clock != null) {
                        set(Calendar.HOUR_OF_DAY, clock.groupValues[1].toInt())
                        set(Calendar.MINUTE, clock.groupValues[2].toIntOrNull() ?: 0)
                    }
                }.timeInMillis
            }
            val sum = parts.getOrNull(2).orEmpty().filter { it.isDigit() || it in ",. " }.trim()
            val what = parts.getOrNull(3).orEmpty().trim('-', ' ', '"', '«', '»').cut(WHAT_CHARS)
            facts += TodoFact(kind, at, date != null && clock != null, if (sum.any { it.isDigit() }) "$sum €" else "", what)
        }
        return result.toList()
    }

    private const val LIMIT_CHARS = 45
    private const val TIME_CHARS = 22
    private const val WHAT_CHARS = 110
    private const val DAYS_IN_WEEK = 7
    private const val VAGUE_DAYS = 45
    private const val MONTH_MS = 30 * DAY_MS
    private const val HOUR_MS = 3_600_000L
    private const val MORNING = 9
    private const val EVENING = 18
    private const val PAY_DAYS_BEFORE = 3
}
