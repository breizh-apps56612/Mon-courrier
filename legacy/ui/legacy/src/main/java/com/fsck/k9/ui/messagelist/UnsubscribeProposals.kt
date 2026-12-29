package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.helper.MailTo
import com.fsck.k9.mail.Address
import com.fsck.k9.mail.internet.MimeMessage
import com.fsck.k9.mail.internet.MimeMessageHelper
import com.fsck.k9.mail.internet.TextBody
import com.fsck.k9.mailstore.LocalStoreProvider
import java.net.HttpURLConnection
import java.net.URL
import java.util.Date
import java.util.UUID
import net.thunderbird.components.core.logging.Logger
import net.thunderbird.feature.mail.folder.LegacyFolderIdFactory
import org.json.JSONObject
import org.koin.java.KoinJavaComponent.getKoin

private const val DAY_MS = 86_400_000L

/** How a mailing list lets people leave, read from the headers of one of its mails. */
internal sealed interface UnsubscribeWay {
    /** One request to the site of the list, without opening a page (RFC 8058). [page] is the same link. */
    data class OneClick(val page: Uri) : UnsubscribeWay

    /** A mail sent from the person's account. */
    data class Mail(val to: String, val subject: String, val body: String) : UnsubscribeWay

    /** A page where the person finishes by hand. */
    data class Page(val page: Uri) : UnsubscribeWay

    companion object {
        private val link = Regex("<\\s*((?:mailto|https):[^>]+)>", RegexOption.IGNORE_CASE)
        private val folding = Regex("\r?\n[ \t]+")

        /** The quickest way offered by these raw mail headers, or `null` when the mail does not come from a list. */
        fun from(rawHeaders: String, logger: Logger): UnsubscribeWay? {
            val lines = rawHeaders.replace(folding, " ").lines()
            fun values(name: String) = lines.filter { it.startsWith("$name:", ignoreCase = true) }
                .map { it.substringAfter(':').trim() }

            val links = values("List-Unsubscribe").flatMap { value ->
                link.findAll(value).map { Uri.parse(it.groupValues[1].trim()) }
            }
            val page = links.firstOrNull { it.scheme.equals("https", ignoreCase = true) && !it.host.isNullOrBlank() }
            val isOneClick = values("List-Unsubscribe-Post").any {
                it.replace(" ", "").equals("List-Unsubscribe=One-Click", ignoreCase = true)
            }
            if (page != null && isOneClick) return OneClick(page)
            val mail = links.firstOrNull { it.scheme == "mailto" }?.let { mailWay(it, logger) }
            return mail ?: page?.let { Page(it) }
        }

        // Un seul destinataire, jamais de copie : ce lien est écrit par l'expéditeur, on n'en prend que l'essentiel.
        private fun mailWay(uri: Uri, logger: Logger): Mail? {
            val mailTo = runCatching { MailTo.parse(uri, logger) }.getOrNull() ?: return null
            val to = mailTo.to.firstOrNull()?.address?.takeIf { it.contains('@') } ?: return null
            return Mail(
                to = to.oneLine(),
                subject = mailTo.subject.orEmpty().oneLine().ifBlank { "unsubscribe" },
                body = mailTo.body.orEmpty().ifBlank { "unsubscribe" },
            )
        }

        private fun String.oneLine() = replace(Regex("[\r\n]+"), " ").trim()
    }
}

/** A list whose mails are never opened. [stillWritingSince] is set when the person already left it. */
internal data class NeverReadList(
    val address: String,
    val name: String,
    val mails: List<MessageListItem>,
    val unread: Int,
    val way: UnsubscribeWay,
    val stillWritingSince: Long? = null,
) {
    val latest: MessageListItem get() = mails.first()
}

/**
 * The lists that the person never reads, found by the app itself, with the native « List-Unsubscribe » of their mails.
 * Finding them sends nothing: a request or a mail only leaves the phone after the person touched « Se désabonner » and
 * confirmed.
 */
