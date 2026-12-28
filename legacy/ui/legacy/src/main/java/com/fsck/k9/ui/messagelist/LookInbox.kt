package com.fsck.k9.ui.messagelist

import androidx.compose.runtime.Immutable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DAY_MS = 86_400_000L
private const val TODO_DAYS = 30

/** The mails of a list and where each one is sorted. Published by [MessageListAdapter] each time it sorts. */
@Immutable
internal data class SortedMails(val items: List<MessageListItem>, val sorts: Map<Long, MailSort>)

@Immutable
internal data class LookMail(val item: MessageListItem, val sort: MailSort) {
    val key: String = item.messageReference.toIdentityString()
    val who: String = item.displayName.toString().ifBlank { "(inconnu)" }
    val subject: String = item.subject.orEmpty().ifBlank { "(sans objet)" }
    val isUnread: Boolean get() = !item.isRead
    val isSuspicious: Boolean get() = ScamStore.isSuspicious(item)

    /** The subject as the lists show it: with a warning when the mail looks like a scam. */
    val shownSubject: String get() = if (isSuspicious) "${ScamStore.LABEL} · $subject" else subject
}

/** What the home screens of the looks Casiers and Un par un show, computed once for each new list. */
@Immutable
internal class LookInbox(sorted: SortedMails, gone: Set<String>) {
    val mails: List<LookMail> = sorted.items
        .mapNotNull { item -> sorted.sorts[item.uniqueId]?.let { LookMail(item, it) } }
        .filter { it.key !in gone }
        .sortedByDescending { it.item.messageDate }

    val unread: Int = mails.count { it.isUnread }

    private val byCategory: Map<MailCategory, List<LookMail>> = mails.groupBy { it.sort.category }

    fun of(category: MailCategory): List<LookMail> = byCategory[category].orEmpty()

    fun unreadOf(category: MailCategory): Int = of(category).count { it.isUnread }

    /** The sub-filters of a category that hold mails, in alphabetical order like the chips of the classic list. */
    fun subs(category: MailCategory): List<String> {
        return MailSorter.alphabetical(of(category).map { it.sort.sub })
    }

    fun details(category: MailCategory, sub: String): List<String> =
        MailSorter.alphabetical(of(category).filter { it.sort.sub == sub && it.sort.detail.isNotBlank() }.map { it.sort.detail })

    fun filtered(category: MailCategory?, sub: String?, detail: String?): List<LookMail> {
        val base = if (category == null) mails else of(category)
        return base.filter { (sub == null || it.sort.sub == sub) && (detail == null || it.sort.detail == detail) }
    }

    /**
     * The mails to deal with: recent, not read yet, and written by someone, a bank or about a parcel. A mail opened
     * from the pile stays in it ([kept]) until the person decides what to do with it.
     */
    fun todo(kept: Set<String>): List<LookMail> {
        val since = System.currentTimeMillis() - TODO_DAYS * DAY_MS
        return mails.filter {
            it.key in kept ||
                (it.isUnread && it.item.messageDate >= since && (it.sort.category in todoCategories || it.sort.category == MailCategory.SERVICES && it.sort.sub in todoServices))
        }
    }

    companion object {
        /** The order of the categories in both looks. */
        val categories = listOf(
            MailCategory.PEOPLE,
            MailCategory.BANK,
            MailCategory.PARCELS,
            MailCategory.SERVICES,
            MailCategory.SOCIAL,
            MailCategory.PROMO,
        )
        private val todoServices = setOf(SortSigns.HEALTH, SortSigns.TRAVEL, SortSigns.CONTRACTS)
        private val todoCategories = setOf(MailCategory.PEOPLE, MailCategory.BANK, MailCategory.PARCELS)
    }
}

/** Why a mail is in the pile « À traiter ». */
internal fun LookMail.reason(): String = if (isSuspicious) ScamStore.LABEL else MailTodo.shortLabel(item) ?: when {
    !isUnread -> "Déjà lu, à ranger"
    sort.category == MailCategory.PEOPLE -> "Quelqu'un t'écrit"
    sort.sub == MailSorter.OTHERS || sort.sub.isBlank() -> sort.category.label
    else -> sort.sub
}

/** « 08:30 » today, « Hier », then « 12 déc. ». */
internal fun lookTime(time: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = time }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val days = if (sameYear) now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR) else -1
    val pattern = when {
        days == 0 -> "HH:mm"
        days == 1 -> return "Hier"
        sameYear -> "d MMM"
        else -> "MM/yyyy"
    }
    return SimpleDateFormat(pattern, Locale.FRENCH).format(Date(time))
}
