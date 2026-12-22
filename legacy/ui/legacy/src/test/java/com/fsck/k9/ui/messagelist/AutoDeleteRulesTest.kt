package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test

private const val DAY = 86_400_000L
private const val NOW = 1_000 * DAY

class AutoDeleteRulesTest {
    private val testSubject = AutoDeleteRules

    private val promo = AutoDeleteFacts(
        address = "newsletter@boutique.example",
        name = "Boutique",
        subject = "Bon plan : la friteuse à -40 %",
        preview = "Un bon plan à ne pas manquer.",
    )
    private val offers = MailSort(MailCategory.PROMO, "Offres et soldes")

    @Test
    fun `a plain promo may leave`() {
        assertThat(testSubject.guard(promo)).isNull()
    }

    @Test
    fun `each protection keeps the mail`() {
        val cases = mapOf(
            promo.copy(isKept = true) to AutoDeleteGuard.KEPT,
            promo.copy(isStarred = true) to AutoDeleteGuard.STARRED,
            promo.copy(hasAttachments = true) to AutoDeleteGuard.ATTACHMENT,
            promo.copy(isAnswered = true) to AutoDeleteGuard.ANSWERED,
            promo.copy(isEncrypted = true) to AutoDeleteGuard.ENCRYPTED,
            promo.copy(isKnownPerson = true) to AutoDeleteGuard.PERSON,
            promo.copy(address = "quelquun@Gmail.com") to AutoDeleteGuard.PERSON,
            promo.copy(address = "") to AutoDeleteGuard.PERSON,
            promo.copy(isTrusted = true) to AutoDeleteGuard.TRUSTED,
            promo.copy(isSuspicious = true) to AutoDeleteGuard.SUSPICIOUS,
        )

        cases.forEach { (mail, reason) -> assertThat(testSubject.guard(mail)).isEqualTo(reason) }
    }

    @Test
    fun `money, health, taxes, parcels and accounts are kept even in a promo`() {
        val subjects = listOf(
            "Offre : votre facture est disponible", "Vos factures de mai", "Remboursement de votre mutuelle",
            "Votre rendez-vous de santé", "Impôts : une offre de paiement", "Votre colis arrive", "Votre commande n° 12",
            "Tes billets pour le concert", "Réinitialise ton mot de passe", "RELEVÉ de compte",
        )

        subjects.forEach { assertThat(testSubject.guard(promo.copy(subject = it))).isEqualTo(AutoDeleteGuard.IMPORTANT) }
        assertThat(testSubject.guard(promo.copy(preview = "Voici ton ordonnance"))).isEqualTo(AutoDeleteGuard.IMPORTANT)
    }

    @Test
    fun `the AI alone cannot put a mail in a type`() {
        val byAi = offers.copy(source = MailSort.Source.AI)
        val person = MailSort(MailCategory.PEOPLE, "Nouveaux messages")

        assertThat(AutoDeleteKind.OFFERS.matches(byAi, withoutAi = person)).isFalse()
        assertThat(AutoDeleteKind.OFFERS.matches(byAi, withoutAi = offers)).isTrue()
        assertThat(AutoDeleteKind.OFFERS.matches(person.copy(source = MailSort.Source.AI), withoutAi = offers)).isFalse()
    }

    @Test
    fun `a rule or a correction of the person is enough`() {
        val person = MailSort(MailCategory.PEOPLE, "Nouveaux messages")

        assertThat(AutoDeleteKind.OFFERS.matches(offers.copy(source = MailSort.Source.RULE), person)).isTrue()
        assertThat(AutoDeleteKind.OFFERS.matches(offers.copy(source = MailSort.Source.LEARNED), person)).isTrue()
    }

    @Test
    fun `other promos, bank, parcels and private messages belong to no type`() {
        val sorts = listOf(
            MailSort(MailCategory.PROMO, "Abonnements"),
            MailSort(MailCategory.PROMO, "Notifications"),
            MailSort(MailCategory.PROMO, "Autres"),
            MailSort(MailCategory.BANK, "Factures"),
            MailSort(MailCategory.PARCELS, "En route"),
            MailSort(MailCategory.SOCIAL, "LinkedIn", detail = "Messages"),
            MailSort(MailCategory.SOCIAL, "LinkedIn", detail = "Invitations"),
            MailSort(MailCategory.PEOPLE, "Conversations"),
        )

        sorts.forEach { sort -> assertThat(AutoDeleteKind.entries.any { it.matches(sort, sort) }).isFalse() }
    }

    @Test
    fun `an agreement to other terms is not valid`() {
        val terms = testSubject.terms(AutoDeleteKind.OFFERS, 30)
        val consent = AutoDeleteConsent(AutoDeleteKind.OFFERS, 30, setOf("compte"), NOW, terms)

        assertThat(consent.isValid).isTrue()
        assertThat(consent.copy(days = 90).isValid).isFalse()
        assertThat(consent.copy(kind = AutoDeleteKind.NEWSLETTERS).isValid).isFalse()
        assertThat(consent.copy(terms = terms.replace("v1", "v0")).isValid).isFalse()
    }

    @Test
    fun `only mails surely older than the delay are old`() {
        assertThat(testSubject.isOld(NOW - 31 * DAY, 30, NOW)).isTrue()
        assertThat(testSubject.isOld(NOW - 30 * DAY, 30, NOW)).isFalse()
        assertThat(testSubject.isOld(NOW + DAY, 30, NOW)).isFalse()
        assertThat(testSubject.isOld(0, 30, NOW)).isFalse()
    }

    @Test
    fun `more than fifty mails need the person`() {
        assertThat(testSubject.fitsInOnePass(50)).isTrue()
        assertThat(testSubject.fitsInOnePass(51)).isFalse()
    }
}
