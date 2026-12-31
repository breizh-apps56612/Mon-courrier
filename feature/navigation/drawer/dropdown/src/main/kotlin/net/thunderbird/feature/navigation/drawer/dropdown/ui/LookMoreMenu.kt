package net.thunderbird.feature.navigation.drawer.dropdown.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import net.thunderbird.feature.navigation.drawer.api.look.FoldedFigure
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookFigure
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIconButton
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.fold
import net.thunderbird.feature.navigation.drawer.api.look.foldShade
import net.thunderbird.feature.navigation.drawer.api.look.foldedShade
import net.thunderbird.feature.navigation.drawer.api.look.hill
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.Event
import net.thunderbird.feature.navigation.drawer.dropdown.ui.DrawerContract.State

// Une couleur par dossier, dans l'ordre du menu.
private val folderColors = listOf("PEOPLE", "PARCELS", "PROMO", "SERVICES", "BANK", "SOCIAL")

// Les papiers de L'origami, dans l'ordre de LookColors.fold.
private const val RED = 0
private const val BLUE = 1
private const val YELLOW = 2
private const val TEAL = 3
private const val PINK = 4
private val paperShape = CutCornerShape(topEnd = 24.dp)
private val discSize = 106.dp
private val tileShape = RoundedCornerShape(24.dp)

// Le bas du menu continue jusqu'au bord de l'écran, quand le menu est plus court que lui.
private val endless = 2000.dp

/** The colour under the menu, behind the buttons of the phone. */
internal fun LookColors.menuGround(): Color = when (LookStore.look) {
    Look.PAYSAGE -> scene.last().background
    Look.CADRAN -> card
    else -> bg
}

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
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp)) {
        LookText("Menu", colors.ink, Modifier.weight(1f).padding(top = 4.dp), 34, FontWeight.ExtraBold, 1.1f)
        LookIconButton(LookIcons.Close, "Fermer le menu", colors.ink, 28.dp) { LookNav.closeMenu?.invoke() }
    }
    Accounts(state, onEvent, colors.ink, colors.soft, colors.hair, colors.ink, 20)
    Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp)) { LookNav.aiTile?.invoke() }
    if (state.hasSeveralAccounts() && look != Look.ORIGAMI) UnifiedInbox(state, colors)
    when (look) {
        Look.PAYSAGE -> {
            Hills(main, colors, openFolder)
            // Les outils sont sur la colline la plus proche, qui va jusqu'en bas.
            val ground = colors.scene.last()
            ToolList(tools, others, ground.content, ground.content, openFolder, Modifier.ground(ground.background))
        }
        Look.CADRAN -> {
            Ring(main, colors, openFolder)
            val sheet = Modifier.padding(top = 12.dp).ground(colors.card, 32f)
            ToolList(tools, others, colors.ink, colors.soft, openFolder, sheet)
        }
        Look.ORIGAMI -> {
            Papers(state, main, colors, openFolder)
            ToolList(tools, others, colors.ink, colors.soft, openFolder)
        }
        else -> {
            Tiles(main, colors, openFolder)
            ToolList(tools, others, colors.ink, colors.soft, openFolder)
        }
    }
}

