package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookText

private const val LINES = 40
private const val MINUTE_MS = 60_000L
private const val TIGHT = 1.15f

/** The letter of the line of a category, as on the signs of a station. */
private val MailCategory.line: String
    get() = when (this) {
        MailCategory.PEOPLE -> "P"
        MailCategory.BANK -> "B"
        MailCategory.PARCELS -> "C"
        MailCategory.SERVICES -> "S"
        MailCategory.SOCIAL -> "R"
        MailCategory.PROMO -> "%"
    }

/** The look « Arrivées »: the board of a station, where the mails are the trains and the categories the lines. */
@Composable
internal fun ArriveesHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val mails = remember(inbox) { inbox?.mails.orEmpty().take(LINES) }
    LazyColumn(Modifier.fillMaxSize().background(colors.night)) {
        item(key = "titre") { BoardTitle(inbox, colors, actions) }
        item(key = "lignes") { Lines(inbox, colors) }
        itemsIndexed(mails, key = { _, mail -> mail.key }) { index, mail ->
            val back = if (index % 2 == 0) colors.nightLine else Color.Transparent
            BoardRow(mail, colors, back, actions)
        }
        if (inbox != null && mails.isEmpty()) {
            item(key = "vide") {
                LookText("Aucune arrivée annoncée", colors.onNight, Modifier.padding(20.dp), 24, FontWeight.SemiBold)
            }
        }
        item(key = "desabonnements") { LookUnsubscribeCard(colors, actions, Modifier.padding(20.dp)) }
        item(key = "tout") { WholeList(inbox, colors.onNight, Modifier.padding(bottom = 16.dp)) }
    }
}

@Composable
private fun BoardTitle(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val clock by produceState(clockText()) {
        while (true) {
            delay(MINUTE_MS - System.currentTimeMillis() % MINUTE_MS)
            value = clockText()
        }
    }
    Column(Modifier.padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LookText("Arrivées", colors.onNight, Modifier.weight(1f), 46, FontWeight.Bold, TIGHT, 1)
            HomeButtons(colors.onNight, actions)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(colors.accent).padding(horizontal = 8.dp, vertical = 1.dp)) {
                LookText(clock, colors.onAccent, size = 22, weight = FontWeight.Bold, maxLines = 1)
            }
            Spacer(Modifier.width(12.dp))
            LookText("${rememberToday(inbox)}, ${unreadText(inbox).lowercase()}", colors.onNight, size = 18)
        }
    }
}

private fun clockText(): String = SimpleDateFormat("HH:mm", Locale.FRENCH).format(Date())

@Composable
private fun Lines(inbox: LookInbox?, colors: LookColors) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
    ) {
        LookInbox.categories.forEach { category ->
            Row(
                modifier = Modifier
                    .clickable { openCategory(category) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LineBullet(category, colors, 30.dp, isSpoken = false)
                LookText(category.shortName, colors.onNight, size = 18, weight = FontWeight.SemiBold, maxLines = 1)
                val unread = inbox?.unreadOf(category) ?: 0
                if (unread > 0) LookText(unread.toString(), colors.accent, size = 18, weight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LineBullet(category: MailCategory, colors: LookColors, size: Dp, isSpoken: Boolean) {
    val pair = colors.category(category.name)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(pair.background)
            .clearAndSetSemantics { if (isSpoken) contentDescription = category.label },
        contentAlignment = Alignment.Center,
    ) {
        LookText(category.line, pair.content, size = 18, weight = FontWeight.Bold, lineHeight = 1f, maxLines = 1)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoardRow(mail: LookMail, colors: LookColors, back: Color, actions: LookActions) {
    val weight = if (mail.isUnread) FontWeight.Bold else FontWeight.Medium
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(back)
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
            .padding(start = 20.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
    ) {
        LookText(
            remember(mail) { lookTime(mail.item.messageDate) },
            // Le jaune ne se lit pas assez bien sur les lignes claires du tableau.
            colors.onNight,
            Modifier.width(76.dp),
            23,
            weight,
            TIGHT,
            1,
        )
        Column(Modifier.weight(1f)) {
            LookText(mail.who, colors.onNight, size = 23, weight = weight, lineHeight = TIGHT, maxLines = 1)
            LookText(mail.shownSubject, colors.onNight, size = 18, lineHeight = 1.25f, maxLines = 1)
            // Comme les gares desservies : ce que l'IA a compris du mail.
            mail.understood()?.let {
                LookText(it, colors.onNight, Modifier.padding(top = 2.dp), 16, lineHeight = 1.25f, maxLines = 2)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            LineBullet(mail.sort.category, colors, 30.dp, isSpoken = true)
            if (mail.isUnread) {
                Spacer(Modifier.height(4.dp))
                Box(Modifier.background(colors.accent).padding(horizontal = 6.dp)) {
                    LookText("Nouveau", colors.onAccent, size = 15, weight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
    }
}
