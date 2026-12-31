package net.thunderbird.feature.widget.message.list.ui

import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColor
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.fsck.k9.ui.messagelist.MailCategory
import com.fsck.k9.ui.messagelist.WidgetDays
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookPalette
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R
import net.thunderbird.feature.widget.message.list.WidgetMailData

internal val SMALL_WIDTH = 200.dp
internal val SMALL_HEIGHT = 110.dp
internal val LARGE_HEIGHT = 230.dp
private val LINE = 3.dp
private val categoryOrder = listOf(
    MailCategory.PEOPLE,
    MailCategory.BANK,
    MailCategory.PARCELS,
    MailCategory.SOCIAL,
    MailCategory.PROMO,
)

/** The colours of a look, light and dark together: the home screen picks the right one by itself. */
internal class WidgetColors(private val palette: LookPalette) {
    fun of(pick: (LookColors) -> Color): ColorProvider =
        DayNightColor(day = pick(palette.light), night = pick(palette.dark))

    fun back(category: MailCategory?) = of { it.pair(category).background }

    fun text(category: MailCategory?) = of { it.pair(category).content }

    private fun LookColors.pair(category: MailCategory?): LookPair = category(category?.name)
}

/** The widget of each look, for three sizes: small, medium and large. */
@Composable
internal fun LookWidget(
    palette: LookPalette,
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker = BoxPicker.NONE,
    days: List<WidgetDays.Event> = emptyList(),
) {
    val colors = WidgetColors(palette)
    if (picker.isOpen) {
        BoxMenu(
            picker,
            BoxMenuColors(
                background = colors.of { it.bg },
                text = colors.of { it.ink },
                soft = colors.of { it.soft },
                tiles = categoryOrder.map { colors.back(it) to colors.text(it) },
                selectedFrame = colors.of { it.ink },
                tileRadius = if (palette.look.isSquare) 0 else 18,
                gap = if (palette.look.isSquare) 3 else 6,
            ),
            cornerRadius = if (palette.look.isSquare) 20 else 26,
        )
        return
    }
    when (palette.look) {
        Look.CASIERS -> CasiersWidget(colors, data, isLoaded, intents, picker)
        Look.PAYSAGE -> PaysageWidget(colors, data, isLoaded, intents, picker)
        Look.CADRAN -> CadranWidget(colors, data, intents, picker, days)
        Look.MOSAIQUE -> MosaiqueWidget(colors, data, isLoaded, intents, picker)
        Look.ORIGAMI -> OrigamiWidget(colors, data, isLoaded, intents, picker)
        Look.UN_PAR_UN, Look.CLASSIC -> UnParUnWidget(colors, data, isLoaded, intents, picker)
    }
}

