package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import net.thunderbird.feature.navigation.drawer.api.look.lookCorners

private const val TITLE = 1.1f
private const val SENTENCE = 30
private const val NAMES = 3
private val cardRadius = 28.dp
private val buttonRadius = 18.dp

/** The look « Un par un »: the mails to deal with, one card at a time. */
@Composable
internal fun UnParUnScreen(inbox: LookInbox?, page: LookPage, colors: LookColors, actions: LookActions) {
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (page is LookPage.Mails) {
                BoxMails(inbox, page, colors, actions)
            } else {
                Pile(inbox, colors, actions)
            }
        }
        BottomNav(page, colors, actions)
    }
}

@Composable
private fun Pile(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val kept = LookKept.keys
    val todo = remember(inbox, kept) { inbox?.todo(kept).orEmpty() }
    PullToRefreshBox(
        isRefreshing = actions.isRefreshing,
        onRefresh = actions::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp),
        ) {
            val first = todo.firstOrNull()
            when {
                inbox == null -> Title("Chargement…", colors)
                first == null -> {
                    Title("Tout est traité.", colors)
                    LookText("Le reste est rangé ci-dessous, sans urgence.", colors.soft, size = 18)
                    Spacer(Modifier.height(16.dp))
                    AllMails(inbox, colors)
                }
                else -> {
                    Title(
                        if (todo.size == 1) "1 mail t'attend" else "${todo.size} mails t'attendent",
                        colors,
                    )
                    Spacer(Modifier.height(8.dp))
                    AllMails(inbox, colors)
                    Spacer(Modifier.height(14.dp))
                    Stack(first, todo.size, colors, actions)
                }
            }
            LookUnsubscribeCard(colors, actions, Modifier.padding(top = 20.dp))
            if (inbox != null) {
                LookText(
                    "Déjà rangé",
                    colors.ink,
                    Modifier.padding(top = 24.dp, bottom = 4.dp),
                    20,
                    FontWeight.Bold,
                )
                LookInbox.categories.forEach { CategoryRow(it, inbox, colors) }
            }
        }
    }
}

/** The way to the whole list, so that nobody fears to miss a mail. */
@Composable
private fun AllMails(inbox: LookInbox, colors: LookColors) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lookCorners(buttonRadius))
            .background(colors.night)
            .clickable { LookNav.page = LookPage.Mails() }
            .heightIn(min = 60.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookIcon(LookIcons.Rows, colors.onNight, 24.dp)
        Spacer(Modifier.width(14.dp))
        LookText("Voir tous mes mails", colors.onNight, Modifier.weight(1f), 18, FontWeight.Bold, maxLines = 1)
        LookText("${inbox.mails.size}", colors.onNight, size = 18, weight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        LookIcon(LookIcons.Next, colors.onNight, 22.dp)
    }
}

@Composable
private fun Title(text: String, colors: LookColors) {
    LookText(text, colors.ink, Modifier.padding(bottom = 8.dp), 34, FontWeight.Bold, TITLE)
}

/** The card on top of the pile, with the edge of the next ones showing below it. */
@Composable
private fun Stack(mail: LookMail, count: Int, colors: LookColors, actions: LookActions) {
    Box(Modifier.fillMaxWidth()) {
        if (count > 2) Edge(colors.back2, 28.dp, 0.dp, Modifier.align(Alignment.BottomCenter))
        if (count > 1) Edge(colors.back1, 14.dp, 10.dp, Modifier.align(Alignment.BottomCenter))
        Card(mail, colors, actions, Modifier.padding(bottom = 20.dp))
    }
}

