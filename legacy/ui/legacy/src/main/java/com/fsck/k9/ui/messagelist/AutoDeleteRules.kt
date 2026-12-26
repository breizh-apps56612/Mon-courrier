package com.fsck.k9.ui.messagelist

/**
 * A type of mail that can be put in the waiting bin on its own, once the person agreed to it. Each type is agreed to
 * alone. The parcels, the bank, the persons and the promos that are hard to name are no type at all: they cannot be
 * chosen.
 */
internal enum class AutoDeleteKind(
    val code: String,
    val label: String,
    val about: String,
    private val category: MailCategory,
    private val sub: String? = null,
    private val detail: String? = null,
) {
    OFFERS("offres", "Offres et soldes", "Promotions, ventes flash, codes de réduction", MailCategory.PROMO, "Offres et soldes"),
    NEWSLETTERS("lettres", "Newsletters", "Lettres d'information et actualités", MailCategory.PROMO, "Newsletters"),
    REACTIONS(
        "reactions",
        "Réactions sur les réseaux sociaux",
        "« J'aime », commentaires, partages. Jamais les messages ni les invitations",
        MailCategory.SOCIAL,
        detail = "Réactions",
    ),
    ;

    private fun accepts(sort: MailSort) =
        sort.category == category && (sub == null || sort.sub == sub) && (detail == null || sort.detail == detail)

    /**
     * True when the mail is of this type. The AI can take a mail out of a type, never put one in: without a rule or a
     * correction of the person, the words of the mail ([withoutAi]) have to say the same. What is only guessed from the
     * sender is not enough: the person did not agree to that.
     */
    fun matches(sort: MailSort, withoutAi: MailSort): Boolean {
        val isPersonal = sort.source == MailSort.Source.RULE || sort.source == MailSort.Source.LEARNED
        return accepts(sort) && (isPersonal || accepts(withoutAi) && withoutAi.source != MailSort.Source.SENDER)
    }
}

/** What the person agreed to for one type: these accounts, mails older than [days], under these exact [terms]. */
internal data class AutoDeleteConsent(
    val kind: AutoDeleteKind,
    val days: Int,
    val accounts: Set<String>,
    val at: Long,
    val terms: String,
) {
    /** False when the app changed since: the person did not agree to the new rules, so nothing is done. */
    val isValid: Boolean get() = terms == AutoDeleteRules.terms(kind, days)
}

/** What is known of a mail when deciding if it may leave. */
internal data class AutoDeleteFacts(
    val address: String,
    val name: String,
    val subject: String,
    val preview: String,
    val isStarred: Boolean = false,
    val isAnswered: Boolean = false,
    val hasAttachments: Boolean = false,
    val isEncrypted: Boolean = false,
    /** In the address book, or someone the person already wrote to. */
    val isKnownPerson: Boolean = false,
    val isTrusted: Boolean = false,
    val isSuspicious: Boolean = false,
    /** Taken out of the bin, or kept, by the person. */
    val isKept: Boolean = false,
)

/** Why a mail of a chosen type stays. */
internal enum class AutoDeleteGuard(val label: String) {
    KEPT("que tu as déjà gardés"),
    STARRED("suivis (étoile)"),
    ATTACHMENT("avec pièce jointe"),
    ANSWERED("auxquels tu as répondu ou transférés"),
    ENCRYPTED("chiffrés"),
    PERSON("d'une personne"),
    TRUSTED("de ta liste de confiance"),
    SUSPICIOUS("signalés « Méfiance »"),
    IMPORTANT("qui parlent d'argent, de santé, d'impôts, de colis, de voyage ou d'un compte"),
}

/** The frame of the automatic deletion. No Android code here. */
internal object AutoDeleteRules {
    /** To raise when a type or a protection changes in a way that lets more mails go: every agreement is asked again. */
    private const val VERSION = 1
    const val DAY_MS = 86_400_000L

    /** More mails than this at once: nothing is moved, the person decides. */
    const val MAX_PER_PASS = 50
    val delays = listOf(30, 90, 180)

    // Cherchés dans l'expéditeur, l'objet et l'aperçu. Trop en garder n'est pas grave, en perdre un si.
    private val important = Regex(
        "(?<![a-z0-9])(?:" + listOf(
            // Argent
            "banque", "bancaire", "virement", "prelevement", "releve", "facture", "facturation", "devis", "contrat",
            "echeance", "impaye", "impayee", "paiement", "remboursement", "rembourse", "garantie", "recu de", "assurance",
            "mutuelle", "credit", "loyer", "pret", "salaire", "bulletin", "retraite",
            // Santé
            "sante", "medecin", "medical", "medicale", "docteur", "ordonnance", "pharmacie", "hopital", "clinique",
            "laboratoire", "vaccin", "dentiste", "doctolib", "ameli", "cpam", "rendez-vous", "rdv",
            // Administration
            "impot", "impots", "dgfip", "gouv", "urssaf", "caf", "amende", "prefecture", "mairie", "tribunal", "avocat",
            "notaire", "huissier", "convocation", "ecole", "candidature", "entretien",
            // Colis et voyages
            "colis", "votre commande", "ta commande", "votre livraison", "votre achat", "numero de suivi", "retour produit",
            "rappel produit", "rappel de produit", "billet", "billets", "e-ticket", "reservation", "embarquement",
            // Comptes
            "mot de passe", "code de verification", "code de securite", "identifiant", "votre compte", "ton compte",
            "resiliation", "confidentiel", "urgent", "important",
        ).joinToString("|") { Regex.escape(it) } + ")s?(?![a-z0-9])",
    )

    /** What the person reads and agrees to. Kept with the agreement: another text needs another agreement. */
    fun terms(kind: AutoDeleteKind, days: Int): String =
        "v$VERSION|${kind.code}|$days|${kind.label} : ${kind.about}. Mails de plus de $days jours."

    /** Why this mail must stay, or null when it may leave. */
    fun guard(mail: AutoDeleteFacts): AutoDeleteGuard? = when {
        mail.isKept -> AutoDeleteGuard.KEPT
        mail.isStarred -> AutoDeleteGuard.STARRED
        mail.hasAttachments -> AutoDeleteGuard.ATTACHMENT
        mail.isAnswered -> AutoDeleteGuard.ANSWERED
        mail.isEncrypted -> AutoDeleteGuard.ENCRYPTED
        mail.isKnownPerson || isPersonal(mail.address) -> AutoDeleteGuard.PERSON
        mail.isTrusted -> AutoDeleteGuard.TRUSTED
        mail.isSuspicious -> AutoDeleteGuard.SUSPICIOUS
        important.containsMatchIn(
            MailRulesStore.normalize("${mail.address} ${mail.name} ${mail.subject} ${mail.preview}"),
        ) -> AutoDeleteGuard.IMPORTANT
        else -> null
    }

    /** An address that cannot be read is treated as a person's. */
    private fun isPersonal(address: String): Boolean {
        val domain = address.substringAfterLast('@', "").trim().lowercase()
        return domain.isBlank() || domain in SenderInfoDialog.personalProviders
    }

    /** A mail without a sure date (or from the future) is never old. */
    fun isOld(date: Long, days: Int, now: Long): Boolean = date > 0 && now - date > days * DAY_MS

    /** False when there are too many mails for one pass: the person has to look first. */
    fun fitsInOnePass(count: Int): Boolean = count <= MAX_PER_PASS
}
