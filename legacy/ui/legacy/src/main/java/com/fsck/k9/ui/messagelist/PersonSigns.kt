package com.fsck.k9.ui.messagelist

/** What the phone remembers of a sender (see [SenderMemory]). */
internal data class SenderFacts(
    /** In the address book, or someone the person already wrote to. */
    val isKnown: Boolean = false,
    /** One of its mails offers to leave a list (« List-Unsubscribe ») or says that it was sent in bulk. */
    val isBulk: Boolean = false,
    /** One of its mails ends with the name of the sender. */
    val hasSigned: Boolean = false,
)

/** Who writes, as far as the signs of a mail tell. */
internal enum class Writer {
    /** Someone the person knows: a real person whatever the mail talks about. */
    KNOWN,

    /** The signs of a real person: private address, address in their own name, signature. */
    PERSON,

    /** A school, a club, a town hall, a dentist: not an advertisement, not a private person either. */
    LOCAL,

    /** A company or a mail sent to many people. Never a person, whatever the AI says. */
    COMPANY,

    /** Nothing says who it is: not shown as a person, unless the AI understands that it is one. */
    UNSURE,
}

/** Tells real persons from companies and bulk mails. No Android code here. */
internal object PersonSigns {
    private fun words(vararg list: String) =
        Regex("(?<![a-z0-9])(?:" + list.joinToString("|") + ")(?![a-z0-9])")

    private val automaticAddress = Regex(
        "no-?_?reply|do-?not-?reply|ne-?_?pas-?_?repondre|newsletter|notification|marketing|mailer|mailing|bounce|automat",
    )
    private val sharedAddress = words(
        "infos?", "contact", "news", "services?", "clients?", "serviceclients?", "support", "hello", "bonjour",
        "communication", "commercial", "offres?", "promos?", "notif", "alertes?", "admin", "webmaster", "accueil",
        "secretariat", "compta", "comptabilite", "factures?", "facturation", "commandes?", "team", "equipe", "relation",
        "boutique", "shop", "store", "magasin", "club", "membres?", "abonnements?", "adherents?", "dons?",
    )
    private val bulkHosts = setOf(
        "news", "newsletter", "newsletters", "email", "emails", "e", "em", "info", "infos", "mailing", "mkt", "marketing",
        "crm", "offre", "offres", "promo", "notification", "notifications", "campaign", "communication", "contact",
    )
    private val companyName = words(
        "l'equipe", "equipe", "team", "service", "services", "service client", "newsletter", "boutique", "shop", "store",
        "magasin", "support", "officiel", "official", "groupe", "agence", "no-?reply", "notifications?", "info", "infos",
        "actualites?", "relation client",
    )
    private val localName = words(
        "ecole", "college", "lycee", "creche", "maternelle", "periscolaire", "universite", "mairie", "commune",
        "mediatheque", "bibliotheque", "club", "association", "asso", "amicale", "paroisse", "comite", "cabinet",
        "docteur", "dr", "dentiste", "medecin", "veterinaire", "kine", "syndic", "notaire", "avocat", "maitre", "garage",
        "syndicat", "conservatoire",
    )
    private val bulkText = Regex(
        "se desinscrire|desinscri(?:vez|ption)|desabonne(?:r|z|ment)|unsubscribe|version en ligne|" +
            "(?:voir|afficher|consulter|lire|ouvrir) (?:cet?|le) (?:e-?mail|message|mail|courriel) (?:dans|en ligne|sur)|" +
            "dans (?:votre|le|un) navigateur|(?:vous recevez|tu recois) (?:cet?|ce) (?:e-?mail|message|mail|courriel)|" +
            "ne (?:pas|plus) (?:y )?repondre|ne plus recevoir|message automatique|appels? aux dons?|defiscalis|" +
            "envoye automatiquement|gerer (?:vos|mes|tes) preferences",
    )
    private val reply = Regex("^(re|fwd?|tr|aw)\\s*:")

    // Formules de fin, suivies de près par le nom de celui qui écrit.
    private val closing = Regex(
        "(?<![a-z0-9])(?:cordialement|bien a (?:vous|toi)|amicalement|bises|bisous?|biz|je t'embrasse|a bientot|a demain|" +
            "a plus|a tres vite|bonne (?:journee|soiree|semaine)|bon week-?end|merci(?: d'avance| beaucoup)?|salutations|" +
            "affectueusement|sincerement|respectueusement|regards)(?![a-z0-9])",
    )
    private const val AFTER_CLOSING = 60
    private const val LAST_WORDS = 3
    private val notLetters = Regex("[^a-z0-9]+")

    /** True for « noreply@… »: a machine writes. */
    fun isAutomatic(address: String): Boolean =
        automaticAddress.containsMatchIn(MailRulesStore.normalize(address.substringBeforeLast('@')))

    /** « jean dupont » for a mail without a name from « jean.dupont@… ». */
    private fun nameFrom(address: String): String {
        val parts = MailRulesStore.normalize(address.substringBeforeLast('@')).split('.', '-', '_')
        val isName = parts.size in 2..3 && parts.all { part -> part.length >= 2 && part.all { it in 'a'..'z' } }
        return if (isName) parts.joinToString(" ") else ""
    }

    /** The words of a name long enough to be recognized, without titles. */
    private fun nameWords(name: String): List<String> =
        MailRulesStore.normalize(name).split(notLetters).filter { it.length >= 3 && it !in titles }

    private val titles = setOf("mme", "mlle", "monsieur", "madame")

    private fun hostOf(address: String) = address.substringAfterLast('@', "").trim().lowercase()

