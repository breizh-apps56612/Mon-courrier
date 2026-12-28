package com.fsck.k9.ui.messagelist

/** What is known of a mail when looking for a scam. In the list, only the first four fields are known. */
internal class ScamMail(
    val address: String,
    val name: String,
    val subject: String,
    val text: String,
    val links: List<Link> = emptyList(),
    val replyTo: String = "",
    /** The « Authentication-Results » header written by the mail server that received the mail. */
    val authentication: String = "",
    val attachments: List<String> = emptyList(),
) {
    class Link(val url: String, val label: String)
}

internal class ScamVerdict(val score: Int, val reasons: List<String>) {
    val isSuspicious: Boolean get() = score >= WATCH
    val isLikelyScam: Boolean get() = score >= LIKELY

    companion object {
        const val WATCH = 3
        const val LIKELY = 5
        val nothing = ScamVerdict(0, emptyList())
    }
}

/**
 * Looks for the signs of a scam in a mail, on the phone and without the AI. Each sign gives points and a sentence that
 * explains it. One weak sign is never enough: an alert that is often wrong would soon be ignored. The result is only
 * shown, nothing is ever blocked, moved or deleted because of it.
 */
internal object ScamCheck {
    /** A brand that scams often copy. [names] are looked for in the sender's name, [domains] are its real ones. */
    private class Brand(val label: String, names: String, domains: String, val tokens: Set<String> = emptySet()) {
        val pattern = Regex("(?<![a-z0-9])(?:$names)(?![a-z0-9])")
        val domains = domains.split(' ').toSet()

        // Liste exacte : « amazon.shop » peut être acheté par n'importe qui.
        fun owns(domain: String): Boolean = domain in domains
    }

