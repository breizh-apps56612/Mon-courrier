package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Test

class AiRegisterViewTest {
    private val minute = 60_000L
    private val day = 1_440 * minute
    private val startOfDay = { time: Long -> time - time % day }

    private fun batch(at: Long, count: Int, moment: AiRegister.Moment = AiRegister.Moment.CHARGING) = AiRegister.Entry(
        at = at,
        kind = AiRegister.Kind.READ,
        title = AiRegisterView.sortedTitle(count),
        lines = List(count) { "mail $it" },
        tookMs = minute,
        sorted = count,
        moment = moment,
    )

    @Test
    fun `batches that follow each other become one session`() {
        val rows = AiRegisterView.rows(listOf(batch(30 * minute, 4), batch(20 * minute, 10), batch(10 * minute, 10)), startOfDay)

        assertEquals(1, rows.size)
        assertEquals("24 mails lus et rangés", rows.single().entry.title)
        assertEquals(24, rows.single().entry.lines.size)
        assertEquals(3 * minute, rows.single().entry.tookMs)
        assertEquals(30 * minute, rows.single().entry.at)
        assertEquals(10 * minute, rows.single().from)
    }

    @Test
    fun `a long gap, another situation or another day starts a new session`() {
        assertEquals(2, AiRegisterView.rows(listOf(batch(60 * minute, 1), batch(10 * minute, 1)), startOfDay).size)
        assertEquals(
            2,
            AiRegisterView.rows(
                listOf(batch(20 * minute, 1, AiRegister.Moment.IN_USE), batch(10 * minute, 1)),
                startOfDay,
            ).size,
        )
        assertEquals(2, AiRegisterView.rows(listOf(batch(day + minute, 1), batch(day - minute, 1)), startOfDay).size)
    }

    @Test
    fun `a pause between two batches stays visible`() {
        val pause = AiRegister.Entry(15 * minute, AiRegister.Kind.PAUSED, "Tri en pause")

        assertEquals(3, AiRegisterView.rows(listOf(batch(20 * minute, 1), pause, batch(10 * minute, 1)), startOfDay).size)
    }

    @Test
    fun `total of the day leaves out the day before`() {
        val proposal = AiRegister.Entry(day + 3 * minute, AiRegister.Kind.PROPOSED, "Mot du jour", tookMs = minute)
        val total = AiRegisterView.total(
            listOf(proposal, batch(day + 2 * minute, 5), batch(day - minute, 8)),
            since = day,
        )

        assertEquals(AiRegisterView.Total(mails = 5, proposals = 1, tookMs = 2 * minute, chargingMs = minute), total)
    }

    @Test
    fun `durations are easy to read`() {
        assertEquals("45 s", AiRegisterView.duration(45_000))
        assertEquals("12 min", AiRegisterView.duration(12 * minute))
        assertEquals("1 h 05", AiRegisterView.duration(65 * minute))
    }
}
