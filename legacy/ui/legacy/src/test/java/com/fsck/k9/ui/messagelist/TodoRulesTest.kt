package com.fsck.k9.ui.messagelist

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TodoRulesTest {
    private val sent = at(2026, 12, 18, 10)
    private val now = at(2026, 12, 22, 18)

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, minute)
        }.timeInMillis

    private fun source(
        text: String,
        subject: String = "",
        isPerson: Boolean = false,
        isAd: Boolean = false,
        isNoReply: Boolean = false,
    ) = TodoSource(subject, text, sent, isPerson, isAd, isNoReply)

    private fun find(text: String, subject: String = "", isPerson: Boolean = false, isAd: Boolean = false) =
        TodoRules.find(source(text, subject, isPerson, isAd))

    @Test
    fun `bill with a deadline and an amount`() {
        val fact = find("Bonjour, le montant à payer est de 1 240,50 €. Merci de régler avant le 5 janvier.").single()

        assertEquals(TodoKind.PAY, fact.kind)
        assertEquals(at(2027, 1, 5), fact.due)
        assertEquals("1 240,50 €", fact.amount)
    }

    @Test
    fun `direct debit and receipts are not to pay`() {
        assertTrue(find("Votre facture de 84,52 € sera prélevée le 28 décembre.", "Votre facture : 84,52 €").isEmpty())
        assertTrue(find("Vous avez envoyé un paiement de 25,00 EUR.", "Reçu de votre paiement à Leboncoin").isEmpty())
        assertTrue(find("Facture à régler avant le 05/01/2027. Votre paiement a bien été reçu.").isEmpty())
    }

    @Test
    fun `adverts are left out`() {
        assertTrue(find("À payer avant le 5 janvier : 3 fois sans frais ! Envie de ski ?", isAd = true).isEmpty())
    }

    @Test
    fun `appointment with a time`() {
        val fact = find("Rappel de votre rendez-vous le mardi 12/01/2027 à 14h30 avec le Dr Morvan.").single()

        assertEquals(TodoKind.MEETING, fact.kind)
        assertEquals(at(2027, 1, 12, 14, 30), fact.due)
        assertTrue(fact.hasTime)
    }

    @Test
    fun `cancelled appointment and invitation to book are left out`() {
        assertTrue(find("Votre rendez-vous du 12 janvier à 9h est annulé.").isEmpty())
        assertTrue(find("Pensez à prendre rendez-vous. Nous fermons le 24 décembre.").isEmpty())
    }

    @Test
    fun `family mail with a day and a question gives both`() {
        val facts = find(
            "Coucou,\n\nOn se retrouve le 24 à 19h à la maison. Tu peux apporter le dessert ?\n\nBisous,\nMaman",
            "Repas de Noël",
            isPerson = true,
        )

        assertEquals(listOf(TodoKind.MEETING, TodoKind.REPLY), facts.map { it.kind })
        assertEquals(at(2026, 12, 24, 19), facts[0].due)
        assertEquals("Tu peux apporter le dessert ?", facts[1].what)
    }

    @Test
    fun `small talk and quoted questions wait for no answer`() {
        assertTrue(find("Salut, ça va ?\nMerci pour les photos.", isPerson = true).isEmpty())
        assertTrue(find("Oui, parfait.\nLe 12 déc. 2026 à 10:00, Alexis a écrit :\n> Tu viens samedi ?", isPerson = true).isEmpty())
        assertTrue(find("Tu viens samedi ?", isPerson = false).isEmpty())
    }

    @Test
    fun `numbers that look like dates`() {
        val text = TodoRules.plain("Support 24/7, tél. 02.98.12.10.05, prix 12.10 €, le 31/02/2027")

        assertTrue(TodoRules.dates(text, sent).isEmpty())
    }

    @Test
    fun `relative days`() {
        assertEquals(at(2026, 12, 19, 9), TodoRules.dates("demain a 9h", sent).single().at)
        assertEquals(at(2026, 12, 22, 14), TodoRules.dates("mardi a 14h", sent).single().at)
    }

    @Test
    fun `what is behind us is no longer to do`() {
        assertTrue(TodoRules.isCurrent(TodoFact(TodoKind.PAY, at(2026, 12, 20)), sent, now))
        assertTrue(!TodoRules.isCurrent(TodoFact(TodoKind.PAY, at(2026, 12, 1)), sent, now))
        assertTrue(!TodoRules.isCurrent(TodoFact(TodoKind.MEETING, at(2026, 12, 22, 9), hasTime = true), sent, now))
        assertTrue(TodoRules.isCurrent(TodoFact(TodoKind.MEETING, at(2026, 12, 22)), sent, now))
        assertTrue(!TodoRules.isCurrent(TodoFact(TodoKind.REPLY), at(2026, 11, 1), now))
    }

    @Test
    fun `reminders are offered before the day and never in the past`() {
        assertEquals(at(2027, 1, 2, 9), TodoRules.suggestReminder(TodoFact(TodoKind.PAY, at(2027, 1, 5)), now))
        assertEquals(at(2026, 12, 23, 9), TodoRules.suggestReminder(TodoFact(TodoKind.PAY, at(2026, 12, 24)), now))
        assertEquals(at(2026, 12, 23, 9), TodoRules.suggestReminder(TodoFact(TodoKind.PAY, at(2026, 12, 20)), now))
        val today = TodoFact(TodoKind.MEETING, at(2026, 12, 22, 19), hasTime = true)
        assertNull(TodoRules.suggestReminder(today, now))
        assertEquals(at(2026, 12, 23, 9), TodoRules.suggestReminder(TodoFact(TodoKind.REPLY), now))
    }

    @Test
    fun `the AI answer is read line by line`() {
        val answer = TodoRules.parseAnswer("1|PAYER|05/01/2027|-|84,52|facture\n2|RIEN\n**3|RDV|12/01/2027|14:30|-|dentiste**", List(4) { sent })

        assertEquals(TodoFact(TodoKind.PAY, at(2027, 1, 5), false, "84,52 €", "facture"), answer[0]?.single())
        assertEquals(emptyList<TodoFact>(), answer[1])
        assertEquals(at(2027, 1, 12, 14, 30), answer[2]?.single()?.due)
        assertNull(answer[3])
    }

    @Test
    fun `an amount or a date the AI made up is dropped`() {
        val mail = source("Voici la facture du plombier : 310 €. Tu la règles ?", isPerson = true)
        val made = TodoFact(TodoKind.PAY, at(2027, 3, 1), false, "999 €", "plombier")

        val fact = TodoRules.merge(mail, emptyList(), listOf(made)).single()

        assertNull(fact.due)
        assertEquals("", fact.amount)
    }

    @Test
    fun `the AI removes a question but not a written deadline`() {
        val rules = listOf(TodoFact(TodoKind.PAY, at(2027, 1, 5)), TodoFact(TodoKind.REPLY, what = "?"))

        assertEquals(listOf(TodoKind.PAY), TodoRules.merge(source("texte"), rules, emptyList()).map { it.kind })
    }
}
