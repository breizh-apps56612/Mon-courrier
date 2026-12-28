package com.fsck.k9.ui.messagelist

import android.content.Context
import java.text.Normalizer

/** Categories that Mon Courrier can sort mails into, without moving them on the server. */
enum class MailCategory(val label: String) {
    PARCELS("Colis"),
    BANK("Banque et factures"),

    /** What a company or an administration says of an account, a trip, an appointment… : not an ad, not a bill. */
    SERVICES("Services et comptes"),
    SOCIAL("Réseaux sociaux"),
    PROMO("Promos"),
    PEOPLE("Personnes"),
}

/**
 * Where a mail is sorted: a category, inside it a sub-filter (for example Banque et factures / Paiements), and inside
 * that a third level, [detail] (for example PayPal). The detail is the sender, or for social networks the kind of
 * notification (Messages, Invitations…), unless a rule names it.
 */
data class MailSort(
    val category: MailCategory,
    val sub: String,
    val source: Source = Source.KEYWORDS,
    val detail: String = "",
) {
    /**
     * Who decided: a rule of the person, one of their corrections, the AI, the built-in keywords, or, when no word was
     * recognized, what is known of the sender (see [PersonSigns]).
     */
    enum class Source { RULE, LEARNED, AI, KEYWORDS, SENDER }
}

/** What the chips at the top of the list select. */
data class MailFilter(
    val unreadOnly: Boolean = false,
    val category: MailCategory? = null,
    val sub: String? = null,
    val starredOnly: Boolean = false,
    /** Third level, inside [sub]. */
    val detail: String? = null,
    val attachmentsOnly: Boolean = false,
) {
    val isAll: Boolean get() = !unreadOnly && category == null && !starredOnly && !attachmentsOnly
}

/** Where a condition of a rule looks: everywhere (sender and subject), the sender, the subject or the mail text. */
enum class RuleField { ALL, FROM, SUBJECT, TEXT }

/** One condition of a rule: one of [words] is found in [field] (or none of them when [negated]). */
data class RuleTerm(val field: RuleField, val words: List<String>, val negated: Boolean)

/**
 * A rule written by the user. [pattern] is the normalized text left of `=`. Every condition must hold
 * (conditions are separated by `&`). The mail then goes to [category], and to the sub-filter [sub] if given.
 */
data class MailRule(
    val pattern: String,
    val category: MailCategory,
    val sub: String? = null,
    val terms: List<RuleTerm> = MailRulesStore.parseTerms(pattern),
    /** Third level, inside [sub]: `motif = Catégorie / Sous-filtre / Détail`. */
    val detail: String? = null,
) {
    fun matches(who: String, subject: String, text: String): Boolean = terms.isNotEmpty() && terms.all { term ->
        val target = when (term.field) {
            RuleField.ALL -> "$who $subject"
            RuleField.FROM -> who
            RuleField.SUBJECT -> subject
            RuleField.TEXT -> text
        }
        term.words.any { target.contains(it) } != term.negated
    }
}

