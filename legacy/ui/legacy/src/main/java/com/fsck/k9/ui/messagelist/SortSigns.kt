package com.fsck.k9.ui.messagelist

/** How much a place found without the AI can be trusted. */
internal enum class Trust {
    /** Nothing but a common word: the AI, which reads the text, may decide otherwise. */
    GUESS,

    /** Clear words: the AI does not change it, but a real person who uses them is still a person. */
    FIRM,

    /** The sender is a known company, or the subject leaves no doubt (code, payslip, survey…). */
    SURE,
}

/** A place found from the sender and the subject, see [SortSigns.find]. */
internal data class SignedPlace(val category: MailCategory, val sub: String, val trust: Trust)

/**
 * What a sender or a subject says for certain. The model on the phone is small: it put train tickets, job offers and
 * security alerts in « Colis ». Where the sender's own address or plain words tell the place, they decide, and the AI
 * only keeps the mails they say nothing about. No Android code here. All texts come from [MailRulesStore.normalize].
 */
internal object SortSigns {
    private fun words(vararg list: String) = Regex("(?<![a-z0-9])(?:" + list.joinToString("|") + ")(?![a-z0-9])")

    // --- Expéditeurs : le domaine de l'adresse, jamais le nom affiché, que n'importe qui peut écrire.

    private fun domains(vararg list: String) =
        Regex("(?:^|\\.)(?:" + list.joinToString("|") { it.replace(".", "\\.") } + ")$")

    private val social = domains(
        "linkedin.com", "facebookmail.com", "facebook.com", "instagram.com", "twitter.com", "x.com", "tiktok.com",
        "youtube.com", "twitch.tv", "discord.com", "reddit.com", "redditmail.com", "pinterest.com", "snapchat.com",
        "meetup.com", "whatsapp.com",
    )
    private val carriers = domains(
        "colissimo.fr", "chronopost.fr", "pickup.fr", "colisprive.com", "colisprive.fr", "mondialrelay.fr",
        "mondialrelay.com", "relaiscolis.com", "dpd.fr", "dpd.com", "gls-france.com", "gls-group.eu", "ups.com", "dhl.com",
        "dhl.fr", "fedex.com", "vinted-go.com",
    )
    private val travel = domains(
        "connect.sncf", "sncf.com", "sncf.fr", "sncf-voyageurs.com", "sncf-connect.com", "oui.sncf", "ouigo.com",
        "ouigo-news.com", "trainline.com", "trainline.eu", "trainline.fr", "blablacar.fr", "blablacar.com", "flixbus.com",
        "flixbus.fr", "airfrance.fr", "airfrance.com", "transavia.com", "easyjet.com", "ryanair.com", "volotea.com",
        "vueling.com", "booking.com", "airbnb.com", "airbnb.fr", "eurostar.com", "ratp.fr",
    )
    private val health = domains(
        "doctolib.fr", "doctolib.com", "qare.fr", "maiia.com", "livi.fr", "keldoc.com", "monespacesante.fr",
    )
    private val taxes = domains("dgfip.finances.gouv.fr", "impots.gouv.fr", "caf.fr", "urssaf.fr", "antai.gouv.fr")
    private val administration = domains(
        "gouv.fr", "service-public.fr", "francetravail.fr", "pole-emploi.fr", "lassuranceretraite.fr", "digiposte.fr",
        "lidentitenumerique.info.laposte.fr", "lidentitenumerique.laposte.fr",
    )
    private val insurers = domains(
        "ameli.fr", "assurance-maladie.fr", "axa.fr", "maif.fr", "macif.fr", "matmut.fr", "mma.fr", "groupe-mma.fr",
        "gmf.fr", "maaf.fr", "groupama.fr", "directassurance.fr", "allianz.fr", "generali.fr", "harmonie-mutuelle.fr",
        "mgen.fr", "malakoffhumanis.com", "flitter.fr", "alan.com", "luko.eu", "leocare.eu",
    )
    private val banks = Regex(
        "(?:^|\\.)(?:boursobank\\.(?:com|info)|boursorama\\.(?:com|fr|info)|ca-[a-z-]+\\.fr|credit-agricole\\.fr|cmb\\.fr|" +
            "creditmutuel\\.fr|cic\\.fr|bnpparibas(?:\\.net|\\.com|\\.fr)?|hellobank\\.fr|socgen\\.com|societegenerale\\.fr|" +
            "sg\\.fr|labanquepostale\\.fr|lcl\\.fr|caisse-epargne\\.fr|banquepopulaire\\.fr|fortuneo\\.(?:fr|com)|" +
            "monabanq\\.com|revolut\\.com|n26\\.com|qonto\\.com|lydia-app\\.com|paypal\\.(?:fr|com)|wise\\.com|etoro\\.com|" +
            "traderepublic\\.com|mobilize-fs\\.(?:fr|com)|cofidis\\.fr|cetelem\\.fr|sofinco\\.fr|oney\\.fr|floabank\\.fr|" +
            "younited-credit\\.fr)$",
    )
    private val contracts = domains(
        "edf.fr", "relation-client-edf.fr", "engie.fr", "engie.com", "totalenergies.fr", "ekwateur.fr", "octopusenergy.fr",
        "enedis.fr", "grdf.fr", "veolia.fr", "saur.fr", "freetelecom.fr", "free.fr", "free-mobile.fr", "orange.fr", "sfr.fr",
        "bouyguestelecom.fr", "sosh.fr", "youprice.fr", "lycamobile.com", "canalplus.fr", "canal-plus.com", "spliiit.com",
        "account.netflix.com",
    )

