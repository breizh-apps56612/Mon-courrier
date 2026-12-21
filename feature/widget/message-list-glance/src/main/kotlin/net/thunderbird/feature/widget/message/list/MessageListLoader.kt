package net.thunderbird.feature.widget.message.list

import android.content.Context
import app.k9mail.legacy.mailstore.MessageListRepository
import com.fsck.k9.helper.MessageHelper
import com.fsck.k9.mailstore.MessageColumns
import com.fsck.k9.search.conditionsFor
import com.fsck.k9.search.getLegacyAccounts
import com.fsck.k9.ui.messagelist.DeferredTrash
import com.fsck.k9.ui.messagelist.MailCategory
import com.fsck.k9.ui.messagelist.MailRule
import com.fsck.k9.ui.messagelist.MailRulesStore
import com.fsck.k9.ui.messagelist.MailSorter
import com.fsck.k9.ui.messagelist.Snooze
import net.thunderbird.components.core.logging.Logger
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.android.account.SortType
import net.thunderbird.core.preference.display.visualSettings.message.list.MessageListPreferencesManager
import net.thunderbird.feature.mail.folder.api.OutboxFolderManager
import net.thunderbird.feature.search.legacy.SearchConditionTreeNode
import net.thunderbird.feature.search.legacy.sql.SqlWhereClause

private const val TAG = "MessageListLoader"

