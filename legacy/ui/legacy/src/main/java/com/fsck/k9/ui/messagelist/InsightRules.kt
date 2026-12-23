package com.fsck.k9.ui.messagelist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What a button under a mail does. */
internal enum class MoveKind { REPLY, ASK_REPLY, CALENDAR, REMIND, COPY, MAP, DONE }

/**
 * One of the (three at most) buttons offered under a mail. [value] is what to answer, to copy or to show on the map;
 * [at] is the time of a reminder or of an appointment.
 */
internal data class Move(
    val kind: MoveKind,
    val label: String,
    val detail: String,
    val value: String = "",
    val at: Long? = null,
    val hasTime: Boolean = false,
)

/** What happens when the mail is left aside: [text] in a few words, and the sentence of the mail that proves it. */
internal data class Risk(val text: String, val proof: String)

/** An answer the AI imagined for one mail: the words of the button, and what the answer would say. */
internal data class ReplyIdea(val label: String, val idea: String)

/** What the AI understood of one mail. [nothing] is true when it found that leaving the mail aside costs nothing. */
internal data class AiReading(
    val sentence: String,
    val risk: Risk?,
    val nothing: Boolean,
    val replies: List<ReplyIdea> = emptyList(),
)

/** What is shown under a mail. [sentence] is empty when there is nothing to say yet. */
internal data class Insight(val sentence: String, val moves: List<Move>, val risk: Risk?, val nothing: Boolean = false)

/**
 * Chooses the sentence and the buttons that suit a mail. The words of the mail give the dates, codes, addresses and
 * amounts; the AI gives the sentence and what happens if nothing is done, kept only when the mail really says it.
 * No Android code here, so it can be tested.
 */
internal object InsightRules {
    private const val MAX_TEXT = 1_500
    private const val MAX_SENTENCE = 220
    private const val MIN_PROOF = 15
    private const val MAX_PROOF = 260
    private const val MAX_MOVES = 3
    private const val MAX_LABEL = 18
    private const val MAX_IDEA = 120
    private const val CODE_DAYS = 1
    private const val PICKUP_NEAR = 60
    private const val MORNING_HOURS = 9
    private const val HOUR_MS = 3_600_000L

    private val pickup = Regex(
        "point (de )?(relais|retrait)|relais (colis|pickup)|en relais|a retirer|venir (le )?(retirer|recuperer|chercher)|" +
            "(vous attend|disponible|mis a disposition)[^.\\n]{0,60}(relais|bureau de poste|consigne|magasin|point)|" +
            "code (de )?(retrait|collecte)",
    )
    private val delivered = Regex("(a ete|est|bien) (livree?|remise?|distribuee?|recupere|retire)\\b")
    private val pickupCode = Regex("\\bcode(?: (?:de )?(?:retrait|collecte|consigne|suivant))?[^a-z0-9\\n]{0,4}(?:est |:)? ?((?=[a-z]*\\d)[a-z0-9]{4,10})\\b")
    private val loginCode = Regex(
        "\\bcode (?:de |d.)?(?:verification|securite|confirmation|connexion|validation|authentification|acces|a usage unique|temporaire|unique)" +
            "[^\\n\\d]{0,60}\\n{0,3}[^\\n\\d]{0,20}(\\d{4,8})\\b",
    )
    private val address = Regex(
        "\\b\\d{1,4}(?: ?(?:bis|ter))?,? (?:rue|avenue|av\\.|boulevard|bd|place|chemin|route|impasse|allee|quai|square|cours) " +
            "[^,;.\\n()]{2,45}(?:,? ?\\n?\\d{5} [a-z][a-z'-]+(?: (?!jusqu|avant|du |a partir|entre|le |les |au |aux )[a-z'-]+){0,3})?",
    )
    private val tracking = Regex("\\b(\\d[A-Z]\\d{11}|[A-Z]{2}\\d{9}[A-Z]{2}|1Z[0-9A-Z]{16})\\b")
    private val asksConfirm = Regex(
        "confirme(r|z)|merci de (nous |me )?(repondre|dire)|(tu|vous) (viens|venez)|disponibles?|ca (te|vous) (va|convient)|" +
            "dis[- ]moi|dites[- ]nous|convient",
    )
    private val yesNo = Regex(
        "^\\W*((salut|bonjour|bonsoir|coucou|hello)[^,!?]{0,20}[,!] ?)?(et |alors |dis,? )?((tu|vous|on|je|ca|c.est) |est[- ]ce que (?!.*\\b(quand|ou|combien)\\b)|" +
            "(peux|pourrais|veux|viens|as|es|sais|pouvez|pourriez|voulez|venez|avez|etes)[- ](tu|vous))",
    )
    private val openQuestion = Regex("\\b(quand|combien|comment|pourquoi|quel(le)?s?|qui|ou est|ou sont|qu.est[- ]ce|que |quoi)\\b")

