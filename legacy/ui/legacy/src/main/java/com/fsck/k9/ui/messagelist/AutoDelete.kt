package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.fsck.k9.controller.MessagingController
import java.util.concurrent.TimeUnit
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.android.common.contact.ContactRepository
import net.thunderbird.core.common.mail.toEmailAddressOrNull
import net.thunderbird.feature.mail.folder.FolderRole
import org.json.JSONArray
import org.json.JSONObject
import org.koin.java.KoinJavaComponent.getKoin

/**
 * The automatic deletion, under the consent of the person (their rule, December 2026): off at first, agreed to type by
 * type after seeing the mails that would leave, taken back at any time. It only fills the waiting bin ([DeferredTrash]):
 * emptying it stays by hand. The agreements are not in the backup of the settings, and the assistant cannot give one.
 */
internal object AutoDelete {
    private const val TAG = "MonCourrierSuppression"
    private const val PREFS = "mon_courrier_suppression_auto"
    private const val CONSENT_PREFIX = "accord:"
    private const val KEY_LAST = "dernier_passage"
    private const val KEY_ASKED_AT = "demande_le"
    private const val WORK = "mon_courrier_suppression_auto"
    private const val PERIOD_H = 24L
    private const val ASK_AGAIN_DAYS = 7

    /** The mails of a type that would leave now, and how many stay, by reason. */
    data class Preview(val mails: List<MessageListItem>, val guarded: Map<AutoDeleteGuard, Int>)

    /** The last pass. [journalId] is 0 when nothing was moved. */
    data class LastPass(val at: Long, val moved: Int, val waiting: Int, val journalId: Long)

    // Un accord retiré pendant un passage l'arrête : lire les accords et déplacer les mails se fait d'un bloc.
    private val lock = Any()

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // --- Accords

    /** The agreement for this type, still valid or not. An unreadable one counts as none. */
    fun consent(context: Context, kind: AutoDeleteKind): AutoDeleteConsent? = runCatching {
        val json = JSONObject(prefs(context).getString(CONSENT_PREFIX + kind.code, null) ?: return null)
        val accounts = json.getJSONArray("comptes")
        AutoDeleteConsent(
            kind = kind,
            days = json.getInt("jours"),
            accounts = (0 until accounts.length()).map { accounts.getString(it) }.toSet(),
            at = json.getLong("le"),
            terms = json.getString("texte"),
        )
    }.getOrNull()

    private fun validConsents(context: Context): List<AutoDeleteConsent> =
        AutoDeleteKind.entries.mapNotNull { consent(context, it) }.filter { it.isValid }

    /**
     * Only called from the button the person touches, after the list of [mails]. These mails leave at once, the next
     * ones once a day. Returns the entry of the journal, or 0 when there was no mail to move.
     */
    fun agree(
        context: Context,
        kind: AutoDeleteKind,
        days: Int,
        accounts: Set<String>,
        mails: List<MessageListItem>,
    ): Long {
        val json = JSONObject()
            .put("jours", days)
            .put("comptes", JSONArray(accounts))
            .put("le", System.currentTimeMillis())
            .put("texte", AutoDeleteRules.terms(kind, days))
        val id = synchronized(lock) {
            prefs(context).edit().putString(CONSENT_PREFIX + kind.code, json.toString()).commit()
            move(context, mapOf(kind to mails), "Suppression automatique (accord donné)")
        }
        schedule(context)
        return id
    }

    /** Takes back one agreement, or all of them when [kind] is null. Works at once, even during a pass. */
    fun withdraw(context: Context, kind: AutoDeleteKind? = null) {
        val kinds = kind?.let(::listOf) ?: AutoDeleteKind.entries
        synchronized(lock) {
            prefs(context).edit().apply { kinds.forEach { remove(CONSENT_PREFIX + it.code) } }.commit()
            stopWaiting(context)
        }
        schedule(context)
    }

    /** One line for « Mes outils ». */
    fun summary(context: Context): String {
        val kinds = validConsents(context)
        if (kinds.isEmpty()) return "Désactivée. Rien ne part sans ton accord, type de mails par type de mails"
        val waiting = lastPass(context)?.waiting ?: 0
        val names = kinds.joinToString(", ") { it.kind.label }
        return "Avec ton accord : $names" + if (waiting > 0) ". $waiting mails attendent ta décision" else ""
    }

