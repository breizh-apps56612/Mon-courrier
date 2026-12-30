package com.fsck.k9.ui.messagelist

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.thunderbird.components.ui.bolt.atom.text.TextDisplayMedium
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.atom.text.TextTitleMedium
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.SlantShape
import net.thunderbird.feature.navigation.drawer.api.look.currentLookColors
import net.thunderbird.feature.navigation.drawer.api.look.lookCorners
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/*
 * How the tool screens of Mon Courrier (assistant, search, files, tools, clean-up, tour, live AI) follow the look the
 * person chose. The screens keep their texts, with an emoji in front: here the emoji becomes a line icon and the
 * corners take the shape of the look. With the classic look nothing changes.
 */

private const val PILL_DP = 100
private const val SMALL_DP = 8
private val pillCorner = 14.dp
private const val HALF = 0.45f

/** The corners of the look: none for Casiers, softer than the original for Un par un, folded for L'origami. */
@Composable
internal fun lookShape(size: Dp): Shape = when {
    LookStore.look.isSquare -> RectangleShape
    // Un petit trait reste droit, un bouton penche, une carte a son coin plié.
    LookStore.look == Look.ORIGAMI -> when {
        size.value >= PILL_DP -> SlantShape(startsStraight = true)
        size.value < SMALL_DP -> RectangleShape
        else -> lookCorners(size)
    }
    LookStore.look != Look.CLASSIC -> RoundedCornerShape(
        when {
            size.value >= PILL_DP -> pillCorner
            size.value < pillCorner.value -> size
            else -> size + 4.dp
        },
    )
    else -> RoundedCornerShape(size)
}

private val emojiIcons = mapOf(
    "🔎" to "search", "📎" to "attachment", "🎨" to "palette", "⏰" to "clock", "⏱" to "clock", "🕘" to "clock", "📤" to "send",
    "💤" to "moon", "🔔" to "notifications", "💾" to "save", "🧪" to "flask", "🧭" to "compass", "🧾" to "receipt",
    "🎫" to "ticket", "📄" to "description", "🖼" to "image", "📦" to "box", "👀" to "eye", "👁" to "eye",
    "✍️" to "edit", "⏸" to "pause", "⏳" to "hourglass", "✅" to "check_circle", "✓" to "check", "👋" to "mail",
    "🏷" to "tag", "✨" to "spark", "🧹" to "broom", "📜" to "log", "📭" to "unsubscribe", "☀️" to "sun",
    "🎤" to "mic", "⬇" to "download", "＋" to "add", "🧰" to "tools", "🔒" to "lock", "🌙" to "moon", "🌐" to "open_in_new",
    "📶" to "sync", "🔄" to "sync", "🗑" to "delete", "⚠️" to "warning", "🗂" to "folder", "✉️" to "mail", "🔖" to "tag",
    "📍" to "pin", "🎒" to "bag", "💡" to "bulb", "💶" to "euro", "🗓" to "calendar", "🧠" to "chip", "🚗" to "car",
    "🩺" to "health", "🏠" to "home", "💼" to "work", "🏛" to "bank", "📖" to "description", "🧮" to "analytics",
    "⚙" to "settings",
)

/** The line icon for the emoji at the start of [text], and the rest of the text. */
private fun splitIcon(text: String): Pair<ImageVector?, String> {
    if (LookStore.look == Look.CLASSIC) return null to text
    val first = text.substringBefore(' ')
    val icon = emojiIcons[first]?.let(::lookIcon) ?: return null to text
    return icon to text.substringAfter(' ', "")
}

/** A short text whose emoji is drawn as an icon of the look. */
@Composable
internal fun ToolLabel(text: String, color: Color, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    val (icon, label) = splitIcon(text)
    if (icon == null) {
        TextLabelLarge(text = text, color = color, modifier = modifier, maxLines = maxLines)
        return
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LookIcon(icon, color, 20.dp, description = if (label.isEmpty()) spokenName(text) else null)
        if (label.isNotEmpty()) TextLabelLarge(text = label, color = color, maxLines = maxLines)
    }
}

/** One line of details in a card of the AI, its emoji drawn as an icon of the look. */
@Composable
internal fun DetailLine(text: String, color: Color) {
    val (icon, label) = splitIcon(text)
    if (icon == null) {
        LookText(text, color, size = 16, lineHeight = 1.3f)
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LookIcon(icon, color, 20.dp)
        LookText(label, color, Modifier.weight(1f), size = 16, lineHeight = 1.3f)
    }
}

