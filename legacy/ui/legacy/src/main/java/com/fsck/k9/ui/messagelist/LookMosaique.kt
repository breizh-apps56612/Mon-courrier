package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookPage
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookText

// La grande tuile, puis cinq petites : la sixième place est pour « Voir tous mes mails ».
private const val TILES = 6
private const val LONG_TITLE = 60
private const val LONG_WORD = 9
private const val IDEAS = 2
private const val COUNT_SIZE = 56
private val tile = RoundedCornerShape(24.dp)
private val gap = 10.dp

/** La mosaïque: a tile says the essential of a mail. A touch turns it over: it then shows what can be done. */
@Composable
internal fun MosaiqueHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val facts = rememberFacts()
    val kept = LookKept.keys
    val mails = remember(inbox, facts, kept) { inbox?.important(kept, facts, TILES).orEmpty() }
    var turned by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(gap),
    ) {
        Row(Modifier.padding(start = 6.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val title = when {
                inbox == null -> "Chargement…"
                mails.isEmpty() -> "Rien à savoir"
                mails.size == 1 -> "1 chose à savoir"
                else -> "${mails.size} choses à savoir"
            }
            LookText(title, colors.ink, Modifier.weight(1f), 25, FontWeight.Bold, 1.15f, 2)
            HomeButtons(colors.ink, actions)
        }
        mails.firstOrNull()?.let { WideTile(it, colors, actions) }
        val small = mails.drop(1)
        (small + listOf(null)).chunked(2).forEach { pair ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                pair.forEach { mail ->
                    val place = Modifier.weight(1f).fillMaxHeight()
                    if (mail == null) {
                        AllTile(inbox, colors, place)
                    } else {
                        MailTile(mail, facts[mail.key].orEmpty(), mail.key == turned, colors, actions, place) {
                            turned = if (turned == mail.key) null else mail.key
                        }
                    }
                }
            }
        }
        LookUnsubscribeCard(colors, actions)
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun WideTile(mail: LookMail, colors: LookColors, actions: LookActions) {
    val pair = colors.scene.first()
    Column(
        Modifier
            .fillMaxWidth()
            .clip(tile)
            .background(pair.background)
            .combinedClickable(onLongClick = { actions.more(mail) }) {
                LookKept.add(mail.key)
                actions.open(mail)
            }
            .padding(16.dp),
    ) {
        val time = remember(mail) { lookTime(mail.item.messageDate) }
        LookText("${mail.who}, ${time.replaceFirstChar { it.lowercase() }}", pair.content, size = 15, weight = FontWeight.Medium, maxLines = 1)
        val sentence = mail.understood() ?: mail.shownSubject
        LookText(
            sentence,
            pair.content,
            Modifier.padding(top = 4.dp, bottom = 14.dp),
            if (sentence.length > LONG_TITLE) 21 else 26,
            FontWeight.Bold,
            1.2f,
            5,
        )
        val main = LookPair(pair.content, pair.background)
        val second = colors.scene.last()
        val ideas = mail.replies().take(IDEAS)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ideas.forEachIndexed { index, idea ->
                LookPill(idea.label, if (index == 0) main else second) { actions.reply(mail, idea.idea) }
            }
            if (ideas.isEmpty()) {
                LookPill("Répondre", main) { actions.reply(mail) }
                LookPill("Archiver", second) { actions.archive(mail) }
            }
        }
    }
}

