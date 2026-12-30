package net.thunderbird.feature.widget.message.list.ui

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.TextAlign
import com.fsck.k9.ui.messagelist.MailCategory
import net.thunderbird.feature.navigation.drawer.api.look.fold
import net.thunderbird.feature.navigation.drawer.api.look.foldShade
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R
import net.thunderbird.feature.widget.message.list.WidgetMailData

/*
 * The widget of L'origami: the folded sheet of its home screen. The folds are drawings stretched to their place, since
 * a widget only knows round corners.
 */

// La teinte d'un dessin de widget est opaque : l'ombre est mélangée au papier d'avance.
private const val SHADE = 0.45f
private const val TEAL = 3
private const val MAX_PLEATS = 5
private const val PANELS = 3
private val panelWidth = 88.dp
private val firstPleat = 96.dp
private val otherPleat = 54.dp
private val headerRoom = 70.dp
private val headerFrom = 172.dp

/** A fold: the sheet, then its half in the shade. */
private enum class Fold(@DrawableRes val sheet: Int, @DrawableRes val shade: Int) {
    DOWN(R.drawable.widget_look_fold_down, R.drawable.widget_look_fold_down_shade),
    UP(R.drawable.widget_look_fold_up, R.drawable.widget_look_fold_up_shade),
    LEFT(R.drawable.widget_look_fold_left, R.drawable.widget_look_fold_left_shade),
    RIGHT(R.drawable.widget_look_fold_right, R.drawable.widget_look_fold_right_shade),
}

/** The folded figure of each kind of mail, the same as in the app. */
@DrawableRes
private fun figure(category: MailCategory?): Int = when (category) {
    MailCategory.PEOPLE -> R.drawable.widget_look_figure_crane
    MailCategory.PARCELS -> R.drawable.widget_look_figure_box
    MailCategory.BANK -> R.drawable.widget_look_figure_bolt
    MailCategory.SOCIAL -> R.drawable.widget_look_figure_butterfly
    MailCategory.PROMO -> R.drawable.widget_look_figure_fox
    else -> R.drawable.widget_look_figure_plane
}

/** L'origami: a sheet with the count, a fan of three folds, or the whole accordion, from small to large. */
@Composable
internal fun OrigamiWidget(
    colors: WidgetColors,
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker,
) {
    val size = LocalSize.current
    val mails = important(data.mails)
    val kind = size.kind
    if (kind == WidgetSize.SMALL) {
        CountSheet(colors, data, intents)
        return
    }
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(colors.of { it.bg })
            .padding(8.dp),
    ) {
        val hasHeader = size.height >= headerFrom
        if (hasHeader) {
            Header(colors, data, intents, picker)
            Spacer(GlanceModifier.height(6.dp))
        }
        val place = GlanceModifier.fillMaxWidth().defaultWeight()
        when {
            mails.isEmpty() -> EmptySheet(colors, isLoaded, intents, place)
            kind == WidgetSize.MEDIUM -> Row(place) {
                val count = (size.width / panelWidth).toInt().coerceIn(2, PANELS)
                mails.take(count).forEachIndexed { index, mail ->
                    Panel(colors, mail, index, intents, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }

            else -> {
                val room = size.height - headerRoom - firstPleat
                val count = 1 + (room / otherPleat).toInt().coerceIn(1, MAX_PLEATS - 1)
                mails.take(count).forEachIndexed { index, mail ->
                    val pleat = if (index == 0) GlanceModifier.fillMaxWidth().height(firstPleat) else place
                    Pleat(colors, mail, index, intents, pleat)
                }
            }
        }
    }
}

/** The paper at [index] in the shape of [fold], filling its place. */
@Composable
private fun Paper(colors: WidgetColors, index: Int, fold: Fold) {
    Image(
        ImageProvider(fold.sheet),
        null,
        GlanceModifier.fillMaxSize(),
        contentScale = ContentScale.FillBounds,
        colorFilter = ColorFilter.tint(colors.of { it.fold(index).background }),
    )
    Shade(colors, index, fold)
}

@Composable
private fun Shade(colors: WidgetColors, index: Int, fold: Fold) {
    Image(
        ImageProvider(fold.shade),
        null,
        GlanceModifier.fillMaxSize(),
        contentScale = ContentScale.FillBounds,
        colorFilter = ColorFilter.tint(colors.of { lerp(it.fold(index).background, it.foldShade(index), SHADE) }),
    )
}

@Composable
private fun Figure(@DrawableRes figure: Int, size: Dp) {
    Image(ImageProvider(figure), null, GlanceModifier.size(size))
}

/** One pleat of the accordion. The first one is unfolded: it shows more of its mail. */
@Composable
private fun Pleat(colors: WidgetColors, mail: MessageListItem, index: Int, intents: WidgetIntents, modifier: GlanceModifier) {
    val text = colors.of { it.fold(index).content }
    val isFirst = index == 0
    Box(modifier.clickable(actionStartActivity(intents.openMessage(mail)))) {
        Paper(colors, index, if (index % 2 == 0) Fold.DOWN else Fold.UP)
        Row(
            GlanceModifier.fillMaxSize().padding(start = 24.dp, end = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.defaultWeight()) {
                Label(mail.displayName, text, size = if (isFirst) 14 else 15, bold = true)
                Label(mail.subject, text, size = if (isFirst) 18 else 13, bold = isFirst, maxLines = if (isFirst) 2 else 1)
            }
            Spacer(GlanceModifier.width(10.dp))
            Figure(figure(mail.category), if (isFirst) 64.dp else 32.dp)
        }
    }
}

/** One fold of the fan: the figure, who wrote, and about what. */
@Composable
private fun Panel(colors: WidgetColors, mail: MessageListItem, index: Int, intents: WidgetIntents, modifier: GlanceModifier) {
    val text = colors.of { it.fold(index).content }
    Box(modifier.clickable(actionStartActivity(intents.openMessage(mail)))) {
        Paper(colors, index, if (index % 2 == 0) Fold.LEFT else Fold.RIGHT)
        Column(
            GlanceModifier.fillMaxSize().padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Figure(figure(mail.category), 38.dp)
            Label(mail.displayName, text, size = 14, bold = true, align = TextAlign.Center)
            Label(mail.subject, text, size = 12, align = TextAlign.Center)
        }
    }
}

@Composable
private fun EmptySheet(colors: WidgetColors, isLoaded: Boolean, intents: WidgetIntents, modifier: GlanceModifier) {
    val text = colors.of { it.fold(TEAL).content }
    Box(modifier.clickable(actionStartActivity(intents.openApp)), contentAlignment = Alignment.Center) {
        Paper(colors, TEAL, Fold.DOWN)
        Label(if (isLoaded) "Rien de plié" else "Chargement…", text, size = 18, bold = true)
    }
}

/** The small widget: how many mails wait, on one sheet with a butterfly. */
@Composable
private fun CountSheet(colors: WidgetColors, data: WidgetMailData, intents: WidgetIntents) {
    val text = colors.of { it.fold(TEAL).content }
    Box(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(24.dp)
            .background(colors.of { it.fold(TEAL).background })
            .clickable(actionStartActivity(intents.openApp)),
    ) {
        Shade(colors, TEAL, Fold.RIGHT)
        Row(GlanceModifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Label(data.unreadCount.toString(), text, size = 32, bold = true)
                Label(if (data.unreadCount == 1) "non lu" else "non lus", text, size = 14, bold = true)
            }
            Figure(R.drawable.widget_look_figure_butterfly, 48.dp)
        }
    }
}
