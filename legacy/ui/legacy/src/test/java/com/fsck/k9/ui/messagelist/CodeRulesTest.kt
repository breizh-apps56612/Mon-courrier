package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodeRulesTest {
    @Test
    fun `finds the code of usual mails`() {
        assertEquals("482913", CodeRules.find("Votre code de vérification", "Bonjour,\nVotre code de vérification est 482913. Il est valable 10 minutes."))
        assertEquals("482913", CodeRules.find("482 913 est votre code de connexion", "Saisissez-le dans l'application."))
        assertEquals("482913", CodeRules.find("Connexion", "Voici votre code de sécurité.\n\n482913\n\nNe le partagez pas."))
        assertEquals("7731", CodeRules.find("Connexion à votre espace", "Pour vous connecter, saisissez le code : 7731"))
        assertEquals("904418", CodeRules.find("Your verification code", "G-904418 is your Google verification code."))
        assertEquals("120934", CodeRules.find("Code de confirmation", "Votre code de confirmation, valable 10 minutes, vous est envoyé le 28/12/2026 à 10h15 : 120934"))
        assertEquals("5FK9T", CodeRules.find("Votre compte Steam", "Voici le code Steam Guard pour vous connecter :\n\n5FK9T\n\nMerci"))
    }

    @Test
    fun `leaves the other numbers alone`() {
        assertNull(CodeRules.find("Soldes", "Avec le code promo HIVER26, -20 % jusqu'au 12 janvier 2027."))
        assertNull(CodeRules.find("Votre colis", "Votre code de retrait est 482913."))
        assertNull(CodeRules.find("Votre commande 482913", "Merci pour votre commande. Total 129,90 €."))
        assertNull(CodeRules.find("Sécurité", "Votre code de sécurité a été changé le 3 janvier 2027. Contactez-nous au 3639."))
        assertNull(CodeRules.find("Facture", "Votre code client : 48291377. Montant 120934 €"))
        assertNull(CodeRules.find("Salut", "Tu te souviens du code de la porte ? C'est 4821 je crois."))
    }
}