    /** The sentences by which a mail says what happens to those who do nothing. */
    private val riskWords = Regex(
        "\\bsans (annulation|resiliation|reponse|action|retour|reglement|paiement|confirmation|nouvelles?|intervention|demarche)|" +
            "\\ba defaut|\\bfaute d[e']|passe (ce|cette) (delai|date)|au[- ]dela d(e|u) (ce|cette|delai)|sous peine|" +
            "tacite(ment)?|(sera|seront) (automatiquement |definitivement )?(suspendu|resilie|annule|renouvele|supprime|retourne|" +
            "renvoye|ferme|desactive|debite|facture|reconduit|cloture|perdu)|penalites?|majoration|frais de retard|" +
            "si vous ne [^.\\n]{3,60}(pas|rien)|si tu ne [^.\\n]{3,60}(pas|rien)",
    )
    private val months = Regex("\\b(janvier|fevrier|mars|avril|mai|juin|juillet|aout|septembre|octobre|novembre|decembre)\\b")
    private val weekdays = Regex("\\b(lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)\\b")
    private val number = Regex("\\d+(?:[.,]\\d+)?")

    /** « mardi 5 janvier à 17 h 30 ». */
    fun dateLabel(at: Long, hasTime: Boolean): String {
        val pattern = if (hasTime) "EEEE d MMMM 'à' H 'h' mm" else "EEEE d MMMM"
        return SimpleDateFormat(pattern, Locale.FRENCH).format(Date(at)).removeSuffix(" h 00").let {
            if (hasTime && !it.contains(" h ")) "$it h" else it
        }.replace(Regex("\\b1 (?=\\p{L})"), "1er ")
    }

    fun build(source: TodoSource, facts: List<TodoFact>, isParcel: Boolean, now: Long, ai: AiReading? = null): Insight {
        val own = TodoRules.ownText(source.text)
        val text = TodoRules.plain(own)
        val current = facts.filter { TodoRules.isCurrent(it, source.sent, now) }
        val found = when {
            source.isAd -> null
            else -> parcel(source, own, text, isParcel, now)
                ?: code(source, text, now)
                ?: appointment(source, own, text, current, now)
                ?: bill(current, now)
                ?: answer(source, current, now)
        }
        val risk = ai?.risk ?: if (ai == null || !ai.nothing) riskOf(source) else null
        // Un code ou une date se lisent mieux dans la phrase des règles, sûre ; l'IA raconte le reste.
        val sentence = ai?.sentence.orEmpty().ifBlank { found?.first.orEmpty() }
        return Insight(sentence, withReplies(source, found?.second, ai?.replies.orEmpty()), risk, nothing = ai?.nothing == true && risk == null)
    }