    /** « quechoisir » for « news.quechoisir.org ». */
    private fun brandOf(host: String): String =
        SenderInfoDialog.registrableDomain(host).substringBefore('.').replace(notLetters, "")

    /** The address is in the name of the person: « jean.dupont@… », « jdupont@… » or « jean@… » for Jean Dupont. */
    private fun isInTheirName(local: String, name: String, brand: String): Boolean {
        val all = MailRulesStore.normalize(name).split(notLetters).filter { it.isNotBlank() }
        if (all.size !in 2..5) return false
        val first = all.first()
        val last = all.last()
        val rest = all.drop(1).joinToString("")
        val parts = local.split(notLetters).filter { it.isNotBlank() }
        val joined = parts.drop(1).joinToString("")
        if (parts.size >= 2 && first.length >= 2) {
            if (parts[0] == first && (joined == rest || joined == last)) return true
            if (parts.last() == first && parts.dropLast(1).joinToString("").let { it == rest || it == last }) return true
        }
        val initial = first.take(1)
        val isShort = parts.joinToString("").let { it == initial + rest || it == initial + last || it == last + initial }
        if (isShort && last.length >= 3) return true
        // « jean@dupont.fr » est le Jean de la famille Dupont ; « prime@amazon.fr » n'est pas quelqu'un.
        return local == first && first.length >= 3 && first != brand && (brand == last || !brand.startsWith(first))
    }

    /** The name is the one of the site: « Que Choisir Ensemble » at quechoisir.org, « JULES » at jules.com. */
    private fun isBrand(name: String, brand: String): Boolean {
        if (brand.length < 3) return false
        val squeezed = MailRulesStore.normalize(name).replace(notLetters, "")
        return squeezed.length >= 3 && (squeezed.contains(brand) || brand.contains(squeezed))
    }

    /** True when [text] ends like a letter: « Bises, Amélie », « Cordialement, Jean Dupont ». */
    fun isSigned(address: String, name: String, text: String): Boolean {
        val normalized = MailRulesStore.normalize(text)
        if (normalized.isBlank() || companyName.containsMatchIn(MailRulesStore.normalize(name))) return false
        val brand = brandOf(hostOf(address))
        val signers = nameWords(name).filter { it != brand }
        if (signers.isEmpty()) return false
        fun signs(part: String) = !companyName.containsMatchIn(part) && part.split(notLetters).any { it in signers }
        // Un aperçu coupé finit par « … » : ses derniers mots ne sont pas la fin du mail.
        val isWhole = !normalized.endsWith("…")
        val lastWords = normalized.split(notLetters).filter { it.isNotBlank() }.takeLast(LAST_WORDS).joinToString(" ")
        return isWhole && signs(lastWords) ||
            closing.findAll(normalized).any { signs(normalized.substring(it.range.last + 1).take(AFTER_CLOSING)) }
    }

    fun writer(address: String, shownName: String, subject: String, preview: String, facts: SenderFacts): Writer {
        val isNameless = shownName.isBlank() || shownName.contains('@')
        // Sans nom affiché, l'adresse ne prouve une personne que si le mail répond ou est signé.
        val name = if (isNameless) nameFrom(address) else shownName
        val local = MailRulesStore.normalize(address.substringBeforeLast('@'))
        val host = hostOf(address)
        val who = MailRulesStore.normalize(name)
        val brand = brandOf(host)
        val isAutomatic = automaticAddress.containsMatchIn(local)
        val isShared = isAutomatic || sharedAddress.containsMatchIn(local)
        val isPrivate = SenderInfoDialog.registrableDomain(host) in SenderInfoDialog.personalProviders
        val isTheirs = !isShared && !isNameless && isInTheirName(local, name, brand)
        val isReply = reply.containsMatchIn(MailRulesStore.normalize(subject))
        val isBulkText = bulkText.containsMatchIn(MailRulesStore.normalize("$subject $preview"))
        val isBulkHost = host.removeSuffix(SenderInfoDialog.registrableDomain(host)).split('.').any { it in bulkHosts }
        return when {
            isAutomatic -> Writer.COMPANY
            facts.isKnown && !isShared && (isPrivate || isTheirs || !facts.isBulk) -> Writer.KNOWN
            isPrivate && !isShared -> when {
                localName.containsMatchIn(who) -> Writer.LOCAL
                // Une publicité transférée par un proche garde ses liens de désabonnement.
                isBulkText && !isReply -> Writer.COMPANY
                else -> Writer.PERSON
            }
            facts.isBulk || isBulkHost || isBulkText -> Writer.COMPANY
            localName.containsMatchIn(who) -> Writer.LOCAL
            isTheirs -> Writer.PERSON
            companyName.containsMatchIn(who) || isBrand(name, brand) -> Writer.COMPANY
            facts.hasSigned || isSigned(address, name, preview) -> Writer.PERSON
            facts.isKnown || isReply -> Writer.PERSON
            else -> Writer.UNSURE
        }
    }

    /**
     * True when the address alone shows a person. A signature proves nothing here: a company also ends its letters with
     * its name, and the person may have answered it.
     */
    fun isSomeone(address: String, shownName: String): Boolean =
        writer(address, shownName, subject = "", preview = "", SenderFacts()) == Writer.PERSON

    /** What the AI is told of the writer, or an empty text. */
    fun hint(writer: Writer): String = when (writer) {
        Writer.KNOWN -> "quelqu'un que la personne connaît"
        Writer.PERSON -> "écrit par une vraie personne"
        Writer.LOCAL -> "école, club ou service local"
        Writer.COMPANY -> "entreprise ou envoi en nombre"
        Writer.UNSURE -> ""
    }
}
