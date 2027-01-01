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

    private fun number(text: String) = text.toIntOrNull() ?: when (text) {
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
