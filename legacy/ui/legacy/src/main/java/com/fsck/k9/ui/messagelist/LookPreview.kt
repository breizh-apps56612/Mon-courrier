package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.stampPaper

private const val BOARD_LINES = 6

/** A tiny drawing of the home screen of the looks added in December 2026, for « Apparence ». */
@Composable
internal fun MoreLooksPreview(look: Look, colors: LookColors, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().background(if (look == Look.ARRIVEES) colors.night else colors.bg)) {
        when (look) {
            Look.JOURNAL -> SmallJournal(colors)
            Look.ARRIVEES -> SmallBoard(colors)
            Look.FIL -> SmallDay(colors)
            Look.BULLES -> SmallBubbles(colors)
            else -> SmallStamps(colors)
        }
    }
}

@Composable
private fun Bar(color: Color, height: Dp, modifier: Modifier = Modifier.fillMaxWidth()) {
    Box(modifier.height(height).background(color))
}

@Composable
private fun SmallJournal(colors: LookColors) {
    Column(Modifier.fillMaxSize().padding(7.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Bar(colors.ink, 3.dp)
        Bar(colors.ink, 9.dp)
        Bar(colors.ink, 9.dp, Modifier.width(34.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(2) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    repeat(3) { Bar(colors.soft, 2.dp) }
                }
            }
        }
        Bar(colors.accent, 8.dp)
    }
}

@Composable
private fun SmallBoard(colors: LookColors) {
    Column(Modifier.fillMaxSize()) {
        repeat(BOARD_LINES) { index ->
            Row(
                Modifier.fillMaxWidth().weight(1f)
                    .background(if (index % 2 == 0) colors.nightLine else colors.night)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Bar(if (index == 0) colors.accent else colors.onNight, 4.dp, Modifier.width(9.dp))
                Bar(colors.onNight, 4.dp, Modifier.weight(1f))
                val line = LookInbox.categories[index % LookInbox.categories.size]
                Box(Modifier.size(8.dp).clip(CircleShape).background(colors.category(line.name).background))
            }
        }
    }
}

@Composable
private fun SmallDay(colors: LookColors) {
    Column(Modifier.fillMaxSize().padding(5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        colors.moments.reversed().forEach { moment ->
            Row(
                Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(6.dp)).background(moment.background)
                    .padding(horizontal = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(moment.content))
                Bar(moment.content, 3.dp, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SmallBubbles(colors: LookColors) {
    fun of(category: MailCategory) = colors.category(category.name).background

    @Composable
    fun Disc(category: MailCategory, size: Dp, alignment: Alignment, modifier: Modifier = Modifier) {
        Box(Modifier.fillMaxSize().padding(6.dp), contentAlignment = alignment) {
            Box(modifier.size(size).clip(CircleShape).background(of(category)))
        }
    }
    Disc(MailCategory.PEOPLE, 34.dp, Alignment.TopStart)
    Disc(MailCategory.BANK, 18.dp, Alignment.TopEnd)
    Disc(MailCategory.PARCELS, 24.dp, Alignment.CenterEnd, Modifier.padding(top = 2.dp))
    Disc(MailCategory.SERVICES, 20.dp, Alignment.BottomStart)
    Disc(MailCategory.SOCIAL, 22.dp, Alignment.BottomCenter)
}

@Composable
private fun SmallStamps(colors: LookColors) {
    Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        LookInbox.categories.take(4).chunked(2).forEach { pair ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                pair.forEach { category ->
                    Box(
                        Modifier.weight(1f).fillMaxHeight()
                            .stampPaper(if (colors.isDark) colors.ink else colors.card, colors.bg, 5.dp)
                            .padding(4.dp)
                            .background(colors.category(category.name).background),
                    )
                }
            }
        }
    }
}
