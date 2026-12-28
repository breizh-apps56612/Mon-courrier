package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import org.junit.Test

/** Kinds of mails found in the wrong place in a real mailbox, with invented names. */
class SortSignsTest {
    @Test
    fun `job offers stay in the social network`() {
        val mail = sort("jobalerts-noreply@linkedin.com", "Alertes LinkedIn", "Technicien maintenance H/F chez Exemple")

        assertThat(mail.category to mail.sub).isEqualTo(MailCategory.SOCIAL to "LinkedIn")
        assertThat(mail.detail).isEqualTo("Emplois")
    }

    @Test
    fun `trips, appointments, codes and scripts are services`() {
        assertThat(place("noreply@connect.sncf", "SNCF Connect", "Confirmation de votre commande"))
            .isEqualTo(MailCategory.SERVICES to SortSigns.TRAVEL)
        assertThat(place("no-reply@doctolib.fr", "Doctolib", "Votre rendez-vous est confirmé"))
            .isEqualTo(MailCategory.SERVICES to SortSigns.HEALTH)
        assertThat(place("no-reply@accounts.google.com", "Google", "Alerte de sécurité"))
            .isEqualTo(MailCategory.SERVICES to SortSigns.SECURITY)
        assertThat(place("service@boutique.example", "Boutique", "Votre code de connexion à votre compte : 000000"))
            .isEqualTo(MailCategory.SERVICES to SortSigns.SECURITY)
        assertThat(place("noreply-apps-scripts-notifications@google.com", "", "Summary of failures for Google Apps Script"))
            .isEqualTo(MailCategory.SERVICES to SortSigns.ROBOTS)
        assertThat(place("mailer-daemon@laposte.net", "Mail Delivery System", "Undelivered Mail Returned to Sender"))
            .isEqualTo(MailCategory.SERVICES to SortSigns.ROBOTS)
    }

    @Test
    fun `only the real address makes a service`() {
        assertThat(place("noreply@sante.example", "Doctolib", "Urgent :").second).isEqualTo(MailSorter.OTHERS)
    }

    @Test
    fun `ads of a bank or a shop are promos, their other mails are not`() {
        assertThat(place("noreply@boursobank.com", "BoursoBank", "Le solde de votre compte est bas").first)
            .isEqualTo(MailCategory.BANK)
        assertThat(place("noreply@boursobank.com", "BoursoBank", "Parrainage : jusqu'à 150€ offerts").first)
            .isEqualTo(MailCategory.PROMO)
        assertThat(place("contact@boutique.example", "Boutique", "Pensez à la carte cadeau").first).isEqualTo(MailCategory.PROMO)
        assertThat(place("contact@boutique.example", "Boutique", "Votre commande est confirmée").first)
            .isEqualTo(MailCategory.PARCELS)
        assertThat(place("noreply@edf.fr", "EDF", "Votre facture est disponible")).isEqualTo(MailCategory.BANK to "Factures")
        assertThat(place("noreply@avis.example", "Boutique", "Donnez-nous votre avis"))
            .isEqualTo(MailCategory.PROMO to SortSigns.SURVEYS)
    }

    @Test
    fun `a person who speaks of a bill or a parcel is still a person`() {
        assertThat(place("jean.exemple@gmail.com", "Jean Exemple", "La facture du plombier").first).isEqualTo(MailCategory.PEOPLE)
        assertThat(place("jean.exemple@free.fr", "Jean Exemple", "Un cadeau pour Maman").first).isEqualTo(MailCategory.PEOPLE)
        assertThat(place("marie.exemple@agence.example", "marie.exemple@agence.example", "Re: état des lieux").first)
            .isEqualTo(MailCategory.PEOPLE)
    }

    @Test
    fun `an ad only the new signs recognize is never deleted automatically`() {
        val ad = sort("contact@boutique.example", "Boutique", "Pensez à la carte cadeau")

        assertThat(AutoDeleteKind.OFFERS.matches(ad, ad)).isFalse()
    }

    private fun sort(address: String, name: String, subject: String) =
        MailSorter.sort(address, name, subject, emptyList())

    private fun place(address: String, name: String, subject: String) =
        sort(address, name, subject).let { it.category to it.sub }
}
