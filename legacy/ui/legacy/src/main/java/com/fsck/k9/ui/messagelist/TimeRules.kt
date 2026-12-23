package com.fsck.k9.ui.messagelist

import java.util.Calendar

/** One thing that can be settled now. [minutes] is an estimate; [due] is a deadline, null without one. */
internal data class QuickTask(val key: String, val title: String, val minutes: Int, val due: Long?)

/** What the person can settle now, in the order to do it, and the time it takes. */
internal data class QuickPlan(val tasks: List<QuickTask>, val minutes: Int, val isAll: Boolean)

/**
 * « Tu as combien de temps ? »: the AI guesses the time the person has from the day and the hour, then chooses what to
 * settle. Nobody has to answer a question first. No Android code here, so it can be tested.
 */
internal object TimeRules {
    private const val SHORT = 5
    private const val MEDIUM = 10
    private const val LONG = 30
    private const val MAX_TASKS = 5
    private const val WORK_START = 9
    private const val WORK_END = 18
    private const val EVENING_END = 22
    private const val URGENT_DAYS = 3

    /** Minutes the person probably has: little during a working day, more in the evening, most at the week-end. */
    fun minutesAt(now: Long): Int {
        val calendar = Calendar.getInstance().apply { timeInMillis = now }
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val isWeekend = calendar.get(Calendar.DAY_OF_WEEK) in setOf(Calendar.SATURDAY, Calendar.SUNDAY)
        return when {
            hour < WORK_START || hour >= EVENING_END -> SHORT
            isWeekend -> LONG
            hour < WORK_END -> SHORT
            else -> MEDIUM
        }
    }

    fun replyMinutes(question: String): Int = if (InsightRules.isYesNo(question)) 1 else 3

    /**
     * The tasks that fit in [available] minutes: what is due soon, then the shortest first, so that the most things
     * get settled. Null with fewer than two of them, one alone already has its own place.
     */
    fun plan(tasks: List<QuickTask>, available: Int, now: Long): QuickPlan? {
        val urgent = now + URGENT_DAYS * TodoRules.DAY_MS
        val sorted = tasks.sortedWith(
            compareBy<QuickTask> { if (it.due != null && it.due <= urgent) it.due else Long.MAX_VALUE }
                .thenBy { it.minutes }.thenBy { it.due ?: Long.MAX_VALUE },
        )
        var left = available
        val chosen = sorted.filter { task -> (task.minutes <= left).also { if (it) left -= task.minutes } }.take(MAX_TASKS)
        if (chosen.size < 2) return null
        return QuickPlan(chosen, chosen.sumOf { it.minutes }, isAll = chosen.size == tasks.size)
    }
}
