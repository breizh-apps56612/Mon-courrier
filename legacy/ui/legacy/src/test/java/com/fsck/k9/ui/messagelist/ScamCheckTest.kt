package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test

class ScamCheckTest {
    private fun mail(
        from: String,
        name: String,
        subject: String,
        text: String,
        links: List<Pair<String, String>> = emptyList(),
        replyTo: String = "",
        authentication: String = "",
        attachments: List<String> = emptyList(),
    ) = ScamMail(from, name, subject, text, links.map { ScamMail.Link(it.first, it.second) }, replyTo, authentication, attachments)

    private val scams = listOf(
        mail(
            "info@suivi-livraison-express.example", "Chronopost", "Votre colis est en attente",
            "Votre colis est bloqué. Veuillez régler les frais de douane de 1,99 € pour recevoir votre livraison.",
        ),
        mail(
            "contact@boulangerie.example", "Assurance Maladie", "Votre nouvelle carte Vitale est disponible",
            "Votre carte vitale expire. Renouvelez-la sous 48h.",
        ),
        mail(
            "service@mailer.example", "Crédit Agricole", "Votre compte est suspendu",
            "Votre compte a été suspendu. Merci de confirmer vos informations bancaires dans les 24h.",
        ),
        mail("noreply@sante.example", "Doctolib", "Urgent :", ""),
        mail("noreply@orange.com", "Doctolib", "important", "Confirmer votre compte"),
        mail("aide.client@gmail.com", "PayPal", "Reçu", "Merci de votre confiance."),
        mail("service@paypa1.com", "Service client", "Votre reçu", "Bonjour"),
        mail(
            "moi@demo.example", "", "Je t'ai filmé",
            "J'ai pris le contrôle de ta webcam. Envoie 500 € en Bitcoin sinon je publie tout.",
        ),
        mail(
            "brigade@outlook.fr", "Commissaire", "Convocation",
            "La brigade de protection des mineurs vous informe : pédopornographie, vous êtes convoqué au tribunal.",
        ),
        mail(
            "compta@fournisseur.example", "Fournisseur", "Facture 1204",
            "Bonjour, voici notre nouveau RIB pour les prochains règlements.",
        ),
        mail(
            "ami@gmail.com", "Un ami", "Coucou",
            "Mon téléphone est cassé, je suis joignable uniquement par mail. Peux-tu m'acheter des cartes cadeaux ?",
        ),
        mail(
            "x@antai-paiement.example", "ANTAI", "Amende impayée",
            "Votre contravention est impayée. Merci de la régler pour éviter une majoration.",
        ),
        mail("a@site.example", "Site", "Document", "Voir le fichier", links = listOf("http://192.0.2.10/login" to "Ouvrir")),
        mail("a@site.example", "Site", "Facture", "Ci-joint", attachments = listOf("facture.pdf.exe")),
        mail(
            "noreply@impots.gouv.fr", "impots.gouv", "Votre avis", "Bonjour",
            authentication = "mx.example; spf=fail smtp.mailfrom=x.example; dmarc=fail header.from=impots.gouv.fr",
        ),
    )

