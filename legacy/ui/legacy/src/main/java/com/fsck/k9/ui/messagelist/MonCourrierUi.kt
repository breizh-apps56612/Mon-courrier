package com.fsck.k9.ui.messagelist

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.mailstore.LocalStoreProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.android.account.SortType
import net.thunderbird.feature.mail.folder.FolderRole
import net.thunderbird.feature.navigation.drawer.api.look.currentLookColors
import net.thunderbird.feature.search.legacy.LocalMessageSearch
import net.thunderbird.feature.search.legacy.api.MessageSearchField
import net.thunderbird.feature.search.legacy.api.SearchAttribute
import net.thunderbird.feature.search.legacy.api.SearchCondition
import org.koin.java.KoinJavaComponent.getKoin
import net.thunderbird.feature.mail.folder.LegacyFolderIdFactory

/** A round button, as in the rest of Mon Courrier. */
@Composable
internal fun ToolPill(text: String, filled: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(lookShape(999.dp))
            .background(if (filled) BoltTheme.colors.primary else BoltTheme.colors.surfaceContainerHighest)
            .lookPillBorder(filled)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        ToolLabel(text = text, color = if (filled) BoltTheme.colors.onPrimary else BoltTheme.colors.onSurface)
    }
}

/** A rounded card with a title and a text, that can be touched. */
@Composable
internal fun ToolCard(title: String, text: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val colors = currentLookColors()
    if (colors != null) {
        LookToolCard(title, text, colors, modifier, onClick)
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(lookShape(16.dp))
            .background(BoltTheme.colors.surfaceContainerLow)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        TextLabelLarge(text = title, color = BoltTheme.colors.onSurface)
        if (text.isNotBlank()) TextBodySmall(text = text, color = BoltTheme.colors.onSurfaceVariant)
    }
}

private val shortDate = SimpleDateFormat("d MMM yyyy", Locale.FRENCH)

/** One mail in a list of results: sender, date, subject and an extra line. */
@Composable
internal fun MailRow(item: MessageListItem, extra: String = "", onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lookShape(14.dp))
            .background(BoltTheme.colors.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextLabelLarge(
                text = (if (item.isRead) "" else "● ") + item.displayName.toString(),
                color = BoltTheme.colors.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextBodySmall(text = shortDate.format(Date(item.messageDate)), color = BoltTheme.colors.onSurfaceVariant)
        }
        TextBodyMedium(text = item.subject.orEmpty().ifBlank { "(sans objet)" }, color = BoltTheme.colors.onSurface)
        val second = extra.ifBlank { item.previewText.cut(90) }
        if (second.isNotBlank()) TextBodySmall(text = second, color = BoltTheme.colors.onSurfaceVariant)
    }
}

/** Opens a mail in the main screen. */
internal fun openMail(context: Context, item: MessageListItem) {
    context.startActivity(MessageHomeActivity.actionDisplayMessageIntent(context, item.messageReference))
}

/** Reads the mails kept on the phone (inbox and archives of every account), newest first. Blocking. */
internal object LocalMails {
    private fun config(search: LocalMessageSearch) = MessageListConfig(
        search = search,
        showingThreadedList = false,
        sortType = SortType.SORT_DATE,
        sortAscending = false,
        sortDateAscending = false,
        activeMessage = null,
        sortOverrides = emptyMap(),
    )

    /**
     * Reads the text of every mail kept on the phone (inbox and archives: subject and downloaded body) and gives it,
     * without accents, to [check]. Returns the mails for which [check] said yes, by their reference. Blocking.
     */
    fun scanFullText(check: (String) -> Boolean): Set<String> = scanFullTextWithKey { _, text -> check(text) }

    /** Same as [scanFullText]; [check] also receives the reference of the mail. */
    fun scanFullTextWithKey(check: (String, String) -> Boolean): Set<String> =
        scanRawText { key, text -> check(key, MailRulesStore.normalize(text)) }

    /** Same as [scanFullText], in every folder but the bin, the spam and the drafts. */
    fun scanEverywhere(check: (String) -> Boolean): Set<String> =
        scanRawText(::allFolders) { _, text -> check(MailRulesStore.normalize(text)) }

    /** Same as [scanRawText], in every folder but the bin, the spam and the drafts. */
    fun scanEverywhereWithKey(check: (String, String) -> Boolean): Set<String> = scanRawText(::allFolders, check)

    /** The whole text of these mails, by their reference. Mails that are not downloaded are left out. Blocking. */
    fun fullTexts(references: Set<String>): Map<String, String> {
        val texts = mutableMapOf<String, String>()
        if (references.isNotEmpty()) {
            scanRawText(::allFolders) { key, text ->
                (key in references).also { if (it) texts[key] = text }
            }
        }
        return texts
    }

