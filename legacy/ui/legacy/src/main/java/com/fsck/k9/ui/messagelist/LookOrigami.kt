package com.fsck.k9.ui.messagelist

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.thunderbird.feature.navigation.drawer.api.look.FoldedFigure
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookFigure
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.SlantShape
import net.thunderbird.feature.navigation.drawer.api.look.fold
import net.thunderbird.feature.navigation.drawer.api.look.foldShade
import net.thunderbird.feature.navigation.drawer.api.look.foldedShade
import net.thunderbird.feature.navigation.drawer.api.look.pleatShape

private const val PLEATS = 5
private const val LONG_SENTENCE = 60
private val slant = SlantShape()
private val straightSlant = SlantShape(startsStraight = true)

/** The folded figure of each kind of mail. */
internal fun MailCategory?.figure(): LookFigure = when (this) {
    MailCategory.PEOPLE -> LookFigure.CRANE
    MailCategory.PARCELS -> LookFigure.BOX
    MailCategory.BANK -> LookFigure.BOLT
    MailCategory.SOCIAL -> LookFigure.BUTTERFLY
    MailCategory.PROMO -> LookFigure.FOX
    else -> LookFigure.PLANE
}

/** L'origami: the mails that matter are the pleats of one sheet. A touch unfolds a pleat, and folds the others. */
@Composable
internal fun OrigamiHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val facts = rememberFacts()
    val kept = LookKept.keys
    val mails = remember(inbox, facts, kept) { inbox?.important(kept, facts, PLEATS).orEmpty() }
    // Le reste de la boîte suit, plié lui aussi, du plus récent au plus ancien : la feuille défile jusqu'au bout.
    val others = remember(inbox, mails) {
        val shown = mails.mapTo(HashSet()) { it.key }
        inbox?.mails.orEmpty().filter { it.key !in shown }
    }
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    // Le premier pli est ouvert, et le redevient quand le mail choisi est rangé.
    val unfolded = ((mails + others).firstOrNull { it.key == chosen } ?: mails.firstOrNull())?.key
    LazyColumn(Modifier.fillMaxSize()) {
        item(key = "titre") { HomeTitle(inbox, mails.isEmpty(), colors, actions) }
        itemsIndexed(mails, key = { _, mail -> mail.key }) { index, mail ->
            Pleat(mail, index, mail.key == unfolded, colors, actions) { chosen = mail.key }
        }
        item(key = "suite") {
            LookUnsubscribeCard(colors, actions, Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp))
            WholeList(inbox, colors.ink, Modifier.padding(vertical = 4.dp))
        }
        itemsIndexed(others, key = { _, mail -> mail.key }) { index, mail ->
            Pleat(mail, index, mail.key == unfolded, colors, actions) { chosen = mail.key }
        }
        item(key = "fin") { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun HomeTitle(inbox: LookInbox?, isEmpty: Boolean, colors: LookColors, actions: LookActions) {
    Row(
        Modifier.padding(start = 22.dp, end = 10.dp, top = 14.dp, bottom = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val unread = inbox?.unread ?: 0
            val title = when {
                inbox == null -> "Chargement…"
                isEmpty -> "Rien de plié"
                unread == 0 -> "Tout est lu"
                unread == 1 -> "1 non lu"
                else -> "$unread non lus"
            }
            LookText(title, colors.ink, size = 28, weight = FontWeight.Bold, lineHeight = 1.15f, maxLines = 2)
            if (!isEmpty) {
                LookText("Touche un pli pour l'ouvrir", colors.soft, weight = FontWeight.Medium, maxLines = 2)
            }
        }
        HomeButtons(colors.ink, actions)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
@Suppress("LongParameterList")
private fun Pleat(
    mail: LookMail,
    index: Int,
    isUnfolded: Boolean,
    colors: LookColors,
    actions: LookActions,
    onUnfold: () -> Unit,
) {
    val pair = colors.fold(index)
    val open = {
        LookKept.add(mail.key)
        actions.open(mail)
    }
    Box(
        Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .clip(pleatShape(index))
            .animateContentSize()
            .background(pair.background)
            .foldedShade(colors.foldShade(index))
            .combinedClickable(
                onClickLabel = if (isUnfolded) "Ouvrir le mail" else "Déplier",
                onLongClick = { actions.more(mail) },
                onClick = if (isUnfolded) open else onUnfold,
            ),
    ) {
        if (isUnfolded) Unfolded(mail, pair, open) else Folded(mail, pair)
    }
}

@Composable
private fun Folded(mail: LookMail, pair: LookPair) {
    Row(
        Modifier.heightIn(min = 78.dp).padding(horizontal = 34.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            val weight = if (mail.isUnread) FontWeight.Bold else FontWeight.SemiBold
            LookText(mail.who, pair.content, size = 19, weight = weight, lineHeight = 1.2f, maxLines = 1)
            LookText(mail.shownSubject, pair.content, weight = FontWeight.Medium, lineHeight = 1.25f, maxLines = 1)
        }
        Spacer(Modifier.width(12.dp))
        FoldedFigure(mail.sort.category.figure(), 44.dp)
    }
}

@Composable
private fun Unfolded(mail: LookMail, pair: LookPair, onOpen: () -> Unit) {
    val sentence = mail.understood() ?: mail.shownSubject
    Column(
        Modifier.fillMaxWidth().heightIn(min = 252.dp).padding(start = 34.dp, end = 30.dp, top = 18.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            val time = remember(mail) { lookTime(mail.item.messageDate) }
            LookText("${mail.who}, ${time.replaceFirstChar { it.lowercase() }}", pair.content, size = 17, weight = FontWeight.Bold, maxLines = 1)
            LookText(
                sentence,
                pair.content,
                Modifier.padding(top = 4.dp),
                if (sentence.length > LONG_SENTENCE) 21 else 25,
                FontWeight.Bold,
                1.18f,
                5,
            )
        }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
            Box(
                Modifier
                    .padding(bottom = 6.dp)
                    .clip(straightSlant)
                    .background(paper)
                    .clickable(onClick = onOpen)
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                LookText("Déplier", paperInk, size = 17, weight = FontWeight.Bold, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            FoldedFigure(mail.sort.category.figure(), 104.dp)
        }
    }
}

// Le papier blanc du bouton reste blanc en mode sombre, comme les figures.
private val paper = Color.White
private val paperInk = Color(0xFF14243A)

/** The bottom of the home screen: two leaning strips of paper, for the assistant and to write. */
@Composable
internal fun OrigamiBar(colors: LookColors, actions: LookActions) {
    Row(
        Modifier.fillMaxWidth().background(colors.bg).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val quiet = LookPair(if (colors.isDark) colors.fill else colors.card, colors.ink)
        Strip("Assistant", LookIcons.Spark, quiet, Modifier.weight(1f), actions::assistant)
        Strip("Écrire", LookIcons.Pen, LookPair(colors.accent, colors.onAccent), Modifier.weight(1f), actions::write)
    }
}

@Composable
private fun Strip(label: String, icon: ImageVector, pair: LookPair, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(slant)
            .background(pair.background)
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookIcon(icon, pair.content, 23.dp)
        Spacer(Modifier.width(10.dp))
        LookText(label, pair.content, size = 17, weight = FontWeight.Bold, maxLines = 1)
    }
}