    private val brands = listOf(
        Brand(
            "La Poste",
            "la ?poste|colissimo|digiposte",
            "laposte.fr laposte.net laposte.info notif-laposte.info colissimo.fr digiposte.fr laposte.com " +
                "labanquepostale.fr lapostemobile.fr",
            setOf("laposte", "colissimo", "digiposte"),
        ),
        Brand("Chronopost", "chronopost", "chronopost.fr chronopost.com", setOf("chronopost")),
        Brand("Mondial Relay", "mondial ?relay", "mondialrelay.fr mondialrelay.com inpost.fr", setOf("mondialrelay")),
        Brand("DHL", "dhl", "dhl.com dhl.fr dhl.de", setOf("dhl")),
        Brand("UPS", "ups", "ups.com", setOf("ups")),
        Brand("DPD", "dpd", "dpd.fr dpd.com", setOf("dpd")),
        Brand("FedEx", "fedex", "fedex.com", setOf("fedex")),
        Brand(
            "l'Assurance Maladie",
            "ameli|assurance ?maladie|carte vitale|cpam",
            "ameli.fr assurance-maladie.fr cpam.fr",
            setOf("ameli", "cartevitale", "vitale"),
        ),
        Brand("Doctolib", "doctolib", "doctolib.fr doctolib.com doctolib.de doctolib.it", setOf("doctolib")),
        Brand(
            "les impôts",
            "impots?|impots? gouv|dgfip|finances publiques|direction generale des finances publiques",
            "impots.gouv.fr finances.gouv.fr economie.gouv.fr interieur.gouv.fr service-public.fr",
            setOf("impots", "dgfip"),
        ),
        Brand("la CAF", "caf|allocations familiales", "caf.fr cnaf.fr", setOf("caf")),
        Brand("ANTAI (amendes)", "antai|amendes?\\.gouv", "antai.gouv.fr antai.fr amendes.gouv.fr", setOf("antai", "amendes", "amende")),
        Brand(
            "Crit'Air",
            "crit'?air",
            "certificat-air.gouv.fr developpement-durable.gouv.fr ecologie.gouv.fr",
            setOf("critair"),
        ),
        Brand("Mon Compte Formation", "mon compte formation", "moncompteformation.gouv.fr caissedesdepots.fr", setOf("cpf")),
        Brand("PayPal", "paypal", "paypal.com paypal.fr paypal-communication.com", setOf("paypal")),
        Brand(
            "Amazon",
            "amazon|amazon prime|prime video",
            "amazon.fr amazon.com amazon.de amazon.co.uk amazon.es amazon.it amazon.be amazon.nl primevideo.com " +
                "amazonaws.com amazonses.com amazon.eu audible.fr",
            setOf("amazon"),
        ),
        Brand("Netflix", "netflix", "netflix.com", setOf("netflix")),
        Brand("Spotify", "spotify", "spotify.com", setOf("spotify")),
        Brand("Disney+", "disney ?\\+|disney ?plus", "disneyplus.com disney.com disney.fr", setOf("disneyplus")),
        Brand("Apple", "apple|icloud|app store", "apple.com icloud.com", setOf("apple", "icloud")),
        Brand(
            "Microsoft",
            "microsoft|outlook|office ?365|onedrive",
            "microsoft.com microsoftonline.com outlook.com outlook.fr office.com live.com hotmail.com " +
                "sharepointonline.com onmicrosoft.com accountprotection.microsoft.com",
            setOf("microsoft", "office365", "outlook"),
        ),
        Brand("Google", "google|gmail", "google.com google.fr gmail.com youtube.com googlemail.com", setOf("google", "gmail")),
        Brand(
            "Facebook ou Instagram",
            "facebook|instagram|whatsapp",
            "facebook.com facebookmail.com instagram.com meta.com whatsapp.com fb.com",
            setOf("facebook", "instagram", "whatsapp"),
        ),
        Brand("Leboncoin", "le ?bon ?coin", "leboncoin.fr adevinta.com", setOf("leboncoin")),
        Brand("Vinted", "vinted", "vinted.fr vinted.com vinted.es vinted.be", setOf("vinted")),
        Brand("Orange", "orange|sosh", "orange.fr orange.com sosh.fr wanadoo.fr orange-business.com", emptySet()),
        Brand("SFR", "sfr|red by sfr", "sfr.fr sfr.com sfr.net red-by-sfr.fr", setOf("sfr")),
        Brand("Free", "free mobile|freebox|assistance free|service free", "free.fr free-mobile.fr freetelecom.fr", setOf("freemobile", "freebox")),
        Brand(
            "Bouygues Telecom",
            "bouygues ?telecom|bbox",
            "bouyguestelecom.fr bbox.fr bouygtel.fr",
            setOf("bouyguestelecom"),
        ),
        Brand("EDF", "edf", "edf.fr edf.com", setOf("edf")),
        Brand("Engie", "engie", "engie.fr engie.com", setOf("engie")),
        Brand("Crédit Agricole", "credit ?agricole", "credit-agricole.fr credit-agricole.com ca-moncommerce.com", setOf("creditagricole")),
        Brand("BNP Paribas", "bnp|bnp ?paribas|hello ?bank", "bnpparibas.com bnpparibas.net hellobank.fr", setOf("bnp", "bnpparibas")),
        Brand("Société Générale", "societe ?generale|sg banque", "societegenerale.fr sg.fr socgen.com societegenerale.com", setOf("societegenerale")),
        Brand("LCL", "lcl", "lcl.fr lcl.com", setOf("lcl")),
        Brand("CIC", "cic", "cic.fr", setOf("cic")),
        Brand("Crédit Mutuel", "credit ?mutuel", "creditmutuel.fr creditmutuel.com cmb.fr arkea.com cmso.com", setOf("creditmutuel")),
        Brand("Caisse d'Épargne", "caisse d'? ?epargne", "caisse-epargne.fr caisse-epargne.com", setOf("caisseepargne")),
        Brand("Banque Populaire", "banque ?populaire", "banquepopulaire.fr banquepopulaire.com", setOf("banquepopulaire")),
        Brand("La Banque Postale", "la banque postale|banque ?postale", "labanquepostale.fr laposte.fr", setOf("labanquepostale", "banquepostale")),
        Brand("BoursoBank", "bourso ?bank|boursorama", "boursobank.com boursobank.info boursorama.fr boursorama.com", setOf("boursobank", "boursorama")),
        Brand("Revolut", "revolut", "revolut.com", setOf("revolut")),
        Brand("Ledger, Binance ou Coinbase", "ledger|binance|coinbase", "ledger.com binance.com coinbase.com", setOf("ledger", "binance", "coinbase")),
    )

    private class Sign(val points: Int, val reason: String, vararg patterns: String) {
        private val regexes = patterns.map { Regex(it) }
        fun isIn(text: String) = regexes.all { it.containsMatchIn(text) }
    }

    private const val PRESSURE = "Il veut te faire agir vite, sans réfléchir (délai très court, dernier avis)."