    /** The answers the AI imagined for this very mail take the place of the ready-made ones. */
    private fun withReplies(source: TodoSource, moves: List<Move>?, replies: List<ReplyIdea>): List<Move> {
        val (answers, others) = moves.orEmpty().partition { it.kind == MoveKind.REPLY || it.kind == MoveKind.ASK_REPLY }
        // Une facture ou un colis n'attend pas de réponse : ses boutons restent.
        val mayAnswer = !source.isNoReply && !source.isAd && (source.isPerson || moves == null || answers.isNotEmpty())
        if (replies.isEmpty() || !mayAnswer) return moves.orEmpty()
        val other = others.take(1)
        return replies.take(MAX_MOVES - other.size).map { Move(MoveKind.REPLY, it.label, it.idea, it.idea) } + other
    }

    private fun parcel(source: TodoSource, own: String, text: String, isParcel: Boolean, now: Long): Pair<String, List<Move>>? {
        if (!isParcel) return null
        if (pickup.containsMatchIn(text) && !delivered.containsMatchIn(text)) {
            val code = pickupCode.find(text)?.groups?.get(1)?.let { own.substring(it.range).uppercase(Locale.ROOT) }
            val place = addressIn(own, text)
            val limit = Regex("jusqu.au|avant le|au plus tard|d.ici").findAll(text).firstNotNullOfOrNull { word ->
                TodoRules.dates(text, source.sent).firstOrNull { it.start in word.range.first..word.range.last + PICKUP_NEAR }
            }?.let { TodoRules.startOfDay(it.at) }?.takeIf { it >= TodoRules.startOfDay(now) }
            val moves = listOfNotNull(
                code?.let { Move(MoveKind.COPY, "Copier", "le code $it", it) },
                place?.let { Move(MoveKind.MAP, "Y aller", "ouvrir le plan", it) },
                remindBefore(limit, now),
            )
            if (moves.isEmpty()) return null
            val until = limit?.let { " au plus tard ${dateLabel(it, false)}" }.orEmpty()
            return "Colis à aller chercher$until." + code?.let { " Il te faudra le code $it." }.orEmpty() to moves
        }
        val parcel = tracking.find(own)?.value ?: return null
        return "" to listOf(Move(MoveKind.COPY, "Copier", "le n° de suivi", parcel))
    }

    private fun remindBefore(limit: Long?, now: Long): Move? {
        if (limit == null) return null
        val dayBefore = TodoRules.startOfDay(limit - HOUR_MS) + MORNING_HOURS * HOUR_MS
        val at = listOf(dayBefore, limit + MORNING_HOURS * HOUR_MS).firstOrNull { it > now } ?: return null
        return Move(MoveKind.REMIND, "Rappel", reminderLabel(at), at = at)
    }

    private fun reminderLabel(at: Long) = SimpleDateFormat("EEEE d 'à' H 'h'", Locale.FRENCH).format(Date(at))

    private fun code(source: TodoSource, text: String, now: Long): Pair<String, List<Move>>? {
        if (now - source.sent > CODE_DAYS * TodoRules.DAY_MS) return null
        val code = loginCode.find(text)?.groupValues?.get(1) ?: return null
        return "Ton code est $code. Ne le donne à personne." to listOf(Move(MoveKind.COPY, "Copier", "le code $code", code))
    }

