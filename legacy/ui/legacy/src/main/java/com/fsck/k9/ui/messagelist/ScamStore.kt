package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub

/**
 * The two lists of the person (senders to trust, senders to beware of) and the answers of [ScamCheck] already known.
 * An entry is an address (« a@b.fr ») or a whole domain (« @b.fr »). Everything stays on the phone.
 */
internal object ScamStore {
    enum class Listed { TRUSTED, BLOCKED }

    const val PREFS = "mon_courrier_arnaque"
    private const val PREFS_SEEN = "mon_courrier_arnaque_vus"
    private const val KEY_TRUSTED = "confiance"
    private const val KEY_BLOCKED = "liste_noire"
    private const val CACHE_SIZE = 20_000
    const val LABEL = "⚠️ Méfiance"
    private const val ON_BLOCKED_LIST = "Cet expéditeur est sur ta liste noire."

    private var prefs: SharedPreferences? = null
    private var seenPrefs: SharedPreferences? = null

    @Volatile
    private var lists: Map<String, Listed> = emptyMap()

    // Mails ouverts : l'analyse complète (liens, vérification du serveur) remplace celle de la liste.
    private val seen = HashMap<String, Boolean>()
    private val quick = HashMap<String, Boolean>()

    /** Read by the lists, which are drawn again when it changes. */
    var version by mutableIntStateOf(0)
        private set

    /** Draws the lists again. The classic list is not in Compose, so it has to be told. */
    private fun changed() {
        version++
        Handler(Looper.getMainLooper()).post { MailCategoryHub.notifyRulesChanged() }
    }

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val app = context.applicationContext
            ScamBase.init(app)
            val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            seenPrefs = app.getSharedPreferences(PREFS_SEEN, Context.MODE_PRIVATE)
            synchronized(seen) {
                seenPrefs?.all?.forEach { (key, value) -> if (value is Boolean) seen[key] = value }
            }
            lists = p.getStringSet(KEY_TRUSTED, null).orEmpty().associateWith { Listed.TRUSTED } +
                p.getStringSet(KEY_BLOCKED, null).orEmpty().associateWith { Listed.BLOCKED }
            prefs = p
        }
    }

    fun entries(kind: Listed): List<String> = lists.filterValues { it == kind }.keys.sorted()

    /** The address decides first, then its domain. */
    fun listed(address: String): Listed? {
        val lower = address.trim().lowercase()
        if ('@' !in lower) return null
        return lists[lower] ?: lists["@" + SenderInfoDialog.registrableDomain(lower.substringAfterLast('@'))]
    }

    /** What to put on the blocked list: the whole domain, or the address alone when the domain is shared by many. */
    fun entryToBlock(address: String): String {
        val lower = address.trim().lowercase()
        val domain = SenderInfoDialog.registrableDomain(lower.substringAfterLast('@'))
        return if (domain in SenderInfoDialog.personalProviders || ScamCheck.isKnownBrand(domain)) lower else "@$domain"
    }

    /** Puts [entry] on a list, or on none when [kind] is `null`. */
    @Synchronized
    fun setListed(entry: String, kind: Listed?) {
        val key = entry.trim().lowercase()
        if ('@' !in key) return
        lists = if (kind == null) lists - key else lists + (key to kind)
        prefs?.edit()
            ?.putStringSet(KEY_TRUSTED, entries(Listed.TRUSTED).toSet())
            ?.putStringSet(KEY_BLOCKED, entries(Listed.BLOCKED).toSet())
            ?.apply()
        changed()
    }

    /** Takes [address] off both lists, whether it was there alone or with its whole domain. */
    fun unlist(address: String) {
        setListed(address, null)
        setListed("@" + SenderInfoDialog.registrableDomain(address.substringAfterLast('@')), null)
    }

    /** The analysis of an opened mail, with the lists of the person. Remembered for the mail lists. */
    fun checkOpened(mail: ScamMail): ScamVerdict {
        val verdict = ScamCheck.check(mail)
        val key = key(mail.address, mail.subject)
        // Seulement ce qui change la réponse de la liste : la plupart des mails n'ont rien à retenir.
        if (verdict.isSuspicious != quickCheck(mail.address, mail.name, mail.subject, mail.text.take(PREVIEW))) {
            synchronized(seen) { seen[key] = verdict.isSuspicious }
            seenPrefs?.edit()?.putBoolean(key, verdict.isSuspicious)?.apply()
            changed()
        }
        return withLists(mail, verdict)
    }

    private fun withLists(mail: ScamMail, verdict: ScamVerdict): ScamVerdict = when (listed(mail.address)) {
        Listed.BLOCKED -> ScamVerdict(
            maxOf(verdict.score, ScamVerdict.WATCH),
            listOf(ON_BLOCKED_LIST) + verdict.reasons,
        )
        // Une adresse de confiance peut être imitée : si le serveur dit qu'elle est fausse, l'alerte reste.
        Listed.TRUSTED -> if (ScamCheck.isForged(mail)) verdict else ScamVerdict.nothing
        null -> verdict
    }

    /** For the lists and the notifications: only from what they already know of the mail. Quick, answers are kept. */
    fun isSuspicious(address: String, name: String, subject: String, preview: String): Boolean {
        version // Lu pour que la liste se redessine quand il change.
        when (listed(address)) {
            Listed.TRUSTED -> return false
            Listed.BLOCKED -> return true
            null -> Unit
        }
        // Mail ouvert et jugé normal : une liste mise à jour depuis peut avoir ajouté son expéditeur.
        synchronized(seen) { seen[key(address, subject)] }
            ?.let { return it || ScamBase.find(address.substringAfterLast('@', "")) != null }
        return quickCheck(address, name, subject, preview)
    }

    private fun quickCheck(address: String, name: String, subject: String, preview: String): Boolean {
        val key = "$address\u0000$name\u0000$subject\u0000$preview"
        synchronized(quick) { quick[key] }?.let { return it }
        // Une analyse ratée ne doit jamais empêcher d'afficher la liste.
        val answer = runCatching { ScamCheck.check(ScamMail(address, name, subject, preview)).isSuspicious }
            .getOrDefault(false)
        synchronized(quick) {
            if (quick.size > CACHE_SIZE) quick.clear()
            quick[key] = answer
        }
        return answer
    }

    fun isSuspicious(item: MessageListItem): Boolean {
        // Mails envoyés et brouillons : l'adresse affichée est celle du destinataire.
        if (item.folderId == item.account.sentFolderId || item.folderId == item.account.draftsFolderId) return false
        return isSuspicious(
            address = item.displayAddress?.address.orEmpty(),
            name = item.displayName.toString(),
            subject = item.subject.orEmpty(),
            preview = item.previewText,
        )
    }

    /** The public lists changed: the answers are looked for again. */
    fun onBaseChanged() {
        synchronized(quick) { quick.clear() }
        changed()
    }

    /** Analyses these mails ahead of time, away from the main thread, so that scrolling only reads the answers. */
    fun warmUp(items: List<MessageListItem>) = items.forEach { isSuspicious(it) }

    private fun key(address: String, subject: String): String {
        // Le nom n'y est pas : la liste montre parfois celui du carnet d'adresses.
        return Integer.toHexString("$address\u0000$subject".hashCode()) + Integer.toHexString("$subject\u0000$address".hashCode())
    }

    private const val PREVIEW = 500
}