    // Cherchés dans l'objet et le texte, en minuscules et sans accents.
    private val signs = listOf(
        Sign(
            1,
            "Il menace de bloquer ou de fermer un compte, une carte ou un accès.",
            "(?:comptes?|cartes?|acces|messagerie|boite mail|espace client|account).{0,60}(?:suspend|bloque|desactiv|restrein|" +
                "limitation|sera ferme|cloture|supprime|expire|verrouill|suspended|locked)",
        ),
        Sign(
            1,
            PRESSURE,
            "(?:sous|dans les|d'ici|avant|within) (?:12|24|48|72) ?h|dernier (?:avis|rappel|avertissement)|" +
                "action (?:immediate|requise|urgente)|immediatement|reponse urgente|urgent action",
        ),
        Sign(
            2,
            "Il demande des informations secrètes (mot de passe, carte bancaire, identité). Une banque ou une " +
                "administration ne les demande jamais par mail.",
            "(?:confirm|verif|valid|mettre a jour|mettez a jour|actualis|renseign|saisi|communiqu|envoy|fourni|update|verify)" +
                "[a-z]*.{0,45}(?:identifiants|mots? de passe|(?:coordonnees|informations|donnees) (?:bancaires|de paiement|personnelles)|" +
                "carte bancaire|numero de carte|code (?:secret|confidentiel|pin|de securite)|votre identite|password|" +
                "payment (?:details|information)|billing information)",
        ),
        Sign(
            2,
            "Il réclame une petite somme pour débloquer un colis. C'est l'arnaque au faux colis la plus courante.",
            "colis|livraison|paquet|parcel",
            "(?:regl|pay|acquitt|vers)[a-z]*.{0,50}(?:frais|taxe|droits) (?:de |d')?(?:douane|livraison|reexpedition|port|" +
                "expedition|affranchissement|traitement)|(?:frais|taxe|droits) (?:de |d')?(?:douane|livraison|reexpedition|port|" +
                "expedition|affranchissement|traitement).{0,50}(?:impaye|non regle|non paye|a regler|a payer|doivent etre)",
        ),
        Sign(
            2,
            "Il réclame le paiement d'une amende. Les vraies amendes se paient seulement sur amendes.gouv.fr.",
            "(?:amende|contravention|infraction).{0,80}(?:impaye|regl|payer|paiement|major)",
        ),
        Sign(
            2,
            "Il parle de renouveler ta carte Vitale. L'Assurance Maladie ne le demande jamais par mail.",
            "carte vitale.{0,60}(?:expir|renouvel|nouvelle|mise a jour|a jour|commander|disponible)",
        ),
        Sign(
            2,
            "Il promet un gros gain, un héritage ou un lot.",
            "(?:heritage|loterie|legs|fonds|gagnant|gagne).{0,120}(?:\\bmillions?\\b|\\d{2,3}[ .]?000 ?(?:€|eur|dollars|usd|\\$))",
        ),
        Sign(
            1,
            "Il annonce un cadeau ou un tirage au sort.",
            "vous avez ete (?:tire au sort|selectionne)|heureux gagnant|reclame[rz] votre (?:cadeau|lot|prix|gain)|claim your (?:prize|reward)",
        ),
        Sign(
            1,
            "Il promet un remboursement à réclamer.",
            "rembours[a-z]*.{0,80}(?:en attente|non reclame|cliqu|formulaire|reclamer)",
        ),
        Sign(
            5,
            "Il prétend t'avoir filmé et demande une rançon. C'est un mensonge envoyé en masse.",
            "webcam|camera|videos? intim|sites? (?:pour adultes|porno)|masturb",
            "bitcoin|\\bbtc\\b|crypto ?monnaie|portefeuille",
        ),
        Sign(
            5,
            "Il se fait passer pour la police ou la justice. Elles ne convoquent jamais par mail pour ce motif.",
            "pedopornograph|cyberpornograph|pedophil|exhibitionnis|cyber ?infraction|sites? pornograph",
            "police|gendarmerie|interpol|europol|procureur|brigade|convocation|tribunal",
        ),
        Sign(
            3,
            "Il demande un paiement par coupon ou carte prépayée. Aucun service sérieux ne se fait payer ainsi.",
            "transcash|neosurf|toneo ?first|paysafecard|(?:recharges?|tickets?|coupons?|cartes?) pcs",
        ),
        Sign(
            2,
            "Il raconte que son téléphone est cassé, ou qu'on ne peut le joindre que par mail. Appelle cette personne " +
                "au numéro que tu connais déjà.",
            "(?:telephone|portable|mobile).{0,30}(?:casse|perdu|en panne|vole|tombe)|(?:joignable|disponible) (?:uniquement|seulement|que) " +
                "par (?:mail|e-mail|courriel)|service a te demander|besoin d'un (?:petit )?service|(?:es-tu|etes-vous) disponible",
        ),
        Sign(
            1,
            "Il demande de l'argent ou des cartes cadeaux.",
            "(?:envoy|avanc|pret|fai|effectu|achet)[a-z]*.{0,40}(?:virement|\\bargent\\b|cartes? cadeaux?|cartes? google play|western union|mandat cash)",
        ),
        Sign(
            3,
            "Il annonce de nouvelles coordonnées bancaires. Vérifie par téléphone avant tout virement, au numéro que " +
                "tu connais déjà.",
            "nouveau rib|nouvelles coordonnees bancaires|changement de (?:rib|coordonnees bancaires|compte bancaire)|" +
                "(?:rib|coordonnees bancaires|compte bancaire) (?:a|ont|est|sont) (?:change|modifie)",
        ),
        Sign(
            2,
            "Il promet de gagner facilement de l'argent.",
            "(?:bitcoin|crypto|trading|investi).{0,100}(?:garanti|sans risque|doubl(?:er|ez)|par jour)",
        ),
    )