    private val normal = listOf(
        mail("noreply@colissimo.fr", "Colissimo", "Votre colis arrive demain", "Votre colis sera livré demain. Suivez-le sur colissimo.fr."),
        mail("noreply@notif-laposte.info", "La Poste", "Votre colis", "Des frais de douane sont à payer pour votre colis."),
        mail("service@paypal.fr", "PayPal", "Reçu de votre paiement", "Vous avez envoyé un paiement de 25,00 EUR."),
        mail(
            "alerte@societegenerale.fr", "Société Générale", "Votre compte",
            "Votre carte est bloquée. Confirmez votre identité sous 24h dans l'appli.",
        ),
        mail("maman@orange.fr", "Maman", "Repas de Noël", "Coucou, tu viens samedi ? Mon téléphone est cassé, nouveau numéro : 06."),
        mail("jean@laposte.net", "Jean Martin", "Photos", "Voici les photos de la randonnée."),
        mail(
            "news@boutique.example", "Boutique", "Soldes : dernier rappel",
            "Offre limitée, plus que 48h ! Livraison gratuite avec Colissimo, sans frais. Vous avez gagné 50 points.",
            links = listOf("https://clic.mailer.example/abc" to "www.boutique.example"),
        ),
        mail(
            "infos@banque-locale.example", "Ma banque", "Sécurité",
            "Nous ne vous demanderons jamais votre mot de passe. Ne communiquez pas votre code confidentiel par mail, jamais.",
        ),
        mail(
            "contact@asso.example", "Club de rando", "Sortie", "Rendez-vous dimanche. Réponds-moi vite.",
            replyTo = "tresorier@gmail.com",
        ),
        mail("news@info-fnac.example", "Orange", "Votre facture est disponible", "Votre facture de décembre est disponible."),
        mail("compte@jeu.example", "Jeu", "Bienvenue", "Merci de confirmer votre adresse e-mail pour activer votre compte."),
        mail("x@freelance.example", "Freelance", "Devis", "5 pcs à 20 € pièce, livraison sous 48h."),
        mail("rh@entreprise.example", "RH", "Mutuelle", "Votre remboursement de 12 € a été effectué par virement."),
    )

    @Test
    fun `should warn about scams and say why`() {
        val missed = scams.filterNot { ScamCheck.check(it).run { isSuspicious && reasons.isNotEmpty() } }

        assertThat(missed.map { it.subject }).isEmpty()
    }

    @Test
    fun `should leave normal mails alone`() {
        val wrong = normal.map { it to ScamCheck.check(it) }.filter { it.second.isSuspicious }

        assertThat(wrong.map { "${it.first.subject} : ${it.second.reasons}" }).isEmpty()
    }

    @Test
    fun `should not flag a link to the real site of the brand`() {
        val links = ScamCheck.linksOf("""<p><a class="b" href="https://www.paypal.com/fr?a=1&amp;b=2"><b>www.paypal.com</b></a></p>""")

        assertThat(links.single().url).isEqualTo("https://www.paypal.com/fr?a=1&b=2")
        assertThat(links.single().label).isEqualTo("www.paypal.com")
        val shop = ScamMail("a@boutique.example", "Boutique", "Commande", "Merci", links)
        assertThat(ScamCheck.check(shop).isSuspicious).isFalse()
    }

    @Test
    fun `should flag a link that shows a bank but leads elsewhere`() {
        val links = ScamCheck.linksOf("""<a href="https://connexion.example/x">https://www.creditmutuel.fr</a>""")
        val mail = ScamMail("a@inconnu.example", "Crédit Mutuel", "Message", "Bonjour", links)

        assertThat(ScamCheck.check(mail).isSuspicious).isTrue()
    }

    @Test
    fun `should warn when a public list names the sender or a link`() {
        val domains = ScamDomains.parse(listOf("#last-update\nfaux-site.example\nPas un domaine\n".reader().buffered()))
        val known = { host: String -> ScamSource.RED_FLAG.takeIf { domains.entryFor(host) != null } }
        val links = listOf(ScamMail.Link("https://www.faux-site.example/x", "Ouvrir"))

        assertThat(domains.size).isEqualTo(1)
        assertThat(domains.entryFor("site.example")).isEqualTo(null)
        assertThat(ScamCheck.check(ScamMail("a@faux-site.example", "A", "B", "C"), known).isSuspicious).isTrue()
        assertThat(ScamCheck.check(ScamMail("a@b.example", "A", "B", "C", links), known).isSuspicious).isTrue()
        assertThat(ScamCheck.check(ScamMail("a@b.example", "A", "B", "C"), known).isSuspicious).isFalse()
    }
}