/** Keeps the rules of the user as text, one rule per line: `motif = Catégorie`. */
class MailRulesStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("mon_courrier", Context.MODE_PRIVATE)

    init {
        MailLessons.init(context)
        SenderMemory.init(context)
        MailAi.init(context)
        DeferredTrash.init(context)
        ScamStore.init(context)
        Snooze.init(context)
    }

    var text: String
        get() = preferences.getString(KEY_RULES, "").orEmpty()
        set(value) {
            preferences.edit().putString(KEY_RULES, value).apply()
        }

    fun rules(): List<MailRule> {
        val current = text
        MailAi.rulesText = current
        synchronized(memo) {
            if (memo.first == current) return memo.second
        }
        val parsed = parse(current)
        synchronized(memo) { memoSet(current, parsed) }
        return parsed
    }

    companion object {
        private const val KEY_RULES = "rules"
        private val accents = Regex("\\p{Mn}+")
        private var memo: Pair<String?, List<MailRule>> = null to emptyList()

        private fun memoSet(text: String, rules: List<MailRule>) {
            memo = text to rules
        }

        private val fieldPrefixes = listOf(
            "de:" to RuleField.FROM,
            "expediteur:" to RuleField.FROM,
            "objet:" to RuleField.SUBJECT,
            "texte:" to RuleField.TEXT,
            "contenu:" to RuleField.TEXT,
        )

        /**
         * One rule per line: `conditions = Catégorie`, `conditions = Catégorie / Sous-filtre` or
         * `conditions = Catégorie / Sous-filtre / Détail`.
         * Conditions: `mot`, `de:mot`, `objet:mot`, `texte:mot`, `mot1 | mot2` (one of them),
         * `!mot` or `sauf mot` (not this word), joined by `&` (all of them). A line starting with `#` is a note.
         */
        fun parse(text: String): List<MailRule> = text.lines().mapNotNull { line ->
            if (line.trimStart().startsWith("#")) return@mapNotNull null
            val index = line.lastIndexOf('=')
            if (index <= 0) return@mapNotNull null
            val pattern = normalize(line.substring(0, index))
            val target = line.substring(index + 1)
            val parts = target.split('/', limit = 3).map { it.trim() }
            val sub = parts.getOrNull(1)?.ifBlank { null }
            val detail = parts.getOrNull(2)?.ifBlank { null }?.takeIf { sub != null }
            val category = categoryFromName(parts[0]) ?: return@mapNotNull null
            if (pattern.isBlank()) return@mapNotNull null
            MailRule(
                pattern,
                category,
                sub?.replaceFirstChar { it.uppercase() },
                detail = detail?.replaceFirstChar { it.uppercase() },
            ).takeIf { it.terms.isNotEmpty() }
        }

        fun parseTerms(pattern: String): List<RuleTerm> = pattern.split('&').mapNotNull { raw ->
            var part = raw.trim()
            var negated = false
            if (part.startsWith("!")) {
                negated = true
                part = part.removePrefix("!").trim()
            } else if (part.startsWith("sauf ")) {
                negated = true
                part = part.removePrefix("sauf ").trim()
            }
            var field = RuleField.ALL
            fieldPrefixes.firstOrNull { part.startsWith(it.first) }?.let { (prefix, f) ->
                field = f
                part = part.removePrefix(prefix).trim()
            }
            val words = part.split('|').map { it.trim() }.filter { it.isNotEmpty() }
            if (words.isEmpty()) null else RuleTerm(field, words, negated)
        }

        fun categoryFromName(name: String): MailCategory? {
            val wanted = normalize(name)
            return MailCategory.entries.firstOrNull {
                normalize(it.label) == wanted || it.name.equals(wanted, ignoreCase = true)
            }
        }

        fun normalize(value: String): String {
            val decomposed = Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD)
            return decomposed.replace(accents, "")
        }
    }
}

/** Sorts mails into categories from the sender and the subject. Rules of the user come first. */
object MailSorter {
    // Mots cherchés en mots entiers (pluriel en s ou x accepté) : « ameli » ne doit pas attraper « Amélie ».
    // Un mot terminé par * est un début de mot : « expedi* » attrape « expédié » et « expédition ».
    private val parcels = keywords(
        "colis", "livraison", "expedi*", "suivi de commande", "votre commande", "votre livraison", "shipped", "parcel",
        "colissimo", "chronopost", "mondial relay", "point relais", "ups.com", "dhl", "fedex", "amazon.fr/gp",
    )
    private val bank = keywords(
        "banque", "bank", "boursobank", "boursorama", "releve", "virement", "facture", "invoice", "paiement",
        "payment", "prelevement", "avis d'impot", "impots.gouv", "ameli", "caf.fr", "assurance", "mutuelle",
        "remboursement", "paypal", "recu de", "receipt", "edf", "engie",
    )
    private val social = keywords(
        "linkedin*", "facebook*", "instagram*", "twitter*", "x.com", "tiktok*", "youtube*", "twitch*", "discord*",
        "reddit*", "pinterest*", "snapchat*", "meetup*", "whatsapp*",
    )
    private val promo = keywords(
        "newsletter", "offre", "promo*", "soldes", "% de reduction", "vente flash", "bon plan", "decouvrez",
        "code reduc*", "unsubscribe", "se desinscrire", "marketing", "netflix",
    )

