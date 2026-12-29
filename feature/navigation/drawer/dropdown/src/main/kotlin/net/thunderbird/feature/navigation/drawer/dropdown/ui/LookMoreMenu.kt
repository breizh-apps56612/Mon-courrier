package net.thunderbird.feature.navigation.drawer.dropdown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIconButton
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.stampPaper
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.Event
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.State

private const val IN_A_ROW = 3
private const val FIRST_BAND = 3

// Une couleur par dossier, dans l'ordre du menu.
private val folderColors = listOf("PEOPLE", "SERVICES", "BANK", "PARCELS", "PROMO", "SOCIAL")

/** The menu of the looks added in December 2026: same content as the others, the folders drawn as on the home screen. */
@Suppress("LongParameterList")
@Composable
internal fun MoreLooksMenu(
    state: State,
    onEvent: (Event) -> Unit,
    colors: LookColors,
    main: List<FolderEntry>,
    others: List<FolderEntry>,
    tools: List<MenuEntry>,
    openFolder: (FolderEntry) -> Unit,
) {
    val look = LookStore.look
    val ink = if (look.hasNightMenu) colors.onNight else colors.ink
    val quiet = if (look.hasNightMenu) colors.onNight else colors.soft
    val line = if (look.hasNightMenu) colors.nightLine else colors.hair
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp)) {
        LookText("Menu", ink, Modifier.weight(1f).padding(top = 4.dp), 36, FontWeight.ExtraBold, 1.1f)
        LookIconButton(LookIcons.Close, "Fermer le menu", ink, 28.dp) { LookNav.closeMenu?.invoke() }
    }
    Accounts(state, onEvent, ink, quiet, line, if (look.hasNightMenu) colors.accent else ink, 20)
    Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp)) { LookNav.aiTile?.invoke() }
    if (state.hasSeveralAccounts()) {
        Row(
            Modifier
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (look.isSquare) 0.dp else 20.dp))
                .background(colors.accent)
                .clickable(onClick = ::openUnifiedInbox)
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LookIcon(LookIcons.Rows, colors.onAccent, 26.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                LookText(UNIFIED_INBOX, colors.onAccent, size = 19, weight = FontWeight.Bold, maxLines = 1)
                LookText(UNIFIED_INBOX_DETAIL, colors.onAccent, size = 15, maxLines = 1)
            }
            if (state.isUnifiedSelected()) LookIcon(LookIcons.Check, colors.onAccent, 24.dp, "Affichée")
        }
    }
    when (look) {
        Look.JOURNAL -> Contents(main, colors, openFolder)
        Look.ARRIVEES -> Platforms(main, colors, openFolder)
        Look.FIL -> Bands(main, colors, openFolder)
        else -> Tiles(main, colors, look == Look.TIMBRES, openFolder)
    }
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp)) {
        tools.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                pair.forEach { tool ->
                    Row(
                        Modifier.weight(1f).clickable(onClick = tool.onClick).heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LookIcon(tool.icon, ink, 23.dp)
                        Spacer(Modifier.width(12.dp))
                        LookText(tool.label, ink, Modifier.weight(1f), 17, FontWeight.SemiBold, maxLines = 2)
                        if (tool.count > 0) LookText(tool.count.toString(), ink, size = 17, weight = FontWeight.Bold)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (others.isNotEmpty()) {
            Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(line))
            LookText("Autres dossiers", quiet, Modifier.padding(top = 16.dp, bottom = 4.dp), 15, FontWeight.SemiBold)
            others.forEach { entry ->
                Row(
                    Modifier.fillMaxWidth().clickable { openFolder(entry) }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LookText(entry.label, ink, Modifier.weight(1f), 17, maxLines = 2)
                    val count = entry.folder.unreadMessageCount
                    if (count > 0) LookText(count.toString(), ink, size = 17, weight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Le journal: the table of contents, with a dotted line up to the number. */
@Composable
private fun Contents(main: List<FolderEntry>, colors: LookColors, openFolder: (FolderEntry) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Box(Modifier.fillMaxWidth().height(4.dp).background(colors.ink))
        main.forEach { entry ->
            Row(
                Modifier.fillMaxWidth().clickable { openFolder(entry) }.heightIn(min = 54.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val color = if (entry.isInbox) colors.accent else colors.ink
                LookText(entry.label, color, size = 26, weight = FontWeight.ExtraBold, lineHeight = 1.1f, maxLines = 1)
                Box(
                    Modifier.weight(1f).height(20.dp).padding(horizontal = 10.dp).drawBehind {
                        val dot = 2.dp.toPx()
                        val y = size.height - dot
                        val dots = PathEffect.dashPathEffect(floatArrayOf(dot, dot * 3))
                        drawLine(colors.soft, Offset(0f, y), Offset(size.width, y), dot, pathEffect = dots)
                    },
                )
                val count = entry.folder.shownCount(entry.isInbox)
                if (count > 0) {
                    LookText(count.toString(), color, size = 22, weight = FontWeight.Bold)
                } else {
                    LookIcon(entry.icon, color, 22.dp)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.ink))
    }
}

/** Arrivées: the folders are the platforms, with their number. */
@Composable
private fun Platforms(main: List<FolderEntry>, colors: LookColors, openFolder: (FolderEntry) -> Unit) {
    main.forEachIndexed { index, entry ->
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (index % 2 == 0) colors.nightLine else Color.Transparent)
                .clickable { openFolder(entry) }
                .heightIn(min = 58.dp)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).background(if (entry.isInbox) colors.accent else colors.onNight),
                contentAlignment = Alignment.Center,
            ) {
                LookIcon(entry.icon, if (entry.isInbox) colors.onAccent else colors.night, 24.dp)
            }
            Spacer(Modifier.width(16.dp))
            LookText(entry.label, colors.onNight, Modifier.weight(1f), 27, FontWeight.Bold, 1.1f, 1)
            val count = entry.folder.shownCount(entry.isInbox)
            if (count > 0) LookText(count.toString(), colors.onNight, size = 27, weight = FontWeight.Bold)
        }
    }
}

/** Le fil du jour: the folders on the colours of the day, from the evening back to the night. */
@Composable
private fun Bands(main: List<FolderEntry>, colors: LookColors, openFolder: (FolderEntry) -> Unit) {
    // La nuit est déjà la couleur du fond.
    val moments = colors.moments.drop(1).ifEmpty { return }
    Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        main.forEachIndexed { index, entry ->
            val pair = moments[(index + FIRST_BAND) % moments.size]
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(pair.background)
                    .clickable { openFolder(entry) }
                    .heightIn(min = 58.dp)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(entry.icon, pair.content, 24.dp)
                Spacer(Modifier.width(14.dp))
                LookText(entry.label, pair.content, Modifier.weight(1f), 22, FontWeight.Bold, 1.1f, 1)
                val count = entry.folder.shownCount(entry.isInbox)
                if (count > 0) LookText(count.toString(), pair.content, size = 22, weight = FontWeight.Bold)
            }
        }
    }
}

/** Bulles and Timbres: three folders in a row, each in a bubble or on a stamp. */
@Composable
private fun Tiles(main: List<FolderEntry>, colors: LookColors, isStamp: Boolean, openFolder: (FolderEntry) -> Unit) {
    Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        main.withIndex().chunked(IN_A_ROW).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { (index, entry) ->
                    val key = folderColors[index % folderColors.size]
                    val open = { openFolder(entry) }
                    if (isStamp) {
                        StampTile(entry, colors, key, Modifier.weight(1f), open)
                    } else {
                        BubbleTile(entry, colors, key, Modifier.weight(1f), open)
                    }
                }
                repeat(IN_A_ROW - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun StampTile(entry: FolderEntry, colors: LookColors, key: String, modifier: Modifier, onClick: () -> Unit) {
    val pair = colors.category(key)
    val count = entry.folder.shownCount(entry.isInbox)
    Box(
        modifier
            .stampPaper(if (colors.isDark) colors.ink else colors.card, colors.bg, 9.dp)
            .clickable(onClick = onClick)
            .padding(8.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().background(pair.background).heightIn(min = 96.dp).padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth()) {
                LookIcon(entry.icon, pair.content, 30.dp)
                Spacer(Modifier.weight(1f))
                if (count > 0) LookText(count.toString(), pair.content, size = 20, weight = FontWeight.ExtraBold)
            }
            LookText(entry.label, pair.content, size = 14, weight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
private fun BubbleTile(entry: FolderEntry, colors: LookColors, key: String, modifier: Modifier, onClick: () -> Unit) {
    val pair = colors.category(key)
    val count = entry.folder.shownCount(entry.isInbox)
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(pair.background),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LookIcon(entry.icon, pair.content, 30.dp)
                if (count > 0) LookText(count.toString(), pair.content, size = 17, weight = FontWeight.ExtraBold)
            }
        }
        LookText(entry.label, colors.ink, Modifier.padding(vertical = 6.dp), 15, FontWeight.Bold, maxLines = 1)
    }
}