    private fun appointment(
        source: TodoSource,
        own: String,
        text: String,
        facts: List<TodoFact>,
        now: Long,
    ): Pair<String, List<Move>>? {
        val fact = facts.firstOrNull { it.kind == TodoKind.MEETING } ?: return null
        val due = fact.due ?: return null
        val day = dateLabel(due, fact.hasTime)
        val agenda = Move(MoveKind.CALENDAR, "Agenda", day, at = due, hasTime = fact.hasTime)
        val isAsked = !source.isNoReply && (asksConfirm.containsMatchIn(text) || facts.any { it.kind == TodoKind.REPLY })
        val moves = when {
            isAsked && source.isPerson -> listOf(
                Move(MoveKind.REPLY, "Dire oui", "réponse à relire", "Dire oui, c'est d'accord pour $day"),
                Move(MoveKind.REPLY, "Dire non", "avec un mot gentil", "Refuser poliment l'invitation du $day"),
                agenda,
            )
            isAsked -> listOf(
                Move(MoveKind.REPLY, "Confirmer", "réponse à relire", "Confirmer le rendez-vous du $day"),
                agenda,
                Move(MoveKind.REPLY, "Décaler", "demander un autre jour", "Demander à déplacer le rendez-vous du $day"),
            )
            else -> listOfNotNull(
                agenda,
                addressIn(own, text)?.let { Move(MoveKind.MAP, "Y aller", "ouvrir le plan", it) },
                TodoRules.suggestReminder(fact, now)?.let { Move(MoveKind.REMIND, "Rappel", reminderLabel(it), at = it) },
            )
        }
        val what = if (source.isPerson) "C'est prévu" else "Rendez-vous"
        return "$what $day." + (if (isAsked) " On attend ta réponse." else "") to moves
    }

    private fun bill(facts: List<TodoFact>, now: Long): Pair<String, List<Move>>? {
        val fact = facts.firstOrNull { it.kind == TodoKind.PAY } ?: return null
        val moves = listOfNotNull(
            TodoRules.suggestReminder(fact, now)?.let { Move(MoveKind.REMIND, "Rappel", reminderLabel(it), at = it) },
            fact.due?.let { Move(MoveKind.CALENDAR, "Agenda", dateLabel(it, false), at = it) },
            Move(MoveKind.DONE, "C'est payé", "ne plus en parler", TodoKind.PAY.name),
        )
        val amount = fact.amount.ifBlank { "Une facture" }
        return "$amount à payer" + fact.due?.let { " avant le ${dateLabel(it, false)}" }.orEmpty() + "." to moves
    }

    private fun answer(source: TodoSource, facts: List<TodoFact>, now: Long): Pair<String, List<Move>>? {
        val fact = facts.firstOrNull { it.kind == TodoKind.REPLY } ?: return null
        val remind = TodoRules.suggestReminder(fact, now)
            ?.let { Move(MoveKind.REMIND, "Rappel", reminderLabel(it), at = it) }
        val moves = if (isYesNo(fact.what)) {
            listOfNotNull(
                Move(MoveKind.REPLY, "Dire oui", "réponse à relire", "Dire oui, accepter"),
                Move(MoveKind.REPLY, "Dire non", "avec un mot gentil", "Refuser poliment"),
                remind,
            )
        } else {
            listOfNotNull(
                Move(MoveKind.ASK_REPLY, "Répondre", "l'IA écrit, tu relis"),
                remind,
                Move(MoveKind.DONE, "C'est fait", "ne plus en parler", TodoKind.REPLY.name),
            )
        }
        val asked = fact.what.trim()
        val sentence = if (asked.endsWith("?")) "On te demande : « $asked »" else "On attend ta réponse."
        return sentence to moves
    }

    /** True when « oui » or « non » is enough to answer. */
    fun isYesNo(asked: String): Boolean = TodoRules.plain(asked).let { yesNo.containsMatchIn(it) && !openQuestion.containsMatchIn(it) }

    private fun addressIn(own: String, text: String): String? = address.find(text)
        ?.let { own.substring(it.range).replace(Regex("\\s+"), " ").trim() }

    // --- « Et si tu ne fais rien ? »