    // Achats sans colis : « votre commande Google Play » est un reçu.
    private val digitalSellers = keywords(
        "google play", "googleplay*", "app store", "itunes", "steampowered*", "netflix", "spotify", "deezer", "epicgames*",
    )
    private val automaticSenders = keywords("noreply", "no-reply", "newsletter", "donotreply", "notification")

    private fun keywords(vararg words: String): List<Regex> = words.map { word ->
        val stem = word.removeSuffix("*")
        val end = if (word.endsWith("*")) "" else "(?:s|x)?(?![a-z0-9])"
        Regex("(?<![a-z0-9])" + Regex.escape(stem) + end)
    }

    // Sous-filtres : le premier groupe qui correspond l'emporte, sinon le dernier libellé de la catégorie.
    private val parcelSubs = listOf(
        "Livré ou à retirer" to keywords(
            "livre", "livree", "a ete livre*", "delivered", "disponible", "a retirer", "point relais", "depose",
            "votre colis vous attend", "en attente de retrait",
        ),
        "En route" to keywords(
            "expedi*", "en cours de livraison", "en route", "shipped", "en transit", "suivi", "tracking", "achemin*",
        ),
        "Commandes" to keywords(
            "votre commande", "confirmation de commande", "commande n", "order", "merci pour votre achat",
        ),
        "Retours" to keywords("retour", "return", "rembourse*"),
    )
    private val bankSubs = listOf(
        SortSigns.SALARY to keywords("bulletin de salaire", "bulletin de paie", "fiche de paie", "salaire"),
        "Impôts et administration" to keywords(
            "impot*", "dgfip", "impots.gouv", "caf.fr", "caf", "urssaf", "service-public", "ants", "france travail",
            "pole emploi", "amende*",
        ),
        "Santé et assurance" to keywords("ameli", "mutuelle", "assurance", "sante", "cpam", "doctolib", "pharmacie"),
        "Factures" to keywords("facture", "invoice", "echeance", "edf", "engie", "totalenergies", "abonnement"),
        "Paiements" to keywords("paypal", "paiement", "payment", "recu de", "receipt", "prelevement", "lydia"),
        "Comptes et virements" to keywords("banque", "bank", "releve", "virement", "solde", "carte", "boursobank"),
    )
    private val socialNetworks = listOf(
        "LinkedIn" to "linkedin", "Facebook" to "facebook", "Instagram" to "instagram", "X (Twitter)" to "twitter",
        "X (Twitter)" to "x.com", "TikTok" to "tiktok", "YouTube" to "youtube", "Twitch" to "twitch",
        "Discord" to "discord", "Reddit" to "reddit", "Pinterest" to "pinterest", "Snapchat" to "snapchat",
        "Meetup" to "meetup", "WhatsApp" to "whatsapp",
    ).map { (label, word) -> label to keywords("$word*") }
    private val promoSubs = listOf(
        "Abonnements" to keywords(
            "netflix", "spotify", "deezer", "disneyplus*", "disney+", "canal+", "prime video", "apple tv", "abonnement",
        ),
        SortSigns.SURVEYS to keywords("enquete de satisfaction", "votre avis", "questionnaire"),
        "Offres et soldes" to keywords(
            "offre", "promo*", "soldes", "% de reduction", "vente flash", "bon plan", "code reduc*", "black friday",
            "gratuit*", "derniers jours",
        ),
        "Newsletters" to keywords("newsletter", "lettre d'information", "hebdo*", "actualite*", "decouvrez"),
        "Notifications" to keywords("noreply", "no-reply", "donotreply", "notification", "alerte"),
    )
    // Troisième niveau des réseaux sociaux : le genre de notification, cherché dans l'objet.
    private val socialKinds = listOf(
        // Avant les autres : une offre d'emploi parle aussi de messages et de personnes à suivre.
        "Emplois" to keywords("emploi*", "job*", "candidature*", "recrut*", "recrute*", "poste", "technicien*", "a pourvoir"),
        "Messages" to keywords("message*", "vous a ecrit", "a envoye un*", "inbox", "discussion*", "attends votre reponse"),
        "Invitations" to keywords(
            "invitation*", "demande de connexion", "ajoutez", "connaissez peut-etre", "veut rejoindre", "veulent rejoindre", "demande d'ami", "demandes d'ami", "connexion*",
            "abonne*", "follow*", "suivre",
        ),
        "Réactions" to keywords("comment*", "aime", "reaction*", "mention*", "identifie*", "like*", "partage*"),
        "Événements" to keywords("evenement*", "event*", "anniversaire*", "live", "en direct"),
        "Actualités" to keywords(
            "post", "article", "nouvelle pour vous", "actu", "incontournable", "profil populaire", "jeu de reflexion",
            "badge*", "parcours",
        ),
    )
    private val jobSenders = Regex("^job")
    private const val JOBS = "Emplois"
    private val replyPrefix = Regex("^(re|fwd?|tr|aw)\\s*:")

