package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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

private const val LATEST = 12
private const val TIGHT = 0.95f
private const val TITLE = 1.05f
internal val casiersRule = 4.dp

internal fun casiersBars(page: LookPage, colors: LookColors): LookBars = when (page) {
    is LookPage.Mails -> LookBars(colors.header(page).background, colors.bg)
    else -> LookBars(colors.bg, colors.fill)
}

private fun LookColors.header(page: LookPage.Mails): LookPair =
    if (page.category == null) LookPair(night, onNight) else category(page.category)

/** The look « Casiers »: a coloured block for each category, with the number of mails not read yet. */
@Composable
internal fun CasiersScreen(inbox: LookInbox?, page: LookPage, colors: LookColors, actions: LookActions) {
    if (page is LookPage.Mails) {
        CasierMails(inbox, page, colors, actions)
    } else {
        CasiersHome(inbox, colors, actions)
    }
}

@Composable
private fun CasiersHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val date = remember(inbox) {
        SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).format(Date()).replaceFirstChar { it.uppercase() }
    }
    Column(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = actions.isRefreshing,
            onRefresh = actions::refresh,
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(Modifier.fillMaxSize()) {
                item(key = "titre") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 16.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(Modifier.weight(1f)) {
                            LookText(date, colors.soft, size = 15)
                            LookText(
                                text = if (inbox == null) "Chargement…" else "${inbox.unread} non lus",
                                color = colors.ink,
                                size = 38,
                                weight = FontWeight.ExtraBold,
                                lineHeight = TITLE,
                            )
                        }
                        LookIconButton(LookIcons.Search, "Chercher", colors.ink, onClick = actions::search)
                        LookIconButton(LookIcons.Menu, "Ouvrir le menu", colors.ink, 28.dp, actions::menu)
                    }
                }
                item(key = "casiers") { Casiers(inbox, colors) }
                item(key = "desabonnements") {
                    LookUnsubscribeCard(colors, actions, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp))
                }
                item(key = "dernier") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { LookNav.page = LookPage.Mails() }
                            .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LookText("Dernier courrier", colors.ink, Modifier.weight(1f), 20, FontWeight.Bold)
                        LookIcon(LookIcons.Next, colors.ink, 22.dp, "Tout le courrier")
                    }
                }
                items(inbox?.mails.orEmpty().take(LATEST), key = { it.key }) { mail ->
                    LatestRow(mail, colors, actions)
                }
                item(key = "fin") { Spacer(Modifier.height(20.dp)) }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().background(colors.rule).padding(top = casiersRule),
            horizontalArrangement = Arrangement.spacedBy(casiersRule),
        ) {
            BarButton("Assistant", LookIcons.Spark, colors, Modifier.weight(1f), actions::assistant)
            BarButton("Écrire", LookIcons.Pen, colors, Modifier.weight(1f), actions::write)
        }
    }
}

@Composable
internal fun BarButton(
    label: String,
    icon: ImageVector,
    colors: LookColors,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier.background(colors.fill).clickable(onClick = onClick).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        LookIcon(icon, colors.ink, 22.dp)
        Spacer(Modifier.width(10.dp))
        LookText(label, colors.ink, weight = FontWeight.Bold)
    }
}

@Composable
private fun Casiers(inbox: LookInbox?, colors: LookColors) {
    Column(
        modifier = Modifier.fillMaxWidth().background(colors.rule).padding(vertical = casiersRule),
        verticalArrangement = Arrangement.spacedBy(casiersRule),
    ) {
        LatestCasier(inbox, colors)
        BigCasier(MailCategory.PEOPLE, inbox, colors)
        LookInbox.categories.drop(1).chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(casiersRule),
            ) {
                pair.forEach { SmallCasier(it, inbox, colors, Modifier.weight(1f)) }
            }
        }
    }
}

private fun openCasier(category: MailCategory) {
    LookNav.page = LookPage.Mails(category.name)
}