    // Ces fournisseurs d'accès donnent aussi des adresses à leurs clients : seules les adresses de service comptent.
    private val mailboxDomains = setOf("free.fr", "orange.fr", "sfr.fr")
    private val serviceAddress =
        Regex("no-?_?reply|pas-?_?repondre|info|service|client|contact|assistance|facture|abonne|espace|notif")
    private val subscriptions = domains("netflix.com", "spotify.com", "deezer.com", "disneyplus.com", "primevideo.com")
    private val press = domains(
        "quechoisir.org", "60millions-mag.com", "lemonde.fr", "lefigaro.fr", "liberation.fr", "ouest-france.fr",
        "letelegramme.fr", "leparisien.fr", "20minutes.fr", "mediapart.fr", "substack.com",
    )

    // --- Objets qui ne laissent pas de doute.

    private val robots = Regex(
        "mailer-?daemon|undelivered mail|delivery status notification|mail delivery (?:sub)?system|returned mail|" +
            "echec de (?:la )?(?:remise|distribution)|maintenances? (?:de|du|programmee)|summary of failures|build failed|run failed|workflow run",
    )
    private val security = Regex(
        "alerte de (?:securite|connexion)|security alert|(?:incident|faille|violation).{0,30}(?:securite|donnees)|" +
            "securite des donnees|donnees sont compromises|data breach|" +
            "code (?:de |d')?(?:verification|securite|connexion|validation|confirmation|authentification|acces)|" +
            "(?:verification|security|login|sign-?in) code|one-time|usage unique|mot de passe|password|" +
            "(?:nouvelle|tentative de) connexion|new (?:login|sign-?in|device)|nouvel appareil|double authentification|" +
            "certaines donnees de votre compte|votre compte .{0,20}recupere|(?:verifie[rz]|confirme[rz]) (?:votre|le|ton) " +
            "(?:compte|adresse|e-?mail|numero)|verify your",
    )
    private val payslip = Regex("(?:bulletins?|fiches?) de (?:salaire|paie|paye)|payslip")
    private val survey = Regex(
        "votre avis (?:\\(?nous\\)?|compte|est)|donnez(?:-nous)? (?:nous )?votre avis|votre avis sur|" +
            "(?:enquete|questionnaire) de satisfaction|vous avez \\d+ minutes|comment s'est passe|evaluez|notez votre",
    )
    private val surveySender = Regex("satisfaction|enquete|survey|avis-sur|avis-verifies|trustpilot")
    private val unpaid = Regex(
        "(?:paiement|prelevement) (?:refuse|rejete|echoue|impaye)|absence de paiement|payment (?:failed|declined)|" +
            "receipt (?:#|for|from)|your .{0,40}receipt",
    )
    private val bill = Regex("(?<![a-z0-9])(?:factures? (?:de|du|n|est|disponible|d')|(?:votre|nouvelle) facture |echeancier)")
    private val payment = words("paiements?", "prelevements?", "remboursements?", "payment", "votre recu", "recu de", "receipt")
    private val order = Regex(
        "votre commande .{0,60}(?:confirme|expedie|livre|prepar|en route|disponible)|confirmation de (?:votre )?commande|" +
            "votre colis|(?:colis|commande) (?:a ete |est )?(?:expedie|livre)|numero de suivi",
    )
    private val ads = Regex(
        "(?<![a-z0-9])(?:-?\\d+ ?(?:%|€|euros?) (?:de reduction|offerts?|de remise|sur)|jusqu'a -?\\d+ ?(?:%|€)|-\\d+ ?(?:%|€)|" +
            "black (?:friday|november)|cyber ?(?:monday|week)|ventes? (?:privees?|flash)|nouvelles ventes|soldes|" +
            "codes? (?:promo|exclusif|reduc\\w*)|bons plans?|derniere chance|derniers jours|offres? exclusives?|" +
            "offre speciale|offres? (?:des|de) (?:fetes|noel)|parrain\\w*|carte cadeau|cartes cadeaux|cadeaux?|livraison (?:offerte|gratuite)|" +
            "economisez|reduisez vos|profitez-vous|avant l'heure|mois (?:gratuits?|offerts?)|gratuitement|appels? aux dons?|quoi de (?:beau|neuf)|vos avantages|" +
            "colis de noel|% off|for \\$\\d+|claim (?:up to|your))",
    )

