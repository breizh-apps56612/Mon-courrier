package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Calendar
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIconButton
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookText

private const val HEADLINE = 1.08f
private const val BRIEFS = 4
private const val TITLES = 3
private const val NOON = 12
private const val EVENING = 18

/** The look « Le journal »: the mail that matters as the headline, then news in brief, then a section per category. */
@Composable
internal fun JournalHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val lead = remember(inbox) { inbox?.let { it.todo(emptySet()).firstOrNull() ?: it.mails.firstOrNull() } }
    val briefs = remember(inbox) { inbox?.mails.orEmpty().filter { it.key != lead?.key }.take(BRIEFS) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item(key = "titre") { Masthead(inbox, colors, actions) }
        if (lead != null) item(key = "une") { Lead(lead, colors, actions) }
        if (inbox != null && lead == null) {
            item(key = "vide") {
                LookText("Rien à signaler", colors.ink, Modifier.padding(vertical = 28.dp), 34, FontWeight.ExtraBold)
            }
        }
        items(briefs.chunked(2), key = { "bref" + it.first().key }) { pair ->
            Rule(colors.ink, 1.dp)
            Row(Modifier.height(IntrinsicSize.Min)) {
                Brief(pair.first(), colors, actions, Modifier.weight(1f).padding(end = 12.dp))
                Box(Modifier.width(1.dp).fillMaxHeight().background(colors.hair))
                if (pair.size > 1) {
                    Brief(pair[1], colors, actions, Modifier.weight(1f).padding(start = 12.dp))
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
        item(key = "desabonnements") {
            LookUnsubscribeCard(colors, actions, Modifier.padding(vertical = 12.dp))
        }
        items(LookInbox.categories, key = { it.name }) { category ->
            val mails = inbox?.of(category).orEmpty()
            if (mails.isNotEmpty()) Section(category, mails, colors, actions)
        }
        item(key = "tout") {
            Column(Modifier.padding(top = 20.dp, bottom = 16.dp)) {
                Rule(colors.ink, 4.dp)
                WholeList(inbox, colors.ink)
            }
        }
    }
}

@Composable
private fun Rule(color: Color, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height).background(color))
}

@Composable
private fun Masthead(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val edition = remember(inbox) {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 0 until NOON -> "Édition du matin"
            in NOON until EVENING -> "Édition de l'après-midi"
            else -> "Édition du soir"
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LookIconButton(LookIcons.Search, "Chercher", colors.ink, onClick = actions::search)
            LookText(
                "Mon Courrier",
                colors.ink,
                Modifier.weight(1f),
                32,
                FontWeight.ExtraBold,
                HEADLINE,
                1,
                TextAlign.Center,
            )
            LookIconButton(LookIcons.Menu, "Ouvrir le menu", colors.ink, 28.dp, actions::menu)
        }
        Spacer(Modifier.height(8.dp))
        Rule(colors.ink, 4.dp)
        Spacer(Modifier.height(2.dp))
        Rule(colors.ink, 1.dp)
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            LookText(rememberToday(inbox), colors.ink, size = 13)
            LookText(edition, colors.ink, size = 13)
            LookText(unreadText(inbox), colors.ink, size = 13, weight = FontWeight.Bold)
        }
        Rule(colors.ink, 1.dp)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Lead(mail: LookMail, colors: LookColors, actions: LookActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
            .padding(top = 18.dp),
    ) {
        LookText(mail.reason(), colors.accent, size = 15, weight = FontWeight.Bold)
        LookText(
            mail.subject,
            colors.ink,
            Modifier.padding(top = 4.dp, bottom = 10.dp),
            38,
            FontWeight.ExtraBold,
            HEADLINE,
            5,
        )
        val standfirst = mail.understood() ?: mail.item.previewText
        if (standfirst.isNotBlank()) LookText(standfirst, colors.ink, size = 18, lineHeight = 1.45f, maxLines = 5)
        LookText(
            "Par ${mail.who}, ${lookTime(mail.item.messageDate).replaceFirstChar { it.lowercase() }}",
            colors.soft,
            Modifier.padding(top = 10.dp),
            15,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            LeadAction("Répondre", colors) { actions.reply(mail) }
            LeadAction("Archiver", colors) { actions.archive(mail) }
            LeadAction("Plus tard", colors) { actions.later(mail) }
            LeadAction("Jeter", colors) { actions.trash(mail) }
        }
    }
}

@Composable
private fun LeadAction(label: String, colors: LookColors, onClick: () -> Unit) {
    Box(
        Modifier.clickable(onClick = onClick).heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(Modifier.width(IntrinsicSize.Max)) {
            LookText(label, colors.ink, size = 16, weight = FontWeight.Bold, maxLines = 1)
            Rule(colors.accent, 2.dp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Brief(mail: LookMail, colors: LookColors, actions: LookActions, modifier: Modifier) {
    Column(
        modifier
            .fillMaxHeight()
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
            .padding(vertical = 12.dp),
    ) {
        LookText(
            mail.shownSubject,
            colors.ink,
            size = 18,
            weight = if (mail.isUnread) FontWeight.Bold else FontWeight.Medium,
            lineHeight = 1.2f,
            maxLines = 4,
        )
        LookText(
            "${mail.who}, ${lookTime(mail.item.messageDate).replaceFirstChar { it.lowercase() }}",
            colors.soft,
            Modifier.padding(top = 6.dp),
            14,
            maxLines = 2,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Section(category: MailCategory, mails: List<LookMail>, colors: LookColors, actions: LookActions) {
    val pair = colors.category(category.name)
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(pair.background)
                .clickable { openCategory(category) }
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LookText(category.label, pair.content, Modifier.weight(1f), 20, FontWeight.ExtraBold, maxLines = 1)
            LookText("Tout lire (${mails.size})", pair.content, size = 14, weight = FontWeight.SemiBold)
        }
        mails.take(TITLES).forEach { mail ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(onLongClick = { actions.more(mail) }, onClick = { actions.open(mail) })
                    .padding(top = 10.dp),
            ) {
                LookText(
                    mail.shownSubject,
                    colors.ink,
                    size = 17,
                    weight = if (mail.isUnread) FontWeight.Bold else FontWeight.Normal,
                    lineHeight = 1.25f,
                    maxLines = 2,
                )
                LookText(mail.who, colors.soft, Modifier.padding(bottom = 10.dp), 14, maxLines = 1)
                Rule(colors.hair, 1.dp)
            }
        }
    }
}