@Composable
private fun Edge(color: Color, side: Dp, bottom: Dp, modifier: Modifier) {
    Box(
        modifier
            .padding(start = side, end = side, bottom = bottom)
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
            .background(color),
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Card(mail: LookMail, colors: LookColors, actions: LookActions, modifier: Modifier) {
    val shape = RoundedCornerShape(cardRadius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .combinedClickable(
                onLongClick = { actions.more(mail) },
                onClick = {
                    LookKept.add(mail.key)
                    actions.open(mail)
                },
            )
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Column(Modifier.heightIn(min = 220.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(CircleShape).background(colors.accent).padding(horizontal = 13.dp, vertical = 5.dp),
                ) {
                    LookText(mail.reason(), colors.onAccent, size = 14, weight = FontWeight.Bold, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                if (mail.item.hasAttachments) LookIcon(LookIcons.Clip, colors.soft, 20.dp, "Pièce jointe")
            }
            LookText(
                text = "${mail.who}, ${lookTime(mail.item.messageDate).replaceFirstChar { it.lowercase() }}",
                color = colors.ink,
                size = 17,
                weight = FontWeight.SemiBold,
                maxLines = 2,
            )
            LookText(mail.subject, colors.ink, size = SENTENCE, weight = FontWeight.Bold, lineHeight = TITLE, maxLines = 4)
            // Ce que l'IA a compris du mail, sinon ses premiers mots.
            val understood = if (mail.isSuspicious) null else MailInsight.sentence(mail.key)
            if (understood != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LookIcon(LookIcons.Spark, colors.ink, 20.dp, "L'IA a compris")
                    LookText(understood, colors.ink, size = 18, lineHeight = 1.4f, maxLines = 5)
                }
            } else if (mail.item.previewText.isNotBlank()) {
                LookText(mail.item.previewText, colors.soft, size = 18, lineHeight = 1.45f, maxLines = 3)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(lookCorners(buttonRadius))
                .background(colors.primary)
                .clickable { actions.reply(mail) }
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            LookIcon(LookIcons.Reply, colors.onPrimary, 22.dp)
            Spacer(Modifier.width(10.dp))
            LookText("Répondre", colors.onPrimary, size = 17, weight = FontWeight.Bold)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CardAction("Archiver", LookIcons.Archive, colors, Modifier.weight(1f)) { actions.archive(mail) }
            CardAction("Plus tard", LookIcons.Clock, colors, Modifier.weight(1f)) { actions.later(mail) }
            CardAction("Jeter", LookIcons.Trash, colors, Modifier.weight(1f)) { actions.trash(mail) }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(lookCorners(buttonRadius))
                .clickable { actions.markRead(mail) }
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            LookText("C'est vu, au suivant", colors.soft, weight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            LookIcon(LookIcons.Next, colors.soft, 18.dp)
        }
    }
}

@Composable
private fun CardAction(
    label: String,
    icon: ImageVector,
    colors: LookColors,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(lookCorners(buttonRadius))
            .background(colors.bg)
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LookIcon(icon, colors.ink, 22.dp)
        Spacer(Modifier.height(3.dp))
        LookText(label, colors.ink, size = 14, weight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun CategoryRow(category: MailCategory, inbox: LookInbox, colors: LookColors) {
    val mails = inbox.of(category)
    val names = remember(mails) { mails.map { it.who }.distinct().take(NAMES).joinToString(", ") }
    Column(Modifier.fillMaxWidth().clickable { LookNav.page = LookPage.Mails(category.name) }) {
        Row(Modifier.heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                LookText(category.label, colors.ink, size = 17, weight = FontWeight.SemiBold)
                LookText(names.ifBlank { "Aucun mail" }, colors.soft, size = 14, maxLines = 1)
            }
            LookText(
                text = mails.size.toString(),
                color = colors.ink,
                modifier = Modifier.padding(start = 14.dp).semantics { contentDescription = "${mails.size} mails" },
                size = 20,
                weight = FontWeight.Bold,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hair))
    }
}

/** The word of the sentence being changed. */
private enum class Pick { CATEGORY, SUB, DETAIL }

/** The inbox, filtered with a sentence: « Montre-moi Banque et factures, rayon Factures, puis tout ». */
@Composable
internal fun BoxMails(inbox: LookInbox?, page: LookPage.Mails, colors: LookColors, actions: LookActions) {
    val category = MailCategory.entries.firstOrNull { it.name == page.category }
    val mails = remember(inbox, page) { inbox?.filtered(category, page.sub, page.detail).orEmpty() }
    val subs = remember(inbox, category) { if (category == null) emptyList() else inbox?.subs(category).orEmpty() }
    val details = remember(inbox, category, page.sub) {
        val sub = page.sub
        if (category == null || sub == null) emptyList() else inbox?.details(category, sub).orEmpty()
    }
    var pick by remember { mutableStateOf<Pick?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(page) { listState.scrollToItem(0) }
    fun toggle(value: Pick) {
        pick = if (pick == value) null else value
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 20.dp, bottom = 14.dp)) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Word("Montre-moi", colors)
                PickWord(category?.label ?: "tout", colors) { toggle(Pick.CATEGORY) }
                if (subs.size > 1) {
                    Word("rayon", colors)
                    PickWord(page.sub ?: "tout", colors) { toggle(Pick.SUB) }
                }
                if (details.size > 1) {
                    Word("puis", colors)
                    PickWord(page.detail ?: "tout", colors) { toggle(Pick.DETAIL) }
                }
            }
            LookIconButton(LookIcons.Rows, "Choisir plusieurs mails", colors.ink) { LookNav.page = LookPage.FullList }
        }
        when (pick) {
            Pick.CATEGORY -> Choices(LookInbox.categories.map { it.label }, category?.label, colors) { label ->
                LookNav.page = LookPage.Mails(LookInbox.categories.firstOrNull { it.label == label }?.name)
                pick = null
            }
            Pick.SUB -> Choices(subs, page.sub, colors) {
                LookNav.page = page.copy(sub = it, detail = null)
                pick = null
            }
            Pick.DETAIL -> Choices(details, page.detail, colors) {
                LookNav.page = page.copy(detail = it)
                pick = null
            }
            null -> Unit
        }
        PullToRefreshBox(
            isRefreshing = actions.isRefreshing,
            onRefresh = actions::refresh,
            modifier = Modifier
                .weight(1f)
                .clip(
                    if (LookStore.look == Look.ORIGAMI) {
                        lookCorners(cardRadius)
                    } else {
                        RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius)
                    },
                )
                .background(colors.card),
        ) {
            LazyColumn(Modifier.fillMaxSize().padding(top = 8.dp), state = listState) {
                items(mails, key = { it.key }) { BoxRow(it, colors, actions) }
                if (mails.isEmpty()) {
                    item(key = "vide") {
                        LookText(
                            text = if (inbox == null) "Chargement de tes mails…" else "Rien ici pour le moment.",
                            color = colors.soft,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Word(text: String, colors: LookColors) {
    LookText(text, colors.ink, size = SENTENCE, weight = FontWeight.Bold, lineHeight = 1.25f)
}

@Composable
private fun PickWord(text: String, colors: LookColors, onClick: () -> Unit) {
    LookText(
        text = text,
        color = colors.ink,
        modifier = Modifier
            .clickable(onClick = onClick)
            .drawBehind {
                val line = 3.dp.toPx()
                drawRect(colors.accent, Offset(0f, size.height - line), Size(size.width, line))
            },
        size = SENTENCE,
        weight = FontWeight.Bold,
        lineHeight = 1.25f,
    )
}

@Composable
private fun Choices(labels: List<String>, selected: String?, colors: LookColors, onSelect: (String?) -> Unit) {
    Column(
        modifier = Modifier
            .padding(start = 20.dp, end = 20.dp, bottom = 14.dp)
            .fillMaxWidth()
            .heightIn(max = 340.dp)
            .clip(lookCorners(22.dp))
            .background(colors.night)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
    ) {
        (listOf<String?>(null) + labels).forEach { label ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(label) }
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookText(
                    text = label ?: "Tout",
                    color = colors.onNight,
                    modifier = Modifier.weight(1f),
                    size = 18,
                    weight = if (label == selected) FontWeight.Bold else FontWeight.Normal,
                )
                if (label == selected) LookIcon(LookIcons.Check, colors.onNight, 22.dp, "Choisi")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoxRow(mail: LookMail, colors: LookColors, actions: LookActions) {
    val weight = if (mail.isUnread) FontWeight.Bold else FontWeight.Normal
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
            .padding(horizontal = 20.dp),
    ) {
        Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (mail.isUnread) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(colors.accent))
                Spacer(Modifier.width(8.dp))
            }
            LookText(mail.who, colors.ink, Modifier.weight(1f), weight = weight, maxLines = 1)
            if (mail.item.hasAttachments) LookIcon(LookIcons.Clip, colors.soft, 16.dp, "Pièce jointe")
            Spacer(Modifier.width(8.dp))
            LookText(remember(mail) { lookTime(mail.item.messageDate) }, colors.soft, size = 14)
        }
        LookText(mail.shownSubject, colors.ink, Modifier.padding(bottom = 14.dp), 18, weight, 1.3f, 2)
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.hair))
    }
}

@Composable
internal fun BottomNav(
    page: LookPage,
    colors: LookColors,
    actions: LookActions,
    home: String = "À traiter",
    homeIcon: ImageVector = LookIcons.Check,
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(colors.night).padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItem(home, homeIcon, page is LookPage.Home, colors, Modifier.weight(1f)) {
            LookNav.page = LookPage.Home
        }
        NavItem("Boîte", LookIcons.Inbox, page is LookPage.Mails, colors, Modifier.weight(1f)) {
            LookNav.page = LookPage.Mails()
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(width = 56.dp, height = 48.dp)
                    .clip(lookCorners(buttonRadius))
                    .background(colors.accent)
                    .clickable(onClick = actions::write),
                contentAlignment = Alignment.Center,
            ) {
                LookIcon(LookIcons.Pen, colors.onAccent, 24.dp, "Écrire")
            }
        }
        NavItem("Assistant", LookIcons.Spark, false, colors, Modifier.weight(1f), onClick = actions::assistant)
        NavItem("Menu", LookIcons.Menu, false, colors, Modifier.weight(1f), "Ouvrir le menu", actions::menu)
    }
}

@Composable
@Suppress("LongParameterList")
private fun NavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    colors: LookColors,
    modifier: Modifier,
    description: String? = null,
    onClick: () -> Unit,
) {
    // Le rouge de L'origami se lit mal sur la barre foncée : l'onglet choisi y prend le jaune de ses feuilles.
    val isOrigami = LookStore.look == Look.ORIGAMI
    val chosen = if (isOrigami) colors.category(MailCategory.BANK.name).background else colors.accent
    val color = if (selected) chosen else colors.onNight
    Column(
        modifier = modifier
            .clip(lookCorners(buttonRadius))
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LookIcon(icon, color, 22.dp, description)
        Spacer(Modifier.height(3.dp))
        LookText(label, color, size = 13, weight = FontWeight.SemiBold, maxLines = 1)
    }
}