    // --- Choix des mails

    /** The accounts of the phone: their id and address. */
    fun accounts(): Map<String, String> =
        getKoin().get<LegacyAccountManager>().findAll().associate { it.id.value.toString() to it.email }

    /** The mails of the inboxes that the types would take, with nothing changed. Blocking. */
    fun preview(context: Context, asked: Map<AutoDeleteKind, Pair<Int, Set<String>>>): Map<AutoDeleteKind, Preview> {
        val rules = MailRulesStore(context).rules() // Prépare aussi les listes de confiance et la corbeille.
        // Seulement la boîte de réception : un mail archivé a été gardé exprès.
        val inbox = LocalMails.load(listOf(FolderRole.INBOX)).filter {
            it.folderId == it.account.inboxFolderId && !DeferredTrash.isHidden(it) && !Snooze.isHidden(it)
        }
        val writtenTo = LocalMails.load(listOf(FolderRole.SENT)).filter { it.folderId == it.account.sentFolderId }
            .mapNotNullTo(HashSet()) { it.displayAddress?.address?.lowercase() }
        val contacts = getKoin().get<ContactRepository>()
        val now = System.currentTimeMillis()
        return asked.mapValues { (kind, scope) ->
            val (days, accounts) = scope
            val guarded = mutableMapOf<AutoDeleteGuard, Int>()
            val mails = inbox.filter { mail ->
                val date = maxOf(mail.messageDate, mail.internalDate)
                if (mail.account.id.value.toString() !in accounts || !AutoDeleteRules.isOld(date, days, now)) return@filter false
                if (!kind.matches(MailSorter.sort(mail, rules), MailSorter.sortWithoutAi(mail, rules))) return@filter false
                val guard = AutoDeleteRules.guard(factsOf(mail, writtenTo, contacts))
                if (guard != null) guarded[guard] = (guarded[guard] ?: 0) + 1
                guard == null
            }
            Preview(mails, guarded)
        }
    }

    private fun factsOf(mail: MessageListItem, writtenTo: Set<String>, contacts: ContactRepository): AutoDeleteFacts {
        val address = mail.displayAddress?.address.orEmpty()
        val isContact = address.toEmailAddressOrNull()?.let { contacts.hasContactFor(it) } ?: false
        return AutoDeleteFacts(
            address = address,
            name = mail.displayName.toString(),
            subject = mail.subject.orEmpty(),
            preview = mail.previewText,
            isStarred = mail.isStarred,
            isAnswered = mail.isAnswered || mail.isForwarded,
            hasAttachments = mail.hasAttachments,
            isEncrypted = mail.isMessageEncrypted,
            isKnownPerson = isContact || address.lowercase() in writtenTo,
            isTrusted = ScamStore.listed(address) == ScamStore.Listed.TRUSTED,
            isSuspicious = ScamStore.isSuspicious(mail),
            isKept = DeferredTrash.isKept(mail),
        )
    }

    // --- Passage