/** The big word of a tile and the line under it, when the mail holds an amount or a date. */
private fun headline(mail: LookMail, facts: List<TodoFact>): Pair<String, String>? {
    val now = System.currentTimeMillis()
    val bill = facts.firstOrNull { it.kind == TodoKind.PAY && it.amount.isNotBlank() }
    val meeting = facts.firstOrNull { it.kind == TodoKind.MEETING && it.due != null }
    val parcel = mail.parcelDay(now)
    return when {
        bill != null -> bill.amount to (bill.due?.let { "à payer, ${dayWord(now, it).replaceFirstChar { c -> c.lowercase() }}" } ?: "à payer")
        meeting?.due != null -> dayWord(now, meeting.due) to if (meeting.hasTime) "rendez-vous, ${hourWord(meeting.due)}" else "rendez-vous"
        parcel != null -> dayWord(now, parcel) to "arrivée de ton colis"
        else -> null
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList")
private fun MailTile(
    mail: LookMail,
    facts: List<TodoFact>,
    isTurned: Boolean,
    colors: LookColors,
    actions: LookActions,
    modifier: Modifier,
    onTurn: () -> Unit,
) {
    val pair = colors.category(mail.sort.category.name)
    Column(
        modifier
            .clip(tile)
            .background(pair.background)
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = onTurn)
            .heightIn(min = 200.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        LookText(mail.who, pair.content, size = 15, weight = FontWeight.Medium, lineHeight = 1.25f, maxLines = 1)
        if (isTurned) {
            Column(Modifier.padding(top = 8.dp)) {
                TileAction("Ouvrir", pair) { actions.open(mail) }
                if (mail.sort.category == MailCategory.PEOPLE) {
                    TileAction("Répondre", pair) { actions.reply(mail) }
                } else {
                    TileAction("Plus tard", pair) { actions.later(mail) }
                }
                TileAction("Archiver", pair) { actions.archive(mail) }
            }
            return@Column
        }
        val headline = remember(mail, facts) { if (mail.isSuspicious) null else headline(mail, facts) }
        if (headline != null) {
            val (word, detail) = headline
            LookText(word, pair.content, size = if (word.length > LONG_WORD) 23 else 29, weight = FontWeight.Bold, lineHeight = 1.15f, maxLines = 2)
            LookText(detail, pair.content, size = 15, weight = FontWeight.Medium, lineHeight = 1.25f, maxLines = 2)
        } else {
            val sentence = mail.understood() ?: mail.shownSubject
            LookText(
                sentence,
                pair.content,
                Modifier.padding(vertical = 8.dp),
                if (sentence.length > LONG_TITLE) 16 else 18,
                FontWeight.Bold,
                1.25f,
                6,
            )
            LookText(remember(mail) { lookTime(mail.item.messageDate) }, pair.content, size = 15, weight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
private fun TileAction(label: String, pair: LookPair, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(pair.content))
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
            LookText(label, pair.content, weight = FontWeight.SemiBold, maxLines = 1)
        }
    }
}

@Composable
private fun AllTile(inbox: LookInbox?, colors: LookColors, modifier: Modifier) {
    Column(
        modifier
            .clip(tile)
            .background(colors.card)
            .clickable { LookNav.page = LookPage.Mails() }
            .heightIn(min = 200.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        LookText(unreadText(inbox), colors.soft, size = 15, weight = FontWeight.Medium, maxLines = 1)
        LookText("${inbox?.mails?.size ?: 0}", colors.ink, size = COUNT_SIZE, weight = FontWeight.Bold, lineHeight = 1.1f, maxLines = 1)
        LookText("Voir tous mes mails", colors.ink, weight = FontWeight.SemiBold, lineHeight = 1.25f, maxLines = 2)
    }
}

/** The bottom of the home screen: a question for the assistant, and the button to write. */
@Composable
internal fun MosaiqueBar(colors: LookColors, actions: LookActions) {
    Row(
        Modifier.fillMaxWidth().background(colors.bg).padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier
                .weight(1f)
                .clip(tile)
                .background(colors.card)
                .clickable(onClick = actions::assistant)
                .heightIn(min = 60.dp)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LookIcon(LookIcons.Spark, colors.ink, 22.dp, "Assistant")
            Spacer(Modifier.width(12.dp))
            LookText("Demande ce que tu veux", colors.soft, weight = FontWeight.Medium, maxLines = 1)
        }
        Box(
            Modifier.size(60.dp).clip(tile).background(colors.accent).clickable(onClick = actions::write),
            contentAlignment = Alignment.Center,
        ) {
            LookIcon(LookIcons.Pen, colors.onAccent, 24.dp, "Écrire")
        }
    }
}
