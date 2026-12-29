package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.hill

private const val HILLS = 4
private const val CALM = 3
private const val LONG_TITLE = 45

// Taille du nom, de l'objet, et hauteur de chaque colline, de la plus lointaine à la plus proche.
private val sizes = listOf(Triple(18, 15, 78), Triple(20, 15, 82), Triple(23, 16, 90), Triple(28, 18, 100))

// Les étoiles, en parts de la largeur et de la hauteur du ciel.
private val stars = listOf(0.08f to 0.62f, 0.3f to 0.9f, 0.52f to 0.8f, 0.66f to 0.97f, 0.93f to 0.55f, 0.9f to 0.82f)

/** Le paysage: the most urgent mail on the near hill, the others further and further. A touched hill tells its mail. */
@Composable
internal fun PaysageHome(inbox: LookInbox?, colors: LookColors, actions: LookActions) {
    val facts = rememberFacts()
    val kept = LookKept.keys
    val mails = remember(inbox, facts, kept) { inbox?.important(kept, facts, HILLS).orEmpty() }
    val waiting = remember(inbox, kept) { inbox?.todo(kept)?.size ?: 0 }
    var selected by remember { mutableStateOf<String?>(null) }
    val shown = mails.firstOrNull { it.key == selected } ?: mails.firstOrNull()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Sky(inbox, shown, waiting, colors, actions)
            Column(Modifier.fillMaxWidth()) {
                // La cinquième couleur du décor ne sert qu'au menu.
                val hills = colors.scene.take(HILLS) + colors.scene.last()
                WholeList(
                    inbox,
                    hills.first().content,
                    Modifier.sun(colors.accent).hill(hills.first().background, 0).padding(bottom = 26.dp),
                )
                mails.reversed().forEachIndexed { index, mail ->
                    val place = index + HILLS - mails.size
                    Hill(mail, mail == shown, hills[place + 1], place, actions) { selected = mail.key }
                }
                if (UnsubscribeProposals.onHome.isNotEmpty()) {
                    val ground = if (mails.isEmpty()) hills.first() else hills.last()
                    LookUnsubscribeCard(colors, actions, Modifier.background(ground.background).padding(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sky(inbox: LookInbox?, mail: LookMail?, waiting: Int, colors: LookColors, actions: LookActions) {
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                if (!colors.isDark) return@drawBehind
                stars.forEach { (x, y) -> drawCircle(colors.soft, 1.5.dp.toPx(), Offset(size.width * x, size.height * y)) }
            }
            // La place du soleil.
            .padding(bottom = 74.dp),
    ) {
        Row(Modifier.padding(start = 24.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            val weather = when {
                inbox == null -> ""
                waiting == 0 -> ", grand beau temps"
                waiting <= CALM -> ", temps calme"
                else -> ", le vent se lève"
            }
            LookText(unreadText(inbox) + weather, colors.soft, Modifier.weight(1f), 17, FontWeight.SemiBold)
            HomeButtons(colors.ink, actions)
        }
        if (mail == null) {
            if (inbox != null) {
                LookText("Rien à l'horizon.", colors.ink, Modifier.padding(24.dp), 27, FontWeight.Bold)
            }
            return@Column
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            LookText("${mail.who}, ${mail.reason().replaceFirstChar { it.lowercase() }}", colors.soft, size = 16, weight = FontWeight.Bold, maxLines = 2)
            val sentence = mail.understood() ?: mail.shownSubject
            LookText(
                sentence,
                colors.ink,
                Modifier.padding(top = 2.dp, bottom = 14.dp),
                if (sentence.length > LONG_TITLE) 22 else 27,
                FontWeight.Bold,
                1.2f,
                4,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val quiet = LookPair(Color.Transparent, colors.ink)
                LookPill("Ouvrir", LookPair(colors.primary, colors.onPrimary)) {
                    LookKept.add(mail.key)
                    actions.open(mail)
                }
                if (mail.sort.category == MailCategory.PEOPLE) LookPill("Répondre", quiet) { actions.reply(mail) }
                // « Plus tard » est dans le menu de l'appui long : une ligne de plus cacherait la colline la plus proche.
                LookPill("Archiver", quiet) { actions.archive(mail) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Hill(mail: LookMail, isShown: Boolean, pair: LookPair, place: Int, actions: LookActions, onClick: () -> Unit) {
    val (name, subject, height) = sizes[place]
    Row(
        Modifier
            .fillMaxWidth()
            .hill(pair.background, place + 1)
            .combinedClickable(onLongClick = { actions.more(mail) }, onClick = onClick)
            .heightIn(min = height.dp)
            // La colline suivante monte sur le bas de celle-ci.
            .padding(start = 24.dp, end = 28.dp, top = 8.dp, bottom = if (place == HILLS - 1) 16.dp else 30.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            LookText(mail.who, pair.content, size = name, weight = FontWeight.Bold, lineHeight = 1.15f, maxLines = 1)
            LookText(mail.shownSubject, pair.content, size = subject, weight = FontWeight.Medium, lineHeight = 1.25f, maxLines = 1)
        }
        // Le point montre la colline racontée dans le ciel.
        if (isShown) Box(Modifier.padding(start = 12.dp).size(12.dp).clip(CircleShape).background(pair.content))
    }
}

/** The sun, or the moon, behind the furthest hill. */
private fun Modifier.sun(color: Color): Modifier = drawBehind {
    drawCircle(color, 40.dp.toPx(), Offset(size.width - 72.dp.toPx(), -30.dp.toPx()))
}