    fun schedule(context: Context) {
        val work = WorkManager.getInstance(context)
        if (validConsents(context).isEmpty()) {
            work.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoDeleteWorker>(PERIOD_H, TimeUnit.HOURS)
            .setInitialDelay(PERIOD_H, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        work.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** One pass, once a day. Blocking. */
    fun run(context: Context, stopped: () -> Boolean) {
        val consents = validConsents(context)
        if (consents.isEmpty()) return
        val found = preview(context, consents.associate { it.kind to (it.days to it.accounts) }).mapValues { it.value.mails }
        synchronized(lock) {
            // L'accord a pu être retiré ou changé pendant la recherche.
            val still = validConsents(context)
            val mails = found.filterKeys { kind -> still.any { it in consents && it.kind == kind } }.filterValues { it.isNotEmpty() }
            val count = mails.values.sumOf { it.size }
            Log.i(TAG, "passage : $count mails")
            when {
                stopped() || still.isEmpty() -> return
                count == 0 -> savePass(context, moved = 0, waiting = 0, journalId = 0)
                !AutoDeleteRules.fitsInOnePass(count) -> ask(context, count)
                else -> {
                    val id = move(context, mails, "Suppression automatique")
                    val details = mails.entries.joinToString(", ") { (kind, list) -> "${list.size} ${kind.label.lowercase()}" }
                    MonCourrierNotifications.autoDeleted(
                        context,
                        "$count ${if (count > 1) "mails mis" else "mail mis"} dans « À supprimer »",
                        "$details. Rien n'est effacé : touche pour voir, ou remets tout.",
                        id,
                    )
                }
            }
        }
    }

    private fun ask(context: Context, count: Int) {
        savePass(context, moved = 0, waiting = count, journalId = 0)
        val now = System.currentTimeMillis()
        if (now - prefs(context).getLong(KEY_ASKED_AT, 0) < ASK_AGAIN_DAYS * AutoDeleteRules.DAY_MS) return
        prefs(context).edit().putLong(KEY_ASKED_AT, now).apply()
        MonCourrierNotifications.autoDeleteAsks(
            context,
            "$count mails attendent ta décision",
            "C'est plus que les ${AutoDeleteRules.MAX_PER_PASS} autorisés d'un coup : je n'ai touché à rien. Touche pour les voir.",
        )
    }

    /** The person looked at these mails and chose to put them in the bin now. */
    fun moveNow(context: Context, kind: AutoDeleteKind, mails: List<MessageListItem>): Long = synchronized(lock) {
        move(context, mapOf(kind to mails), "Suppression automatique (à ta demande)")
    }

    /** The person looked at these mails and wants them: they are never proposed again. */
    fun keep(context: Context, mails: List<MessageListItem>) {
        DeferredTrash.init(context)
        DeferredTrash.keep(mails.map { it.messageReference.toIdentityString() })
        stopWaiting(context)
    }

    private fun move(context: Context, mails: Map<AutoDeleteKind, List<MessageListItem>>, title: String): Long {
        val all = mails.values.flatten()
        if (all.isEmpty()) return 0
        DeferredTrash.init(context)
        val keys = DeferredTrash.add(all)
        val details = mails.entries.joinToString(", ") { (kind, list) -> "${list.size} ${kind.label.lowercase()}" }
        val id = ActionJournal.add(context, ActionJournal.Kind.DELETE, "$title : $details", refs = keys)
        savePass(context, moved = all.size, waiting = 0, journalId = id)
        return id
    }

    private fun savePass(context: Context, moved: Int, waiting: Int, journalId: Long) {
        val json = JSONObject().put("le", System.currentTimeMillis()).put("ranges", moved)
            .put("attente", waiting).put("journal", journalId)
        prefs(context).edit().putString(KEY_LAST, json.toString()).apply()
    }

    /** The person decided: nothing waits for them any more. */
    private fun stopWaiting(context: Context) {
        val last = lastPass(context)?.takeIf { it.waiting > 0 } ?: return
        savePass(context, last.moved, waiting = 0, last.journalId)
        MonCourrierNotifications.cancelAutoDelete(context)
    }

    fun lastPass(context: Context): LastPass? = runCatching {
        val json = JSONObject(prefs(context).getString(KEY_LAST, null) ?: return null)
        LastPass(json.getLong("le"), json.getInt("ranges"), json.getInt("attente"), json.getLong("journal"))
    }.getOrNull()

    fun canUndo(context: Context, journalId: Long): Boolean =
        journalId != 0L && ActionJournal.all(context).any { it.id == journalId && it.canUndo }

    /** Brings back every mail of a pass. They are then kept for good. Call it on the main thread. */
    fun undo(context: Context, journalId: Long, done: (Boolean) -> Unit) {
        MonCourrierNotifications.cancelAutoDelete(context)
        val entry = ActionJournal.all(context).firstOrNull { it.id == journalId } ?: return done(false)
        ActionJournal.undo(context, entry, getKoin().get<MessagingController>(), done)
    }
}

/** Created by Koin (see K9WorkerFactory). */
class AutoDeleteWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        AutoDelete.run(applicationContext) { isStopped }
        return Result.success()
    }
}