internal object UnsubscribeProposals {
    private const val PREFS = "mon_courrier_desabonnements"
    private const val KEY_HIDDEN_UNTIL = "#masque_jusqu_a"
    private const val KEY_NOTIFIED_AT = "#notifie_le"
    private const val KEY_NOTIFIED = "#notifies"
    private const val STATE_LEFT = "quitte"
    private const val STATE_KEPT = "garde"

    private const val MIN_MAILS = 3
    private const val UNREAD_PERCENT = 80
    private const val SETTLED_DAYS = 2
    private const val ACTIVE_DAYS = 120
    private const val GRACE_DAYS = 10
    private const val HIDE_DAYS = 14
    private const val NOTIFY_DAYS = 7
    private const val HEADERS_READ = 3
    private const val REFRESH_MS = 60 * 60 * 1000L
    private const val EMPTY_REFRESH_MS = 2 * 60 * 1000L
    private const val TIMEOUT_MS = 15_000

    // Une facture ou un suivi de colis peut porter un lien de désabonnement : jamais proposés d'office.
    private val protectedCategories = setOf(MailCategory.BANK, MailCategory.PARCELS, MailCategory.SERVICES)

    /** What the person decided about a list. */
    data class Decision(val address: String, val name: String, val isKept: Boolean, val at: Long)

    /** The proposals to show on the home screens. Empty while hidden with « Pas maintenant ». */
    var onHome: List<NeverReadList> by mutableStateOf(emptyList())
        private set

    @Volatile
    private var refreshedAt = 0L

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun decisions(context: Context): List<Decision> = prefs(context).all.mapNotNull { (address, value) ->
        if (address.startsWith("#")) return@mapNotNull null
        runCatching {
            val json = JSONObject(value as String)
            Decision(address, json.optString("name"), json.getString("state") == STATE_KEPT, json.getLong("at"))
        }.getOrNull()
    }.sortedByDescending { it.at }

    private fun decide(context: Context, list: NeverReadList, state: String) {
        val json = JSONObject().put("state", state).put("name", list.name).put("at", System.currentTimeMillis())
        prefs(context).edit().putString(list.address, json.toString()).apply()
        dropFromHome(list.address)
    }

    fun dropFromHome(address: String) {
        onHome = onHome.filter { it.address != address }
    }

    fun keep(context: Context, list: NeverReadList) = decide(context, list, STATE_KEPT)

    fun markLeft(context: Context, list: NeverReadList) {
        decide(context, list, STATE_LEFT)
        ActionJournal.add(context, ActionJournal.Kind.INFO, "Désabonnement demandé : ${list.name}")
    }

    /** Forgets a decision: the list can be proposed again. */
    fun forget(context: Context, address: String) {
        prefs(context).edit().remove(address).apply()
        refreshedAt = 0
    }

    fun hideFromHome(context: Context) {
        prefs(context).edit().putLong(KEY_HIDDEN_UNTIL, System.currentTimeMillis() + HIDE_DAYS * DAY_MS).apply()
        onHome = emptyList()
    }

    /** Looks for proposals for the home screens: every hour, sooner while the mails are still arriving. Blocking. */
    @Synchronized
    fun refreshHome(context: Context) {
        val now = System.currentTimeMillis()
        if (now - refreshedAt < if (onHome.isEmpty()) EMPTY_REFRESH_MS else REFRESH_MS) return
        if (now < prefs(context).getLong(KEY_HIDDEN_UNTIL, 0)) return
        val found = find(context)
        refreshedAt = now
        onHome = found
    }

    /** The lists never read among the mails kept on the phone. Blocking. */
    fun find(context: Context): List<NeverReadList> {
        val rules = MailRulesStore(context).rules()
        ScamStore.init(context)
        val decisions = decisions(context).associateBy { it.address }
        return neverRead(LocalMails.load(), decisions, System.currentTimeMillis()) { MailSorter.sort(it, rules).category }
            .mapNotNull { (address, mails) ->
                // Se désabonner d'une arnaque confirmerait que l'adresse existe.
                if (mails.any { ScamStore.isSuspicious(it) }) return@mapNotNull null
                val way = mails.take(HEADERS_READ).firstNotNullOfOrNull { wayOf(it) } ?: return@mapNotNull null
                NeverReadList(
                    address = address,
                    name = mails.first().displayName.toString().ifBlank { address },
                    mails = mails,
                    unread = mails.count { !it.isRead },
                    way = way,
                    stillWritingSince = decisions[address]?.at,
                )
            }
    }

