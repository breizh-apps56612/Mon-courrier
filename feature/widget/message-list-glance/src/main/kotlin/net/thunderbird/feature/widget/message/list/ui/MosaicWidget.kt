package net.thunderbird.feature.widget.message.list.ui

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.actionStartActivity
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
import com.fsck.k9.ui.messagelist.MorningBrief
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R
import net.thunderbird.feature.widget.message.list.WidgetMailData

/** The variants of the Mosaïque style, as shown to Alexis on the design canvas. */
internal enum class MosaicStyle { DARK, LIGHT, ONE_COLOUR, HEADLINE, WORD_OF_THE_DAY }

/** Colours of one variant. */
private class MosaicColors(
    val background: Color,
    val ink: Color,
    val soft: Color,
    val row: Color,
    val categories: Map<MailCategory, Color>,
    val boxes: List<Color>,
    val selectedFrame: Color,
) {
    fun of(color: Color) = ColorProvider(color)
    fun category(category: MailCategory?) = ColorProvider(categories[category ?: MailCategory.PEOPLE] ?: ink)
}

private val vivid = mapOf(
    MailCategory.PEOPLE to Color(0xFF0F766E),
    MailCategory.BANK to Color(0xFFB45309),
    MailCategory.PARCELS to Color(0xFF1D4ED8),
    MailCategory.SOCIAL to Color(0xFF6D28D9),
    MailCategory.PROMO to Color(0xFFBE185D),
)
private val vividBoxes = listOf(Color(0xFF0F766E), Color(0xFF1D4ED8), Color(0xFFB45309), Color(0xFF6D28D9))
private val teal = mapOf(
    MailCategory.PEOPLE to Color(0xFF0B6E66),
    MailCategory.BANK to Color(0xFF0E8278),
    MailCategory.PARCELS to Color(0xFF095C55),
    MailCategory.SOCIAL to Color(0xFF12968A),
    MailCategory.PROMO to Color(0xFF07504A),
)
private val tealBoxes = listOf(Color(0xFF0B6E66), Color(0xFF0E8278), Color(0xFF095C55), Color(0xFF12968A))

private fun colorsOf(style: MosaicStyle): MosaicColors = when (style) {
    MosaicStyle.LIGHT -> MosaicColors(
        background = Color(0xFFF4F4F2),
        ink = Color(0xFF111827),
        soft = Color(0xFF4B5563),
        row = Color(0xFFFFFFFF),
        categories = vivid,
        boxes = vividBoxes,
        selectedFrame = Color(0xFF111827),
    )

    MosaicStyle.ONE_COLOUR -> MosaicColors(
        background = Color(0xFF000000),
        ink = Color(0xFFFFFFFF),
        soft = Color(0xFFC9E7E3),
        row = Color(0xFF0B1A18),
        categories = teal,
        boxes = tealBoxes,
        selectedFrame = Color(0xFFFFFFFF),
    )

    MosaicStyle.DARK, MosaicStyle.HEADLINE, MosaicStyle.WORD_OF_THE_DAY -> MosaicColors(
        background = Color(0xFF111827),
        ink = Color(0xFFFFFFFF),
        soft = Color(0xFFD1D5DB),
        row = Color(0xFF1F2937),
        categories = vivid,
        boxes = vividBoxes,
        selectedFrame = Color(0xFFFFFFFF),
    )
}

private val GAP = 3.dp
private val NARROW = 200.dp
private val SHORT = 150.dp
private val TALL = 260.dp
private val white = ColorProvider(Color.White)
private val sideOrder = listOf(MailCategory.BANK, MailCategory.PARCELS, MailCategory.SOCIAL, MailCategory.PROMO)
private val stripOrder = listOf(
    MailCategory.PEOPLE,
    MailCategory.BANK,
    MailCategory.PARCELS,
    MailCategory.SOCIAL,
    MailCategory.PROMO,
)

/**
 * Mosaïque: the widget in tiles. A header with the mailbox picker and the Assistant, Search and Write buttons,
 * the categories as tiles (Personnes in big), then each mail as a tile with its initial.
 * Small widget: the tiles only. The list of boxes opens in tiles too.
 */
