package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookText

private const val BUBBLES = 18
private const val MAILS = 4
private const val BIG = 4
private const val MEDIUM = 2
private const val SMALL_DP = 80
private const val STEP_DP = 24

// Chaque bulle flotte un peu plus haut ou plus bas que sa voisine.
private val drift = listOf(0, 18, 6, 24, 10)

@Immutable
private data class Correspondent(val name: String, val mails: List<LookMail>) {
    val unread = mails.count { it.isUnread }

    /** 0, 1 or 2: the more the person writes, the bigger the bubble. */
    val rank = when {
        mails.size >= BIG -> 2
        mails.size >= MEDIUM -> 1
        else -> 0
    }

    val initials: String = name.split(' ', '-', '.')
        .mapNotNull { word -> word.firstOrNull { it.isLetterOrDigit() } }
        .let { letters -> if (letters.size > 1) "${letters.first()}${letters.last()}" else letters.joinToString("") }
        .uppercase()
        .ifEmpty { "?" }
}

/** Those who wrote and are not read yet first, people before companies, then the latest. */
private fun senders(inbox: LookInbox): List<Correspondent> = inbox.mails
    .groupBy { it.who }
    .map { (name, mails) -> Correspondent(name, mails) }
    .sortedWith(
        compareByDescending<Correspondent> { it.unread > 0 }
            .thenByDescending { it.mails.first().sort.category == MailCategory.PEOPLE }
            .thenByDescending { it.mails.first().item.messageDate },
    )
    .take(BUBBLES)

/** The look « Bulles »: the people first. Touching a bubble shows what they wrote. */
@Composable
internal fun BullesHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val senders = remember(inbox) { inbox?.let(::senders).orEmpty() }
    var picked by remember { mutableStateOf<String?>(null) }
    val current = senders.firstOrNull { it.name == picked } ?: senders.firstOrNull()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 16.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 18.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                LookText("Qui t'écrit ?", colors.ink, size = 36, weight = FontWeight.ExtraBold, lineHeight = 1.1f)
                LookText(unreadText(inbox), colors.soft, size = 17, weight = FontWeight.Medium)
            }
            HomeButtons(colors.ink, actions)
        }
        if (current != null) SenderCard(current, colors, actions)
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            senders.forEachIndexed { index, sender ->
                Bubble(sender, sender == current, colors, Modifier.padding(top = drift[index % drift.size].dp)) {
                    picked = sender.name
                    scope.launch { scroll.animateScrollTo(0) }
                }
            }
        }
        LookText("Par sujet", colors.ink, Modifier.padding(start = 20.dp, top = 8.dp, bottom = 10.dp), 20, FontWeight.Bold)
        CategoryChips(inbox, colors)
        LookUnsubscribeCard(colors, actions, Modifier.padding(start = 12.dp, end = 12.dp, top = 20.dp))
        WholeList(inbox, colors.ink, Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun Bubble(sender: Correspondent, isPicked: Boolean, colors: LookColors, modifier: Modifier, onClick: () -> Unit) {
    val pair = colors.category(sender.mails.first().sort.category.name)
    val side = (SMALL_DP + sender.rank * STEP_DP).dp
    Column(
        modifier
            .width(side + 8.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = "${sender.name}, ${sender.mails.size} mails, ${sender.unread} non lus"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(side + 8.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(side)
                    .clip(CircleShape)
                    .background(pair.background)
                    .border(if (isPicked) 5.dp else 0.dp, if (isPicked) colors.ink else pair.background, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                LookText(
                    sender.initials,
                    pair.content,
                    size = 28 + sender.rank * 8,
                    weight = FontWeight.ExtraBold,
                    lineHeight = 1f,
                    maxLines = 1,
                )
            }
            if (sender.unread > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(colors.ink)
                        .heightIn(min = 28.dp)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LookText(sender.unread.toString(), colors.bg, size = 15, weight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        LookText(
            sender.name,
            colors.ink,
            Modifier.padding(top = 2.dp, bottom = 6.dp),
            15,
            if (sender.unread > 0) FontWeight.Bold else FontWeight.Medium,
            1.15f,
            2,
            TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SenderCard(sender: Correspondent, colors: LookColors, actions: LookActions) {
    Column(
        Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(colors.card)
            .padding(vertical = 16.dp),
    ) {
        LookText(
            sender.name,
            colors.ink,
            Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
            24,
            FontWeight.ExtraBold,
            maxLines = 1,
        )
        sender.mails.take(MAILS).forEach { mail ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (mail.isUnread) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(colors.accent))
                        Spacer(Modifier.width(8.dp))
                    }
                    LookText(
                        mail.shownSubject,
                        colors.ink,
                        Modifier.weight(1f),
                        18,
                        if (mail.isUnread) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                    Spacer(Modifier.width(10.dp))
                    LookText(remember(mail) { lookTime(mail.item.messageDate) }, colors.soft, size = 14, maxLines = 1)
                }
                val line = mail.understood() ?: mail.item.previewText
                if (line.isNotBlank()) LookText(line, colors.soft, size = 15, maxLines = 2)
            }
        }
        val hidden = sender.mails.size - MAILS
        if (hidden > 0) {
            LookText(
                "Et $hidden de plus dans « Voir tous mes mails »",
                colors.soft,
                Modifier.padding(horizontal = 20.dp),
                14,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(colors.primary)
                .clickable { actions.reply(sender.mails.first()) }
                .heightIn(min = 48.dp)
                .padding(horizontal = 22.dp),
            contentAlignment = Alignment.Center,
        ) {
            LookText("Répondre", colors.onPrimary, size = 17, weight = FontWeight.Bold, maxLines = 1)
        }
    }
}
