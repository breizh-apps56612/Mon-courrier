package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Test

class AiWorkTest {
    private fun entry(title: String, ref: String = "", lines: List<String> = emptyList(), sorted: Int = 0, at: Long = 10) =
        AiRegister.Entry(at, AiRegister.Kind.READ, title, lines, ref = ref, tookMs = 2_000, sorted = sorted)

    @Test
    fun `the work is counted by function, with the mails read again`() {
        val parts = AiWork.of(
            listOf(
                entry("Mail lu : A, « x »", ref = "1"),
                entry("Mail lu : A, « x »", ref = "1"),
                entry("Mail lu : B, « y »", ref = "2"),
                entry("5 fiches écrites"),
                entry("2 mails lus et rangés", lines = listOf("A : x\n→ Colis", "B : y\n→ Colis"), sorted = 2),
                entry("5 fiches écrites", at = 1),
            ),
            since = 5,
        ).associateBy { it.label }

        assertEquals(AiWork.Part("Lecture des mails récents", 3, 6_000, 1), parts["Lecture des mails récents"])
        assertEquals(1, parts["Fiches pour l'Assistant"]?.times)
        assertEquals(0, parts["Tri des mails"]?.again)
    }
}