@Composable
internal fun MosaicWidget(
    style: MosaicStyle,
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker,
    brief: MorningBrief.Brief? = null,
) {
    val colors = colorsOf(style)
    if (picker.isOpen) {
        BoxMenu(
            picker = picker,
            colors = BoxMenuColors(
                background = colors.of(colors.background),
                text = colors.of(colors.ink),
                soft = colors.of(colors.soft),
                tiles = colors.boxes.map { ColorProvider(it) to white },
                selectedFrame = colors.of(colors.selectedFrame),
                gap = 3,
            ),
            cornerRadius = 18,
            header = { Header(colors, intents, picker, data) },
        )
        return
    }
    if (style == MosaicStyle.WORD_OF_THE_DAY) {
        WordOfTheDay(colors, data, intents, picker, brief)
        return
    }
    val size = LocalSize.current
    val counts = data.unreadByCategory.toMap()
    val open = actionStartActivity(intents.openApp)
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(18.dp)
            .background(colors.of(colors.background)),
    ) {
        if (size.height >= SHORT && size.width >= NARROW) Header(colors, intents, picker, data)
        val tilesModifier = if (size.height >= TALL) {
            GlanceModifier.fillMaxWidth().height(150.dp)
        } else {
            GlanceModifier.fillMaxWidth().defaultWeight()
        }
        Box(GlanceModifier.fillMaxWidth().padding(start = GAP, end = GAP, top = GAP)) {
            if (style == MosaicStyle.HEADLINE && size.width >= NARROW) {
                HeadlineTiles(colors, data, counts, intents, open, tilesModifier)
            } else {
                CategoryTiles(colors, counts, open, tilesModifier, small = size.width < NARROW)
            }
        }
        if (size.height >= TALL) {
            val mails = if (style == MosaicStyle.HEADLINE) {
                val first = headline(data)
                data.mails.filter { it.uniqueId != first?.uniqueId }
            } else {
                data.mails
            }
            MailTiles(colors, mails, isLoaded, intents, GlanceModifier.fillMaxWidth().defaultWeight())
        }
    }
}

@Composable
private fun Header(colors: MosaicColors, intents: WidgetIntents, picker: BoxPicker, data: WidgetMailData) {
    Row(
        GlanceModifier.fillMaxWidth().height(52.dp).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picker.isEnabled) {
            BoxButton(picker, colors.of(colors.ink), GlanceModifier.defaultWeight(), size = 16)
        } else {
            Text(
                text = unreadLabel(data.unreadCount),
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(intents.openApp)),
                style = TextStyle(color = colors.of(colors.ink), fontSize = 16.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
        }
        HeaderTap(R.drawable.widget_look_spark, "Assistant", colors, actionStartActivity(intents.assistant))
        HeaderTap(R.drawable.widget_look_search, "Chercher", colors, actionStartActivity(intents.search))
        HeaderTap(R.drawable.widget_look_pen, "Écrire", colors, actionStartActivity(intents.compose))
    }
}

@Composable
private fun HeaderTap(@DrawableRes icon: Int, label: String, colors: MosaicColors, action: Action) {
    Box(GlanceModifier.size(44.dp).clickable(action), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(icon),
            label,
            GlanceModifier.size(20.dp),
            colorFilter = ColorFilter.tint(colors.of(colors.ink)),
        )
    }
}

/** Personnes in big on the left, the four other categories in small on the right. */
@Composable
private fun CategoryTiles(
    colors: MosaicColors,
    counts: Map<MailCategory, Int>,
    open: Action,
    modifier: GlanceModifier,
    small: Boolean,
) {
    Row(modifier) {
        CountTile(MailCategory.PEOPLE, counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight(), big = !small)
        Spacer(GlanceModifier.width(GAP))
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            sideOrder.chunked(2).forEachIndexed { index, pair ->
                if (index > 0) Spacer(GlanceModifier.height(GAP))
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    CountTile(pair[0], counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(GAP))
                    CountTile(pair[1], counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }
        }
    }
}

