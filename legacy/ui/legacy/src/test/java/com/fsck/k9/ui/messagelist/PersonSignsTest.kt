package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class PersonSignsTest {
    @Test
    fun `brands and bulk mails are companies`() {
        val bulk = SenderFacts(isBulk = true)

        assertThat(writer("infos@quechoisir.org", "Que Choisir Ensemble", "J-5 – APPEL AUX DONS")).isEqualTo(Writer.COMPANY)
        assertThat(writer("lettre@quechoisir.org", "Que Choisir Ensemble", "Test Carafes")).isEqualTo(Writer.COMPANY)
        assertThat(writer("jules@jules.com", "JULES", "Alexis, Top départ des VP")).isEqualTo(Writer.COMPANY)
        assertThat(writer("meyclub@edenred.com", "L'équipe Edenred Meyclub", "Maintenances")).isEqualTo(Writer.COMPANY)
        assertThat(writer("camille@mode.example", "Camille Petit", "Coucou", facts = bulk)).isEqualTo(Writer.COMPANY)
        assertThat(writer("bonjour@news.mode.example", "Camille", "Coucou")).isEqualTo(Writer.COMPANY)
        assertThat(writer("noreply@laposte.net", "La Poste", "Votre avis")).isEqualTo(Writer.COMPANY)
    }

    @Test
    fun `a private address or an address in their name is a person`() {
        assertThat(writer("amelie.legoff@gmail.com", "Amélie Le Goff", "Photos")).isEqualTo(Writer.PERSON)
        assertThat(writer("jean.dupont@travaux.example", "Jean Dupont", "Le chantier")).isEqualTo(Writer.PERSON)
        assertThat(writer("jdupont@travaux.example", "Jean Dupont", "Le chantier")).isEqualTo(Writer.PERSON)
        assertThat(writer("jean@dupont.example", "Jean Dupont", "Dimanche")).isEqualTo(Writer.PERSON)
        assertThat(writer("prime@amazon.example", "Amazon Prime", "Ce soir")).isEqualTo(Writer.COMPANY)
    }

    @Test
    fun `a signature shows a person`() {
        val text = "Bonjour, je passe demain vers 14 h pour le devis. Cordialement, Thierry Morvan 06 00 00 00 00"

        assertThat(writer("atelier@bois.example", "Thierry Morvan", "Passage", text)).isEqualTo(Writer.PERSON)
        assertThat(writer("atelier@bois.example", "Thierry Morvan", "Passage", "Bonjour")).isEqualTo(Writer.UNSURE)
        assertThat(PersonSigns.isSigned("a@bois.example", "Amélie", "On remet ça en janvier ?\n\nAmélie")).isTrue()
        assertThat(PersonSigns.isSigned("a@bois.example", "Amélie", "Amélie arrive demain avec les enfants et le chien…")).isFalse()
        assertThat(PersonSigns.isSigned("a@bois.example", "L'équipe Bois", "Cordialement, l'équipe Bois")).isFalse()
    }

    @Test
    fun `a company that signs with its name is not someone`() {
        assertThat(PersonSigns.isSomeone("contrats@assurances.example", "Assurances du Large")).isFalse()
        assertThat(PersonSigns.isSomeone("amelie.legoff@gmail.com", "Amélie Le Goff")).isTrue()
        assertThat(PersonSigns.isSomeone("jean.dupont@travaux.example", "Jean Dupont")).isTrue()
    }

    @Test
    fun `someone already known stays a person, their newsletters do not`() {
        val known = SenderFacts(isKnown = true)

        assertThat(writer("thierry@bois.example", "Thierry", "Votre facture", facts = known)).isEqualTo(Writer.KNOWN)
        assertThat(writer("noreply@bois.example", "Bois", "Votre facture", facts = known)).isEqualTo(Writer.COMPANY)
        assertThat(writer("lettre@bois.example", "Le bois", "Lettre", facts = known.copy(isBulk = true)))
            .isEqualTo(Writer.COMPANY)
    }

    @Test
    fun `schools and clubs are neither persons nor ads`() {
        assertThat(writer("contact@ecole.example", "École Jules Verne", "Fête")).isEqualTo(Writer.LOCAL)
        assertThat(writer("secretariat@fc.example", "Club de foot", "Planning")).isEqualTo(Writer.LOCAL)
    }

    @Test
    fun `an advertisement forwarded by a friend comes from the friend`() {
        val text = "Regarde ça ! Pour se désinscrire, cliquez ici"

        assertThat(writer("paul@gmail.com", "Paul", "Fwd: Les bottes", text)).isEqualTo(Writer.PERSON)
        assertThat(writer("mode@gmail.com", "Mode", "Les bottes", text)).isEqualTo(Writer.COMPANY)
    }

    @Test
    fun `the list follows the writer`() {
        fun sort(address: String, name: String, subject: String) = MailSorter.sort(address, name, subject, emptyList())

        assertThat(sort("lettre@quechoisir.org", "Que Choisir Ensemble", "Test Carafes").category).isEqualTo(MailCategory.PROMO)
        assertThat(sort("maman.lebreton@laposte.net", "Maman", "Repas de Noël").category).isEqualTo(MailCategory.PEOPLE)
        assertThat(sort("contact@ecole.example", "École Jules Verne", "Fête").sub).isEqualTo("Écoles, clubs et services")
        val order = sort("googleplay-noreply@google.com", "Google Play", "Votre commande Google Play")
        assertThat(order.category to order.sub).isEqualTo(MailCategory.BANK to "Paiements")
    }

    @Test
    fun `a guess from the sender never deletes a mail`() {
        val guessed = MailSort(MailCategory.PROMO, "Newsletters", MailSort.Source.SENDER)

        assertThat(AutoDeleteKind.NEWSLETTERS.matches(guessed, guessed)).isFalse()
        assertThat(AutoDeleteKind.NEWSLETTERS.matches(guessed.copy(source = MailSort.Source.AI), guessed)).isFalse()
    }

    private fun writer(
        address: String,
        name: String,
        subject: String,
        text: String = "",
        facts: SenderFacts = SenderFacts(),
    ) = PersonSigns.writer(address, name, subject, text, facts)
}
