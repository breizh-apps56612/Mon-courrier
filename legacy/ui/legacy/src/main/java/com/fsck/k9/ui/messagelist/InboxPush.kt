package com.fsck.k9.ui.messagelist

import android.content.Context
import app.k9mail.legacy.mailstore.MessageStoreManager
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.common.mail.Protocols
import org.koin.java.KoinJavaComponent.getKoin

/**
 * Mon Courrier : les nouveaux mails arrivent tout de suite (choix d'Alexis, 22 déc. 2026).
 *
 * Thunderbird relève les mails toutes les 15 min et laisse le push (IMAP IDLE) coupé. Ici, la boîte de réception de
 * chaque compte IMAP passe en push, une seule fois par compte : si on le coupe ensuite dans les réglages du dossier,
 * on ne le rallume pas. Un nouveau compte n'a pas encore de boîte de réception avant sa première synchro : on
 * réessaie à chaque appel tant que ce n'est pas fait.
 */
object InboxPush {
    private const val PREFS = "mon_courrier_push"
    private const val KEY_PREFIX = "inbox_push_v1_"

    /** Bloquant (base de données) : à appeler hors du fil principal. */
    @JvmStatic
    fun apply(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val accounts = runCatching { getKoin().get<LegacyAccountManager>().findAll() }.getOrDefault(emptyList())
        val stores = runCatching { getKoin().get<MessageStoreManager>() }.getOrNull() ?: return
        for (account in accounts) {
            val key = KEY_PREFIX + account.id.value
            if (prefs.getBoolean(key, false)) continue
            if (account.incomingServerSettings.type != Protocols.IMAP) continue
            val inbox = account.inboxFolderId ?: continue
            runCatching {
                stores.getMessageStore(account.id).setPushEnabled(inbox, true)
                prefs.edit().putBoolean(key, true).apply()
            }
        }
    }
}