    /** Labels of the built-in sub-filters, in the order the chips show them. */
    fun builtInSubs(category: MailCategory): List<String> = when (category) {
        MailCategory.PARCELS -> parcelSubs.map { it.first } + OTHERS
        MailCategory.BANK -> bankSubs.map { it.first } + OTHERS
        MailCategory.SERVICES -> SortSigns.serviceSubs.map { it.first } + OTHERS
        MailCategory.SOCIAL -> socialNetworks.map { it.first }.distinct() + OTHERS
        MailCategory.PROMO -> promoSubs.map { it.first } + OTHERS
        MailCategory.PEOPLE -> listOf(CONVERSATIONS, NEW_MESSAGES, LOCAL)
    }

    const val OTHERS = "Autres"
    private const val CONVERSATIONS = "Conversations"
    private const val NEW_MESSAGES = "Nouveaux messages"
    private const val LOCAL = "Écoles, clubs et services"
    private const val NEWSLETTERS = "Newsletters"
    private const val NOTIFICATIONS = "Notifications"
    private const val OFFERS = "Offres et soldes"
    private val notLetters = Regex("[^a-z0-9]+")
    private const val PAYMENTS = "Paiements"

    private fun List<Regex>.foundIn(text: String): Boolean = any { it.containsMatchIn(text) }

    private val collator = java.text.Collator.getInstance(java.util.Locale.FRENCH).apply {
        strength = java.text.Collator.PRIMARY
    }

    /** Names in alphabetical order (accents ignored), « Autres » last. Used by every screen that lists filters. */
    fun alphabetical(names: Collection<String>): List<String> =
        names.distinct().sortedWith { a, b ->
            when {
                a == OTHERS && b != OTHERS -> 1
                b == OTHERS && a != OTHERS -> -1
                else -> collator.compare(a, b)
            }
        }

    // Noms que l'IA donne parfois au lieu d'un vrai sous-filtre : le nom de la catégorie, en anglais ou en français.
    private val categoryWords = setOf(
        "people", "person", "persons", "personne", "personnes", "contact", "contacts", "humain", "humains",
        "services", "service", "comptes", "compte", "services et comptes", "bank", "banque", "banques", "finance", "finances", "parcels", "parcel", "colis", "social", "reseaux",
        "reseaux sociaux", "promo", "promos", "promotion", "promotions", "other", "others", "autre", "autres", "divers",
        "misc", "general", "inbox",
    )
    private val englishSubs = mapOf(
        "invoices" to "factures", "invoice" to "factures", "bills" to "factures", "payments" to "paiements",
        "payment" to "paiements", "taxes" to "impots", "tax" to "impots", "insurance" to "assurance",
        "health" to "sante", "orders" to "commandes", "order" to "commandes", "shipping" to "en route",
        "shipped" to "en route", "delivered" to "livre", "returns" to "retours", "newsletter" to "newsletters",
        "subscriptions" to "abonnements", "deals" to "offres", "offers" to "offres", "sales" to "soldes",
        "notifications" to "notifications", "conversation" to "conversations", "replies" to "conversations",
        "new" to "nouveaux messages", "messages" to "nouveaux messages",
    )

