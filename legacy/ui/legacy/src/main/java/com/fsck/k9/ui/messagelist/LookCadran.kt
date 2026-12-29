package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookText

private const val DAYS = 9
private const val UNDATED = 5
private const val SHORT_WORD = 9
private const val WHO_CHARS = 40
private val bigDisc = 74.dp
private val smallDisc = 50.dp

/** Something that falls on a day of the ring. [fact] is `null` for a parcel. */
private class RingEvent(val mail: LookMail, val fact: TodoFact?, val day: Int, val at: Long, val hasTime: Boolean) {
    val category: MailCategory
        get() = when (fact?.kind) {
            null -> MailCategory.PARCELS
            TodoKind.PAY -> MailCategory.BANK
            TodoKind.MEETING -> MailCategory.SERVICES
            TodoKind.REPLY -> MailCategory.PEOPLE
        }
    val word: String
        get() = when (fact?.kind) {
            null -> "Ton colis"
            TodoKind.PAY -> fact?.amount.orEmpty().ifBlank { "À payer" }
            TodoKind.MEETING -> "Rendez-vous"
            TodoKind.REPLY -> "Réponse"
        }
}

private fun ringEvents(inbox: LookInbox?, facts: Map<String, List<TodoFact>>, now: Long): List<RingEvent> =
    inbox?.mails.orEmpty().flatMap { mail ->
        val dated = facts[mail.key].orEmpty().mapNotNull { fact ->
            // Une facture en retard reste à payer aujourd'hui.
            fact.due?.let { RingEvent(mail, fact, daysFrom(now, it).coerceAtLeast(0), it, fact.hasTime) }
        }
        dated.ifEmpty { listOfNotNull(mail.parcelDay(now)?.let { RingEvent(mail, null, daysFrom(now, it), it, false) }) }
    }.filter { it.day < DAYS }.sortedBy { it.at }

/** Le cadran: today and the eight next days in a ring, and in its centre what the chosen day holds. */
@Composable
internal fun CadranHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val facts = rememberFacts()
    val kept = LookKept.keys
    val now = remember(inbox, facts) { System.currentTimeMillis() }
    val events = remember(inbox, facts) { ringEvents(inbox, facts, now) }
    val undated = remember(inbox, facts, kept) {
        val dated = events.mapTo(HashSet()) { it.mail.key }
        inbox?.important(kept, facts, UNDATED + dated.size).orEmpty().filter { it.key !in dated }.take(UNDATED)
    }
    var chosenDay by remember { mutableStateOf<Int?>(null) }
    var turn by remember { mutableStateOf(0) }
    val day = chosenDay ?: events.firstOrNull()?.day ?: 0
    val ofDay = events.filter { it.day == day }
    val event = if (ofDay.isEmpty()) null else ofDay[turn % ofDay.size]

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.padding(start = 24.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    LookText("Tes jours qui viennent", colors.ink, Modifier.weight(1f), 25, FontWeight.ExtraBold, 1.1f, 2)
                    HomeButtons(colors.ink, actions)
                }
                Ring(now, day, events, colors, onDay = {
                    turn = if (it == day) turn + 1 else 0
                    chosenDay = it
                }) { width -> Centre(now, day, event, ofDay.size, turn, inbox, colors, Modifier.width(width)) }
                if (event != null) EventButtons(event, colors, actions)
            }
            Undated(inbox, undated, colors, actions)
        }
    }
}

@Composable
@Suppress("LongParameterList")
private fun Ring(
    now: Long,
    selected: Int,
    events: List<RingEvent>,
    colors: LookColors,
    onDay: (Int) -> Unit,
    centre: @Composable (Dp) -> Unit,
) {
    BoxWithConstraints(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
        val side = maxWidth
        val radius = (side - bigDisc) / 2 - 4.dp
        Box(Modifier.size(side), contentAlignment = Alignment.Center) {
            Box(Modifier.size(radius * 2 + 10.dp).border(10.dp, colors.back2, CircleShape))
            centre(radius * 2 - bigDisc - 8.dp)
            repeat(DAYS) { index ->
                val angle = 2 * PI * index / DAYS - PI / 2
                val first = events.firstOrNull { it.day == index }
                Disc(
                    dayAt(now, index),
                    index,
                    index == selected,
                    first,
                    colors,
                    Modifier.offset(radius * cos(angle).toFloat(), radius * sin(angle).toFloat()),
                ) { onDay(index) }
            }
        }
    }
}

