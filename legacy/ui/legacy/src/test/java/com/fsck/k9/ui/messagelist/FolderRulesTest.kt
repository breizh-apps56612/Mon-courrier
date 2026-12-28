package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderRulesTest {
    @Test
    fun `the words of the sender and of the subject choose the folder`() {
        assertEquals(LifeTheme.CAR, FolderRules.themeOf("Garage du Port", "Votre facture du garage", "Voici la facture de votre révision."))
        assertEquals(LifeTheme.HEALTH, FolderRules.themeOf("Cabinet dentaire des Halles", "Rappel de votre rendez-vous", "Le 21 septembre à 14h30."))
        assertEquals(LifeTheme.SCHOOL, FolderRules.themeOf("École Jules Verne", "Programme de la fête", "Bonjour à tous les parents."))
        assertEquals(LifeTheme.CAR, FolderRules.themeOf("Assurances du Large", "Échéance de votre contrat", "Votre assurance auto pour la Clio, contrôle technique à jour, véhicule garé en parking."))
    }

    @Test
    fun `one word in the text is not enough, and a draw is left to the AI`() {
        assertNull(FolderRules.themeOf("Maman", "Repas de Noël", "On se gare au parking derrière la maison."))
        assertNull(FolderRules.themeOf("Fnac", "Votre commande", "Merci pour votre achat."))
        assertNull(FolderRules.themeOf("Secrétariat", "École et garage", ""))
        // « eau » n'est pas dans « cadeau ».
        assertNull(FolderRules.themeOf("Boutique", "Un cadeau pour vous", "Beau tableau."))
    }

    @Test
    fun `reads the answer of the AI`() {
        assertEquals(
            mapOf(0 to LifeTheme.HEALTH, 1 to null, 3 to LifeTheme.PAPERS),
            FolderRules.parse("1|SANTÉ\n**2|RIEN**\n3|VACANCES\nMail 4 | DEMARCHES\n9|ECOLE", 4),
        )
    }

    @Test
    fun `the facts name the folder and the mails`() {
        val facts = FolderRules.facts(LifeTheme.CAR, listOf(Triple("9 décembre 2026", "Garage du Port", "Facture de 186,40 €")))
        assertTrue("Dossier : Voiture" in facts && "- 9 décembre 2026, Garage du Port : Facture de 186,40 €" in facts)
    }
}