internal class MessageListLoader(
    private val context: Context,
    private val accountManager: LegacyAccountManager,
    private val messageListRepository: MessageListRepository,
    private val messageHelper: MessageHelper,
    private val messageListPreferencesManager: MessageListPreferencesManager,
    private val outboxFolderManager: OutboxFolderManager,
    private val logger: Logger,
) {

    /**
     * Returns the [maxMails] latest mails with the unread counts, or null when the mails could not be read.
     * On null, the widget keeps what it showed before instead of claiming that the inbox is empty.
     */
    @Suppress("TooGenericExceptionCaught")
    fun getWidgetData(config: MessageListConfig, maxMails: Int): WidgetMailData? {
        return try {
            DeferredTrash.init(context)
            Snooze.init(context)
            // Like the app list: mails in the waiting bin or put aside for later are not shown.
            val all = getMessageListInfo(config).filter {
                !DeferredTrash.isHidden(it.messageReference) && !Snooze.isHidden(it.messageReference)
            }
            val rules = MailRulesStore(context).rules()
            val unread = all.filter { !it.isRead }
            val unreadByCategory = unread
                .groupingBy { classify(it, rules) }
                .eachCount()
                .toList()
                .sortedWith(compareByDescending<Pair<MailCategory, Int>> { it.second }.thenBy { it.first.ordinal })
            WidgetMailData(
                mails = all.take(maxMails).map { it.copy(category = classify(it, rules)) },
                unreadCount = unread.size,
                unreadByCategory = unreadByCategory,
            )
        } catch (e: Exception) {
            logger.error(tag = TAG, throwable = e) { "Error while fetching message list" }
            null
        }
    }

    private fun classify(item: MessageListItem, rules: List<MailRule>): MailCategory =
        MailSorter.sort(item.senderAddress, item.displayName, item.subject, rules, item.preview).category

    private fun getMessageListInfo(config: MessageListConfig): List<MessageListItem> {
        val accounts = config.search.getLegacyAccounts(accountManager)
        val messageListItems = accounts
            .flatMap { account ->
                loadMessageListForAccount(account, config)
            }
            .sortedWith(config)

        return messageListItems
    }

    private fun loadMessageListForAccount(account: LegacyAccount, config: MessageListConfig): List<MessageListItem> {
        val accountId = account.id
        val conditions = config.search.conditionsFor(account, outboxFolderManager) ?: return emptyList()
        val sortOrder = buildSortOrder(config)
        val mapper = MessageListItemMapper(
            context,
            messageHelper,
            account,
            messageListPreferencesManager,
            outboxFolderManager,
        )
        val (selection, selectionArgs) = buildSelection(conditions)

        return if (config.showingThreadedList) {
            messageListRepository.getThreadedMessages(accountId, selection, selectionArgs, sortOrder, mapper)
        } else {
            messageListRepository.getMessages(accountId, selection, selectionArgs, sortOrder, mapper)
        }
    }

    private fun buildSelection(conditions: SearchConditionTreeNode): Pair<String, Array<String>> {
        val whereClause = SqlWhereClause.Builder()
            .withConditions(conditions)
            .build()

        return whereClause.selection to whereClause.selectionArgs.toTypedArray()
    }

    private fun buildSortOrder(config: MessageListConfig): String {
        val sortColumn = when (config.sortType) {
            SortType.SORT_ARRIVAL -> MessageColumns.INTERNAL_DATE

            SortType.SORT_ATTACHMENT -> "(${MessageColumns.ATTACHMENT_COUNT} < 1)"

            SortType.SORT_FLAGGED -> "(${MessageColumns.FLAGGED} != 1)"

            // FIXME
            SortType.SORT_SENDER -> MessageColumns.SENDER_LIST

            SortType.SORT_SUBJECT -> "${MessageColumns.SUBJECT} COLLATE NOCASE"

            SortType.SORT_UNREAD -> MessageColumns.READ

            SortType.SORT_DATE -> MessageColumns.DATE
        }

        val sortDirection = if (config.sortAscending) " ASC" else " DESC"
        val secondarySort = if (config.sortType == SortType.SORT_DATE || config.sortType == SortType.SORT_ARRIVAL) {
            ""
        } else {
            if (config.sortDateAscending) {
                "${MessageColumns.DATE} ASC, "
            } else {
                "${MessageColumns.DATE} DESC, "
            }
        }

        return "$sortColumn$sortDirection, $secondarySort${MessageColumns.ID} DESC"
    }

    private fun List<MessageListItem>.sortedWith(config: MessageListConfig): List<MessageListItem> {
        val comparator = when (config.sortType) {
            SortType.SORT_DATE -> {
                compareBy(config.sortAscending) { it.sortMessageDate }
            }

            SortType.SORT_ARRIVAL -> {
                compareBy(config.sortAscending) { it.sortInternalDate }
            }

            SortType.SORT_SUBJECT -> {
                compareStringBy<MessageListItem>(config.sortAscending) { it.sortSubject.orEmpty() }
                    .thenByDate(config)
            }

            SortType.SORT_SENDER -> {
                compareStringBy<MessageListItem>(config.sortAscending) { it.displayName }
                    .thenByDate(config)
            }

            SortType.SORT_UNREAD -> {
                compareBy<MessageListItem>(config.sortAscending) { it.isRead }
                    .thenByDate(config)
            }

            SortType.SORT_FLAGGED -> {
                compareBy<MessageListItem>(!config.sortAscending) { it.sortIsStarred }
                    .thenByDate(config)
            }

            SortType.SORT_ATTACHMENT -> {
                compareBy<MessageListItem>(!config.sortAscending) { it.hasAttachments }
                    .thenByDate(config)
            }
        }.thenByDescending { it.sortDatabaseId }

        return this.sortedWith(comparator)
    }
}

private inline fun <T> compareBy(sortAscending: Boolean, crossinline selector: (T) -> Comparable<*>?): Comparator<T> {
    return if (sortAscending) {
        compareBy(selector)
    } else {
        compareByDescending(selector)
    }
}

private inline fun <T> compareStringBy(sortAscending: Boolean, crossinline selector: (T) -> String): Comparator<T> {
    return if (sortAscending) {
        compareBy(String.CASE_INSENSITIVE_ORDER, selector)
    } else {
        compareByDescending(String.CASE_INSENSITIVE_ORDER, selector)
    }
}

private fun Comparator<MessageListItem>.thenByDate(config: MessageListConfig): Comparator<MessageListItem> {
    return if (config.sortDateAscending) {
        thenBy { it.sortMessageDate }
    } else {
        thenByDescending { it.sortMessageDate }
    }
}