    /** What can be done to leave one sender: [list] when a request is possible, otherwise [problem] says why not. */
    class Leaving(val list: NeverReadList?, val problem: String)

    /**
     * How to leave the sender of [mails] (newest first), asked by the person: no matter how many mails were read.
     * Nothing is sent here. Blocking.
     */
    fun leaving(mails: List<MessageListItem>): Leaving {
        val first = mails.first()
        val name = first.displayName.toString().ifBlank { first.displayAddress?.address.orEmpty() }
        if (mails.any { ScamStore.isSuspicious(it) }) {
            return Leaving(
                null,
                "Un mail de $name ressemble à une arnaque. Se désabonner confirmerait que ton adresse existe : mets " +
                    "plutôt ses mails à supprimer.",
            )
        }
        val way = mails.take(HEADERS_READ).firstNotNullOfOrNull { wayOf(it) }
            ?: return Leaving(
                null,
                "Les mails de $name ne contiennent pas de désabonnement officiel que l'appli peut utiliser. Regarde s'il y a " +
                    "un lien tout en bas du mail, ou demande-moi de supprimer ses mails.",
            )
        return Leaving(
            NeverReadList(
                address = first.displayAddress?.address.orEmpty().lowercase(),
                name = name,
                mails = mails,
                unread = mails.count { !it.isRead },
                way = way,
            ),
            "",
        )
    }

    /** What the person reads before a request leaves the phone. */
    fun warning(list: NeverReadList): String {
        val what = when (val way = list.way) {
            is UnsubscribeWay.OneClick -> "Une demande de désabonnement part tout de suite à ${way.page.host}."
            is UnsubscribeWay.Mail -> "Un mail de désabonnement part tout de suite de ton adresse à ${way.to}."
            is UnsubscribeWay.Page -> "Cette liste demande de finir sur son site : la page ${way.page.host} va s'ouvrir."
        }
        return "$what\n\nSi tu ne connais pas du tout cet expéditeur, ne te désabonne pas : " +
            "répondre à un inconnu lui confirme que ton adresse existe. Mets plutôt ses mails à supprimer."
    }

    private val leaveWord = Regex("^(desabonn|desinscri|unsubscribe)\\w*$")
    private val fillers = setOf(
        "se", "me", "m", "moi", "je", "j", "veux", "voudrais", "aimerais", "peux", "tu", "te", "stp", "svp", "s", "il", "plait",
        "de", "du", "d", "la", "le", "les", "l", "ce", "cet", "cette", "ces", "mail", "mails", "expediteur", "liste", "newsletter",
        "oui", "merci", "a", "faire", "demande", "un", "mon",
    )

    /**
     * True when [question] only asks to leave the sender of the mail being discussed. Anything more (a question, a
     * refusal, another sender) is left to the AI.
     */
    fun isPlainRequest(question: String, sender: String): Boolean {
        val words = split(question)
        if (words.none { leaveWord.matches(it) }) return false
        val known = split(sender)
        return words.all { leaveWord.matches(it) || it in fillers || it in known }
    }

    private fun split(text: String) = FileTerms.fold(text).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** The senders whose mails stay closed, the most talkative first, each with its mails, newest first. */
    internal fun neverRead(
        mails: List<MessageListItem>,
        decisions: Map<String, Decision>,
        now: Long,
        categoryOf: (MessageListItem) -> MailCategory,
    ): List<Pair<String, List<MessageListItem>>> =
        mails.groupBy { it.displayAddress?.address.orEmpty().lowercase() }
            .filter { (address, list) ->
                val decision = decisions[address]
                val latest = list.maxOf { it.messageDate }
                address.isNotBlank() &&
                    decision?.isKept != true &&
                    // Après un désabonnement, l'expéditeur a quelques jours pour s'arrêter.
                    (decision == null || latest > decision.at + GRACE_DAYS * DAY_MS) &&
                    now - latest < ACTIVE_DAYS * DAY_MS &&
                    // Un mail reçu ce matin n'est pas « jamais ouvert » : il faut trois mails plus anciens.
                    list.count { !it.isRead && now - it.messageDate > SETTLED_DAYS * DAY_MS } >= MIN_MAILS &&
                    list.count { !it.isRead } * 100 >= list.size * UNREAD_PERCENT &&
                    list.none { it.isStarred || it.isAnswered }
            }
            .map { (address, list) -> address to list.sortedByDescending { it.messageDate } }
            .filter { (_, list) -> categoryOf(list.first()) !in protectedCategories }
            .sortedByDescending { it.second.size }