    /**
     * Brings a sub-filter written by the AI back to one of the sub-filters of the category (or of the person's
     * rules): « Assurance » becomes « Santé et assurance », « People » becomes « Nouveaux messages », « Taxes »
     * becomes « Impôts et administration ». Applied to old answers too, so the chips never show twins.
     */
    fun canonicalSub(category: MailCategory, raw: String, own: List<String> = emptyList()): String {
        val choices = (own + builtInSubs(category)).distinct()
        val n = MailRulesStore.normalize(raw).replace(Regex("[^a-z0-9 ]+"), " ").replace(Regex("\\s+"), " ").trim()
        val fallback = if (category == MailCategory.PEOPLE) NEW_MESSAGES else OTHERS
        if (n.isBlank() || n in categoryWords) return fallback
        choices.firstOrNull { MailRulesStore.normalize(it) == n }?.let { return it }
        val text = englishSubs[n] ?: n
        // Mêmes mots-clés que le tri de l'appli : « assurance » → Santé et assurance, « impot » → Impôts…
        val byKeywords = builtInSub(category, text, text, text)
        if (byKeywords != OTHERS && byKeywords in choices) return byKeywords
        // Un mot en commun avec un sous-filtre existant (début de mot).
        val stems = text.split(' ').filter { it.length >= 4 }.map { it.take(5) }
        choices.firstOrNull { choice ->
            MailRulesStore.normalize(choice).split(Regex("[^a-z0-9]+")).filter { it.length >= 4 }
                .any { word -> stems.any { word.startsWith(it) } }
        }?.let { return it }
        return fallback
    }

    /**
     * [words] comes from the rules and keywords (slow to compute), [base] adds what is known of the [writer], [raw] the
     * answer of the AI (quick) and [result] the corrections of the person.
     */
    private class Cached(
        val words: Words,
        val writer: Writer,
        val base: MailSort,
        val raw: MailSort,
        val result: MailSort,
        val aiVersion: Int,
        val sendersVersion: Int,
    )

    /** What the rules and the words say, and how much it can be trusted. */
    private class Words(val sort: MailSort, val trust: Trust)

    private const val CACHE_SIZE = 20_000
    private val cache = HashMap<String, Cached>()
    private var cacheRules: List<MailRule>? = null

    @Volatile
    private var warmRules: List<MailRule>? = null

    @Volatile
    private var warmAiVersion = -1

    @Volatile
    private var warmSendersVersion = -1

    /** False when the rules, the senders or the answers of the AI changed since the last [warmUp]: sorting would be slow. */
    fun isWarm(rules: List<MailRule>): Boolean = warmAiVersion == MailAi.version &&
        warmSendersVersion == SenderMemory.version && warmRules == rules

    /**
     * Sorts these mails ahead of time, away from the main thread, so that showing the list only reads the answers.
     * Sorting a whole mailbox on the main thread froze the scrolling at each new mail and each batch of the AI.
     */
    fun warmUp(items: List<MessageListItem>, rules: List<MailRule>) {
        SenderMemory.refresh()
        val aiVersion = MailAi.version
        val sendersVersion = SenderMemory.version
        items.forEach { sort(it, rules) }
        ScamStore.warmUp(items)
        warmRules = rules
        warmAiVersion = aiVersion
        warmSendersVersion = sendersVersion
    }

    fun classify(sender: String, name: String, subject: String, rules: List<MailRule>): MailCategory =
        sort(sender, name, subject, rules).category

    fun sort(sender: String, name: String, subject: String, rules: List<MailRule>, preview: String = ""): MailSort =
        find(sender, name, subject, rules, preview).result

    /** Where this mail would be without the corrections of the person. */
    fun sortWithoutLessons(sender: String, name: String, subject: String, rules: List<MailRule>, preview: String): MailSort =
        find(sender, name, subject, rules, preview).raw

    /** Where the rules and the words of the mail put it, without the AI nor the corrections. */
    fun sortWithoutAi(item: MessageListItem, rules: List<MailRule>): MailSort = find(
        sender = item.displayAddress?.address.orEmpty(),
        name = item.displayName.toString(),
        subject = item.subject.orEmpty(),
        rules = rules,
        preview = item.previewText,
    ).base

    /** Who writes this mail, from the signs of the mail and of its sender. */
    internal fun writer(sender: String, name: String, subject: String, preview: String): Writer =
        PersonSigns.writer(sender, name, subject, preview, SenderMemory.factsOf(sender))

