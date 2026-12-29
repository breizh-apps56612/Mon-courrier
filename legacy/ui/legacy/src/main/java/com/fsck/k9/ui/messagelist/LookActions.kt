package com.fsck.k9.ui.messagelist

import android.content.Intent
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.fsck.k9.activity.compose.MessageActions
import com.fsck.k9.controller.MessagingController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.core.common.mail.Flag
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookPage

private const val HIDE_MS = 15_000L
private const val REFRESH_MS = 2_500L

/** What the person can do from the home screens of the looks Casiers and Un par un. */
internal class LookActions(
    private val activity: FragmentActivity,
    private val fragment: MessageListFragmentBridgeContract,
    private val listener: MessageListItemActionListener,
    private val controller: MessagingController,
) {
    data class Notice(val text: String, val undo: (() -> Unit)?)

    var notice: Notice? by mutableStateOf(null)

    /** Mails just archived: hidden at once, before the list is read again. */
    var gone: Set<String> by mutableStateOf(emptySet())
        private set

    var isRefreshing: Boolean by mutableStateOf(false)
        private set

    fun open(mail: LookMail) = listener.onMessageClicked(mail.item)

    fun reply(mail: LookMail) {
        LookKept.remove(mail.key)
        MessageActions.actionReply(activity, mail.item.messageReference, false, null)
        markRead(mail)
    }

    /** The AI of the phone writes the draft of an answer that says [idea]; it opens to be read and sent by hand. */
    fun reply(mail: LookMail, idea: String) {
        MailRulesStore(activity) // Prépare l'IA.
        if (!MailAi.isModelReady) {
            reply(mail)
            return
        }
        activity.lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) {
                var found = ""
                LocalMails.scanRawText { key, text ->
                    if (key == mail.key) found = text
                    false
                }
                found.ifBlank { mail.item.previewText }
            }
            QuickReplyDialog.write(
                context = activity,
                reference = mail.item.messageReference,
                sender = mail.who,
                senderAddress = mail.item.displayAddress?.address.orEmpty(),
                subject = mail.subject,
                body = text,
                idea = idea,
            )
        }
    }

    fun markRead(mail: LookMail, read: Boolean = true) {
        LookKept.remove(mail.key)
        if (mail.item.isRead != read) {
            controller.setFlag(mail.item.account.id, listOf(mail.item.messageId), Flag.SEEN, read)
        }
    }

    fun archive(mail: LookMail) {
        val account = mail.item.account
        if (!account.hasArchiveFolder() || !controller.isMoveCapable(account.id)) {
            Toast.makeText(
                activity,
                "Ce compte n'a pas de dossier Archives : choisis-le dans Réglages > ton compte > Dossiers.",
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        LookKept.remove(mail.key)
        gone = gone + mail.key
        val references = listOf(mail.item.messageReference)
        if (mail.item.threadCount > 1) controller.archiveThreads(references) else controller.archiveMessages(references)
        notice = Notice("Archivé", undo = null)
        activity.lifecycleScope.launch {
            // Si l'archivage a échoué, le mail revient dans la liste.
            delay(HIDE_MS)
            gone = gone - mail.key
        }
    }

    fun later(mail: LookMail) = Snooze.ask(activity, mail.item.messageReference, mail.who, mail.subject)

    fun trash(mail: LookMail) {
        DeferredTrash.init(activity)
        val keys = DeferredTrash.add(listOf(mail.item))
        notice = Notice("Mis dans « À supprimer »") { DeferredTrash.restore(keys) }
    }

    fun more(mail: LookMail) {
        val choices = listOf<Pair<String, () -> Unit>>(
            "Répondre" to { reply(mail) },
            (if (mail.isUnread) "Marquer comme lu" else "Marquer comme non lu") to { markRead(mail, mail.isUnread) },
            "Archiver" to { archive(mail) },
            "Me le rappeler plus tard" to { later(mail) },
            "Jeter" to { trash(mail) },
            "Changer de catégorie" to {
                SenderSortDialog.show(
                    activity,
                    mail.item.displayAddress?.address.orEmpty(),
                    mail.who,
                    mail.item.subject.orEmpty(),
                )
            },
            "Choisir plusieurs mails" to { LookNav.page = LookPage.FullList },
        )
        MaterialAlertDialogBuilder(activity)
            .setTitle(mail.subject)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which -> choices[which].second() }
            .show()
    }

    fun write() = fragment.onCompose()

    fun search() = activity.startActivity(Intent(activity, SmartSearchActivity::class.java))

    fun assistant() = activity.startActivity(Intent(activity, AssistantActivity::class.java))

    fun unsubscribe() = UnsubscribeActivity.open(activity)

    fun hideUnsubscribe() = UnsubscribeProposals.hideFromHome(activity)

    fun menu() {
        LookNav.openMenu?.invoke()
    }

    fun refresh() {
        if (isRefreshing) return
        isRefreshing = true
        val account = fragment.localSearch.accountIds.singleOrNull()
        controller.checkMail(account, true, true, false, null)
        activity.lifecycleScope.launch {
            delay(REFRESH_MS)
            isRefreshing = false
        }
    }
}

/** The mails opened from the pile « À traiter », kept in it until the person decides what to do with them. */
internal object LookKept {
    var keys: Set<String> by mutableStateOf(emptySet())
        private set

    fun add(key: String) {
        keys = keys + key
    }

    fun remove(key: String) {
        if (key in keys) keys = keys - key
    }
}
