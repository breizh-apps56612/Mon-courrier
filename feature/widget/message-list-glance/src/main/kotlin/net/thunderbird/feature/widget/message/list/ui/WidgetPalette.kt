package net.thunderbird.feature.widget.message.list.ui

import androidx.compose.ui.graphics.Color
import androidx.glance.unit.ColorProvider
import com.fsck.k9.ui.messagelist.MailCategory
import net.thunderbird.feature.widget.message.list.R

/**
 * Colors of the Mon Courrier widget. They come from Android color resources, which have a
 * light value (values/colors.xml) and a dark value (values-night/colors.xml): the widget follows
 * the light/dark mode of the phone on its own.
 */
internal object WidgetPalette {
    val textPrimary = ColorProvider(R.color.widget_text_primary)
    val textSecondary = ColorProvider(R.color.widget_text_secondary)
    val accent = ColorProvider(R.color.widget_accent)
    val onHero = ColorProvider(R.color.widget_on_hero)
    val onHeroSoft = ColorProvider(R.color.widget_on_hero_soft)
    val heroButtonIcon = ColorProvider(R.color.widget_hero_button_icon)
    val white = ColorProvider(Color.White)
}

/** Round background of the sender initial: one color per sorting category, like in the app. */
internal fun MailCategory?.avatarBackground(): Int = when (this) {
    MailCategory.PARCELS -> R.drawable.widget_avatar_parcels
    MailCategory.BANK -> R.drawable.widget_avatar_bank
    MailCategory.SERVICES -> R.drawable.widget_avatar_services
    MailCategory.SOCIAL -> R.drawable.widget_avatar_social
    MailCategory.PROMO -> R.drawable.widget_avatar_promo
    MailCategory.PEOPLE, null -> R.drawable.widget_avatar_people
}

/** Short names for the summary line of the widget. */
internal fun MailCategory.shortLabel(): String = when (this) {
    MailCategory.PARCELS -> "Colis"
    MailCategory.BANK -> "Banque"
    MailCategory.SERVICES -> "Services"
    MailCategory.SOCIAL -> "Réseaux"
    MailCategory.PROMO -> "Promos"
    MailCategory.PEOPLE -> "Personnes"
}
