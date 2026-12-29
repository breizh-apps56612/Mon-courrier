package com.fsck.k9.ui.messagelist

import java.util.Calendar

/**
 * A mail that may belong to a story. [isPerson] is true for the mails of the « Personnes » box, which also holds schools,
 * surgeries and what the AI put there. [isSomeone] is true only when the signs of the mail tell a real person.
 */
internal data class StoryMail(
    val ref: String,
    val sender: String,
    val subject: String,
    val text: String,
    val sent: Long,
    val isPerson: Boolean,
    val hasFiles: Boolean = false,
    val isSomeone: Boolean = isPerson,
)

/** One dated step told by a mail. [place] is where it leads or takes place, empty when the mail does not say. */
internal data class StoryStep(
    val mail: StoryMail,
    val kind: Kind,
    val at: Long,
    val hasTime: Boolean,
    val place: String = "",
    val from: String = "",
    val hasReturn: Boolean = false,
) {
    enum class Kind(val label: String) { TRAVEL("Trajet"), STAY("Hébergement"), MEETING("Rendez-vous") }
}

/** Mails gathered around one trip. [missesReturn] is true when a way out was found and no way back. */
internal data class Story(val place: String, val steps: List<StoryStep>, val missesReturn: Boolean) {
    /** The first mail of the trip gives its name to the story: it keeps it when other mails arrive. */
    val key: String get() = steps.first { it.kind != StoryStep.Kind.MEETING }.mail.ref
    val end: Long get() = steps.last().at
}

/**
 * « Le fil de l'histoire »: gathers the mails that tell the same trip (a ticket, a room, a dinner there), in order,
 * and sees that the way back is missing. A trip always starts from a ticket or a booking, and another mail joins it
 * only with its place or its days. No Android code here, so it can be tested.
 */
internal object StoryRules {
    private const val MAX_AHEAD_DAYS = 180
    private const val LONGEST_DAYS = 21
    private const val SHORT_DAYS = 3
    private const val MIN_PLACE = 3

    private val travel = Regex(
        "\\b(billets? (de |d.)?(train|avion|bus|car)|e-?billet|votre (train|vol|voyage|trajet)|ton (train|vol|trajet)|carte d.embarquement|" +
            "embarquement|\\btgv\\b|\\bter\\b|ouigo|intercites|sncf|flixbus|blablacar|numero de vol|vol [a-z]{2} ?\\d{2,4}|train n)",
    )
    private val stay = Regex(
        "\\b(hotel|airbnb|chambre d.hotes?|gite|auberge|camping|appart.?hotel|booking|votre (sejour|hebergement|logement)|" +
            "nuitees?|\\d+ nuits?|arrivee a partir de)\\b",
    )
    private val booked = Regex("reserv|confirm|billet|e-?ticket|dossier|commande|embarquement|voici")
    private val notBooked = Regex("annul(e|ation (confirmee|de votre))|panier|offre|promo|a partir de \\d+ ?€|remboursee?\\b|avis sur|comment s.est passe")
    private val hasReturn = Regex("aller[- ]retour|\\bretour\\b")

    private const val CITY = "\\p{Lu}[\\p{L}'’-]{2,}(?:[ -](?:\\p{Lu}|de |la |le |les |sur |en )[\\p{L}'’-]*){0,2}"
    private val route = Regex("($CITY) ?(?:→|➜|->|–|>| - | à | vers ) ?($CITY)")
    private val toward = Regex("(?:à destination d[e']|vers|pour|arrivée ?:|direction) ($CITY)")
    private val atPlace = Regex("(?:(?<!\\p{L})à|\\d{5}) ($CITY)")
    private val notPlace = setOf(
        "partir", "bientot", "votre", "vous", "madame", "monsieur", "paiement", "reservation", "confirmation", "lundi",
        "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche", "bonjour", "merci", "depart", "arrivee", "gare",
    )

    fun find(mails: List<StoryMail>, now: Long): List<Story> {
        val today = TodoRules.startOfDay(now)
        val steps = mails.flatMap(::stepsOf).filter { it.at >= today - SHORT_DAYS * TodoRules.DAY_MS && it.at <= now + MAX_AHEAD_DAYS * TodoRules.DAY_MS }
            .distinctBy { Triple(it.mail.sender, it.kind, it.at) }.sortedBy { it.at }
        val used = HashSet<StoryStep>()
        return steps.filter { it.kind != StoryStep.Kind.MEETING }.mapNotNull { anchor ->
            if (anchor in used) null else gather(anchor, steps.filter { it !in used })?.also { used += it.steps }
        }.filter { it.end >= today }
    }