    private fun sentences(text: String): List<String> =
        TodoRules.ownText(text).split(Regex("(?<=[.!?])\\s+|\\n\\s*\\n|\\n(?=\\p{Lu})"))
            .map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.length >= MIN_PROOF }

    /** The sentence of the mail that says what happens to those who do nothing, found by its words. */
    fun riskOf(source: TodoSource): Risk? {
        if (source.isAd) return null
        val sentence = sentences(source.text).firstOrNull { riskWords.containsMatchIn(TodoRules.plain(it)) } ?: return null
        return Risk("", sentence.take(MAX_PROOF))
    }

    // --- L'IA

    /** What the AI reads of a mail: its start, and the sentence about those who do nothing when it comes later. */
    fun excerpt(source: TodoSource): String {
        val own = TodoRules.ownText(source.text).replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
        val start = own.take(MAX_TEXT)
        val risk = riskOf(source)?.proof
        return if (risk == null || squeeze(risk) in squeeze(start)) start else "$start\n…\n$risk"
    }

    private fun squeeze(text: String) = TodoRules.plain(text).filter { it.isLetterOrDigit() }

    /**
     * Reads « RESUME: … », « RISQUE: … » and « PREUVE: … ». A sentence with a number, a day or a month that the mail
     * does not hold is thrown away, and so is a risk whose proof is not written in the mail. Null without a summary.
     */
    fun parse(reply: String, source: TodoSource): AiReading? {
        fun line(name: String) = reply.lines().map { it.replace("*", "").trim() }
            .firstOrNull { TodoRules.plain(it).startsWith("$name:") || TodoRules.plain(it).startsWith("$name :") }
            ?.substringAfter(':')?.trim()?.trim('"', '«', '»', ' ', '\u00a0')
        val summary = line("resume") ?: return null
        val risk = line("risque").orEmpty()
        val proof = line("preuve").orEmpty()
        val isNothing = TodoRules.plain(risk).trimEnd('.').let { it == "rien" || it.startsWith("rien ") || it == "aucun" }
        val body = squeeze(source.subject + "\n" + source.text)
        val isProven = squeeze(proof).let { it.length >= MIN_PROOF && it in body }
        val kept = if (!isNothing && risk.length > 2 && isProven && isFaithful(risk, source)) {
            Risk(risk.take(MAX_SENTENCE), proof.take(MAX_PROOF))
        } else {
            null
        }
        return AiReading(
            sentence = summary.take(MAX_SENTENCE).takeIf { isFaithful(it, source) }.orEmpty(),
            risk = kept,
            nothing = isNothing,
            replies = repliesOf(reply, source),
        )
    }

    /** Reads the lines « REPONSE: button | what the answer says ». One with a number or a day the mail does not hold is left out. */
    private fun repliesOf(reply: String, source: TodoSource): List<ReplyIdea> = reply.lines()
        .map { it.replace("*", "").trim() }
        .filter { Regex("reponse ?\\d? ?:.*").matches(TodoRules.plain(it)) }
        .mapNotNull { line ->
            val parts = line.substringAfter(':').split('|').map { it.trim().trim('"', '«', '»', ' ', '\u00a0', '.') }
            val label = parts.first()
            val idea = parts.getOrNull(1).orEmpty()
            ReplyIdea(label, idea.take(MAX_IDEA)).takeIf {
                label.length in 2..MAX_LABEL && idea.length > 2 && isFaithful("$label $idea", source)
            }
        }
        .distinctBy { TodoRules.plain(it.label) }
        .take(MAX_MOVES)

    /** False when [sentence] holds a number, a month or a day of the week that is not in the mail nor in its dates. */
    fun isFaithful(sentence: String, source: TodoSource): Boolean {
        val said = TodoRules.plain(sentence)
        val mail = TodoRules.plain(source.subject + "\n" + source.text)
        val days = TodoRules.dates(mail, source.sent).joinToString(" ") {
            TodoRules.plain(SimpleDateFormat("EEEE d MMMM yyyy H mm", Locale.FRENCH).format(Date(it.at)))
        }
        val numbers = number.findAll("$mail $days").map { normal(it.value) }.toSet()
        val known = "$mail $days"
        return number.findAll(said).all { normal(it.value) in numbers } &&
            months.findAll(said).all { it.value in known } &&
            weekdays.findAll(said).all { it.value in known }
    }

    private fun normal(value: String) = value.replace('.', ',').trimStart('0').removeSuffix(",00").ifEmpty { "0" }
}