    private fun wayOf(mail: MessageListItem): UnsubscribeWay? = runCatching {
        val reference = mail.messageReference
        val headers = getKoin().get<LocalStoreProvider>().getInstance(reference.accountId).database.execute(false) { db ->
            db.rawQuery(
                "SELECT p.header FROM messages m JOIN message_parts p ON p.id = m.message_part_id " +
                    "WHERE m.folder_id = ? AND m.uid = ?",
                arrayOf(LegacyFolderIdFactory.toLegacyId(reference.folderId).toString(), reference.uid),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getBlob(0) else null }
        } ?: return@runCatching null
        UnsubscribeWay.from(String(headers, Charsets.UTF_8).trimEnd('\u0000'), getKoin().get<Logger>())
    }.getOrNull()

    /**
     * Asks to leave the list, once the person confirmed. Blocking. Returns false when it failed; a [UnsubscribeWay.Page]
     * cannot be done here: the person finishes on the page.
     */
    fun leave(list: NeverReadList): Boolean = runCatching {
        when (val way = list.way) {
            is UnsubscribeWay.OneClick -> postOneClick(way.page)
            is UnsubscribeWay.Mail -> {
                sendMail(list.latest, way)
                true
            }
            is UnsubscribeWay.Page -> false
        }
    }.getOrDefault(false)

    private fun postOneClick(page: Uri): Boolean {
        val connection = (URL(page.toString()).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            // La norme interdit les redirections : une page à remplir n'est pas un désabonnement fait.
            instanceFollowRedirects = false
            doOutput = true
            setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            setRequestProperty("User-Agent", "MonCourrier/1.0")
        }
        return try {
            connection.outputStream.use { it.write("List-Unsubscribe=One-Click".toByteArray()) }
            connection.responseCode in 200..299
        } finally {
            connection.disconnect()
        }
    }

    private fun sendMail(mail: MessageListItem, way: UnsubscribeWay.Mail) {
        val identity = mail.account.identities.first()
        val from = requireNotNull(identity.email)
        val message = MimeMessage.create().apply {
            addSentDate(Date(), true)
            setFrom(Address(from, identity.name))
            setHeader("To", way.to)
            subject = way.subject
            messageId = "<${UUID.randomUUID()}@${from.substringAfter('@')}>"
            MimeMessageHelper.setBody(this, TextBody(way.body))
        }
        getKoin().get<MessagingController>().sendMessage(mail.account.id, message, null, null)
    }

    /** One notification a week at most, and only when there is a list not announced yet. Blocking. */
    fun notifyNew(context: Context) {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        if (!SmartNotifications.isEnabled(context) || now - p.getLong(KEY_NOTIFIED_AT, 0) < NOTIFY_DAYS * DAY_MS) return
        val known = p.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()
        val found = find(context)
        if (found.none { it.address !in known }) return
        p.edit().putLong(KEY_NOTIFIED_AT, now).putStringSet(KEY_NOTIFIED, known + found.map { it.address }).apply()
        MonCourrierNotifications.unsubscribe(context, title(found.size), names(found))
    }

    fun title(count: Int) = if (count == 1) "1 liste que tu ne lis jamais" else "$count listes que tu ne lis jamais"

    fun names(lists: List<NeverReadList>): String {
        val shown = lists.take(3).joinToString(", ") { it.name }
        return if (lists.size > 3) "$shown…" else shown
    }
}
