package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class CardRulesTest {
    @Test
    fun `each line of the AI goes to its mail`() {
        val reply = "Voici les fiches :\n1|Julie parle des vacances.\n**3**| Facture de mars.\n9|Rien"

        assertThat(CardRules.parse(reply, 3)).containsExactly("Julie parle des vacances.", "", "Facture de mars.")
    }

    @Test
    fun `a mail is found by the words of its card`() {
        val card = MailCard("Réservation d'un gîte pour les vacances", amounts = listOf("250 €"))

        assertThat(card.holds(listOf("vacance", "gite"))).isTrue()
        assertThat(card.holds(listOf("250"))).isTrue()
        assertThat(card.holds(listOf("vacances", "voiture"))).isFalse()
    }
}