    private fun find(sender: String, name: String, subject: String, rules: List<MailRule>, preview: String): Cached {
        val aiVersion = MailAi.version
        val sendersVersion = SenderMemory.version
        synchronized(cache) {
            if (cacheRules !== rules && cacheRules != rules) {
                cache.clear()
                cacheRules = rules
            }
        }
        // Le début du texte compte aussi : signature, lien de désabonnement, règles « texte: ».
        val key = "$sender\u0000$name\u0000$subject\u0000${preview.length}\u0000${preview.hashCode()}"
        val known = synchronized(cache) { cache[key] }
        val sameSenders = known?.takeIf { it.sendersVersion == sendersVersion }
        if (sameSenders != null && sameSenders.aiVersion == aiVersion) return sameSenders
        val words = known?.words ?: compute(sender, name, subject, preview, rules)
        val writer = sameSenders?.writer ?: writer(sender, name, subject, preview)
        val base = sameSenders?.base ?: withWriter(words, writer, sender, name, subject)
        val isDecided = base.source == MailSort.Source.RULE || writer == Writer.KNOWN ||
            words.trust != Trust.GUESS && base.category == words.sort.category
        val raw = if (isDecided) {
            withAiDetail(base, sender, name, subject)
        } else {
            MailAi.lookup(sender, name, subject)?.takeUnless { isMistaken(it, base, writer, subject, preview) }?.let { found ->
                val sub = canonicalSub(found.category, found.sub, ownSubs(rules, found.category))
                val ai = found.copy(sub = if (found.category == base.category) closerSub(sub, base.sub) else sub)
                // Le détail donné par l'IA est le plus précis ; sinon l'expéditeur (ou le genre de notification).
                when {
                    ai.detail.isNotBlank() -> ai
                    ai.category == base.category -> ai.copy(detail = base.detail)
                    else -> ai.copy(detail = detailFor(ai.category, sender, name, subject))
                }
            } ?: base
        }
        val found = Cached(
            words, writer, base, raw, MailLessons.apply(sender, name, subject, raw), aiVersion, sendersVersion,
        )
        synchronized(cache) {
            // Another thread may have changed the rules in the meantime: this answer is then not kept.
            if (cacheRules === rules || cacheRules == rules) {
                if (cache.size > CACHE_SIZE) cache.clear()
                cache[key] = found
            }
        }
        return found
    }

    /**
     * The mails without any known word used to be all « Personnes ». Now they are only when the writer is a person, and
     * someone the person knows stays there whatever they talk about.
     */
    private fun withWriter(found: Words, writer: Writer, sender: String, name: String, subject: String): MailSort {
        val words = found.sort
        if (words.source == MailSort.Source.RULE) return words
        val isPerson = writer == Writer.KNOWN || writer == Writer.PERSON && found.trust != Trust.SURE
        if (!isPerson && words.category != MailCategory.PEOPLE) return words
        // Une personne qui parle de facture ou de colis reste une personne, sauf si l'objet ne laisse aucun doute.
        val category = when (writer) {
            Writer.KNOWN, Writer.PERSON, Writer.LOCAL -> MailCategory.PEOPLE
            Writer.COMPANY, Writer.UNSURE -> companyPlace(sender, subject)
        }
        val own = subFor(category, sender, name, subject)
        val sub = when {
            writer == Writer.LOCAL -> LOCAL
            category != MailCategory.PROMO || own != OTHERS -> own
            SenderMemory.factsOf(sender).isBulk -> NEWSLETTERS
            else -> NOTIFICATIONS
        }
        return MailSort(category, sub, MailSort.Source.SENDER, detailFor(category, sender, name, subject))
    }

    /** A mail sent to many people is an ad or a newsletter; an automatic one sent to one person is about a service. */
    private fun companyPlace(sender: String, subject: String): MailCategory {
        val title = MailRulesStore.normalize(subject)
        val speaksOfService = SortSigns.serviceSubs.any { (_, words) -> words.any { it.containsMatchIn(title) } }
        val isAutomatic = PersonSigns.isAutomatic(sender)
        return if ((isAutomatic || speaksOfService) && (speaksOfService || !SenderMemory.factsOf(sender).isBulk)) {
            MailCategory.SERVICES
        } else {
            MailCategory.PROMO
        }
    }

