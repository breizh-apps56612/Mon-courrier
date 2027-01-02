package com.fsck.k9.ui.messagelist

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Turns « mardi prochain » into a real date: a small model counts the days wrong. No Android code here. */
internal object AssistantDates {
    private const val WEEK = 7

    /** [said] as the person wrote it, accents left out, and the first and last day it means. */
    data class Meaning(val said: String, val from: Long, val to: Long)

    private const val COUNT = "(\\d{1,3}|un|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|quinze)"
    private val counts = listOf("zero", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix")
    private val weekdays = listOf("dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi")
    private val moment = Regex(
        "\\b(?:(avant.hier)|(hier)|(apres.demain)|(demain)|(dans|il y a) $COUNT (jours?|semaines?|mois)|" +
            "(${weekdays.joinToString("|")})(?: (prochain|dernier|en huit|en quinze))?(?! \\d)|" +
            "(semaine prochaine|semaine derniere|semaine passee)|(week.?end)( prochain| dernier| passe)?|" +
            "(fin du mois)|(mois prochain|mois dernier|mois passe))\\b",
    )

    fun find(text: String, now: Long): List<Meaning> = moment.findAll(TodoRules.plain(text)).mapNotNull { match ->
        val g = match.groupValues
        val day = midnight(now)
        var last: Calendar? = null
        fun move(days: Int) = day.add(Calendar.DAY_OF_YEAR, days)
        when {
            g[1].isNotEmpty() -> move(-2)
            g[2].isNotEmpty() -> move(-1)
            g[3].isNotEmpty() -> move(2)
            g[4].isNotEmpty() -> move(1)
            g[5].isNotEmpty() -> {
                val count = (number(g[6]) ?: return@mapNotNull null) * if (g[5] == "dans") 1 else -1
                when {
                    g[7].startsWith("jour") -> move(count)
                    g[7].startsWith("semaine") -> move(count * WEEK)
                    else -> day.add(Calendar.MONTH, count)
                }
            }
            g[8].isNotEmpty() -> {
                val ahead = (weekdays.indexOf(g[8]) + 1 - day.get(Calendar.DAY_OF_WEEK) + WEEK) % WEEK
                when (g[9]) {
                    "dernier" -> move(ahead - WEEK)
                    "en huit" -> move((if (ahead == 0) WEEK else ahead) + WEEK)
                    "en quinze" -> move((if (ahead == 0) WEEK else ahead) + 2 * WEEK)
                    else -> move(if (ahead == 0) WEEK else ahead)
                }
            }
            g[10].isNotEmpty() -> {
                monday(day)
                move(if (g[10].endsWith("prochaine")) WEEK else -WEEK)
                last = copy(day, WEEK - 1)
            }
            g[11].isNotEmpty() -> {
                monday(day)
                move(WEEK - 2 + if (g[12].isBlank() || "prochain" in g[12]) 0 else -WEEK)
                // « Le week-end prochain » dit un samedi ou un dimanche : celui d'après.
                if ("prochain" in g[12] && day.timeInMillis <= now) move(WEEK)
                last = copy(day, 1)
            }
            g[13].isNotEmpty() -> day.set(Calendar.DAY_OF_MONTH, day.getActualMaximum(Calendar.DAY_OF_MONTH))
            else -> {
                day.set(Calendar.DAY_OF_MONTH, 1)
                day.add(Calendar.MONTH, if (g[14].endsWith("prochain")) 1 else -1)
                last = copy(day, day.getActualMaximum(Calendar.DAY_OF_MONTH) - 1)
            }
        }
        Meaning(match.value, day.timeInMillis, (last ?: day).timeInMillis)
    }.distinctBy { it.said }.toList()

    /** Told to the AI before the question. Empty when the question says no such moment. */
    fun told(question: String, now: Long): String = find(question, now).joinToString("\n") { meaning ->
        val long = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRENCH)
        val short = SimpleDateFormat("yyyy-MM-dd", Locale.FRENCH)
        fun write(at: Long) = "${long.format(Date(at))} (${short.format(Date(at))})"
        "« ${meaning.said} » : " + if (meaning.from == meaning.to) write(meaning.from) else "du ${write(meaning.from)} au ${write(meaning.to)}"
    }

    private val hour = Regex("\\b(\\d{1,2}) ?(?:h|heures?|:)(?: ?(\\d{2}))?(?!\\d)")
    private val delay = Regex("\\bdans $COUNT (minutes?|min|heures?|h)\\b")
    private val before = Regex("\\b(?:(la veille)|(le jour meme|le matin meme)|$COUNT (jours?|semaines?|heures?) avant)\\b")
    private const val MINUTE = 60_000L
    private const val MORNING = 8
    private val partsOfDay = listOf("matin" to MORNING, "midi" to 12, "apres.midi" to 14, "soir" to 19)

    /**
     * The moment the person gives: « lundi à 9 h », « dans deux heures », « la veille à 18 h » for an [event] that was spoken
     * of. Null when there is none, when it is past, or when two days are named.
     */
    fun at(question: String, now: Long, event: Long?): Long? {
        val plain = TodoRules.plain(question)
        delay.find(plain)?.let { match ->
            val count = number(match.groupValues[1]) ?: return null
            return now + count * MINUTE * if (match.groupValues[2].startsWith("h")) 60 else 1
        }
        val clock = hour.find(before.replace(plain, " "))?.let { it.groupValues[1].toInt() to (it.groupValues[2].toIntOrNull() ?: 0) }
            ?: partsOfDay.lastOrNull { (words, _) -> Regex("\\b$words\\b").containsMatchIn(plain) }?.let { it.second to 0 }
        if (clock != null && (clock.first > 23 || clock.second > 59)) return null
        val relative = before.find(plain)
        val days = if (relative == null) {
            find(question, now).map { it.from }.ifEmpty { TodoRules.dates(plain, now).map { midnight(it.at).timeInMillis } }.distinct()
        } else {
            val count = number(relative.groupValues[3])
            when {
                event == null -> return null
                relative.groupValues[4].startsWith("heure") -> return (event - (count ?: return null) * 60 * MINUTE).takeIf { it > now }
                relative.groupValues[1].isNotEmpty() -> listOf(copy(midnight(event), -1).timeInMillis)
                relative.groupValues[2].isNotEmpty() -> listOf(midnight(event).timeInMillis)
                else -> listOf(copy(midnight(event), -(count ?: return null) * if (relative.groupValues[4].startsWith("semaine")) WEEK else 1).timeInMillis)
            }
        }
        if (days.size > 1 || (days.isEmpty() && clock == null)) return null
        val day = midnight(days.firstOrNull() ?: now).apply {
            set(Calendar.HOUR_OF_DAY, clock?.first ?: MORNING)
            set(Calendar.MINUTE, clock?.second ?: 0)
        }
        // « À 9 h », dit à 10 h : demain.
        if (days.isEmpty() && day.timeInMillis <= now) day.add(Calendar.DAY_OF_YEAR, 1)
        return day.timeInMillis.takeIf { it > now }
    }

    fun number(text: String) = text.toIntOrNull() ?: when (text) {
        "", "zero" -> null
        "une" -> 1
        "quinze" -> 15
        else -> counts.indexOf(text).takeIf { it > 0 }
    }

    private fun midnight(at: Long) = Calendar.getInstance().apply {
        timeInMillis = at
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun monday(day: Calendar) = day.add(Calendar.DAY_OF_YEAR, -((day.get(Calendar.DAY_OF_WEEK) + WEEK - 2) % WEEK))

    private fun copy(day: Calendar, more: Int) = (day.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, more) }
}
