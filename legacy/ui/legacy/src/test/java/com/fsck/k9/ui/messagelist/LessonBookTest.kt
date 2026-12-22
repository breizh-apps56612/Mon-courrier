package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test

class LessonBookTest {
    private val promo = MailSort(MailCategory.PROMO, "Notifications")
    private val invoice = MailSort(MailCategory.BANK, "Factures")

    @Test
    fun `a corrected mail follows its correction whatever the sorting says`() {
        val testSubject = LessonBook(listOf(lesson("Votre trajet", promo, MailCategory.PEOPLE)))

        val rule = invoice.copy(source = MailSort.Source.RULE)

        assertThat(testSubject.find("SHOP@example.com", "votre trajet", rule)?.toCategory).isEqualTo(MailCategory.PEOPLE)
    }

    @Test
    fun `the other mails of the sender follow only when the mistake is the same`() {
        val testSubject = LessonBook(listOf(lesson("Colis en route", promo, MailCategory.PARCELS)))

        assertThat(testSubject.find("shop@example.com", "Autre envoi", promo)?.toCategory).isEqualTo(MailCategory.PARCELS)
        assertThat(testSubject.find("shop@example.com", "Votre facture", invoice)).isNull()
        assertThat(testSubject.find("other@example.com", "Autre envoi", promo)).isNull()
        assertThat(testSubject.find("shop@example.com", "Autre envoi", promo.copy(source = MailSort.Source.RULE))).isNull()
    }

    @Test
    fun `a change of sub-filter does not move the other sub-filters`() {
        val testSubject = LessonBook(listOf(lesson("Reçu 12", invoice, MailCategory.BANK, "Paiements")))

        assertThat(testSubject.find("shop@example.com", "Reçu 13", invoice)?.toSub).isEqualTo("Paiements")
        assertThat(testSubject.find("shop@example.com", "Relevé", invoice.copy(sub = "Comptes et virements"))).isNull()
    }

    @Test
    fun `when corrections disagree the closest subject wins, then the latest`() {
        val testSubject = LessonBook(
            listOf(
                lesson("Votre colis est expédié", promo, MailCategory.PARCELS, version = 1),
                lesson("Votre facture du mois", promo, MailCategory.BANK, version = 2),
            ),
        )

        assertThat(testSubject.find("shop@example.com", "Colis bientôt expédié", promo)?.toCategory)
            .isEqualTo(MailCategory.PARCELS)
        assertThat(testSubject.find("shop@example.com", "Bonjour", promo)?.toCategory).isEqualTo(MailCategory.BANK)
    }

    @Test
    fun `correcting the same mail again replaces the first correction`() {
        val first = LessonBook(emptyList()).with(lesson("Trajet", promo, MailCategory.PARCELS, version = 1))

        val testSubject = first.with(lesson("trajet", promo, MailCategory.PEOPLE, version = 2))

        assertThat(testSubject.lessons.map { it.toCategory }).isEqualTo(listOf(MailCategory.PEOPLE))
    }

    @Test
    fun `only the mails read before a correction of their category are read again`() {
        val testSubject = LessonBook(listOf(lesson("Trajet", promo, MailCategory.PARCELS, version = 3)))

        assertThat(testSubject.outdated(MailCategory.PROMO, readAt = 2)).isTrue()
        assertThat(testSubject.outdated(MailCategory.PROMO, readAt = 3)).isFalse()
        assertThat(testSubject.outdated(MailCategory.BANK, readAt = 0)).isFalse()
    }

    private fun lesson(subject: String, from: MailSort, to: MailCategory, sub: String = "", version: Int = 1) =
        Lesson("shop@example.com", "Boutique", subject, from, to, sub, version)
}