@Composable
private fun UnifiedInbox(state: State, colors: LookColors) {
    Row(
        Modifier
            .padding(start = 14.dp, end = 14.dp, bottom = 12.dp)
            .fillMaxWidth()
            .clip(tileShape)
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

/** A colour from here down to the bottom of the screen, with round corners at the top. */
private fun Modifier.ground(color: Color, cornerDp: Float = 0f): Modifier = drawBehind {
    val corner = cornerDp.dp.toPx()
    if (corner > 0f) {
        drawRoundRect(color, size = Size(size.width, corner * 2), cornerRadius = CornerRadius(corner))
    }
    drawRect(color, Offset(0f, corner), Size(size.width, size.height + endless.toPx()))
}

@Suppress("LongParameterList")
@Composable
private fun ToolList(
    tools: List<MenuEntry>,
    others: List<FolderEntry>,
    ink: Color,
    quiet: Color,
    openFolder: (FolderEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, top = 14.dp, bottom = 24.dp)) {
        tools.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                pair.forEach { tool ->
                    Row(
                        Modifier.weight(1f).clickable(onClick = tool.onClick).heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LookIcon(tool.icon, ink, 23.dp)
                        Spacer(Modifier.width(12.dp))
                        LookText(tool.label, ink, Modifier.weight(1f), 17, FontWeight.Medium, maxLines = 2)
                        if (tool.count > 0) LookText(tool.count.toString(), ink, size = 17, weight = FontWeight.Bold)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (others.isNotEmpty()) {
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

/** Le paysage: a hill for each folder, from the sky down to the tools. */
@Composable
private fun Hills(main: List<FolderEntry>, colors: LookColors, openFolder: (FolderEntry) -> Unit) {
    // Les deux derniers dossiers restent sur les collines les plus proches quand il en manque.
    val hills = colors.scene.takeLast(main.size.coerceAtMost(colors.scene.size))
    // La place de la première vague.
    Spacer(Modifier.height(24.dp))
    main.forEachIndexed { index, entry ->
        val pair = hills[index.coerceAtMost(hills.lastIndex)]
        Row(
            Modifier
                .fillMaxWidth()
                .hill(pair.background, index)
                .clickable { openFolder(entry) }
                .heightIn(min = 72.dp)
                .padding(start = 24.dp, end = 26.dp, bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LookIcon(entry.icon, pair.content, 24.dp)
            Spacer(Modifier.width(14.dp))
            LookText(entry.label, pair.content, Modifier.weight(1f), 21, FontWeight.Bold, 1.1f, 1)
            val count = entry.folder.shownCount(entry.isInbox)
            if (count > 0) LookText(count.toString(), pair.content, size = 21, weight = FontWeight.ExtraBold)
        }
    }
}

/** Le cadran: the folders in a ring, with the number of mails not read yet in its centre. */
@Composable
private fun Ring(main: List<FolderEntry>, colors: LookColors, openFolder: (FolderEntry) -> Unit) {
    if (main.isEmpty()) return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
            val side = maxWidth
            val radius = (side - discSize) / 2
            Box(Modifier.size(side), contentAlignment = Alignment.Center) {
                Box(Modifier.size(radius * 2 + 10.dp).border(10.dp, colors.back2, CircleShape))
                main.firstOrNull { it.isInbox }?.let { inbox ->
                    val unread = inbox.folder.shownCount(true)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LookText(unread.toString(), colors.ink, size = 48, weight = FontWeight.ExtraBold, lineHeight = 1f, maxLines = 1)
                        LookText(if (unread > 1) "non lus" else "non lu", colors.ink, size = 17, weight = FontWeight.Bold, maxLines = 1)
                    }
                }
                main.forEachIndexed { index, entry ->
                    val angle = 2 * PI * index / main.size - PI / 2
                    val pair = colors.folder(index)
                    Column(
                        Modifier
                            .offset(radius * cos(angle).toFloat(), radius * sin(angle).toFloat())
                            .size(discSize)
                            .clip(CircleShape)
                            .background(pair.background)
                            .clickable { openFolder(entry) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                    ) {
                        LookIcon(entry.icon, pair.content, 27.dp)
                        LookText(entry.label, pair.content, size = 14, weight = FontWeight.ExtraBold, lineHeight = 1.2f, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun LookColors.folder(index: Int): LookPair = category(folderColors[index % folderColors.size])

/** La mosaïque: a wide tile for the inbox, then two folders in a row. */
@Composable
private fun Tiles(main: List<FolderEntry>, colors: LookColors, openFolder: (FolderEntry) -> Unit) {
    val (inbox, small) = main.partition { it.isInbox }
    Column(Modifier.padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        inbox.forEach { Tile(it, colors.scene.first(), true, Modifier.fillMaxWidth()) { openFolder(it) } }
        small.withIndex().chunked(2).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { (index, entry) ->
                    // Indésirables et Corbeille restent discrets.
                    val pair = when (index) {
                        0 -> colors.category("BANK")
                        1 -> colors.category("PARCELS")
                        2 -> colors.category("PEOPLE")
                        else -> LookPair(colors.card, colors.ink)
                    }
                    Tile(entry, pair, false, Modifier.weight(1f)) { openFolder(entry) }
                }
            }
        }
    }
}

@Composable
private fun Tile(entry: FolderEntry, pair: LookPair, isWide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(tileShape)
            .background(pair.background)
            .clickable(onClick = onClick)
            .heightIn(min = if (isWide) 120.dp else 92.dp)
            .padding(16.dp),
    ) {
        LookIcon(entry.icon, pair.content, if (isWide) 30.dp else 26.dp)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Bottom) {
            LookText(entry.label, pair.content, Modifier.weight(1f), if (isWide) 26 else 18, FontWeight.Bold, 1.2f, 1)
            val count = entry.folder.shownCount(entry.isInbox)
            if (count > 0) LookText(count.toString(), pair.content, size = 40, weight = FontWeight.Bold, lineHeight = 1f)
        }
    }
}

/** A folder on a sheet of paper: its place in [LookColors.fold] and its folded figure. */
private class Paper(val label: String, val detail: String, val color: Int, val figure: LookFigure, val onClick: () -> Unit)

private fun FolderEntry.paper(openFolder: (FolderEntry) -> Unit): Paper {
    val count = folder.unreadMessageCount
    val (color, figure) = when (label) {
        "Envoyés" -> TEAL to LookFigure.PLANE
        "Brouillons" -> YELLOW to LookFigure.FOX
        "Archives" -> PINK to LookFigure.BOX
        "Indésirables" -> BLUE to LookFigure.FISH
        "Corbeille" -> RED to LookFigure.BOAT
        else -> RED to LookFigure.CRANE
    }
    val detail = when {
        !isInbox -> ""
        count == 0 -> "Tout est lu"
        count == 1 -> "1 non lu"
        else -> "$count non lus"
    }
    return Paper(label, detail, color, figure) { openFolder(this) }
}

/** L'origami: the inbox on a wide sheet, then two sheets in a row, each one with a folded corner and a figure. */
@Composable
private fun Papers(state: State, main: List<FolderEntry>, colors: LookColors, openFolder: (FolderEntry) -> Unit) {
    val (inbox, others) = main.partition { it.isInbox }
    val small = buildList {
        if (state.hasSeveralAccounts()) {
            val detail = if (state.isUnifiedSelected()) "Affichée" else "Tous tes comptes"
            add(Paper(UNIFIED_INBOX, detail, BLUE, LookFigure.BUTTERFLY, ::openUnifiedInbox))
        }
        others.forEach { add(it.paper(openFolder)) }
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        inbox.forEach { WidePaper(it.paper(openFolder), colors) }
        small.chunked(2).forEach { line ->
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Seule sur sa ligne, une feuille prend toute la largeur.
                line.forEach { SmallPaper(it, colors, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

@Composable
private fun WidePaper(paper: Paper, colors: LookColors) {
    val pair = colors.fold(paper.color)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(paperShape)
            .background(pair.background)
            .foldedShade(colors.foldShade(paper.color), fromLeft = false)
            .clickable(onClick = paper.onClick)
            .heightIn(min = 140.dp)
            .padding(start = 20.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            LookText(paper.label, pair.content, size = 27, weight = FontWeight.Bold, lineHeight = 1.2f, maxLines = 1)
            LookText(paper.detail, pair.content, size = 17, weight = FontWeight.Medium, maxLines = 1)
        }
        FoldedFigure(paper.figure, 112.dp)
    }
}

@Composable
private fun SmallPaper(paper: Paper, colors: LookColors, modifier: Modifier) {
    val pair = colors.fold(paper.color)
    Column(
        modifier
            .clip(paperShape)
            .background(pair.background)
            .foldedShade(colors.foldShade(paper.color), fromLeft = false)
            .clickable(onClick = paper.onClick)
            .heightIn(min = 132.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        FoldedFigure(paper.figure, 58.dp)
        Column(Modifier.padding(top = 6.dp)) {
            LookText(paper.label, pair.content, size = 17, weight = FontWeight.Bold, lineHeight = 1.2f, maxLines = 1)
            if (paper.detail.isNotEmpty()) LookText(paper.detail, pair.content, size = 14, weight = FontWeight.Medium, maxLines = 1)
        }
    }
}
