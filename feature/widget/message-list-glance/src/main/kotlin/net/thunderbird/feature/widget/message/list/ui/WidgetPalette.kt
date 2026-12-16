package net.thunderbird.feature.widget.message.list.ui

import androidx.glance.unit.ColorProvider
import net.thunderbird.feature.widget.message.list.R

/**
 * Colors of the message list widget. They come from Android color resources, which have a
 * light value (values/colors.xml) and a dark value (values-night/colors.xml): the widget follows
 * the light/dark mode of the phone on its own.
 */
internal object WidgetPalette {
    val textPrimary = ColorProvider(R.color.widget_text_primary)
    val textSecondary = ColorProvider(R.color.widget_text_secondary)
    val accent = ColorProvider(R.color.widget_accent)
    val onAccent = ColorProvider(R.color.widget_on_accent)
}
