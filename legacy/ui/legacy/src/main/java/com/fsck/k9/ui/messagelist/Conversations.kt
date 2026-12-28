package com.fsck.k9.ui.messagelist

import com.fsck.k9.mail.Address
import com.fsck.k9.mailstore.LocalMessage
import com.fsck.k9.mailstore.LocalStoreProvider
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.mail.folder.LegacyFolderIdFactory
import org.koin.java.KoinJavaComponent.getKoin

/** Finds the mails of a conversation on the phone. */
internal object Conversations {
    private const val MAX_MAILS = 60

    /**
     * The downloaded mails of the conversation of [message], the answers of the person included. The database links
     * mails folder by folder: the mails known by their identifier in this folder lead to those of the other folders.
     * Blocking.
     */
    fun of(message: LocalMessage): List<ConversationMail> {
        val accountId = message.makeMessageReference().accountId
        val account = getKoin().get<LegacyAccountManager>().findAll().firstOrNull { it.id == accountId }
            ?: return emptyList()
        val left = listOfNotNull(account.trashFolderId, account.spamFolderId, account.draftsFolderId)
            .joinToString(",") { LegacyFolderIdFactory.toLegacyId(it).toString() }
        val sql = """
            WITH here AS (
                SELECT m.message_id AS header FROM threads t JOIN messages m ON m.id = t.message_id
                WHERE t.root = (SELECT root FROM threads WHERE message_id = ${message.databaseId})
                    AND m.message_id IS NOT NULL AND m.message_id != ''
            ), roots AS (
                SELECT DISTINCT t.root AS root FROM messages m JOIN threads t ON t.message_id = m.id
                WHERE m.message_id IN (SELECT header FROM here)
            )
            SELECT m.message_id, m.sender_list, m.date, f.fulltext FROM threads t
            JOIN messages m ON m.id = t.message_id JOIN messages_fulltext f ON f.docid = m.id
            WHERE t.root IN (SELECT root FROM roots) AND m.deleted = 0 AND m.empty = 0 AND m.folder_id NOT IN ($left)
            ORDER BY m.date DESC LIMIT $MAX_MAILS
        """.trimIndent()
        val mails = mutableListOf<ConversationMail>()
        getKoin().get<LocalStoreProvider>().getInstance(accountId).database.execute(false) { db ->
            db.rawQuery(sql, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val text = cursor.getString(3)?.takeIf { it.isNotBlank() } ?: continue
                    val from = Address.unpack(cursor.getString(1)).firstOrNull()
                    mails += ConversationMail(
                        id = cursor.getString(0).orEmpty(),
                        sender = from?.personal ?: from?.address.orEmpty(),
                        date = cursor.getLong(2),
                        text = text,
                    )
                }
            }
        }
        return mails.distinctBy { it.id }
    }
}
