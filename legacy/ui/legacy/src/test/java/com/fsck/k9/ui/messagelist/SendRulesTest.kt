package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SendRulesTest {
    private fun kinds(typed: String, answered: String? = null, hasFiles: Boolean = false, subject: String = "") =
        SendRules.check(typed, subject, hasFiles, answered).map { it.kind }

    private val file = listOf(Forgotten.Kind.ATTACHMENT)
    private val question = listOf(Forgotten.Kind.QUESTION)

    @Test
    fun `an announced file that is not joined is noticed`() {
        listOf(
            "Bonjour,\nVous trouverez ci-joint mon attestation.\nCordialement",
            "Je te joins les photos du week-end.",
            "Le devis est en pièce jointe.",
            "Voici le document demandé.",
        ).forEach { assertEquals(it, file, kinds(it)) }
        assertEquals(file, kinds("Bonne lecture", subject = "Facture ci-jointe"))
    }

    @Test
    fun `nothing is said when the file is there or is not announced`() {
        assertTrue(kinds("Vous trouverez ci-joint mon attestation.", hasFiles = true).isEmpty())
        listOf(
            "J'ai bien reçu ta pièce jointe, merci.",
            "Je n'arrive pas à ouvrir la pièce jointe.",
            "Peux-tu me renvoyer le document joint ?",
            "On se voit demain à la maison.",
            "D'accord.\n\nLe 3 mars 2026, Julie a écrit :\n> Tu trouveras ci-joint le plan.",
        ).forEach { assertTrue(it, kinds(it).isEmpty()) }
    }

    @Test
    fun `a question left without an answer is noticed`() {
        assertEquals(question, kinds("Super, on vient avec plaisir !", "Coucou,\nVous arrivez à quelle heure ?\nBises"))
        assertEquals(question, kinds("Oui, avec plaisir !", "Vous serez combien à table ?"))
        assertEquals(question, kinds("Oui, c'est bon pour jeudi 7.", "C'est bon pour jeudi 7 ? À quelle heure ?"))
        assertEquals("Vous serez combien ?", SendRules.check("Oui !", "", false, "Vous venez ? Vous serez combien ?").first().proof)
    }

    @Test
    fun `an answered question is left alone`() {
        assertTrue(kinds("Vers 18 h !", "Vous arrivez à quelle heure ?").isEmpty())
        assertTrue(kinds("On sera quatre.", "Vous serez combien à table ?").isEmpty())
        assertTrue(kinds("Je ne sais pas encore, je te dis ça.", "Tu viens quand ?").isEmpty())
        assertTrue(kinds("Devant la gare.", "Où est-ce qu'on se retrouve ?\nOù se retrouve-t-on ?").isEmpty())
    }

    @Test
    fun `questions of the mail quoted below do not count`() {
        val mail = "Merci pour ta réponse.\n\nLe 3 mars 2026, Julie a écrit :\n> Tu viens quand ?"
        assertTrue(kinds("De rien !", mail).isEmpty())
    }
}
