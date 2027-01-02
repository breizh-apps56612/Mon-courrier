package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class AssistantRouterTest {
    private fun way(question: String) = AssistantRouter.of(
        question,
        { if ("Sophie" in it) AssistantMailFacts.Request(from = "Sophie") else null },
        { name -> if (name == "reglages") ProposedAction(ActionKind.TOOL, "Réglages") else null },
    )

    @Test
    fun `simple questions are answered by the app`() {
        assertThat((way("Combien j'ai de mails non lus ?") as AssistantRouter.Way.Count).request.unread).isEqualTo(true)
        assertThat((way("combien de mails de Sophie ?") as AssistantRouter.Way.Count).request.from).isEqualTo("Sophie")
        assertThat((way("combien font 45,90 + 12,50 + 101,60 ?") as AssistantRouter.Way.Say).text).isEqualTo("45,90 + 12,50 + 101,60 = 160")
        assertThat((way("ouvre les réglages") as AssistantRouter.Way.Screen).card.title).isEqualTo("Réglages")
        // Vendredi 1er janvier 2027.
        val friday = java.util.Calendar.getInstance().apply { clear(); set(2027, 0, 1, 21, 0) }.timeInMillis
        fun said(question: String) = (AssistantRouter.of(question, { null }, { null }, friday) as? AssistantRouter.Way.Say)?.text
        assertThat(said("mardi prochain on est le combien ?")).isEqualTo("Mardi prochain, c'est le mardi 5 janvier 2027.")
        assertThat(said("C'est quelle date, dans trois semaines ?")).isEqualTo("Dans trois semaines, c'est le vendredi 22 janvier 2027.")
        assertThat(said("mardi prochain j'ai rendez-vous, c'est quand le dentiste ?")).isNull()
        assertThat(way("on est quel jour ?") is AssistantRouter.Way.Say).isEqualTo(true)
    }

    @Test
    fun `everything else goes to the AI`() {
        listOf(
            "combien de mails de Sophie parlent des vacances ?", "combien de mails non lus parlent d'argent ?", "ouvre le mail de Sophie",
            "combien m'a coûté EDF ?", "2026", "06 12 34 56 78", "combien de mails ?", "quel jour arrive mon colis ?", "raconte une histoire",
        ).forEach { assertThat(way(it), it).isNull() }
    }
}