    // Les vraies banques écrivent « nous ne demandons jamais votre code » : ces phrases ne sont pas des signes.
    private val warning = Regex("jamais|phishing|hameconnage|arnaque|ne communiquez|ne nous communiquez|never ask")
    private val sentenceEnd = Regex("[.!?](?=\\s|$)|\\n{2,}")
    private val spaces = Regex("\\s+")

    private val shorteners = setOf(
        "bit.ly", "tinyurl.com", "cutt.ly", "is.gd", "rb.gy", "urlz.fr", "t.ly", "shorturl.at", "rebrand.ly", "goo.su",
    )
    private val freeHosting = listOf(
        ".weebly.com", ".web.app", ".firebaseapp.com", ".wixsite.com", ".000webhostapp.com", ".pages.dev", ".workers.dev",
        ".glitch.me", ".netlify.app", ".vercel.app", ".blogspot.com", ".godaddysites.com", ".duckdns.org",
    )
    private val ipAddress = Regex("\\d{1,3}(?:\\.\\d{1,3}){3}")
    private val host = Regex("^https?://(?:[^/?#@]*@)?([^/?#:]+)", RegexOption.IGNORE_CASE)
    private val shownAddress = Regex("^(?:https?://)?((?:[a-z0-9-]+\\.)+[a-z]{2,})(?:[/?#]\\S*)?$")
    private val mailInName = Regex("[a-z0-9._%+-]+@([a-z0-9-]+(?:\\.[a-z0-9-]+)+)")
    private val programs = Regex("\\.(?:exe|scr|js|jse|vbs|vbe|bat|cmd|ps1|hta|lnk|iso|msi|jar|apk)$")
    private val webPages = Regex("\\.(?:html?|shtml|svg)$")

    private const val MAX_TEXT = 20_000
    private const val MAX_REASONS = 6

    private class Found {
        val list = mutableListOf<Pair<Int, String>>()
        fun add(points: Int, reason: String) {
            if (list.none { it.second == reason }) list += points to reason
        }
    }

    private val bareAlarm = Regex("(?:tres )?(?:urgent|important|alerte|attention)[ :!.]*")
    private val randomText = Regex("(?<![A-Za-z0-9/_=%-])(?=[a-z]*[0-9])[a-z0-9]{60,}")

