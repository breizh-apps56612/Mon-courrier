package com.fsck.k9.ui.messagelist

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.helper.HttpsUnsubscribeUri
import com.fsck.k9.helper.ListUnsubscribeHelper
import com.fsck.k9.helper.MailtoUnsubscribeUri
import com.fsck.k9.helper.UnsubscribeUri
import com.fsck.k9.mail.FetchProfile
import com.fsck.k9.mailstore.LocalStoreProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Newsletters that are never opened, with the unsubscribe link of their last mail. */
internal object Unsubscribe {
    data class Candidate(val name: String, val mails: List<MessageListItem>, val unread: Int)

    fun candidates(mails: List<MessageListItem>): List<Candidate> =
        mails.groupBy { it.displayAddress?.address.orEmpty().lowercase() }
            .filterKeys { it.isNotBlank() }
            .map { (_, list) -> Candidate(list.first().displayName.toString(), list, list.count { !it.isRead }) }
            .filter { it.mails.size >= 3 && it.unread * 10 >= it.mails.size * 8 }
            .sortedByDescending { it.mails.size }

    fun show(activity: Activity, mails: List<MessageListItem>, localStores: LocalStoreProvider) {
        val list = candidates(mails)
        if (list.isEmpty()) {
            MaterialAlertDialogBuilder(activity)
                .setTitle("Désabonnement")
                .setMessage("Aucun expéditeur dont tu n'ouvres jamais les mails (3 mails ou plus, 80 % non lus).")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val labels = list.map { "${it.name}\n${it.mails.size} mails, ${it.unread} jamais ouverts" }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle("Jamais ouverts (${list.size})")
            .setItems(labels) { _, which -> choose(activity, list[which], localStores) }
            .setPositiveButton("Fermer", null)
            .show()
    }

    private fun choose(activity: Activity, candidate: Candidate, localStores: LocalStoreProvider) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(candidate.name)
            .setMessage(
                "${candidate.mails.size} mails, ${candidate.unread} jamais ouverts.\n\n" +
                    "« Se désabonner » ouvre le lien de désabonnement de son dernier mail : rien n'est fait sans toi. " +
                    "Tu peux aussi mettre ses mails dans « À supprimer » (restaurables, rien n'est effacé sans toi).",
            )
            .setPositiveButton("Se désabonner") { _, _ -> openLink(activity, candidate, localStores) }
            .setNeutralButton("Supprimer ses mails") { _, _ ->
                DeferredTrash.init(activity)
                val keys = DeferredTrash.add(candidate.mails)
                ActionJournal.add(
                    activity,
                    ActionJournal.Kind.DELETE,
                    "${candidate.name} : ${candidate.mails.size} mails mis à supprimer",
                    refs = keys,
                )
                Toast.makeText(activity, "Mis dans « À supprimer ».", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun openLink(activity: Activity, candidate: Candidate, localStores: LocalStoreProvider) {
        val latest = candidate.mails.maxByOrNull { it.messageDate } ?: return
        val main = Handler(Looper.getMainLooper())
        Thread {
            // Lit l'en-tête List-Unsubscribe du dernier mail, hors du fil de l'écran.
            val uri: UnsubscribeUri? = runCatching {
                val reference = latest.messageReference
                val folder = localStores.getInstance(reference.accountId).getFolder(reference.folderId)
                folder.open()
                val message = folder.getMessage(reference.uid) ?: return@runCatching null
                folder.fetch(listOf(message), FetchProfile().apply { add(FetchProfile.Item.BODY) }, null)
                ListUnsubscribeHelper.getPreferredListUnsubscribeUri(message)
            }.getOrNull()
            main.post {
                val intent = when (uri) {
                    is MailtoUnsubscribeUri -> Intent(activity, MessageCompose::class.java).apply {
                        action = Intent.ACTION_VIEW
                        data = uri.uri
                        putExtra(MessageCompose.EXTRA_ACCOUNT, latest.messageReference.accountId.toString())
                    }
                    is HttpsUnsubscribeUri -> Intent(Intent.ACTION_VIEW, uri.uri)
                    else -> null
                }
                if (intent == null) {
                    Toast.makeText(
                        activity,
                        "Pas de lien de désabonnement dans ses mails. Tu peux créer un filtre ou les supprimer.",
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    runCatching { activity.startActivity(intent) }
                    ActionJournal.add(activity, ActionJournal.Kind.INFO, "Désabonnement demandé : ${candidate.name}")
                }
            }
        }.start()
    }
}
