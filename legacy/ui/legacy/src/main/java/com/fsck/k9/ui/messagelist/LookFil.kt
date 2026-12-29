package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookText

private const val SHOWN = 60
private const val IN_A_MOMENT = 8

/** The parts of the day, in the order of `LookColors.moments`. */
private enum class Moment(val label: String, val hours: IntRange) {
    NIGHT("Nuit", 0..5),
    MORNING("Matin", 6..11),
    AFTERNOON("Après-midi", 12..17),
    EVENING("Soir", 18..23),
}

/** The mails that came during one part of one day. [day] is written above the first part of that day only. */
@Immutable
private data class DayPart(val id: String, val day: String?, val moment: Moment, val mails: List<LookMail>)

private fun dayParts(mails: List<LookMail>): List<DayPart> {
    val hour = SimpleDateFormat("HH", Locale.FRENCH)
    val dayId = SimpleDateFormat("yyyy-MM-dd", Locale.FRENCH)
    var lastDay = ""
    return mails.take(SHOWN)
        .groupBy { mail ->
            val date = Date(mail.item.messageDate)
            val at = hour.format(date).toInt()
            dayId.format(date) to Moment.entries.first { at in it.hours }
        }
        .map { (key, group) ->
            val (day, moment) = key
            val title = dayName(group.first().item.messageDate).takeIf { day != lastDay }
            lastDay = day
            DayPart("$day-$moment", title, moment, group)
        }
}

private fun dayName(time: Long): String {
    val then = Calendar.getInstance().apply { timeInMillis = time }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun same(a: Calendar) = a.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
    val pattern = if (today.get(Calendar.YEAR) == then.get(Calendar.YEAR)) "EEEE d MMMM" else "d MMMM yyyy"
    return when {
        same(today) -> "Aujourd'hui"
        same(yesterday) -> "Hier"
        else -> SimpleDateFormat(pattern, Locale.FRENCH).format(then.time).replaceFirstChar { it.uppercase() }
    }
}

/** The look « Le fil du jour »: the mails where they fell in the day, on the colour of the sky at that time. */
@Composable
internal fun FilHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val parts = remember(inbox) { dayParts(inbox?.mails.orEmpty()) }
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "titre") {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 18.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    LookText(rememberToday(inbox), colors.soft, size = 17)
                    LookText(unreadText(inbox), colors.ink, size = 38, weight = FontWeight.Bold, lineHeight = 1.1f)
                }
                HomeButtons(colors.ink, actions)
            }
        }
        item(key = "categories") { CategoryChips(inbox, colors) }
        items(parts, key = { it.id }) { part ->
            Column(Modifier.padding(horizontal = 12.dp)) {
                if (part.day != null) {
                    LookText(
                        part.day,
                        colors.ink,
                        Modifier.padding(start = 8.dp, top = 24.dp, bottom = 10.dp),
                        22,
                        FontWeight.Bold,
                    )
                } else {
                    Spacer(Modifier.height(6.dp))
                }
                Band(part, colors, actions)
            }
        }
        if (inbox != null && parts.isEmpty()) {
            item(key = "vide") {
                LookText("La journée est calme : aucun mail.", colors.soft, Modifier.padding(20.dp), 18)
            }
        }
        item(key = "fin") {
            LookUnsubscribeCard(colors, actions, Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp))
            WholeList(inbox, colors.ink, Modifier.padding(vertical = 12.dp))
        }
    }
}

@Composable
private fun Band(part: DayPart, colors: LookColors, actions: LookActions) {
    val pair = colors.moments.getOrNull(part.moment.ordinal) ?: LookPair(colors.card, colors.ink)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(pair.background)
            .padding(top = 14.dp, bottom = 10.dp),
    ) {
        LookText(
            part.moment.label,
            pair.content,
            Modifier.padding(start = 18.dp, bottom = 4.dp),
            19,
            FontWeight.Bold,
        )
        val shown = part.mails.take(IN_A_MOMENT)
        shown.forEachIndexed { index, mail -> ThreadRow(mail, pair, index == 0, index == shown.lastIndex, actions) }
        val hidden = part.mails.size - shown.size
        if (hidden > 0) {
            Box(
                Modifier.fillMaxWidth().clickable { openCategory(null) }.heightIn(min = 48.dp)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                LookText("Et $hidden autres", pair.content, weight = FontWeight.Bold)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadRow(mail: LookMail, pair: LookPair, isFirst: Boolean, isLast: Boolean, actions: LookActions) {
    val time = remember(mail) { SimpleDateFormat("HH:mm", Locale.FRENCH).format(Date(mail.item.messageDate)) }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
            .padding(horizontal = 18.dp),
    ) {
        LookText(
            time,
            pair.content,
            Modifier.width(52.dp).padding(top = 10.dp),
            weight = FontWeight.SemiBold,
            maxLines = 1,
        )
        // Le fil : un trait continu, un point plein pour un mail non lu, vide pour un mail lu.
        Box(Modifier.width(26.dp).fillMaxHeight()) {
            Column(Modifier.fillMaxHeight().align(Alignment.TopCenter)) {
                val line = Modifier.width(2.dp)
                Box(line.height(14.dp).background(if (isFirst) pair.background else pair.content))
                Box(line.weight(1f).background(if (isLast) pair.background else pair.content))
            }
            Box(
                Modifier
                    .padding(top = 14.dp)
                    .size(14.dp)
                    .align(Alignment.TopCenter)
                    .clip(CircleShape)
                    .background(if (mail.isUnread) pair.content else pair.background)
                    .border(2.dp, pair.content, CircleShape)
                    .semantics { contentDescription = if (mail.isUnread) "Non lu" else "Lu" },
            )
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = 9.dp, bottom = 9.dp)) {
            val weight = if (mail.isUnread) FontWeight.Bold else FontWeight.Medium
            LookText(mail.who, pair.content, size = 18, weight = weight, maxLines = 1)
            LookText(mail.shownSubject, pair.content, maxLines = 2)
            mail.understood()?.let { LookText(it, pair.content, Modifier.padding(top = 2.dp), 15, maxLines = 2) }
        }
    }
}
