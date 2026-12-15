package net.thunderbird.feature.widget.message.list.ui

import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider

/**
 * Colors of the message list widget. Each color has a day and a night value:
 * the widget follows the light/dark mode of the phone on its own.
 */
internal object WidgetPalette {
    val background = ColorProvider(day = Color(0xFFF6F7FB), night = Color(0xFF13151D))
    val header = ColorProvider(day = Color(0xFFE6EAF8), night = Color(0xFF1D2130))
    val divider = ColorProvider(day = Color(0xFFE1E4EE), night = Color(0xFF262A3A))
    val textPrimary = ColorProvider(day = Color(0xFF1A1C25), night = Color(0xFFECEEF6))
    val textSecondary = ColorProvider(day = Color(0xFF5A5F73), night = Color(0xFFA6ABBF))
    val accent = ColorProvider(day = Color(0xFF3A57D6), night = Color(0xFF9DB0FF))
    val onAccent = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF111A4A))
    val badge = ColorProvider(day = Color(0xFF3A57D6), night = Color(0xFF9DB0FF))
    val onBadge = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF111A4A))
}
