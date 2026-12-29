package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMeasureTextTest {
    private val test = AiMeasure.Test(
        at = 1, backend = "GPU", strong = false, loadMs = 8_200, firstMs = 900, writeMs = 10_000, chars = 600,
        appBeforeMb = 300, appAfterMb = 1_536, freeBeforeMb = 3_000, freeAfterMb = 1_500, tempBefore = 30.0,
        tempAfter = 31.5, thermal = 0, plugged = false, saver = false, restMa = 300, workMa = 1_200, capacityMah = 4_500,
    )

    @Test
    fun `the share of the battery is what the AI adds to the phone at rest`() {
        assertEquals(900, AiMeasureText.extraMa(test))
        assertEquals(20.0, AiMeasureText.percentFor(test, 3_600_000)!!, 0.001)
        assertEquals(0, AiMeasureText.extraMa(test.copy(workMa = 200)))
        assertNull(AiMeasureText.percentFor(test.copy(restMa = null), 3_600_000))
    }

    @Test
    fun `a plugged phone gives no battery number`() {
        assertEquals("Pas mesurée : le téléphone était branché.", AiMeasureText.battery(test.copy(plugged = true)))
    }

    @Test
    fun `the usual numbers are the middle ones, for each chip`() {
        val uses = listOf(1_000L, 2_000L, 60_000L).map { AiMeasure.Use(1, "GPU", false, loadMs = it) } +
            AiMeasure.Use(1, "CPU", false, firstMs = 5_000, writeMs = 10_000, chars = 100)
        val lines = AiMeasureText.usual(uses)
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("chargement 2,0 s (3 fois)"))
        assertTrue(lines[1].contains("10 caractères par seconde"))
    }
}