    /** [known] tells which public list names a host, see [ScamBase]. */
    fun check(mail: ScamMail, known: (String) -> ScamSource? = ScamBase::find): ScamVerdict {
        val found = Found()
        val domain = SenderInfoDialog.registrableDomain(mail.address.substringAfterLast('@', ""))
        val name = MailRulesStore.normalize(mail.name)
        known(mail.address.substringAfterLast('@', "").lowercase())?.let { source ->
            found.add(source.points, "Son adresse finit par « $domain », ${source.certainty} (liste ${source.label}).")
        }
        val senderBrand = brands.firstOrNull { it.owns(domain) }
        val isPersonal = domain in SenderInfoDialog.personalProviders
        // laposte.net, orange.fr… sont à la fois une marque et l'adresse de millions de particuliers.
        val isOfficial = senderBrand != null && !isPersonal || domain.endsWith("gouv.fr")

        // « La Poste » écrit depuis laposte.net, « Orange » depuis orange.fr : la marque a le droit à ce nom.
        // Une grande entreprise peut aussi être détournée : « Doctolib » n'écrit pas depuis orange.com.
        val saysItsName = isOfficial && senderBrand?.pattern?.containsMatchIn(name) != false
        val copied = if (saysItsName) null else brands.firstOrNull { it.pattern.containsMatchIn(name) && !it.owns(domain) }
        if (copied != null && domain.isNotEmpty()) {
            found.add(
                if (isPersonal) 3 else 2,
                "Il se présente comme ${copied.label}, mais l'adresse finit par « $domain », qui n'est pas une adresse " +
                    "connue de ${copied.label}.",
            )
        }
        // Seuls, ces deux signes ne disent rien ; avec un nom de marque copié, ils suffisent.
        if (copied != null && bareAlarm.matches(MailRulesStore.normalize(mail.subject))) {
            found.add(1, "L'objet presse sans rien dire d'autre.")
        }
        if (copied != null && randomText.containsMatchIn(mail.text)) {
            found.add(1, "Le texte est rempli de lettres au hasard, pour tromper les filtres.")
        }
        mailInName.find(name)?.let { match ->
            val shown = SenderInfoDialog.registrableDomain(match.groupValues[1])
            if (domain.isNotEmpty() && shown != domain) {
                found.add(2, "Le nom affiche une adresse en « $shown », mais le mail vient de « $domain ».")
            }
        }
        if (!isOfficial && !isPersonal) lookalike(domain)?.let { (brand, disguised) ->
            // Le nom de la marque seul est déjà compté plus haut : beaucoup d'enseignes ont un second domaine.
            if (disguised) {
                found.add(3, "L'adresse « $domain » imite celle de ${brand.label} avec des caractères ressemblants.")
            } else if (copied == null) {
                found.add(2, "L'adresse « $domain » contient le nom de ${brand.label}, mais ce n'est pas son adresse connue.")
            }
        }

        if (!isOfficial) content(mail, found)
        authentication(mail, isOfficial, domain, found)
        links(mail, isOfficial, domain, copied, found)
        listedLinks(mail, known, found)
        attachments(mail, found)

        val replyDomain = SenderInfoDialog.registrableDomain(mail.replyTo.substringAfterLast('@', ""))
        if (replyDomain.isNotEmpty() && replyDomain != domain && replyDomain in SenderInfoDialog.personalProviders && !isPersonal) {
            found.add(if (copied != null) 2 else 1, "Ta réponse partirait vers une adresse personnelle en « $replyDomain ».")
        }

        return ScamVerdict(
            score = found.list.sumOf { it.first },
            reasons = found.list.sortedByDescending { it.first }.take(MAX_REASONS).map { it.second },
        )
    }

    fun isKnownBrand(domain: String): Boolean = brands.any { it.owns(domain) } || domain.endsWith("gouv.fr")

    /** True when the server that received the mail says that the address of the sender is not the real one. */
    fun isForged(mail: ScamMail): Boolean {
        val results = mail.authentication.lowercase()
        return "dmarc=fail" in results || "dmarc=" !in results && "spf=fail" in results && "dkim=pass" !in results
    }

    private fun content(mail: ScamMail, found: Found) {
        val text = MailRulesStore.normalize("${mail.subject}\n\n${mail.text.cut(MAX_TEXT)}").replace('’', '\'')
        val useful = text.split(sentenceEnd).filterNot { warning.containsMatchIn(it) }
            .joinToString(". ").replace(spaces, " ")
        signs.forEach { if (it.isIn(useful)) found.add(it.points, it.reason) }
    }

    private fun authentication(mail: ScamMail, isOfficial: Boolean, domain: String, found: Found) {
        if (isForged(mail)) {
            found.add(
                if (isOfficial) 3 else 1,
                "Ton serveur de mail n'a pas pu confirmer qu'il vient vraiment de « $domain » : l'adresse est peut-être imitée.",
            )
        }
    }

