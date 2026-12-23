package com.fsck.k9.ui.messagelist

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimeRulesTest {
    private fun at(day: Int, hour: Int) = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, day, hour, 0)
    }.timeInMillis

    private val now = at(23, 14)

    private fun task(key: String, minutes: Int, due: Long? = null) = QuickTask(key, key, minutes, due)

    @Test
    fun `the time depends on the day and the hour`() {
        assertEquals(5, TimeRules.minutesAt(at(23, 14)))
        assertEquals(10, TimeRules.minutesAt(at(23, 19)))
        assertEquals(30, TimeRules.minutesAt(at(26, 11)))
        assertEquals(5, TimeRules.minutesAt(at(26, 23)))
    }

    @Test
    fun `what is due soon comes first and the plan fits in the time`() {
        val tasks = listOf(task("long", 5), task("court", 1), task("facture", 3, at(24, 0)), task("loin", 3, at(30, 0) + 30 * TodoRules.DAY_MS))
        val plan = TimeRules.plan(tasks, 5, now)!!
        assertEquals(listOf("facture", "court"), plan.tasks.map { it.key })
        assertEquals(4, plan.minutes)
        assertEquals(true, TimeRules.plan(tasks, 30, now)!!.isAll)
    }

    @Test
    fun `one task alone is not a plan`() {
        assertNull(TimeRules.plan(listOf(task("a", 1)), 30, now))
        assertNull(TimeRules.plan(emptyList(), 30, now))
    }
}
