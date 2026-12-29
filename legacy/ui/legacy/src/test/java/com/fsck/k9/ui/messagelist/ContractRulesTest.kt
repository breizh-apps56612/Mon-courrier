package com.fsck.k9.ui.messagelist

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContractRulesTest {
    private fun day(day: Int, month: Int, year: Int = 2027, hour: Int = 0) = Calendar.getInstance().apply {
        clear()
        set(year, month, day, hour, 0)
    }.timeInMillis

    private val now = day(28, Calendar.DECEMBER, 2026, 14)

    private fun source(subject: String, text: String, isAd: Boolean = false) =
        TodoSource(subject, text, now - TodoRules.DAY_MS, isPerson = false, isAd = isAd, isNoReply = false)

    private fun contract(source: TodoSource) =
        Contract(StoryMail("ref", "Cinoche", source.subject, source.text, source.sent, false), ContractRules.find(source)!!)

    private val trial = source("Votre essai gratuit se termine bientôt", "Votre essai gratuit se termine le 2 janvier 2027.\nSans résiliation, votre abonnement sera facturé 11,99 € par mois.")
    private val renewal = source(
        "Échéance de votre contrat auto",
        "Votre contrat d'assurance auto arrive à échéance le 6 février 2027.\nIl sera renouvelé par tacite reconduction pour un an, au prix de 412,80 €.\n" +
            "Vous pouvez le résilier en nous écrivant au moins 30 jours avant cette date.",
    )
    private val rise = source("Évolution du prix de votre abonnement", "Le prix de votre abonnement internet passe de 29,99 € à 34,99 € par mois à partir du 17 janvier 2027.")

    @Test
    fun `the end of a trial`() {
        val found = contract(trial)
        assertEquals(ContractFact(ContractKind.TRIAL, day(2, Calendar.JANUARY), newPrice = "11,99 €"), found.fact)
        assertEquals(day(30, Calendar.DECEMBER, 2026, 9), ContractRules.ringAt(found, now))
        val soon = ContractRules.find(source("Cinoche", "Ton essai gratuit expire dans 3 jours."))
        assertEquals(day(30, Calendar.DECEMBER, 2026), soon?.at)
    }

    @Test
    fun `a trial that looks like an advert and a company filed among people are kept`() {
        val text = "Votre essai gratuit se termine le 2 janvier 2027. Votre abonnement sera ensuite facturé 11,99 € par mois."
        val trial = StoryMail("ref", "Cinoche", "Votre essai gratuit se termine bientôt", text, now - TodoRules.DAY_MS, false)
        assertEquals(ContractKind.TRIAL, ContractRules.find(ContractRules.sourceOf(trial, isAd = true))?.kind)
        val filed = trial.copy(isPerson = true, isSomeone = false)
        assertEquals(ContractKind.TRIAL, ContractRules.find(ContractRules.sourceOf(filed, isAd = false))?.kind)
        assertNull(ContractRules.find(ContractRules.sourceOf(filed.copy(isSomeone = true), isAd = false)))
    }

    @Test
    fun `a renewal is told before the notice`() {
        val found = contract(renewal)
        assertEquals(ContractFact(ContractKind.RENEWAL, day(6, Calendar.FEBRUARY), 30, newPrice = "412,80 €"), found.fact)
        assertEquals(day(7, Calendar.JANUARY), ContractRules.limit(found.fact))
        assertEquals(day(31, Calendar.DECEMBER, 2026, 9), ContractRules.ringAt(found, now))
        assertTrue(ContractRules.details(found, now).any { "jeudi 7 janvier" in it })
        assertTrue(ContractRules.details(found, day(20, Calendar.JANUARY)).any { "déjà passé" in it })
    }

    @Test
    fun `a price rise is told at once, but never at night`() {
        val found = contract(rise)
        assertEquals(ContractFact(ContractKind.PRICE, day(17, Calendar.JANUARY), oldPrice = "29,99 €", newPrice = "34,99 €"), found.fact)
        assertEquals(now, ContractRules.ringAt(found, now))
        assertEquals(day(29, Calendar.DECEMBER, 2026, 9), ContractRules.ringAt(found, day(28, Calendar.DECEMBER, 2026, 23)))
        assertEquals("Cinoche augmente son prix à partir du dimanche 17 janvier.", ContractRules.sentence(found))
    }

    @Test
    fun `adverts, lower prices and settled contracts are left out`() {
        assertNull(ContractRules.find(source("Nouveaux tarifs", "Découvrez nos nouveaux tarifs dès 9,99 € !", isAd = true)))
        assertNull(ContractRules.find(source("Essai gratuit", "Profitez d'un essai gratuit de 30 jours, puis 9,99 €.", isAd = true)))
        assertNull(ContractRules.find(source("Bonne nouvelle", "Le prix de votre abonnement passe de 34,99 € à 29,99 € le 17 janvier 2027.")))
        assertNull(ContractRules.find(source("Confirmation", "Votre abonnement a bien été renouvelé jusqu'au 6 février 2028. Renouvellement automatique activé.")))
        assertNull(ContractRules.find(source("Votre facture", "Votre facture de 19,99 € est disponible. Prélèvement le 5 janvier 2027.")))
        assertNull(ContractRules.find(source("Votre passeport", "Le renouvellement de votre passeport est possible en mairie dès le 5 janvier 2027.")))
    }

    @Test
    fun `the AI completes and corrects, with the words of the mail only`() {
        val odd = source("Votre abonnement évolue", "Dès le 1er mars 2027, votre formule coûtera 12,99 € et non plus 9,99 €. Résiliation possible.")
        assertTrue(ContractRules.mayMatter(odd))
        assertEquals(
            ContractFact(ContractKind.PRICE, day(1, Calendar.MARCH), oldPrice = "9,99 €", newPrice = "12,99 €"),
            ContractRules.merge("HAUSSE|01/03/2027|9,99|12,99", odd, null),
        )
        assertNull(ContractRules.merge("HAUSSE|05/04/2027|8,00|15,00", odd, null))
        assertNull(ContractRules.merge("RIEN", odd, null))
        val rule = ContractRules.find(renewal)
        assertEquals(rule, ContractRules.merge("RIEN", renewal, rule))
        assertEquals(rule, ContractRules.merge("RENOUVELLEMENT|06/02/2027|-|412,80", renewal, rule))
    }

    @Test
    fun `an address that is read is found in the mail`() {
        assertEquals("resiliation@box.fr", ContractRules.contactIn("Écrivez à noreply@box.fr ou à Resiliation@box.fr."))
    }
}
