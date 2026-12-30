package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.components.ui.bolt.molecule.PullToRefreshBox
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIconButton
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookPage
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.SlantShape
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/*
 * The looks added in December 2026: Le paysage, Le cadran, La mosaïque and L'origami. Each one has its own home screen (a file
 * each) and its own menu (LookMoreMenu.kt). The lists of a category, the reading and the writing screens are the ones
 * of Un par un, in the colours and the font of the look.
 */

private const val SOON_DAYS = 3
private const val NEAR_DAYS = 14
private const val WEEK_DAYS = 7
private const val PILL_LABEL = 28

/** The colours behind the clock and the buttons of the phone, for every look. */
internal fun homeBars(page: LookPage, colors: LookColors): LookBars = when {
    LookStore.look.isSquare -> casiersBars(page, colors)
    // Les accueils de La mosaïque et de L'origami n'ont pas la barre du bas des autres.
    (LookStore.look == Look.MOSAIQUE || LookStore.look == Look.ORIGAMI) && page == LookPage.Home -> LookBars(colors.bg, colors.bg)
    else -> LookBars(colors.bg, colors.night)
}

@Composable
internal fun MoreLooksScreen(inbox: LookInbox?, page: LookPage, colors: LookColors, actions: LookActions) {
    val look = LookStore.look
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (page is LookPage.Mails) {
                BoxMails(inbox, page, colors, actions)
            } else {
                PullToRefreshBox(
                    isRefreshing = actions.isRefreshing,
                    onRefresh = actions::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (look) {
                        Look.PAYSAGE -> PaysageHome(inbox, colors, actions)
                        Look.CADRAN -> CadranHome(inbox, colors, actions)
                        Look.ORIGAMI -> OrigamiHome(inbox, colors, actions)
                        else -> MosaiqueHome(inbox, colors, actions)
                    }
                }
            }
        }
        when {
            look == Look.PAYSAGE -> BottomNav(page, colors, actions, "Paysage", lookIcon("image") ?: LookIcons.Check)
            look == Look.CADRAN -> BottomNav(page, colors, actions, "Mes jours", LookIcons.Clock)
            page is LookPage.Mails && look == Look.ORIGAMI -> BottomNav(page, colors, actions, "Plis", LookIcons.Rows)
            page is LookPage.Mails -> BottomNav(page, colors, actions, "Mosaïque", LookIcons.Rows)
            look == Look.ORIGAMI -> OrigamiBar(colors, actions)
            else -> MosaiqueBar(colors, actions)
        }
    }
}

internal fun unreadText(inbox: LookInbox?): String = when (inbox?.unread) {
    null -> "Chargement…"
    0 -> "Tout est lu"
    1 -> "1 non lu"
    else -> "${inbox.unread} non lus"
}

/** What the AI understood of a mail, or `null`: never for a mail that looks like a scam. */
internal fun LookMail.understood(): String? = if (isSuspicious) null else MailInsight.sentence(key)

/** The answers the AI imagined for a mail, if any. */
internal fun LookMail.replies(): List<ReplyIdea> = if (isSuspicious) emptyList() else MailInsight.get(key)?.replies.orEmpty()

/** « À faire » by mail: the bills, appointments and answers not done yet. */
@Composable
internal fun rememberFacts(): Map<String, List<TodoFact>> {
    val items = MailTodo.state.items
    return remember(items) { items.groupBy({ it.mail.messageReference.toIdentityString() }, { it.fact }) }
}

/**
 * The mails that matter most, the most urgent first: someone waits for an answer or a date is near, then the other
 * things to do, then the latest mails.
 */
internal fun LookInbox.important(kept: Set<String>, facts: Map<String, List<TodoFact>>, limit: Int): List<LookMail> {
    val now = System.currentTimeMillis()
    fun rank(mail: LookMail): Int {
        val known = facts[mail.key].orEmpty()
        val days = known.mapNotNull { it.due }.minOfOrNull { daysFrom(now, it) }
        return when {
            days != null && days <= SOON_DAYS -> 0
            mail.sort.category == MailCategory.PEOPLE && (mail.isUnread || known.any { it.kind == TodoKind.REPLY }) -> 0
            days != null && days <= NEAR_DAYS -> 1
            else -> 2
        }
    }
    val waiting = (todo(kept) + mails.filter { it.key in facts }).distinctBy { it.key }
        .sortedWith(compareBy<LookMail> { rank(it) }.thenByDescending { it.item.messageDate })
    val known = waiting.mapTo(HashSet()) { it.key }
    val others = mails.filter { it.key !in known }.sortedByDescending { it.isUnread }
    return (waiting + others).take(limit)
}

/** Whole days between two moments: 0 the same day, 1 the day after, even when the clocks change. */
internal fun daysFrom(now: Long, at: Long): Int =
    Math.floorDiv(TodoRules.startOfDay(at) - TodoRules.startOfDay(now) + TodoRules.DAY_MS / 2, TodoRules.DAY_MS).toInt()

/** « Demain », « Vendredi », « 5 janvier ». */
internal fun dayWord(now: Long, at: Long): String = when (daysFrom(now, at)) {
    0 -> "Aujourd'hui"
    1 -> "Demain"
    in 2 until WEEK_DAYS -> format("EEEE", at).replaceFirstChar { it.uppercase() }
    else -> format("d MMMM", at).replace(Regex("^1 "), "1er ")
}

/** « 12 h 30 », « 9 h ». */
internal fun hourWord(at: Long): String = format("H 'h' mm", at).removeSuffix(" 00")

private fun format(pattern: String, at: Long) = SimpleDateFormat(pattern, Locale.FRENCH).format(Date(at))

/** The day a parcel arrives, read in the subject and the first words of its mail. */
internal fun LookMail.parcelDay(now: Long): Long? {
    if (sort.category != MailCategory.PARCELS || isSuspicious) return null
    return item.parcelDay(subject, now)
}

internal fun MessageListItem.parcelDay(subject: String, now: Long): Long? {
    val text = TodoRules.plain("$subject. $previewText")
    return TodoRules.dates(text, messageDate).firstOrNull { it.at >= TodoRules.startOfDay(now) }?.at
}

/** Search and menu, at the top right of the home screens. */
@Composable
internal fun HomeButtons(color: Color, actions: LookActions) {
    Row {
        LookIconButton(LookIcons.Search, "Chercher", color, onClick = actions::search)
        LookIconButton(LookIcons.Menu, "Ouvrir le menu", color, 28.dp, actions::menu)
    }
}

/** A round button. A long label is cut, and wraps rather than leave the screen. */
@Composable
internal fun LookPill(label: String, pair: LookPair, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(if (LookStore.look == Look.ORIGAMI) SlantShape(startsStraight = true) else CircleShape)
            .background(pair.background)
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        LookText(label.cut(PILL_LABEL), pair.content, weight = FontWeight.SemiBold, maxLines = 2, lineHeight = 1.2f)
    }
}

/** The way to the whole list, so that nobody fears to miss a mail. */
@Composable
internal fun WholeList(inbox: LookInbox?, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { LookNav.page = LookPage.Mails() }
            .heightIn(min = 60.dp)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookText("Voir tous mes mails", color, Modifier.weight(1f), 17, FontWeight.Bold, maxLines = 1)
        LookText("${inbox?.mails?.size ?: 0}", color, size = 17, weight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        LookIcon(LookIcons.Next, color, 20.dp)
    }
}
