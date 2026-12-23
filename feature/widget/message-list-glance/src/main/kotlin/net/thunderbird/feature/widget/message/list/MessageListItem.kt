package net.thunderbird.feature.widget.message.list

import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.ui.messagelist.MailCategory
import net.thunderbird.feature.mail.message.MessageId

internal data class MessageListItem(
    val displayName: String,
    val displayDate: String,
    val subject: String,
    val preview: String,
    val isRead: Boolean,
    val hasAttachments: Boolean,
    val threadCount: Int,
    val accountColor: Int,
    val messageReference: MessageReference,
    val uniqueId: Long,
    val senderAddress: String,
    val category: MailCategory? = null,

    val sortSubject: String?,
    val sortMessageDate: Long,
    val sortInternalDate: Long,
    val sortIsStarred: Boolean,
    val sortMessageId: MessageId,
)

/** What the widget shows: the latest mails, and counts over the whole inbox. */
internal data class WidgetMailData(
    val mails: List<MessageListItem>,
    val unreadCount: Int,
    val unreadByCategory: List<Pair<MailCategory, Int>>,
    // Name of the account when the widget shows one account only; null for every inbox together.
    val boxName: String? = null,
) {
    companion object {
        val EMPTY = WidgetMailData(emptyList(), 0, emptyList())
    }
}
