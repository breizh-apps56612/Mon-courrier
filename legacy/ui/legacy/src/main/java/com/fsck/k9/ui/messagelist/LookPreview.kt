package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import net.thunderbird.feature.navigation.drawer.api.look.FOLD_COLORS
import net.thunderbird.feature.navigation.drawer.api.look.FoldedFigure
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookFigure
import net.thunderbird.feature.navigation.drawer.api.look.fold
import net.thunderbird.feature.navigation.drawer.api.look.foldShade
import net.thunderbird.feature.navigation.drawer.api.look.foldedShade
import net.thunderbird.feature.navigation.drawer.api.look.pleatShape

private const val SMALL_DAYS = 8
private val smallRadius = 21.dp

/** A tiny drawing of the home screen of the looks added in December 2026, for « Apparence ». */
@Composable
internal fun MoreLooksPreview(look: Look, colors: LookColors, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().clipToBounds().background(colors.bg)) {
        when (look) {
            Look.PAYSAGE -> SmallHills(colors)
            Look.CADRAN -> SmallRing(colors)
            Look.ORIGAMI -> SmallPleats(colors)
            else -> SmallTiles(colors)
        }
    }
}

@Composable
private fun SmallHills(colors: LookColors) {
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.align(Alignment.TopEnd).padding(top = 6.dp, end = 12.dp).size(18.dp).clip(CircleShape).background(colors.accent))
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.weight(1.6f))
            (colors.scene.take(4) + colors.scene.last()).forEachIndexed { index, hill ->
                // Une bosse à gauche, puis à droite.
                val shape = if (index % 2 == 0) {
                    RoundedCornerShape(topStart = 14.dp, topEnd = 2.dp)
                } else {
                    RoundedCornerShape(topStart = 2.dp, topEnd = 14.dp)
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    Box(Modifier.fillMaxSize().offset(y = (-4).dp).clip(shape).background(hill.background))
                    Box(Modifier.fillMaxWidth().height(4.dp).align(Alignment.BottomCenter).background(hill.background))
                }
            }
        }
    }
}

@Composable
private fun SmallRing(colors: LookColors) {
    val busy = mapOf(1 to MailCategory.PARCELS, 3 to MailCategory.PEOPLE, 6 to MailCategory.BANK, 7 to MailCategory.SERVICES)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(Modifier.size(smallRadius * 2).border(3.dp, colors.back2, CircleShape))
        repeat(SMALL_DAYS) { index ->
            val angle = 2 * PI * index / SMALL_DAYS - PI / 2
            val category = busy[index]
            val color: Color = when {
                category != null -> colors.category(category.name).background
                index == 0 -> colors.ink
                else -> colors.back1
            }
            Box(
                Modifier.offset(smallRadius * cos(angle).toFloat(), smallRadius * sin(angle).toFloat())
                    .size(if (category != null) 15.dp else 9.dp).clip(CircleShape).background(color),
            )
        }
    }
}

@Composable
private fun SmallPleats(colors: LookColors) {
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        repeat(FOLD_COLORS) { index ->
            Box(
                Modifier.fillMaxWidth().weight(if (index == 0) 2f else 1f).clip(pleatShape(index))
                    .background(colors.fold(index).background).foldedShade(colors.foldShade(index)),
                contentAlignment = Alignment.CenterEnd,
            ) {
                if (index == 0) FoldedFigure(LookFigure.CRANE, 20.dp, Modifier.offset(x = (-22).dp))
            }
        }
    }
}

@Composable
private fun SmallTiles(colors: LookColors) {
    val shape = RoundedCornerShape(6.dp)
    Column(Modifier.fillMaxSize().padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(shape).background(colors.scene.first().background))
        listOf(MailCategory.BANK, MailCategory.PARCELS, MailCategory.PEOPLE, null).chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                pair.forEach {
                    val color = if (it == null) colors.card else colors.category(it.name).background
                    Box(Modifier.weight(1f).fillMaxHeight().clip(shape).background(color))
                }
            }
        }
    }
}