    private fun gather(anchor: StoryStep, steps: List<StoryStep>): Story? {
        val place = anchor.place.ifEmpty {
            steps.firstOrNull { it.kind == StoryStep.Kind.STAY && isNear(it, anchor) }?.place.orEmpty()
        }
        val start = TodoRules.startOfDay(anchor.at)
        val limit = start + LONGEST_DAYS * TodoRules.DAY_MS
        val wayBack = steps.firstOrNull { it !== anchor && it.kind == StoryStep.Kind.TRAVEL && it.at in anchor.at + 1..limit && isBack(anchor, it) }
        val last = wayBack?.at ?: (start + SHORT_DAYS * TodoRules.DAY_MS)
        val inside = steps.filter {
            it === anchor || it === wayBack || (it.at in start..last + TodoRules.DAY_MS && (same(it.place, place) || mentions(it.mail, place) ||
                // Une réservation à ces dates dont le lieu n'est pas lisible.
                (it.kind == StoryStep.Kind.STAY && it.place.isEmpty())))
        }.sortedBy { it.at }
        if (inside.map { it.mail.ref }.distinct().size < 2) return null
        val out = inside.firstOrNull { it.kind == StoryStep.Kind.TRAVEL }
        val misses = out != null && wayBack == null && inside.none { it.hasReturn } &&
            inside.count { it.kind == StoryStep.Kind.TRAVEL } == 1 &&
            TodoRules.startOfDay(out.at) == TodoRules.startOfDay(inside.first { it.kind != StoryStep.Kind.MEETING }.at)
        return Story(place, inside, misses)
    }

    private fun isNear(a: StoryStep, b: StoryStep) = kotlin.math.abs(a.at - b.at) <= SHORT_DAYS * TodoRules.DAY_MS

    private fun same(a: String, b: String) = a.isNotEmpty() && b.isNotEmpty() &&
        TodoRules.plain(a).let { x -> TodoRules.plain(b).let { y -> x == y || x.startsWith("$y ") || y.startsWith("$x ") } }

    private fun mentions(mail: StoryMail, place: String) = place.length > MIN_PLACE &&
        Regex("\\b${Regex.escape(TodoRules.plain(place))}\\b").containsMatchIn(TodoRules.plain(mail.subject + "\n" + TodoRules.ownText(mail.text)))

    /** A second trip that leaves from where the first one led, or goes where it left from. */
    private fun isBack(out: StoryStep, other: StoryStep) =
        same(other.from, out.place) || same(other.place, out.from) || (other.place.isEmpty() && out.mail.sender == other.mail.sender)

    fun stepsOf(mail: StoryMail): List<StoryStep> {
        val own = mail.subject + ".\n" + TodoRules.ownText(mail.text)
        val plain = TodoRules.plain(own)
        val dates = TodoRules.dates(plain, mail.sent).filter { it.at >= TodoRules.startOfDay(mail.sent) }
        if (dates.isEmpty()) return emptyList()
        if (mail.isPerson) {
            val meeting = TodoRules.find(TodoSource(mail.subject, mail.text, mail.sent, true, false, false))
                .firstOrNull { it.kind == TodoKind.MEETING }
            val at = meeting?.due ?: dates.first().at
            return listOf(StoryStep(mail, StoryStep.Kind.MEETING, at, meeting?.hasTime ?: dates.first().hasTime))
        }
        if (notBooked.containsMatchIn(plain) || !booked.containsMatchIn(plain)) return emptyList()
        val isStay = stay.containsMatchIn(plain)
        val isTravel = travel.containsMatchIn(plain) && (!isStay || travel.containsMatchIn(TodoRules.plain(mail.subject)))
        if (!isTravel && !isStay) return emptyList()
        val first = dates.minBy { it.at }
        if (!isTravel) {
            val place = atPlace.findAll(own).map { it.groupValues[1] }.firstOrNull(::isPlace).orEmpty()
            return listOf(StoryStep(mail, StoryStep.Kind.STAY, first.at, first.hasTime, place))
        }
        val way = route.findAll(own).firstOrNull { isPlace(it.groupValues[1]) && isPlace(it.groupValues[2]) }
        val place = way?.groupValues?.get(2) ?: toward.findAll(own).map { it.groupValues[1] }.firstOrNull(::isPlace).orEmpty()
        return listOf(
            StoryStep(
                mail, StoryStep.Kind.TRAVEL, first.at, first.hasTime, place.trim(), way?.groupValues?.get(1).orEmpty().trim(),
                hasReturn = hasReturn.containsMatchIn(plain),
            ),
        )
    }

    private fun isPlace(word: String) = TodoRules.plain(word).substringBefore(' ') !in notPlace

    /** « Tout est prêt pour Rennes, sauf ton retour. » */
    fun sentence(story: Story): String {
        val where = if (story.place.isEmpty()) "ton voyage" else story.place
        return if (story.missesReturn) {
            "Tout se suit pour $where, sauf ton retour : je n'ai vu aucun billet."
        } else {
            "Voici le fil de tes mails pour $where, dans l'ordre."
        }
    }

    /** The programme as text, to share it. */
    fun programme(story: Story): String = story.steps.joinToString("\n") {
        "• ${InsightRules.dateLabel(it.at, it.hasTime)} : ${titleOf(it)}"
    }

    fun titleOf(step: StoryStep): String = when (step.kind) {
        StoryStep.Kind.TRAVEL -> if (step.place.isEmpty()) "Trajet (${step.mail.sender})" else "Trajet vers ${step.place}"
        StoryStep.Kind.STAY -> "Hébergement (${step.mail.sender})"
        StoryStep.Kind.MEETING -> "${step.mail.sender} : ${step.mail.subject.trim()}"
    }

    /** Tomorrow at 9, when the reminder comes. */
    fun morningAfter(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = TodoRules.startOfDay(now)
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 9)
    }.timeInMillis
}