/** « Derniers reçus »: all the mails of the inbox, whatever their category, the newest first. */
@Composable
private fun LatestCasier(inbox: LookInbox?, colors: LookColors) {
    val latest = inbox?.mails?.firstOrNull()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.night)
            .clickable { LookNav.page = LookPage.Mails() }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            LookText("Derniers reçus", colors.onNight, size = 22, weight = FontWeight.Bold)
            LookText(
                text = latest?.let { "${it.who}, ${it.shownSubject}" } ?: "Aucun mail",
                color = colors.onNight,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(16.dp))
        LookIcon(LookIcons.Next, colors.onNight, 28.dp)
    }
}

@Composable
private fun BigCasier(category: MailCategory, inbox: LookInbox?, colors: LookColors) {
    val pair = colors.category(category.name)
    val latest = inbox?.of(category)?.firstOrNull()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(pair.background)
            .clickable { openCasier(category) }
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            LookText(category.label, pair.content, size = 22, weight = FontWeight.Bold)
            Column {
                LookText(latest?.who ?: "Aucun mail", pair.content, weight = FontWeight.Bold, maxLines = 1)
                LookText(latest?.shownSubject.orEmpty(), pair.content, maxLines = 1)
            }
        }
        Spacer(Modifier.width(16.dp))
        Count(inbox?.unreadOf(category), pair.content, 88)
    }
}

@Composable
private fun SmallCasier(category: MailCategory, inbox: LookInbox?, colors: LookColors, modifier: Modifier) {
    val pair = colors.category(category.name)
    val latest = inbox?.of(category)?.firstOrNull()
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(pair.background)
            .clickable { openCasier(category) }
            .heightIn(min = 140.dp)
            .padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        LookText(category.label, pair.content, size = 18, weight = FontWeight.Bold, lineHeight = 1.15f)
        Row(verticalAlignment = Alignment.Bottom) {
            LookText(
                text = latest?.who ?: "Aucun mail",
                color = pair.content,
                modifier = Modifier.weight(1f).padding(end = 8.dp, bottom = 4.dp),
                size = 14,
                lineHeight = 1.2f,
                maxLines = 2,
            )
            Count(inbox?.unreadOf(category), pair.content, 52)
        }
    }
}

@Composable
private fun Count(count: Int?, color: Color, size: Int) {
    LookText(
        text = count?.toString() ?: "–",
        color = color,
        modifier = Modifier.semantics { contentDescription = "${count ?: 0} non lus" },
        size = size,
        weight = FontWeight.ExtraBold,
        lineHeight = TIGHT,
        maxLines = 1,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LatestRow(mail: LookMail, colors: LookColors, actions: LookActions) {
    val pair = colors.category(mail.sort.category.name)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) }),
    ) {
        Box(
            modifier = Modifier.width(68.dp).fillMaxHeight().background(pair.background),
            contentAlignment = Alignment.Center,
        ) {
            LookText(
                text = remember(mail) { lookTime(mail.item.messageDate) },
                color = pair.content,
                size = 15,
                weight = FontWeight.SemiBold,
                align = TextAlign.Center,
                lineHeight = 1.1f,
            )
        }
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 20.dp)) {
            LookText(
                text = mail.who,
                color = colors.ink,
                modifier = Modifier.padding(top = 12.dp),
                weight = if (mail.isUnread) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
            )
            LookText(mail.shownSubject, colors.soft, Modifier.padding(bottom = 12.dp), maxLines = 1)
            Hair(colors)
        }
    }
}

@Composable
private fun Hair(colors: LookColors) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hair))
}