@Composable
private fun CasiersWidget(
    colors: WidgetColors,
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker,
) {
    val size = LocalSize.current
    val counts = data.unreadByCategory.toMap()
    val open = GlanceModifier.clickable(actionStartActivity(intents.openApp))
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(20.dp)
            .background(colors.of { it.rule }),
    ) {
        when {
            size.width < SMALL_WIDTH -> {
                CategoryCell(MailCategory.PEOPLE, counts, colors, open.fillMaxWidth().defaultWeight(), big = true)
                Spacer(GlanceModifier.height(LINE))
                Row(open.fillMaxWidth().defaultWeight()) {
                    CategoryCell(MailCategory.BANK, counts, colors, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(LINE))
                    CategoryCell(MailCategory.PARCELS, counts, colors, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }

            size.height < LARGE_HEIGHT -> {
                CategoryStrip(counts, colors, open.fillMaxWidth().defaultWeight())
                if (size.height >= SMALL_HEIGHT) {
                    Spacer(GlanceModifier.height(LINE))
                    Box(GlanceModifier.fillMaxWidth().background(colors.of { it.bg })) {
                        val latest = data.mails.firstOrNull()
                        if (latest == null) EmptyText(isLoaded, colors) else CasierRow(latest, colors, intents)
                    }
                }
            }

            else -> {
                Row(
                    GlanceModifier
                        .fillMaxWidth()
                        .background(colors.of { it.bg })
                        .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(GlanceModifier.defaultWeight()) {
                        BoxButton(picker, colors.of { it.soft }, GlanceModifier.fillMaxWidth(), size = 13)
                        Label(unreadText(data), colors.of { it.ink }, open, 22, bold = true)
                    }
                    IconTap(R.drawable.widget_look_spark, "Assistant", colors.of { it.ink }, intents.assistant)
                    IconTap(R.drawable.widget_look_search, "Chercher", colors.of { it.ink }, intents.search)
                    IconTap(R.drawable.widget_look_pen, "Écrire", colors.of { it.ink }, intents.compose)
                }
                Spacer(GlanceModifier.height(LINE))
                CategoryStrip(counts, colors, open.fillMaxWidth().height(64.dp))
                Spacer(GlanceModifier.height(LINE))
                Mails(data.mails, isLoaded, colors, GlanceModifier.fillMaxWidth().defaultWeight()) {
                    CasierRow(it, colors, intents)
                }
            }
        }
    }
}

@Composable
private fun CategoryStrip(counts: Map<MailCategory, Int>, colors: WidgetColors, modifier: GlanceModifier) {
    Row(modifier) {
        categoryOrder.forEachIndexed { index, category ->
            Row(GlanceModifier.defaultWeight().fillMaxHeight()) {
                CategoryCell(category, counts, colors, GlanceModifier.defaultWeight().fillMaxHeight())
                if (index < categoryOrder.lastIndex) Spacer(GlanceModifier.width(LINE))
            }
        }
    }
}

@Composable
private fun CategoryCell(
    category: MailCategory,
    counts: Map<MailCategory, Int>,
    colors: WidgetColors,
    modifier: GlanceModifier,
    big: Boolean = false,
) {
    Column(
        modifier.background(colors.back(category)).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Label((counts[category] ?: 0).toString(), colors.text(category), size = if (big) 34 else 22, bold = true)
        Label(category.shortLabel(), colors.text(category), size = if (big) 13 else 11, bold = true)
    }
}

@Composable
private fun CasierRow(item: MessageListItem, colors: WidgetColors, intents: WidgetIntents) {
    Row(
        GlanceModifier.fillMaxWidth().height(54.dp).clickable(actionStartActivity(intents.openMessage(item))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            GlanceModifier.width(58.dp).fillMaxHeight().background(colors.back(item.category)),
            contentAlignment = Alignment.Center,
        ) {
            Label(item.displayDate, colors.text(item.category), size = 12, bold = true)
        }
        Column(GlanceModifier.defaultWeight().padding(horizontal = 12.dp)) {
            Label(item.displayName, colors.of { it.ink }, size = 14, bold = !item.isRead)
            Label(item.subject, colors.of { it.soft }, size = 13)
        }
    }
}

@Composable
private fun UnParUnWidget(
    colors: WidgetColors,
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker,
) {
    val size = LocalSize.current
    val open = GlanceModifier.clickable(actionStartActivity(intents.openApp))
    // Le premier mail non lu, écrit par quelqu'un si possible : c'est la carte du dessus.
    val first = data.mails.firstOrNull { !it.isRead && it.category == MailCategory.PEOPLE }
        ?: data.mails.firstOrNull { !it.isRead }
    val isLarge = size.height >= LARGE_HEIGHT && size.width >= SMALL_WIDTH
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(26.dp)
            .background(colors.of { it.bg })
            .padding(10.dp),
    ) {
        if (isLarge) {
            Row(GlanceModifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight()) {
                        BoxButton(picker, colors.of { it.soft }, GlanceModifier.fillMaxWidth(), size = 13)
                        Label(unreadText(data), colors.of { it.ink }, open, 22, bold = true)
                    }
                IconTap(R.drawable.widget_look_spark, "Assistant", colors.of { it.ink }, intents.assistant)
                IconTap(R.drawable.widget_look_search, "Chercher", colors.of { it.ink }, intents.search)
                Box(GlanceModifier.cornerRadius(16.dp).background(colors.of { it.accent })) {
                    IconTap(R.drawable.widget_look_pen, "Écrire", colors.of { it.onAccent }, intents.compose)
                }
            }
            Spacer(GlanceModifier.height(8.dp))
        }
        val cardModifier = if (isLarge) GlanceModifier.fillMaxWidth() else GlanceModifier.fillMaxSize()
        when {
            size.width < SMALL_WIDTH || size.height < SMALL_HEIGHT -> SmallCard(colors, data, first, open)
            first == null -> Column(
                open.then(cardModifier).cornerRadius(20.dp).background(colors.of { it.card }).padding(16.dp),
            ) {
                Label(
                    if (isLoaded) "Tout est lu" else "Chargement…",
                    colors.of { it.ink },
                    size = 18,
                    bold = true,
                )
            }

            else -> MailCard(first, colors, intents, cardModifier)
        }
        if (isLarge) {
            Spacer(GlanceModifier.height(4.dp))
            Mails(
                mails = data.mails.filter { it.uniqueId != first?.uniqueId },
                isLoaded = isLoaded,
                colors = colors,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) { PlainRow(it, colors, intents) }
        }
    }
}

