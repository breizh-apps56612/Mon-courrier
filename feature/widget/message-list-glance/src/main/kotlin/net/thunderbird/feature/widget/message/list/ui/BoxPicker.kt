package net.thunderbird.feature.widget.message.list.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import net.thunderbird.feature.widget.message.list.WidgetBoxAction
import net.thunderbird.feature.widget.message.list.WidgetMode
import net.thunderbird.feature.widget.message.list.WidgetModeAction

/** One mailbox the widget can show: every inbox together, or one address. */
internal data class BoxChoice(val key: String, val label: String, val unread: Int?)

/**
 * The mailbox picker of the widget. A widget cannot hold a real drop-down list, so the name of the box is a button:
 * a tap opens the list of boxes inside the widget, a tap on a box shows it and closes the list.
 */
internal data class BoxPicker(
    val current: String,
    val label: String,
    val choices: List<BoxChoice>,
    val isOpen: Boolean,
    val mode: WidgetMode = WidgetMode.THEME,
) {
    // With one address, "every box" and that address are the same: nothing to pick.
    val isEnabled: Boolean get() = choices.size > 2

    companion object {
        val NONE = BoxPicker("", "", emptyList(), false)
    }
}

internal val boxKey = ActionParameters.Key<String>("box")

internal fun toggleBoxMenu() = actionRunCallback<WidgetBoxAction>()

internal fun pickBox(key: String) = actionRunCallback<WidgetBoxAction>(actionParametersOf(boxKey to key))

/** The name of the shown box with its arrow; a tap opens or closes the list. */
@Composable
internal fun BoxButton(
    picker: BoxPicker,
    color: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
    size: Int = 14,
) {
    val arrow = if (picker.isOpen) "▴" else "▾"
    val tap = if (picker.isEnabled) GlanceModifier.clickable(toggleBoxMenu()) else GlanceModifier
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (picker.isEnabled) "${picker.label}  $arrow" else picker.label,
            modifier = tap.defaultWeight(),
            style = TextStyle(color = color, fontSize = size.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        ModeButton(picker.mode, color, size)
    }
}

/** « ⇆ Mot du jour »: a tap shows the next look of the widget. */
@Composable
internal fun ModeButton(mode: WidgetMode, color: ColorProvider, size: Int = 13) {
    Text(
        text = "⇆ ${mode.next.label}",
        modifier = GlanceModifier
            .clickable(actionRunCallback<WidgetModeAction>())
            .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        style = TextStyle(color = color, fontSize = (size - 2).coerceAtLeast(10).sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
    )
}

/** Colours of the open list, taken from the widget's own style. */
internal class BoxMenuColors(
    val background: ColorProvider,
    val text: ColorProvider,
    val soft: ColorProvider,
    // Colours of the tiles, used in turn: one tile per box.
    val tiles: List<Pair<ColorProvider, ColorProvider>>,
    // Frame of the tile of the box shown now.
    val selectedFrame: ColorProvider,
    val tileRadius: Int = 0,
    val gap: Int = 3,
)

/**
 * The open list of boxes, as tiles: one tile per box, two per row, with its unread count in big. It takes the
 * whole widget until a box is picked or the list is closed.
 */
@Composable
internal fun BoxMenu(
    picker: BoxPicker,
    colors: BoxMenuColors,
    cornerRadius: Int = 20,
    header: @Composable () -> Unit = { DefaultBoxMenuHeader(picker, colors) },
) {
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(cornerRadius.dp)
            .background(colors.background),
    ) {
        header()
        val rows = picker.choices.withIndex().chunked(2)
        LazyColumn(GlanceModifier.fillMaxSize().padding(horizontal = colors.gap.dp)) {
            items(rows, itemId = { row -> row.first().index.toLong() }) { row ->
                Column(GlanceModifier.fillMaxWidth()) {
                    Row(GlanceModifier.fillMaxWidth()) {
                        row.forEachIndexed { position, (index, choice) ->
                            if (position > 0) Spacer(GlanceModifier.width(colors.gap.dp))
                            BoxTile(choice, choice.key == picker.current, colors, index, GlanceModifier.defaultWeight())
                        }
                        if (row.size == 1) {
                            Spacer(GlanceModifier.width(colors.gap.dp))
                            Spacer(GlanceModifier.defaultWeight())
                        }
                    }
                    Spacer(GlanceModifier.height(colors.gap.dp))
                }
            }
        }
    }
}

@Composable
private fun DefaultBoxMenuHeader(picker: BoxPicker, colors: BoxMenuColors) {
    Row(
        GlanceModifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxButton(picker, colors.text, GlanceModifier.defaultWeight(), size = 16)
        Box(
            GlanceModifier.width(48.dp).height(44.dp).clickable(toggleBoxMenu()),
            contentAlignment = Alignment.Center,
        ) {
            Text("✕", style = TextStyle(color = colors.soft, fontSize = 18.sp, fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun BoxTile(choice: BoxChoice, selected: Boolean, colors: BoxMenuColors, index: Int, modifier: GlanceModifier) {
    val (back, fore) = colors.tiles[index % colors.tiles.size]
    val at = choice.label.indexOf('@')
    val name = if (at > 0) choice.label.substring(0, at) else choice.label
    val domain = if (at > 0) choice.label.substring(at) else ""
    // A widget has no borders: the frame of the shown box is a coloured box around the tile.
    Box(
        modifier
            .height(TILE_HEIGHT.dp)
            .cornerRadius(colors.tileRadius.dp)
            .background(if (selected) colors.selectedFrame else back)
            .clickable(pickBox(choice.key))
            .padding(if (selected) 3.dp else 0.dp),
    ) {
        Column(
            GlanceModifier
                .fillMaxSize()
                .cornerRadius(colors.tileRadius.dp)
                .background(back)
                .padding(10.dp),
        ) {
            Text(
                text = choice.unread?.toString() ?: "…",
                style = TextStyle(color = fore, fontSize = 28.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Spacer(GlanceModifier.defaultWeight())
            Text(
                text = name,
                style = TextStyle(color = fore, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            if (domain.isNotEmpty()) {
                Text(text = domain, style = TextStyle(color = fore, fontSize = 11.sp), maxLines = 1)
            }
        }
    }
}

private const val TILE_HEIGHT = 112
