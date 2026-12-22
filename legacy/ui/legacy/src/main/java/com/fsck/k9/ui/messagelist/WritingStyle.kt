package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.mail.Address
import com.fsck.k9.mailstore.LocalStoreProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.common.account.AccountId
import net.thunderbird.feature.mail.folder.LegacyFolderIdFactory
import org.koin.java.KoinJavaComponent.getKoin

/**
 * The drafts of the AI imitate the way the person writes. Their sent mails are read again on the phone at each draft:
 * nothing is copied elsewhere, nothing leaves the phone, and there is nothing to erase when it is turned off.
 */
internal object WritingStyle {
    private const val PREFS = "mon_courrier_ai"
    private const val KEY_ENABLED = "write_like_me"
    private const val SYNC_PREFS = "mon_courrier_style"
    private const val SYNC_EVERY_MS = 24 * 60 * 60 * 1000L
    private const val MAX_MAILS = 200
    private const val ENOUGH_MAILS = 5

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    private fun setEnabled(context: Context, value: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, value).apply()

    private fun accounts(): List<LegacyAccount> = getKoin().get<LegacyAccountManager>().findAll()

    /** The style in the account that answers; the other accounts help when it has too few sent mails. Blocking. */
    fun load(accountId: AccountId? = null): StyleProfile {
        val all = accounts()
        val main = all.filter { accountId == null || it.id == accountId }
        val name = main.firstNotNullOfOrNull { it.senderName }
        val profile = StyleProfile.of(main.flatMap { sentMails(it) }, name)
        if (profile.mails.size >= ENOUGH_MAILS || main.size == all.size) return profile
        return StyleProfile.of((main + (all - main.toSet())).flatMap { sentMails(it) }, name)
    }

    private fun sentMails(account: LegacyAccount): List<SentMail> {
        val folder = account.sentFolderId?.let { LegacyFolderIdFactory.toLegacyId(it) } ?: return emptyList()
        val signature = account.signature.orEmpty()
        val result = mutableListOf<SentMail>()
        getKoin().get<LocalStoreProvider>().getInstance(account.id).database.execute(false) { db ->
            db.rawQuery(
                "SELECT m.to_list, m.subject, f.fulltext FROM messages_fulltext f JOIN messages m ON m.id = f.docid " +
                    "WHERE m.deleted = 0 AND m.empty = 0 AND m.folder_id = $folder ORDER BY m.date DESC LIMIT $MAX_MAILS",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val text = cursor.getString(2) ?: continue
                    val to = Address.unpack(cursor.getString(0)).mapNotNull { it.address?.lowercase() }.toSet()
                    result += SentMail(to, cursor.getString(1).orEmpty(), StyleProfile.ownText(text, signature))
                }
            }
        }
        return result
    }

    /**
     * Thunderbird does not fetch the sent mails until that folder is opened. Fetches the latest ones once a day, only
     * when the AI is installed and this style is on. Not blocking for long: the download runs in the background.
     */
    fun refreshSent(context: Context) {
        MailAi.init(context)
        if (!isEnabled(context) || !MailAi.isModelReady) return
        val prefs = context.getSharedPreferences(SYNC_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        for (account in accounts()) {
            val sent = account.sentFolderId ?: continue
            val key = "sent_sync_${account.id.value}"
            if (now - prefs.getLong(key, 0L) in 0 until SYNC_EVERY_MS) continue
            prefs.edit().putLong(key, now).apply()
            getKoin().get<MessagingController>().synchronizeMailbox(account.id, sent, false, null)
        }
    }

    /** « Mon style d'écriture » : shows what was understood, and turns it on or off. */
    fun showSettings(context: Context, onChanged: () -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val profile = runCatching { load() }.getOrNull()
            main.post {
                val on = isEnabled(context)
                val text = if (profile == null || profile.isEmpty) {
                    "Je n'ai pas encore trouvé de mails écrits par toi sur ce téléphone. Ils arrivent tout seuls une fois " +
                        "l'IA installée. Tu peux aussi ouvrir le dossier « Envoyés » une fois."
                } else {
                    "D'après ${profile.mails.size} mail(s) envoyé(s) :\n\n" +
                        profile.habits().joinToString("\n") { "• $it" }
                }
                runCatching {
                    MaterialAlertDialogBuilder(context)
                        .setTitle("Mon style d'écriture")
                        .setMessage(
                            "$text\n\nTes mails envoyés sont lus sur le téléphone seulement. " +
                                "Tu relis toujours le brouillon, et c'est toi qui l'envoies.",
                        )
                        .setPositiveButton(if (on) "Ne plus m'imiter" else "Écrire comme moi") { _, _ ->
                            setEnabled(context, !on)
                            onChanged()
                        }
                        .setNegativeButton("Fermer", null)
                        .show()
                }
            }
        }.start()
    }
}