/** À la une: a big tile with the latest unread mail, and the five categories in a row under it. */
@Composable
private fun HeadlineTiles(
    colors: MosaicColors,
    data: WidgetMailData,
    counts: Map<MailCategory, Int>,
    intents: WidgetIntents,
    open: Action,
    modifier: GlanceModifier,
) {
    val first = headline(data)
    Column(modifier) {
        Column(
            GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .background(colors.category(first?.category))
                .clickable(if (first != null) actionStartActivity(intents.openMessage(first)) else open)
                .padding(10.dp),
        ) {
            TileText(
                if (first != null) "NON LU · ${first.displayDate}" else unreadLabel(data.unreadCount).uppercase(),
                11,
                bold = true,
            )
            Spacer(GlanceModifier.defaultWeight())
            if (first != null) {
                TileText(first.displayName, 13, bold = true)
                TileText(first.subject, 17, bold = true)
            } else {
                TileText(unreadLabel(data.unreadCount), 17, bold = true)
            }
        }
        Spacer(GlanceModifier.height(GAP))
        Row(GlanceModifier.fillMaxWidth().height(58.dp)) {
            stripOrder.forEachIndexed { index, category ->
                if (index > 0) Spacer(GlanceModifier.width(GAP))
                Column(
                    GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight()
                        .background(colors.category(category))
                        .clickable(open)
                        .padding(horizontal = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TileText((counts[category] ?: 0).toString(), 20, bold = true, center = true)
                    TileText(category.shortLabel(), 10, bold = true, center = true)
                }
            }
        }
    }
}

@Composable
private fun CountTile(
    category: MailCategory,
    counts: Map<MailCategory, Int>,
    colors: MosaicColors,
    open: Action,
    modifier: GlanceModifier,
    big: Boolean = false,
) {
    Column(
        modifier
            .background(colors.category(category))
            .clickable(open)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        TileText((counts[category] ?: 0).toString(), if (big) 34 else 20, bold = true)
        Spacer(GlanceModifier.defaultWeight())
        TileText(category.shortLabel(), if (big) 14 else 11, bold = true)
    }
}

@Composable
private fun MailTiles(
    colors: MosaicColors,
    mails: List<MessageListItem>,
    isLoaded: Boolean,
    intents: WidgetIntents,
    modifier: GlanceModifier,
) {
    Box(modifier.padding(GAP)) {
        if (mails.isEmpty()) {
            Text(
                text = if (isLoaded) "Aucun mail" else "Chargement…",
                modifier = GlanceModifier.fillMaxWidth().padding(12.dp),
                style = TextStyle(color = colors.of(colors.soft), fontSize = 14.sp),
            )
        } else {
            LazyColumn(GlanceModifier.fillMaxSize()) {
                items(mails, itemId = { it.uniqueId }) { item ->
                    Column(GlanceModifier.fillMaxWidth()) {
                        MailTile(item, colors, intents)
                        Spacer(GlanceModifier.height(GAP))
                    }
                }
            }
        }
    }
}

@Composable
private fun MailTile(item: MessageListItem, colors: MosaicColors, intents: WidgetIntents) {
    val unread = !item.isRead
    Row(
        GlanceModifier.fillMaxWidth().height(52.dp).clickable(actionStartActivity(intents.openMessage(item))),
    ) {
        Box(
            GlanceModifier.width(52.dp).fillMaxHeight().background(colors.category(item.category)),
            contentAlignment = Alignment.Center,
        ) {
            TileText(initialOf(item.displayName), 18, bold = true, center = true)
        }
        Spacer(GlanceModifier.width(GAP))
        Column(
            GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .background(colors.of(colors.row))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(GlanceModifier.fillMaxWidth()) {
                Text(
                    text = item.displayName,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = colors.of(colors.ink),
                        fontSize = 14.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = item.displayDate,
                    style = TextStyle(
                        color = colors.of(colors.soft),
                        fontSize = 12.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }
            Text(
                text = item.subject,
                style = TextStyle(color = colors.of(colors.soft), fontSize = 13.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TileText(text: String, size: Int, bold: Boolean = false, center: Boolean = false) {
    Text(
        text = text,
        style = TextStyle(
            color = white,
            fontSize = size.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            textAlign = if (center) TextAlign.Center else TextAlign.Start,
        ),
        maxLines = 1,
    )
}

/** The mail of the big tile in À la une: the latest unread one written by someone, else the latest unread. */
private fun headline(data: WidgetMailData): MessageListItem? =
    data.mails.firstOrNull { !it.isRead && it.category == MailCategory.PEOPLE } ?: data.mails.firstOrNull { !it.isRead }

private fun unreadLabel(count: Int): String = when (count) {
    0 -> "Tout est lu"
    1 -> "1 non lu"
    else -> "$count non lus"
}

private fun initialOf(name: String): String {
    val letter = name.firstOrNull { it.isLetterOrDigit() } ?: return "?"
    return letter.uppercaseChar().toString()
}

private val WITH_ACTIONS = 300.dp
private val briefTeal = ColorProvider(Color(0xFF0F766E))
private val briefPink = ColorProvider(Color(0xFFBE185D))
private val captionInk = ColorProvider(Color(0xFFF3F4F6))

private fun colorOf(kind: MorningBrief.Kind): ColorProvider = ColorProvider(
    when (kind) {
        MorningBrief.Kind.REPLY -> Color(0xFF6D28D9)
        MorningBrief.Kind.PAY -> Color(0xFFB45309)
        MorningBrief.Kind.PARCEL -> Color(0xFF1D4ED8)
        MorningBrief.Kind.MEETING -> Color(0xFF0E7490)
    },
)

@DrawableRes
private fun iconOf(kind: MorningBrief.Kind): Int = when (kind) {
    MorningBrief.Kind.REPLY -> R.drawable.widget_look_reply
    MorningBrief.Kind.PAY -> R.drawable.widget_look_euro
    MorningBrief.Kind.PARCEL -> R.drawable.widget_look_box
    MorningBrief.Kind.MEETING -> R.drawable.widget_look_clock
}

/** « ✦ TON COURRIER CE MATIN · 9:05 », or the day when the brief was written before today. */
private fun captionOf(brief: MorningBrief.Brief?): String {
    if (brief == null) return "✦ LE MOT DU JOUR"
    val made = Calendar.getInstance().apply { timeInMillis = brief.madeAt }
    val today = Calendar.getInstance()
    val time = SimpleDateFormat("H:mm", Locale.FRENCH).format(Date(brief.madeAt))
    val isToday = made.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
        made.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    if (!isToday) {
        return "✦ TON COURRIER · " + SimpleDateFormat("d MMM", Locale.FRENCH).format(Date(brief.madeAt)).uppercase() +
            " · $time"
    }
    val moment = when (made.get(Calendar.HOUR_OF_DAY)) {
        in 0..11 -> "CE MATIN"
        in 12..17 -> "CET APRÈS-MIDI"
        else -> "CE SOIR"
    }
    return "✦ TON COURRIER $moment · $time"
}

/**
 * Le mot du jour (design F chosen by Alexis): what matters in the mail in two or three sentences written by the AI of
 * the phone, the three useful actions under it, and a band for the adverts put aside.
 */
@Composable
private fun WordOfTheDay(
    colors: MosaicColors,
    data: WidgetMailData,
    intents: WidgetIntents,
    picker: BoxPicker,
    brief: MorningBrief.Brief?,
) {
    val size = LocalSize.current
    val open = actionStartActivity(intents.openApp)
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(18.dp)
            .background(colors.of(colors.background)),
    ) {
        if (size.height >= SHORT && size.width >= NARROW) Header(colors, intents, picker, data)
        Column(GlanceModifier.fillMaxWidth().defaultWeight().padding(GAP)) {
            Column(
                GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .background(briefTeal)
                    .clickable(open)
                    .padding(10.dp),
            ) {
                Text(
                    text = captionOf(brief),
                    style = TextStyle(color = captionInk, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.defaultWeight())
                val context = LocalContext.current
                val words = brief?.text ?: "Le mot du jour se prépare. Ouvre Mon Courrier une fois pour le lancer."
                AndroidRemoteViews(
                    RemoteViews(context.packageName, R.layout.widget_brief_text).apply {
                        setTextViewText(R.id.widget_brief_text, boldWords(words))
                    },
                    GlanceModifier.fillMaxWidth(),
                )
            }
            val actions = brief?.actions.orEmpty()
            if (size.height >= WITH_ACTIONS && actions.isNotEmpty()) {
                Spacer(GlanceModifier.height(GAP))
                Row(GlanceModifier.fillMaxWidth().height(84.dp)) {
                    actions.forEachIndexed { index, action ->
                        if (index > 0) Spacer(GlanceModifier.width(GAP))
                        val intent = if (action.kind == MorningBrief.Kind.REPLY) {
                            intents.replyReference(action.reference)
                        } else {
                            intents.openReference(action.reference)
                        }
                        Column(
                            GlanceModifier
                                .defaultWeight()
                                .fillMaxHeight()
                                .background(colorOf(action.kind))
                                .clickable(if (intent != null) actionStartActivity(intent) else open)
                                .padding(8.dp),
                        ) {
                            Image(
                                ImageProvider(iconOf(action.kind)),
                                action.title,
                                GlanceModifier.size(20.dp),
                                colorFilter = ColorFilter.tint(white),
                            )
                            Spacer(GlanceModifier.defaultWeight())
                            TileText(action.title, 13, bold = true)
                            Text(
                                text = action.detail,
                                style = TextStyle(color = captionInk, fontSize = 11.sp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            Spacer(GlanceModifier.height(GAP))
            val promos = brief?.promos ?: 0
            Row(
                GlanceModifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .background(briefPink)
                    .clickable(open)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        promos == 1 -> "1 promo rangée sans toi"
                        promos > 1 -> "$promos promos rangées sans toi"
                        else -> unreadLabel(data.unreadCount)
                    },
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(color = white, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Text(
                    text = "VOIR",
                    style = TextStyle(color = captionInk, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
            }
        }
    }
}

/** « Ton colis arrive **demain**. » : the words between ** are drawn in bold, the marks are removed. */
private fun boldWords(text: String): CharSequence {
    val out = SpannableStringBuilder()
    text.split("**").forEachIndexed { index, part ->
        val start = out.length
        out.append(part)
        if (index % 2 == 1 && part.isNotEmpty()) {
            out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    return out
}