private fun spokenName(emoji: String) = if (emoji == "🎤") "Dicter" else null

/** The title of a part of a screen. */
@Composable
internal fun ToolHeading(text: String) {
    val colors = currentLookColors()
    if (colors == null) {
        TextTitleMedium(text = text, color = BoltTheme.colors.onSurface)
        return
    }
    val (icon, label) = splitIcon(text)
    Row(
        Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (icon != null) LookIcon(icon, colors.ink, 22.dp)
        LookText(label, colors.ink, size = 20, weight = FontWeight.Bold)
    }
}

/** An emoji alone: an icon in a tile of the colour of the look. */
@Composable
internal fun ToolEmoji(emoji: String, big: Boolean = false) {
    val colors = currentLookColors()
    val icon = splitIcon(emoji).first
    when {
        colors == null || icon == null -> if (big) TextDisplayMedium(text = emoji) else TextTitleMedium(text = emoji)
        big -> Box(
            Modifier.size(96.dp).clip(lookShape(24.dp)).background(colors.accent),
            contentAlignment = Alignment.Center,
        ) { LookIcon(icon, colors.onAccent, 48.dp) }
        else -> LookIcon(icon, colors.ink, 24.dp)
    }
}

/** The card of a tool, in the shape of the look: a row under a line (Casiers) or a white card (Un par un). */
@Composable
internal fun LookToolCard(
    title: String,
    text: String,
    colors: LookColors,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val (icon, label) = splitIcon(title)
    val isCasiers = LookStore.look.isSquare
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(lookShape(16.dp))
            .background(if (isCasiers) colors.fill else colors.card)
            .let { if (isCasiers) it.border(1.dp, colors.hair) else it }
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(lookShape(10.dp))
                    .background(if (isCasiers) colors.accent else colors.back1),
                contentAlignment = Alignment.Center,
            ) { LookIcon(icon, if (isCasiers) colors.onAccent else colors.ink) }
        }
        Column(Modifier.weight(1f)) {
            LookText(label, colors.ink, size = 16, weight = FontWeight.Bold)
            if (text.isNotBlank()) LookText(text, colors.soft, size = 14)
        }
        if (onClick != null) lookIcon("chevron_right")?.let { LookIcon(it, colors.soft, 20.dp) }
    }
}

/** « 3 listes que tu ne lis jamais » on the home screens, only when there is something to propose. */
@Composable
internal fun LookUnsubscribeCard(colors: LookColors, actions: LookActions, modifier: Modifier = Modifier) {
    val lists = UnsubscribeProposals.onHome
    if (lists.isEmpty()) return
    val isCasiers = LookStore.look.isSquare
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(lookShape(16.dp))
            .background(if (isCasiers) colors.fill else colors.card)
            .let { if (isCasiers) it.border(1.dp, colors.hair) else it }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LookText(UnsubscribeProposals.title(lists.size), colors.ink, size = 18, weight = FontWeight.Bold)
        LookText(UnsubscribeProposals.names(lists), colors.soft, maxLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ToolPill("Me désabonner", filled = true, onClick = actions::unsubscribe)
            ToolPill("Pas maintenant", onClick = actions::hideUnsubscribe)
        }
    }
}

/** The outline of a button that is not filled: with Casiers its background is the same as the one of a card. */
@Composable
internal fun Modifier.lookPillBorder(filled: Boolean): Modifier {
    val colors = currentLookColors()
    if (filled || colors == null || !LookStore.look.isSquare) return this
    return border(1.dp, colors.hair)
}

/** The light and the strong colour of a category; [classic] with the classic look. */
@Composable
internal fun lookTint(category: MailCategory, classic: Pair<Color, Color>): Pair<Color, Color> {
    val colors = currentLookColors() ?: return classic
    return if (LookStore.look.isSquare) {
        // Sans couleur à elle, la catégorie prenait celle du fond des cartes : barre et point invisibles.
        val strong = colors.categories[category.name]?.background ?: colors.soft
        strong.copy(alpha = HALF) to strong
    } else {
        colors.back2 to colors.primary
    }
}

/** What is written on the strong ([on]) or the light colour of [lookTint]. */
@Composable
internal fun lookTintText(category: MailCategory, on: Boolean): Color {
    val colors = currentLookColors() ?: return if (on) Color.White else Color(0xFF13201C)
    return when {
        !on -> colors.ink
        LookStore.look.isSquare -> colors.categories[category.name]?.content ?: colors.bg
        else -> colors.onPrimary
    }
}