@Composable
private fun SmallCard(colors: WidgetColors, data: WidgetMailData, first: MessageListItem?, modifier: GlanceModifier) {
    Column(
        modifier.fillMaxSize().cornerRadius(20.dp).background(colors.of { it.card }).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(unreadText(data), colors.of { it.ink }, size = 20, bold = true)
        if (first != null) Label(first.displayName, colors.of { it.soft }, size = 14)
    }
}

@Composable
private fun MailCard(item: MessageListItem, colors: WidgetColors, intents: WidgetIntents, modifier: GlanceModifier) {
    Column(
        modifier
            .cornerRadius(20.dp)
            .background(colors.of { it.card })
            .clickable(actionStartActivity(intents.openMessage(item)))
            .padding(14.dp),
    ) {
        Label("${item.displayName}, ${item.displayDate}", colors.of { it.ink }, size = 13, bold = true)
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Label(item.subject, colors.of { it.ink }, size = 18, bold = true)
                Label(item.preview, colors.of { it.soft }, size = 13)
            }
            Spacer(GlanceModifier.width(10.dp))
            Box(GlanceModifier.cornerRadius(16.dp).background(colors.of { it.primary })) {
                IconTap(R.drawable.widget_look_reply, "Répondre", colors.of { it.onPrimary }, intents.reply(item))
            }
        }
    }
}

@Composable
private fun PlainRow(item: MessageListItem, colors: WidgetColors, intents: WidgetIntents) {
    Column(
        GlanceModifier
            .fillMaxWidth()
            .clickable(actionStartActivity(intents.openMessage(item)))
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(item.displayName, colors.of { it.ink }, GlanceModifier.defaultWeight(), 14, bold = !item.isRead)
            Spacer(GlanceModifier.width(6.dp))
            Label(item.displayDate, colors.of { it.soft }, size = 12)
        }
        Label(item.subject, colors.of { if (item.isRead) it.soft else it.ink }, size = 13)
    }
}

@Composable
private fun Mails(
    mails: List<MessageListItem>,
    isLoaded: Boolean,
    colors: WidgetColors,
    modifier: GlanceModifier,
    row: @Composable (MessageListItem) -> Unit,
) {
    Box(modifier.background(colors.of { it.bg })) {
        if (mails.isEmpty()) {
            EmptyText(isLoaded, colors)
        } else {
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(mails, itemId = { it.uniqueId }) { row(it) }
            }
        }
    }
}

@Composable
private fun EmptyText(isLoaded: Boolean, colors: WidgetColors) {
    Label(
        text = if (isLoaded) "Aucun mail" else "Chargement…",
        color = colors.of { it.soft },
        modifier = GlanceModifier.fillMaxWidth().padding(16.dp),
        size = 14,
    )
}

@Composable
internal fun Label(
    text: String,
    color: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
    size: Int = 14,
    bold: Boolean = false,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = size.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            textAlign = align,
        ),
        maxLines = maxLines,
    )
}

@Composable
internal fun IconTap(@DrawableRes icon: Int, label: String, color: ColorProvider, intent: Intent, size: Dp = 22.dp) {
    Box(
        GlanceModifier.size(44.dp).clickable(actionStartActivity(intent)),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(icon), label, GlanceModifier.size(size), colorFilter = ColorFilter.tint(color))
    }
}

internal fun unreadText(data: WidgetMailData): String {
    val count = when (data.unreadCount) {
        0 -> "Tout est lu"
        1 -> "1 non lu"
        else -> "${data.unreadCount} non lus"
    }
    return count
}