    // « Votre cadeau est actif », « votre e-carte » : un achat, pas une publicité.
    private val boughtCard = Regex("e-?carte cadeau (?:est|a ete)|votre carte cadeau (?:est|a ete)")
    private val updates = words("newsletter", "supa update", "nouveautes", "actualites?", "daily", "hebdo\\w*")

    const val SECURITY = "Sécurité et codes"
    const val TRAVEL = "Voyages"
    const val HEALTH = "Santé et rendez-vous"
    const val ADMINISTRATION = "Démarches et administration"
    const val CONTRACTS = "Contrats et abonnements"
    const val ROBOTS = "Alertes techniques"
    const val SURVEYS = "Enquêtes et avis"
    const val SALARY = "Salaire"

    /** The sub-filters of « Services et comptes » and the words that lead to them. */
    val serviceSubs = listOf(
        ROBOTS to listOf(robots),
        SECURITY to listOf(security),
        HEALTH to listOf(
            words("rendez-vous", "rdv", "consultation", "soignant", "medecin", "sante", "ordonnance", "votre seance"),
        ),
        TRAVEL to listOf(words("voyages?", "trajet", "billets?", "train", "vol", "reservation", "sncf", "ouigo", "hebergement")),
        ADMINISTRATION to listOf(words("demarches?", "administrati\\w*", "service public", "france travail", "prefecture")),
        CONTRACTS to listOf(
            words(
                "contrats?", "abonnements?", "souscription", "resiliation", "documents?", "attestation", "signer",
                "signature", "etat des lieux", "forfait", "technicien", "votre compte", "espace client", "modifications?",
                "changements? importants?", "conditions", "terms",
            ),
        ),
    )

    fun isSocial(address: String): Boolean = social.containsMatchIn(hostOf(address))

    /** True when the words speak of an actual parcel or order, for the answers of the AI. */
    fun speaksOfParcel(title: String, text: String): Boolean =
        parcelTitle.containsMatchIn(title) || order.containsMatchIn(text)

    private val parcelTitle = words("colis", "commandes?", "livraison", "livree?", "expedi\\w*", "parcel", "shipped", "order")

    /** True when the words speak of money, for the answers of the AI. */
    fun speaksOfMoney(text: String): Boolean = money.containsMatchIn(text)

    private val money = words(
        "banque", "bancaires?", "factures?", "facturation", "paiements?", "payes?", "payer", "prelevements?", "virements?",
        "remboursements?", "assurances?", "mutuelle", "impots?", "invoice", "payment", "receipt", "paid", "credit", "epargne",
        "salaire", "echeance", "montant", "€", "eur",
    )

    /** True when the subject sells something. */
    fun isAd(title: String): Boolean = ads.containsMatchIn(title) && !boughtCard.containsMatchIn(title)

