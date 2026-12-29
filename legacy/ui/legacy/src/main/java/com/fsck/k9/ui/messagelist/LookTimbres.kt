package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.stampPaper

private const val STAMPS = 40
private const val INNER_CIRCLE = 0.76f

/** The look « Timbres »: an album where every mail is a stamp, cancelled with a postmark once it is read. */
@Composable
internal fun TimbresHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val rows = remember(inbox) { inbox?.mails.orEmpty().take(STAMPS).chunked(2) }
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "titre") {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    LookText(rememberToday(inbox), colors.soft, size = 17)
                    LookText(unreadText(inbox), colors.ink, size = 38, weight = FontWeight.ExtraBold, lineHeight = 1.1f)
                }
                HomeButtons(colors.ink, actions)
            }
        }
        item(key = "categories") { CategoryChips(inbox, colors, Modifier.padding(bottom = 16.dp)) }
        items(rows, key = { it.first().key }) { pair ->
            Row(
                Modifier.height(IntrinsicSize.Min).padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                pair.forEach { Stamp(it, colors, actions, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (inbox != null && rows.isEmpty()) {
            item(key = "vide") {
                LookText("L'album est vide pour le moment.", colors.soft, Modifier.padding(20.dp), 18)
            }
        }
        item(key = "fin") {
            LookUnsubscribeCard(colors, actions, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            WholeList(inbox, colors.ink, Modifier.padding(bottom = 12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Stamp(mail: LookMail, colors: LookColors, actions: LookActions, modifier: Modifier) {
    val pair = colors.category(mail.sort.category.name)
    val date = remember(mail) { Date(mail.item.messageDate) }
    val day = remember(mail) { SimpleDateFormat("d", Locale.FRENCH).format(date) }
    val month = remember(mail) { SimpleDateFormat("MMM", Locale.FRENCH).format(date) }
    Box(
        modifier
            .fillMaxHeight()
            // Le bord du timbre reste clair en mode sombre, comme du vrai papier.
            .stampPaper(if (colors.isDark) colors.ink else colors.card, colors.bg)
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
            .padding(11.dp),
    ) {
        Column(
            Modifier.fillMaxSize().background(pair.background).heightIn(min = 208.dp).padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    LookText(day, pair.content, size = 34, weight = FontWeight.ExtraBold, lineHeight = 1f, maxLines = 1)
                    LookText(month, pair.content, size = 15, maxLines = 1)
                }
                if (mail.isUnread) {
                    LookIcon(mail.sort.category.icon(), pair.content, 48.dp, mail.sort.category.label)
                } else {
                    Postmark(remember(mail) { lookTime(mail.item.messageDate) }, pair.content)
                }
            }
            Column(Modifier.padding(top = 14.dp)) {
                LookText(mail.who, pair.content, size = 18, weight = FontWeight.Bold, lineHeight = 1.15f, maxLines = 2)
                LookText(mail.shownSubject, pair.content, Modifier.padding(top = 3.dp), 15, lineHeight = 1.25f, maxLines = 3)
                mail.understood()?.let {
                    LookText(it, pair.content, Modifier.padding(top = 6.dp), 14, lineHeight = 1.25f, maxLines = 3)
                }
            }
        }
    }
}

/** The round mark of the post office, on a mail already read. */
@Composable
private fun Postmark(time: String, color: Color) {
    Box(
        Modifier
            .size(62.dp)
            .drawBehind {
                val stroke = Stroke(1.5.dp.toPx())
                val radius = size.minDimension / 2 - stroke.width
                drawCircle(color, radius, style = stroke)
                drawCircle(color, radius * INNER_CIRCLE, style = stroke)
                // Deux barres de part et d'autre de la date.
                listOf(-1, 1).forEach { side ->
                    val y = center.y + side * 11.dp.toPx()
                    val half = radius * INNER_CIRCLE * 0.86f
                    drawLine(color, Offset(center.x - half, y), Offset(center.x + half, y), stroke.width)
                }
            }
            .semantics(mergeDescendants = true) { contentDescription = "Lu" },
        contentAlignment = Alignment.Center,
    ) {
        LookText(time, color, size = 12, weight = FontWeight.Bold, lineHeight = 1f, maxLines = 1, align = TextAlign.Center)
    }
}