    private fun links(mail: ScamMail, isOfficial: Boolean, domain: String, copied: Brand?, found: Found) {
        for (link in mail.links) {
            val target = host.find(link.url)?.groupValues?.get(1)?.lowercase() ?: continue
            val targetDomain = SenderInfoDialog.registrableDomain(target)
            if (ipAddress.matches(target)) {
                found.add(3, "Un lien mène à une suite de chiffres ($target) au lieu d'un vrai nom de site.")
                continue
            }
            if (targetDomain != domain) {
                val imitated = lookalike(targetDomain)
                if (imitated != null) {
                    val (brand, disguised) = imitated
                    found.add(
                        if (disguised) 3 else if (isOfficial) 1 else 2,
                        "Un lien mène à « $targetDomain », qui ressemble à ${brand.label} mais n'est pas son site connu.",
                    )
                }
            }
            if (target.split('.').any { it.startsWith("xn--") }) {
                found.add(1, "Un lien mène à une adresse avec des caractères spéciaux, qui peut imiter un site connu.")
            }
            if (isOfficial) continue
            if (targetDomain in shorteners) found.add(1, "Un lien raccourci ($targetDomain) cache sa vraie destination.")
            if (freeHosting.any { target.endsWith(it) }) {
                found.add(if (copied != null) 2 else 1, "Un lien mène à une page hébergée gratuitement ($target).")
            }
            val shown = shownAddress.find(link.label.trim().lowercase())?.groupValues?.get(1)
                ?.let { SenderInfoDialog.registrableDomain(it) } ?: continue
            val shownBrand = brands.firstOrNull { it.owns(shown) } ?: continue
            if (shown !in SenderInfoDialog.personalProviders && !shownBrand.owns(targetDomain)) {
                found.add(2, "Un lien affiche « $shown » mais mène en fait à « $targetDomain ».")
            }
        }
    }

    private fun listedLinks(mail: ScamMail, known: (String) -> ScamSource?, found: Found) {
        // Un seul suffit : le même site revient souvent dix fois dans un mail.
        mail.links.mapNotNull { host.find(it.url)?.groupValues?.get(1)?.lowercase() }.distinct()
            .mapNotNull { target -> known(target)?.let { target to it } }
            .maxByOrNull { it.second.points }
            ?.let { (target, source) ->
                found.add(source.points, "Un lien mène à « $target », ${source.certainty} (liste ${source.label}).")
            }
    }

    private fun attachments(mail: ScamMail, found: Found) {
        for (file in mail.attachments) {
            val lower = file.trim().lowercase()
            if (programs.containsMatchIn(lower)) {
                found.add(3, "La pièce jointe « $file » est un programme. Ne l'ouvre pas.")
            } else if (webPages.containsMatchIn(lower)) {
                found.add(1, "La pièce jointe « $file » est une page web, souvent utilisée pour voler des mots de passe.")
            }
        }
    }

    private fun undisguise(label: String): String = label.replace("rn", "m").replace("vv", "w")
        .map { digits[it] ?: it }.joinToString("")

    private val digits = mapOf('0' to 'o', '1' to 'l', '3' to 'e', '4' to 'a', '5' to 's', '7' to 't')

    /** The brand that [domain] copies, and true when it does so with look-alike characters (« paypa1.com »). */
    private fun lookalike(domain: String): Pair<Brand, Boolean>? {
        if (domain.isEmpty() || domain.endsWith("gouv.fr") || brands.any { it.owns(domain) }) return null
        val label = domain.substringBefore('.')
        val words = label.split('-') + label.replace("-", "")
        brands.firstOrNull { brand -> words.any { it in brand.tokens } }?.let { return it to false }
        // Seulement les noms assez longs : « d4l » ou « 5fr » se ressemblent trop par hasard.
        val plain = words.filter { undisguise(it) != it }.map { undisguise(it) }
        return brands.firstOrNull { brand -> plain.any { it.length >= 5 && it in brand.tokens } }?.let { it to true }
    }

    private val anchor = Regex(
        """<a\s[^>]{0,2000}?href\s*=\s*["']([^"']{1,2000})["'][^>]{0,2000}>([\s\S]{0,1500}?)</a>""",
        RegexOption.IGNORE_CASE,
    )
    private val tag = Regex("<[^>]*>")
    private const val MAX_LINKS = 200
    private const val MAX_HTML = 400_000

    /** The links of a mail written in HTML. */
    fun linksOf(html: String): List<ScamMail.Link> = anchor.findAll(html.take(MAX_HTML)).take(MAX_LINKS).map {
        ScamMail.Link(it.groupValues[1].replace("&amp;", "&").trim(), it.groupValues[2].replace(tag, "").trim())
    }.toList()
}