private fun dayAt(now: Long, index: Int): Calendar =
    Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, index)
    }

@Composable
@Suppress("LongParameterList")
private fun Disc(
    date: Calendar,
    index: Int,
    isSelected: Boolean,
    event: RingEvent?,
    colors: LookColors,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val pair = when {
        event != null -> colors.category(event.category.name)
        index == 0 -> LookPair(colors.ink, colors.bg)
        else -> LookPair(colors.back1, colors.soft)
    }
    Column(
        modifier
            .size(if (event != null) bigDisc else smallDisc)
            .clip(CircleShape)
            .background(pair.background)
            .let { if (isSelected) it.border(if (event != null) 5.dp else 3.dp, colors.ink, CircleShape) else it }
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val name = if (index == 0) "auj." else SimpleDateFormat("EEE", Locale.FRENCH).format(date.time)
        LookText(
            date.get(Calendar.DAY_OF_MONTH).toString(),
            pair.content,
            size = if (event != null) 25 else 18,
            weight = FontWeight.ExtraBold,
            lineHeight = 1f,
            maxLines = 1,
        )
        LookText(name, pair.content, size = if (event != null) 14 else 12, weight = FontWeight.Bold, lineHeight = 1.1f, maxLines = 1)
    }
}

@Composable
@Suppress("LongParameterList")
private fun Centre(
    now: Long,
    day: Int,
    event: RingEvent?,
    count: Int,
    turn: Int,
    inbox: LookInbox?,
    colors: LookColors,
    modifier: Modifier,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        LookText(dayWord(now, dayAt(now, day).timeInMillis), colors.soft, size = 17, weight = FontWeight.Bold, maxLines = 1)
        val word = event?.word ?: if (inbox == null) "Chargement…" else "Rien de prévu"
        LookText(
            word,
            colors.ink,
            size = if (word.length <= SHORT_WORD) 32 else 24,
            weight = FontWeight.ExtraBold,
            lineHeight = 1.1f,
            maxLines = 2,
            align = TextAlign.Center,
        )
        if (event == null) return@Column
        val hour = if (event.hasTime) ", ${hourWord(event.at)}" else ""
        LookText(
            event.mail.who.cut(WHO_CHARS) + hour,
            colors.ink,
            Modifier.padding(top = 3.dp),
            16,
            FontWeight.SemiBold,
            1.25f,
            2,
            TextAlign.Center,
        )
        // Toucher encore le jour montre la suite.
        if (count > 1) LookText("${turn % count + 1} sur $count", colors.soft, size = 14, weight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventButtons(event: RingEvent, colors: LookColors, actions: LookActions) {
    val mail = event.mail
    val main = LookPair(colors.primary, colors.onPrimary)
    val quiet = LookPair(colors.card, colors.ink)
    val idea = mail.replies().firstOrNull()
    FlowRow(
        Modifier.padding(horizontal = 16.dp).padding(top = 4.dp, bottom = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (idea != null) LookPill(idea.label, main) { actions.reply(mail, idea.idea) }
        LookPill("Lire", if (idea == null) main else quiet) { actions.open(mail) }
        LookPill("Me le rappeler", quiet) { actions.later(mail) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Undated(inbox: LookInbox?, mails: List<LookMail>, colors: LookColors, actions: LookActions) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
            .background(colors.card)
            .padding(top = 18.dp, bottom = 8.dp),
    ) {
        if (mails.isNotEmpty()) {
            LookText("Sans date", colors.soft, Modifier.padding(horizontal = 24.dp), 16, FontWeight.Bold)
        }
        mails.forEach { mail ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(colors.category(mail.sort.category.name).background))
                Column(Modifier.weight(1f)) {
                    val weight = if (mail.isUnread) FontWeight.ExtraBold else FontWeight.SemiBold
                    LookText(mail.who, colors.ink, size = 17, weight = weight, maxLines = 1)
                    LookText(mail.understood() ?: mail.shownSubject, colors.soft, size = 15, maxLines = 2)
                }
            }
        }
        WholeList(inbox, colors.ink)
        LookUnsubscribeCard(colors, actions, Modifier.padding(horizontal = 8.dp))
    }
}
