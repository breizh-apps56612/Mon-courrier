package com.fsck.k9.ui.messagelist

import android.content.Context
import java.text.Normalizer

/** Categories that Mon Courrier can sort mails into, without moving them on the server. */
enum class MailCategory(val label: String) {
    PARCELS("Colis"),
    BANK("Banque et factures"),
    SOCIAL("Réseaux sociaux"),
    PROMO("Promos"),
    PEOPLE("Personnes"),
}

/** What the chips at the top of the list select. */
data class MailFilter(val unreadOnly: Boolean = false, val category: MailCategory? = null) {
    val isAll: Boolean get() = !unreadOnly && category == null
}

/** A rule written by the user: if the sender or the subject contains [pattern], use [category]. */
data class MailRule(val pattern: String, val category: MailCategory)

/** Keeps the rules of the user as text, one rule per line: `motif = Catégorie`. */
class MailRulesStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("mon_courrier", Context.MODE_PRIVATE)

    var text: String
        get() = preferences.getString(KEY_RULES, "").orEmpty()
        set(value) {
            preferences.edit().putString(KEY_RULES, value).apply()
        }

    fun rules(): List<MailRule> {
        val current = text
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

        fun parse(text: String): List<MailRule> = text.lines().mapNotNull { line ->
            val index = line.lastIndexOf('=')
            if (index <= 0) return@mapNotNull null
            val pattern = normalize(line.substring(0, index))
            val category = categoryFromName(line.substring(index + 1)) ?: return@mapNotNull null
            if (pattern.isBlank()) null else MailRule(pattern, category)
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
        "colis", "livraison", "expedi*", "suivi de commande", "votre commande", "delivery", "shipped", "parcel",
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
    private val automaticSenders = keywords("noreply", "no-reply", "newsletter", "donotreply", "notification")

    private fun keywords(vararg words: String): List<Regex> = words.map { word ->
        val stem = word.removeSuffix("*")
        val end = if (word.endsWith("*")) "" else "(?:s|x)?(?![a-z0-9])"
        Regex("(?<![a-z0-9])" + Regex.escape(stem) + end)
    }

    private fun List<Regex>.foundIn(text: String): Boolean = any { it.containsMatchIn(text) }

    private val cache = HashMap<String, MailCategory>()
    private var cacheRules: List<MailRule>? = null

    fun classify(sender: String, name: String, subject: String, rules: List<MailRule>): MailCategory {
        val key = "$sender\u0000$name\u0000$subject"
        synchronized(cache) {
            if (cacheRules !== rules && cacheRules != rules) {
                cache.clear()
                cacheRules = rules
            }
            cache[key]?.let { return it }
        }
        val result = compute(sender, name, subject, rules)
        synchronized(cache) {
            if (cache.size > 6000) cache.clear()
            cache[key] = result
        }
        return result
    }

    private fun compute(sender: String, name: String, subject: String, rules: List<MailRule>): MailCategory {
        val who = MailRulesStore.normalize("$sender $name")
        val text = MailRulesStore.normalize("$who $subject")
        rules.firstOrNull { rule -> rule.pattern.split(" & ").all { part -> text.contains(part.trim()) } }?.let { return it.category }
        return when {
            parcels.foundIn(text) -> MailCategory.PARCELS
            bank.foundIn(text) -> MailCategory.BANK
            social.foundIn(who) -> MailCategory.SOCIAL
            promo.foundIn(text) || automaticSenders.foundIn(who) -> MailCategory.PROMO
            else -> MailCategory.PEOPLE
        }
    }

    fun classify(item: MessageListItem, rules: List<MailRule>): MailCategory = classify(
        sender = item.displayAddress?.address.orEmpty(),
        name = item.displayName.toString(),
        subject = item.subject.orEmpty(),
        rules = rules,
    )

    fun matches(filter: MailFilter, item: MessageListItem, category: MailCategory): Boolean =
        (!filter.unreadOnly || !item.isRead) && (filter.category == null || filter.category == category)
}