    /** « Autres » says nothing, and a shop whose sale quotes Disney is not a subscription: the words of the mail win. */
    private fun closerSub(ai: String, base: String): String = when {
        ai == OTHERS -> base
        base == OTHERS || base == NOTIFICATIONS -> ai
        base == NEWSLETTERS && ai == OFFERS -> ai
        else -> base
    }

    /** The AI is not asked where these mails go, but it names an address that shows no name (« Impots.gouv »). */
    private fun withAiDetail(base: MailSort, sender: String, name: String, subject: String): MailSort {
        val hasName = name.isNotBlank() && !name.contains('@')
        if (hasName || base.source == MailSort.Source.RULE || base.category == MailCategory.SOCIAL) return base
        val detail = MailAi.lookup(sender, name, subject)?.detail.orEmpty()
        // Le nom doit se retrouver dans l'adresse : l'IA donne parfois celui du destinataire.
        val address = MailRulesStore.normalize(sender)
        val isInAddress = MailRulesStore.normalize(detail).split(notLetters).any { it.length >= 3 && it in address }
        return if (isInAddress && !detail.contains('@')) base.copy(detail = detail) else base
    }

    /** The answer of the AI has nothing in the mail to support it: a company as a person, a parcel without a parcel… */
    private fun isMistaken(ai: MailSort, base: MailSort, writer: Writer, subject: String, preview: String): Boolean {
        if (ai.category == base.category) return false
        val title = MailRulesStore.normalize(subject)
        val text = "$title ${MailRulesStore.normalize(preview)}"
        return when (ai.category) {
            MailCategory.PEOPLE -> writer == Writer.COMPANY
            MailCategory.PARCELS -> !SortSigns.speaksOfParcel(title, text)
            MailCategory.SOCIAL -> true // Le réseau social est toujours reconnu à son adresse.
            // Une publicité parle souvent de factures dans son texte : c'est son objet qui compte.
            MailCategory.BANK -> !SortSigns.speaksOfMoney(if (base.category == MailCategory.PROMO) title else text)
            // Prendre un mail utile pour une publicité est l'erreur la plus gênante.
            MailCategory.PROMO -> base.category != MailCategory.PEOPLE
            MailCategory.SERVICES -> false
        }
    }

    private fun compute(sender: String, name: String, subject: String, preview: String, rules: List<MailRule>): Words {
        val who = MailRulesStore.normalize("$sender $name")
        val title = MailRulesStore.normalize(subject)
        val text = "$who $title"
        val body = if (rules.any { r -> r.terms.any { it.field == RuleField.TEXT } }) {
            MailRulesStore.normalize(preview)
        } else {
            ""
        }
        rules.firstOrNull { it.matches(who, title, body) }?.let { rule ->
            return Words(
                MailSort(
                    rule.category,
                    rule.sub ?: builtInSub(rule.category, who, title, text),
                    MailSort.Source.RULE,
                    rule.detail ?: detailFor(rule.category, sender, name, subject),
                ),
                Trust.SURE,
            )
        }
        fun place(category: MailCategory, sub: String, trust: Trust, source: MailSort.Source = MailSort.Source.KEYWORDS) =
            Words(MailSort(category, sub, source, detailFor(category, sender, name, subject)), trust)
        if (parcels.foundIn(text) && digitalSellers.foundIn(who)) return place(MailCategory.BANK, PAYMENTS, Trust.SURE)
        val isOldPromo = !parcels.foundIn(text) && !bank.foundIn(text) && !social.foundIn(who) &&
            (promo.foundIn(text) || automaticSenders.foundIn(who))
        SortSigns.find(sender, MailRulesStore.normalize(name), title)?.let { found ->
            val own = builtInSub(found.category, who, title, text)
            // Une publicité reconnue seulement par les nouveaux signes n'est pas couverte par l'accord donné pour la
            // suppression automatique : elle porte la source SENDER, que cette suppression ignore.
            val source = if (found.category == MailCategory.PROMO && !(isOldPromo && own == found.sub)) {
                MailSort.Source.SENDER
            } else {
                MailSort.Source.KEYWORDS
            }
            return place(found.category, if (found.sub == OTHERS) own else found.sub, found.trust, source)
        }
        val category = when {
            parcels.foundIn(text) -> MailCategory.PARCELS
            bank.foundIn(text) -> MailCategory.BANK
            social.foundIn(who) -> MailCategory.SOCIAL
            promo.foundIn(text) -> MailCategory.PROMO
            else -> MailCategory.PEOPLE // Aucun mot connu : c'est l'expéditeur qui décide, dans withWriter.
        }
        // Une promo qui cite Disney n'est plus un « Abonnement » : même prudence pour la suppression automatique.
        val isNewPlace = category == MailCategory.PROMO && "disney" in text
        val source = if (isNewPlace) MailSort.Source.SENDER else MailSort.Source.KEYWORDS
        return place(category, builtInSub(category, who, title, text), Trust.GUESS, source)
    }

