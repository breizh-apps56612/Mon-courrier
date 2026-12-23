package com.fsck.k9.ui.messagelist

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PromiseRulesTest {
    // Vendredi 4 décembre 2026, 10 h.
    private val friday = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, 4, 10, 0)
    }.timeInMillis
    private val day = TodoRules.DAY_MS

    private fun letter(text: String, date: Long = friday, to: String = "karim@example.com", subject: String = "Vacances", ref: String = text) =
        SentLetter(ref, listOf(to), "Karim", subject, text, date)

    private fun find(letters: List<SentLetter>, received: List<ReceivedLetter> = emptyList(), now: Long = friday + 5 * day) =
        PromiseRules.find(letters, received, now)

    @Test
    fun `a promise not kept is found once its day has passed`() {
        val sent = listOf(letter("Salut Karim,\nJe t'envoie les photos ce week-end.\nÀ plus"))
        val found = find(sent).single()
        assertEquals(Pledge.Kind.PROMISE, found.kind)
        assertEquals("Je t'envoie les photos ce week-end.", found.quote)
        assertTrue(find(sent, now = friday + day).isEmpty())
    }

    @Test
    fun `several ways to promise`() {
        listOf(
            "Je vous rappelle lundi.", "Je m'en occupe dès que possible.", "Je reviens vers vous la semaine prochaine.",
            "Je te dirai ça demain.", "Je vais lui en parler, je te redis avant le 10 décembre.", "Je te l'apporterai.",
        ).forEach { assertNotNull(it, PromiseRules.promiseOf(letter(it))) }
    }

    @Test
    fun `what is not a promise is left alone`() {
        listOf(
            "Je t'envoie ci-joint le plan.", "Je te dis merci !", "Je t'envoie plein de bisous.", "Je ne te rappellerai pas demain.",
            "Tu me rappelles demain ?", "Je te rappelle que la réunion est lundi.", "On se voit lundi.",
            "Je t'appelle si tu veux.",
        ).forEach { assertNull(it, PromiseRules.promiseOf(letter(it))) }
    }

    @Test
    fun `a later mail to the same person closes the promise`() {
        val sent = listOf(letter("Je t'envoie les photos ce week-end."), letter("Voilà les photos !", friday + 2 * day))
        assertTrue(find(sent).isEmpty())
    }

    @Test
    fun `a question without an answer is found after a few days`() {
        val sent = listOf(letter("Bonjour,\nÀ quelle heure ouvre le guichet ?", to = "accueil@mairie.example", subject = "Horaires du guichet"))
        assertTrue(find(sent, now = friday + 3 * day).isEmpty())
        assertEquals(Pledge.Kind.NO_ANSWER, find(sent, now = friday + 14 * day).single().kind)
        val late = friday + 2 * day
        assertTrue(find(sent, listOf(ReceivedLetter("etat-civil@mairie.example", "Votre demande", late)), friday + 14 * day).isEmpty())
        assertTrue(find(sent, listOf(ReceivedLetter("x@autre.example", "RE: Horaires du guichet", late)), friday + 14 * day).isEmpty())
        assertEquals(1, find(sent, listOf(ReceivedLetter("x@autre.example", "Soldes", late)), friday + 14 * day).size)
    }

    @Test
    fun `small talk and robots are left alone`() {
        assertTrue(find(listOf(letter("Coucou, ça va ?"))).isEmpty())
        assertTrue(find(listOf(letter("Vous pouvez m'aider ?", to = "noreply@shop.example")), now = friday + 9 * day).isEmpty())
    }

    @Test
    fun `what the AI read replaces the words of the rules`() {
        val mail = letter("Salut,\nCompte sur moi pour les clés, tu les auras mardi.\nJe t'envoie les photos ce week-end.")
        val reading = PromiseRules.parse(
            "PROMESSE: Compte sur moi pour les clés, tu les auras mardi.\nPOUR: 08/12/2026\nQUESTION: RIEN", mail,
        )!!
        val read = mapOf(mail.ref to reading)
        val found = PromiseRules.find(listOf(mail), emptyList(), friday + 5 * day, read).single()
        assertEquals("Compte sur moi pour les clés, tu les auras mardi.", found.quote)
        assertTrue(PromiseRules.find(listOf(mail), emptyList(), friday + 2 * day, read).isEmpty())
        val nothing = mapOf(mail.ref to PromiseRules.parse("PROMESSE: RIEN\nPOUR: -\nQUESTION: RIEN", mail)!!)
        assertTrue(PromiseRules.find(listOf(mail), emptyList(), friday + 20 * day, nothing).isEmpty())
    }

    @Test
    fun `an offer is not a promise, even when the AI says so`() {
        val mail = letter("Super !\nJe conduis si tu veux.")
        val reading = PromiseRules.parse("PROMESSE: Je conduis si tu veux.\nPOUR: -\nQUESTION: RIEN", mail)!!
        assertTrue(PromiseRules.find(listOf(mail), emptyList(), friday + 20 * day, mapOf(mail.ref to reading)).isEmpty())
    }

    @Test
    fun `a sentence the AI made up is thrown away`() {
        val mail = letter("Salut, on se voit lundi.")
        val reading = PromiseRules.parse("PROMESSE: Je t'enverrai le contrat demain.\nPOUR: -\nQUESTION: RIEN", mail)!!
        assertNull(reading.promise)
        assertNull(PromiseRules.parse("Je ne sais pas.", mail))
    }
}
