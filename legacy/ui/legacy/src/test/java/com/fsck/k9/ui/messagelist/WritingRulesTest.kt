package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WritingRulesTest {
    @Test
    fun `the subject is taken from the first line`() {
        val mail = WritingRules.mail("**Objet : Devis salle de bain**\n\nBonjour,\nPouvez-vous passer ?")
        assertEquals(WrittenMail("Devis salle de bain", "Bonjour,\nPouvez-vous passer ?"), mail)
        assertEquals(WrittenMail(null, "Bonjour,\nObjet : rien"), WritingRules.mail("Bonjour,\nObjet : rien"))
    }

    @Test
    fun `only the corrected words are shown`() {
        val after = "Je suis allé au marché hier."
        val changed = WritingRules.changes("Je suis aller au marcher hier.", after).map { after.substring(it) }
        assertEquals(listOf("allé", "marché"), changed)
        assertTrue(WritingRules.changes(after, after).isEmpty())
    }

    @Test
    fun `numbers added or lost and missing text are told`() {
        val before = "Rendez-vous le 12 à 18 h avec les enfants, merci de me confirmer."
        assertTrue(WritingRules.warnings(before, before, "", isFix = true).isEmpty())
        assertEquals(2, WritingRules.warnings(before, before.replace("12", "13"), "", isFix = true).size)
        assertTrue(WritingRules.warnings(before, "Le 12 à 18 h.", "", isFix = true).any { "disparu" in it })
        assertTrue(WritingRules.warnings(before, "Le 12 à 18 h.", "", isFix = false).isEmpty())
    }

    @Test
    fun `a conversation is read from the oldest mail without the quotes`() {
        val mails = listOf(
            ConversationMail("b", "Léa", 2, "Oui, samedi me va.\n\nLe 3 mars 2026, Paul a écrit :\n> On se voit samedi ?"),
            ConversationMail("a", "Paul", 1, "On se voit samedi ?"),
            ConversationMail("b", "Léa", 2, "Oui, samedi me va."),
        )
        val digest = ConversationDigest.of(mails, { "jour $it" })
        assertEquals("De : Paul, le jour 1\nOn se voit samedi ?\n\n---\n\nDe : Léa, le jour 2\nOui, samedi me va.", digest.text)
        assertEquals(2, digest.total)
    }

    @Test
    fun `a long conversation keeps the first mail and the latest ones`() {
        val mails = (1..10).map { ConversationMail("$it", "P$it", it.toLong(), "mail numero $it " + "a".repeat(100)) }
        val digest = ConversationDigest.of(mails, { "$it" }, maxChars = 450)
        assertTrue("numero 1 " in digest.text && "numero 10 " in digest.text)
        assertFalse("numero 5 " in digest.text)
        assertTrue(digest.read < digest.total)
    }
}
