package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class CardRulesTest {
    @Test
    fun `a mail is found by the words of its card`() {
        val card = MailCard("Réservation d'un gîte pour les vacances", amounts = listOf("250 €"))

        assertThat(card.holds(listOf("vacance", "gite"))).isTrue()
        assertThat(card.holds(listOf("250"))).isTrue()
        assertThat(card.holds(listOf("vacances", "voiture"))).isFalse()
    }
}