    private fun ownSubs(rules: List<MailRule>, category: MailCategory): List<String> =
        rules.filter { it.category == category }.mapNotNull { it.sub }

    /** Third level: the kind of notification for social networks, the sender for everything else. */
    internal fun detailFor(category: MailCategory, sender: String, name: String, subject: String): String {
        if (category == MailCategory.SOCIAL) {
            val title = MailRulesStore.normalize(subject)
            if (jobSenders.containsMatchIn(sender.lowercase())) return JOBS
            return socialKinds.firstOrNull { it.second.foundIn(title) }?.first ?: OTHERS
        }
        return senderLabel(sender, name)
    }

    /** « Amazon.fr », « Maman », or the domain of the address when the mail has no name. */
    fun senderLabel(sender: String, name: String): String {
        val clean = name.trim().trim('"', '\'', ' ').substringBefore(" <").trim()
        if (clean.isNotBlank() && !clean.contains('@')) return clean.take(MAX_DETAIL)
        val address = sender.ifBlank { clean }
        val domain = address.substringAfter('@', "").substringBeforeLast('.').substringAfterLast('.')
        return domain.replaceFirstChar { it.uppercase() }.ifBlank { address.substringBefore('@') }.ifBlank { OTHERS }
            .take(MAX_DETAIL)
    }

    private const val MAX_DETAIL = 28

    /** The sub-filter the keywords choose for this mail inside [category]. */
    internal fun subFor(category: MailCategory, sender: String, name: String, subject: String): String {
        val who = MailRulesStore.normalize("$sender $name")
        val title = MailRulesStore.normalize(subject)
        return builtInSub(category, who, title, "$who $title")
    }

    private fun builtInSub(category: MailCategory, who: String, title: String, text: String): String = when (category) {
        MailCategory.PARCELS -> parcelSubs.firstOrNull { it.second.foundIn(text) }?.first ?: OTHERS
        MailCategory.BANK -> bankSubs.firstOrNull { it.second.foundIn(text) }?.first ?: OTHERS
        MailCategory.SOCIAL -> socialNetworks.firstOrNull { it.second.foundIn(who) }?.first ?: OTHERS
        MailCategory.SERVICES ->
            SortSigns.serviceSubs.firstOrNull { (_, words) -> words.any { it.containsMatchIn(title) } }?.first ?: OTHERS
        MailCategory.PROMO -> promoSubs.firstOrNull { it.second.foundIn(text) }?.first ?: OTHERS
        MailCategory.PEOPLE -> if (replyPrefix.containsMatchIn(title)) CONVERSATIONS else NEW_MESSAGES
    }

    fun classify(item: MessageListItem, rules: List<MailRule>): MailCategory = sort(item, rules).category

    fun sort(item: MessageListItem, rules: List<MailRule>): MailSort = sort(
        sender = item.displayAddress?.address.orEmpty(),
        name = item.displayName.toString(),
        subject = item.subject.orEmpty(),
        rules = rules,
        preview = item.previewText,
    )

    fun matches(filter: MailFilter, item: MessageListItem, sort: MailSort): Boolean =
        (!filter.unreadOnly || !item.isRead) &&
            (!filter.starredOnly || item.isStarred) &&
            (!filter.attachmentsOnly || item.hasAttachments) &&
            (filter.category == null || filter.category == sort.category) &&
            (filter.sub == null || filter.sub == sort.sub) &&
            (filter.detail == null || filter.detail == sort.detail)
}