@Composable
internal fun CasierMails(inbox: LookInbox?, page: LookPage.Mails, colors: LookColors, actions: LookActions) {
    val category = MailCategory.entries.firstOrNull { it.name == page.category }
    val pair = if (category == null) LookPair(colors.night, colors.onNight) else colors.category(category.name)
    val mails = remember(inbox, page) { inbox?.filtered(category, page.sub, page.detail).orEmpty() }
    val subs = remember(inbox, category) { if (category == null) emptyList() else inbox?.subs(category).orEmpty() }
    val details = remember(inbox, category, page.sub) {
        val sub = page.sub
        if (category == null || sub == null) emptyList() else inbox?.details(category, sub).orEmpty()
    }
    val listState = rememberLazyListState()
    LaunchedEffect(page) { listState.scrollToItem(0) }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().background(pair.background)) {
            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 8.dp)) {
                LookIconButton(LookIcons.Back, "Retour", pair.content) { LookNav.page = LookPage.Home }
                Spacer(Modifier.weight(1f))
                LookIconButton(LookIcons.Rows, "Choisir plusieurs mails", pair.content) {
                    LookNav.page = LookPage.FullList
                }
                LookIconButton(LookIcons.Menu, "Ouvrir le menu", pair.content, 28.dp, actions::menu)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                LookText(
                    text = category?.label ?: "Tout le courrier",
                    color = pair.content,
                    modifier = Modifier.weight(1f),
                    size = 34,
                    weight = FontWeight.ExtraBold,
                    lineHeight = TITLE,
                )
                Spacer(Modifier.width(12.dp))
                Count(if (category == null) inbox?.unread else inbox?.unreadOf(category), pair.content, 64)
            }
            if (category == null) {
                Tabs(LookInbox.categories.map { it.label }, null, pair, colors) { label ->
                    MailCategory.entries.firstOrNull { it.label == label }?.let(::openCasier)
                }
            } else if (subs.size > 1) {
                Tabs(subs, page.sub, pair, colors) { sub ->
                    LookNav.page = page.copy(sub = sub, detail = null)
                }
            }
        }
        if (details.size > 1) {
            DetailTabs(details, page.detail, colors) { LookNav.page = page.copy(detail = it) }
        }
        PullToRefreshBox(
            isRefreshing = actions.isRefreshing,
            onRefresh = actions::refresh,
            modifier = Modifier.weight(1f),
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = listState) {
                items(mails, key = { it.key }) { CasierRow(it, colors, actions) }
                if (mails.isEmpty()) {
                    item(key = "vide") {
                        LookText(
                            text = if (inbox == null) "Chargement de tes mails…" else if (LookStore.look == Look.CASIERS) "Ce casier est vide." else "Rien ici pour le moment.",
                            color = colors.soft,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp),
                        )
                    }
                }
            }
        }
    }
}

/** The sub-filters, drawn as folder tabs: the picked one is part of the sheet below. */
@Composable
private fun Tabs(
    labels: List<String>,
    selected: String?,
    pair: LookPair,
    colors: LookColors,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        (listOf<String?>(null) + labels).forEach { label ->
            val isSelected = label == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                    .background(if (isSelected) colors.bg else Color.Transparent)
                    .clickable { onSelect(label) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                LookText(
                    text = label ?: "Tout",
                    color = if (isSelected) colors.ink else pair.content,
                    weight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DetailTabs(labels: List<String>, selected: String?, colors: LookColors, onSelect: (String?) -> Unit) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            (listOf<String?>(null) + labels).forEach { label ->
                val isSelected = label == selected
                Column(Modifier.width(IntrinsicSize.Max).clickable { onSelect(label) }) {
                    LookText(
                        text = label ?: "Tout",
                        color = colors.ink,
                        modifier = Modifier.padding(top = 14.dp, bottom = 9.dp),
                        weight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                    )
                    Box(
                        Modifier.fillMaxWidth().height(4.dp)
                            .background(if (isSelected) colors.ink else Color.Transparent),
                    )
                }
            }
        }
        Hair(colors)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CasierRow(mail: LookMail, colors: LookColors, actions: LookActions) {
    val weight = if (mail.isUnread) FontWeight.Bold else FontWeight.Normal
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) }),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LookText(mail.who, colors.ink, Modifier.weight(1f), 18, weight, maxLines = 1)
                if (mail.item.hasAttachments) LookIcon(LookIcons.Clip, colors.soft, 16.dp, "Pièce jointe")
                Spacer(Modifier.width(8.dp))
                LookText(remember(mail) { lookTime(mail.item.messageDate) }, colors.soft, size = 14)
            }
            LookText(mail.shownSubject, colors.ink, weight = weight, maxLines = 2)
            val understood = if (mail.isSuspicious) null else MailInsight.sentence(mail.key)?.let { "✦ $it" }
            val line = understood ?: mail.item.previewText
            if (line.isNotBlank()) {
                LookText(line, colors.soft, maxLines = if (understood == null) 1 else 2)
            }
        }
        Hair(colors)
    }
}