    /** The text of one mail kept on the phone, or null. Blocking. */
    fun textOf(reference: MessageReference): String? =
        getKoin().get<LocalStoreProvider>().getInstance(reference.accountId).database.execute(false) { db ->
            db.rawQuery(
                "SELECT f.fulltext FROM messages_fulltext f JOIN messages m ON m.id = f.docid WHERE m.uid = ? AND m.folder_id = ?",
                arrayOf(reference.uid, LegacyFolderIdFactory.toLegacyId(reference.folderId).toString()),
            ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }

    /** Every folder of the account but the bin, the spam, the drafts and the mails waiting to leave. */
    private fun allFolders(account: LegacyAccount): List<Long> {
        val left = listOfNotNull(account.trashFolderId, account.spamFolderId, account.draftsFolderId)
            .map { LegacyFolderIdFactory.toLegacyId(it) }
        return runCatching {
            getKoin().get<LocalStoreProvider>().getInstance(account.id).database.execute(false) { db ->
                db.rawQuery("SELECT id FROM folders WHERE type IS NULL OR type != 'outbox'", null).use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getLong(0)) }
                }
            }
        }.getOrDefault(emptyList()).filter { it !in left }
    }

    /** True when an account keeps only its latest mails on the phone (0 means all of them). */
    fun isPartial(): Boolean =
        runCatching { getKoin().get<LegacyAccountManager>().findAll() }.getOrDefault(emptyList()).any { it.displayCount > 0 }

    /**
     * The mails of every folder of every account, sent mails included, newest first. A mail kept in two folders is
     * given once. Blocking.
     */
    fun loadEverywhere(): List<MessageListItem> {
        val loader = getKoin().get<MessageListLoader>()
        val accounts = runCatching { getKoin().get<LegacyAccountManager>().findAll() }.getOrDefault(emptyList())
        return accounts.flatMap { account ->
            val folders = allFolders(account)
            if (folders.isEmpty()) return@flatMap emptyList()
            val search = LocalMessageSearch().apply {
                addAccountId(account.id)
                folders.forEach { folder ->
                    val id = LegacyFolderIdFactory.of(account.id.value, folder)
                    or(SearchCondition(MessageSearchField.FOLDER, SearchAttribute.EQUALS, id.toString()))
                }
            }
            loader.getMessageList(config(search)).messageListItems
        }.filter { !DeferredTrash.isHidden(it) }
            .distinctBy { Triple(it.displayAddress?.address, it.messageDate, it.subject) }
            .sortedByDescending { it.messageDate }
            .ifEmpty { load() }
    }

    /** Same as [scanFullTextWithKey], with the text as it was written. */
    fun scanRawText(check: (String, String) -> Boolean): Set<String> = scanRawText(
        foldersOf = { account ->
            listOfNotNull(account.inboxFolderId, account.archiveFolderId).map { LegacyFolderIdFactory.toLegacyId(it) }
        },
        check = check,
    )

    private fun scanRawText(foldersOf: (LegacyAccount) -> List<Long>, check: (String, String) -> Boolean): Set<String> {
        val found = mutableSetOf<String>()
        val accounts = runCatching { getKoin().get<LegacyAccountManager>().findAll() }.getOrDefault(emptyList())
        val stores = getKoin().get<LocalStoreProvider>()
        for (account in accounts) {
            val folders = foldersOf(account)
            if (folders.isEmpty()) continue
            runCatching {
                stores.getInstance(account.id).database.execute(false) { db ->
                    db.rawQuery(
                        "SELECT m.folder_id, m.uid, f.fulltext FROM messages_fulltext f " +
                            "JOIN messages m ON m.id = f.docid " +
                            "WHERE m.deleted = 0 AND m.folder_id IN (${folders.joinToString(",")})",
                        null,
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val text = cursor.getString(2) ?: continue
                            val key = MessageReference(
                                account.id,
                                LegacyFolderIdFactory.of(account.id.value, cursor.getLong(0)),
                                cursor.getString(1),
                            ).toIdentityString()
                            if (check(key, text)) found += key
                        }
                    }
                }
            }
        }
        return found
    }

    /** The mails that have an attachment whose name suits [check], in every folder but the bin and the spam. Blocking. */
    fun withFile(check: (String) -> Boolean): Set<String> {
        val found = mutableSetOf<String>()
        runCatching { getKoin().get<LegacyAccountManager>().findAll() }.getOrDefault(emptyList()).forEach { account ->
            val folders = allFolders(account)
            if (folders.isEmpty()) return@forEach
            runCatching {
                getKoin().get<LocalStoreProvider>().getInstance(account.id).database.execute(false) { db ->
                    db.rawQuery(
                        "SELECT m.folder_id, m.uid, p.display_name FROM messages m JOIN message_parts p ON p.root = m.message_part_id " +
                            "WHERE m.deleted = 0 AND p.display_name IS NOT NULL AND m.folder_id IN (${folders.joinToString(",")})",
                        null,
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            if (!check(cursor.getString(2))) continue
                            found += MessageReference(account.id, LegacyFolderIdFactory.of(account.id.value, cursor.getLong(0)), cursor.getString(1)).toIdentityString()
                        }
                    }
                }
            }
        }
        return found
    }

    fun load(roles: List<FolderRole> = listOf(FolderRole.INBOX, FolderRole.ARCHIVE)): List<MessageListItem> {
        val loader = getKoin().get<MessageListLoader>()
        return roles.flatMap { role ->
            runCatching {
                loader.getMessageList(
                    MessageListConfig(
                        search = LocalMessageSearch.createUnifiedSearch(role),
                        showingThreadedList = false,
                        sortType = SortType.SORT_DATE,
                        sortAscending = false,
                        sortDateAscending = false,
                        activeMessage = null,
                        sortOverrides = emptyMap(),
                    ),
                ).messageListItems
            }.getOrDefault(emptyList())
        }.distinctBy { it.messageReference.toIdentityString() }
            .filter { !DeferredTrash.isHidden(it) }
            .sortedByDescending { it.messageDate }
            .ifEmpty { InboxSnapshot.items }
    }
}
