package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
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
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/*
 * The looks added in December 2026: Le journal, Arrivées, Le fil du jour, Bulles and Timbres. Each one has its own home
 * screen (a file each) and its own menu (LookMoreMenu.kt). The lists of a category, the reading and the writing screens
 * are the ones of Casiers (square looks) or Un par un (round looks), in the colours and the font of the look.
 */

/** The colours behind the clock and the buttons of the phone, for every look. */
internal fun homeBars(page: LookPage, colors: LookColors): LookBars = when {
    !LookStore.look.isSquare -> LookBars(colors.bg, colors.night)
    LookStore.look == Look.ARRIVEES && page == LookPage.Home -> LookBars(colors.night, colors.fill)
    else -> casiersBars(page, colors)
}

@Composable
internal fun MoreLooksScreen(inbox: LookInbox?, page: LookPage, colors: LookColors, actions: LookActions) {
    val look = LookStore.look
    val list = page as? LookPage.Mails
    if (look.isSquare && list != null) {
        CasierMails(inbox, list, colors, actions)
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when {
                list != null -> BoxMails(inbox, list, colors, actions)
                else -> PullToRefreshBox(
                    isRefreshing = actions.isRefreshing,
                    onRefresh = actions::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (look) {
                        Look.JOURNAL -> JournalHome(inbox, colors, actions)
                        Look.ARRIVEES -> ArriveesHome(inbox, colors, actions)
                        Look.FIL -> FilHome(inbox, colors, actions)
                        Look.BULLES -> BullesHome(inbox, colors, actions)
                        else -> TimbresHome(inbox, colors, actions)
                    }
                }
            }
        }
        when {
            look.isSquare -> SquareBar(colors, actions)
            look == Look.FIL -> BottomNav(page, colors, actions, "Ma journée", LookIcons.Clock)
            else -> BottomNav(page, colors, actions, "Mes gens", lookIcon("group") ?: LookIcons.Check)
        }
    }
}

@Composable
private fun SquareBar(colors: LookColors, actions: LookActions) {
    Row(
        modifier = Modifier.fillMaxWidth().background(colors.hair).padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BarButton("Assistant", LookIcons.Spark, colors, Modifier.weight(1f), actions::assistant)
        BarButton("Écrire", LookIcons.Pen, colors, Modifier.weight(1f), actions::write)
    }
}

/** « Mardi 29 décembre » */
@Composable
internal fun rememberToday(key: Any?, pattern: String = "EEEE d MMMM"): String = remember(key) {
    SimpleDateFormat(pattern, Locale.FRENCH).format(Date()).replaceFirstChar { it.uppercase() }
}

internal fun unreadText(inbox: LookInbox?): String = when (inbox?.unread) {
    null -> "Chargement…"
    0 -> "Tout est lu"
    1 -> "1 non lu"
    else -> "${inbox.unread} non lus"
}

/** What the AI understood of a mail, or `null`: never for a mail that looks like a scam. */
internal fun LookMail.understood(): String? = if (isSuspicious) null else MailInsight.sentence(key)

internal fun openCategory(category: MailCategory?) {
    LookNav.page = LookPage.Mails(category?.name)
}

internal val MailCategory.shortName: String
    get() = when (this) {
        MailCategory.BANK -> "Banque"
        MailCategory.SERVICES -> "Services"
        MailCategory.SOCIAL -> "Réseaux"
        else -> label
    }

internal fun MailCategory.icon(): ImageVector = lookIcon(
    when (this) {
        MailCategory.PEOPLE -> "person"
        MailCategory.BANK -> "bank"
        MailCategory.PARCELS -> "box"
        MailCategory.SERVICES -> "key"
        MailCategory.SOCIAL -> "forum"
        MailCategory.PROMO -> "tag"
    },
) ?: LookIcons.Inbox

/** Search and menu, at the top right of the home screens. */
@Composable
internal fun HomeButtons(color: Color, actions: LookActions) {
    Row {
        LookIconButton(LookIcons.Search, "Chercher", color, onClick = actions::search)
        LookIconButton(LookIcons.Menu, "Ouvrir le menu", color, 28.dp, actions::menu)
    }
}

/** A row of buttons, one for each category that holds mails, with the number of mails not read yet. */
@Composable
internal fun CategoryChips(inbox: LookInbox?, colors: LookColors, modifier: Modifier = Modifier) {
    val shape = if (LookStore.look.isSquare) RectangleShape else RoundedCornerShape(16.dp)
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LookInbox.categories.forEach { category ->
            val pair = colors.category(category.name)
            val unread = inbox?.unreadOf(category) ?: 0
            Row(
                modifier = Modifier
                    .clip(shape)
                    .background(pair.background)
                    .clickable { openCategory(category) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(category.icon(), pair.content, 20.dp)
                Spacer(Modifier.width(8.dp))
                LookText(category.shortName, pair.content, weight = FontWeight.SemiBold, maxLines = 1)
                if (unread > 0) {
                    Spacer(Modifier.width(8.dp))
                    LookText(unread.toString(), pair.content, weight = FontWeight.ExtraBold, maxLines = 1)
                }
            }
        }
    }
}

/** The way to the whole list, so that nobody fears to miss a mail. */
@Composable
internal fun WholeList(inbox: LookInbox?, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { openCategory(null) }
            .heightIn(min = 60.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookText("Voir tous mes mails", color, Modifier.weight(1f), 18, FontWeight.Bold, maxLines = 1)
        LookText("${inbox?.mails?.size ?: 0}", color, size = 18, weight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        LookIcon(LookIcons.Next, color, 22.dp)
    }
}