    private fun hostOf(address: String) = address.substringAfterLast('@', "").trim().lowercase()

    /** The place of a mail when its sender or its subject tells it, or null. [title] is the subject, [name] the shown name. */
    @Suppress("CyclomaticComplexMethod", "ReturnCount")
    fun find(address: String, name: String, title: String): SignedPlace? {
        val host = hostOf(address)
        val local = MailRulesStore.normalize(address.substringBeforeLast('@'))
        fun sure(category: MailCategory, sub: String) = SignedPlace(category, sub, Trust.SURE)
        fun firm(category: MailCategory, sub: String) = SignedPlace(category, sub, Trust.FIRM)
        val isAd = isAd(title)
        val isAdministration = administration.containsMatchIn(host)

        if (robots.containsMatchIn("$local $title")) return sure(MailCategory.SERVICES, ROBOTS)
        if (social.containsMatchIn(host)) {
            return if (isAd) firm(MailCategory.PROMO, OFFERS) else sure(MailCategory.SOCIAL, MailSorter.OTHERS)
        }
        if (security.containsMatchIn(title)) return firm(MailCategory.SERVICES, SECURITY)
        // Le site de l'administration parle d'enquêtes, de colis ou de soldes dans ses actualités.
        if (taxes.containsMatchIn(host)) return sure(MailCategory.BANK, TAXES)
        if (isAdministration) return sure(MailCategory.SERVICES, ADMINISTRATION)
        if (survey.containsMatchIn(title) || surveySender.containsMatchIn("$local@$host")) {
            return firm(MailCategory.PROMO, SURVEYS)
        }
        if (boughtCard.containsMatchIn(title)) return firm(MailCategory.BANK, PAYMENTS)
        if (payslip.containsMatchIn(title)) return sure(MailCategory.BANK, SALARY)
        if (carriers.containsMatchIn(host)) return sure(MailCategory.PARCELS, MailSorter.OTHERS)
        if (health.containsMatchIn(host)) return sure(MailCategory.SERVICES, HEALTH)
        if (press.containsMatchIn(host)) return sure(MailCategory.PROMO, NEWSLETTERS)
        if (unpaid.containsMatchIn(title)) return firm(MailCategory.BANK, PAYMENTS)
        if (travel.containsMatchIn(host)) {
            return if (isAd) firm(MailCategory.PROMO, OFFERS) else sure(MailCategory.SERVICES, TRAVEL)
        }
        val isCompanyMail = host !in mailboxDomains || serviceAddress.containsMatchIn(local)
        val company = when {
            banks.containsMatchIn(host) -> when {
                updates.containsMatchIn("$name $title") -> SignedPlace(MailCategory.PROMO, NEWSLETTERS, Trust.FIRM)
                payment.containsMatchIn(title) -> sure(MailCategory.BANK, PAYMENTS)
                else -> sure(MailCategory.BANK, ACCOUNTS)
            }
            insurers.containsMatchIn(host) -> sure(MailCategory.BANK, INSURANCE)
            contracts.containsMatchIn(host) && isCompanyMail -> when {
                bill.containsMatchIn(title) -> sure(MailCategory.BANK, BILLS)
                payment.containsMatchIn(title) -> sure(MailCategory.BANK, PAYMENTS)
                else -> sure(MailCategory.SERVICES, CONTRACTS)
            }
            subscriptions.containsMatchIn(host) -> sure(MailCategory.PROMO, SUBSCRIPTIONS)
            else -> null
        }
        return when {
            company != null -> if (isAd) firm(MailCategory.PROMO, OFFERS) else company
            order.containsMatchIn(title) -> null // Les mots-clés savent choisir entre colis et achat numérique.
            isAd -> firm(MailCategory.PROMO, OFFERS)
            else -> null
        }
    }

    private const val OFFERS = "Offres et soldes"
    private const val NEWSLETTERS = "Newsletters"
    private const val SUBSCRIPTIONS = "Abonnements"
    private const val PAYMENTS = "Paiements"
    private const val ACCOUNTS = "Comptes et virements"
    private const val INSURANCE = "Santé et assurance"
    private const val BILLS = "Factures"
    private const val TAXES = "Impôts et administration"
}
