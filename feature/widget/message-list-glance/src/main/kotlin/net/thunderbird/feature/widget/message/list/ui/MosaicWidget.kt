package net.thunderbird.feature.widget.message.list.ui

import android.graphics.Typeface
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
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
import net.thunderbird.feature.navigation.drawer.api.look.AiRole
import net.thunderbird.feature.navigation.drawer.api.look.LookPalette
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.ai
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R
import net.thunderbird.feature.widget.message.list.WidgetMailData

/** The variants of the Mosaïque style, as shown to Alexis on the design canvas. */
internal enum class MosaicStyle { DARK, LIGHT, ONE_COLOUR, HEADLINE, WORD_OF_THE_DAY }

/** Colours of one variant. */
private class MosaicColors(
    val background: ColorProvider,
    val ink: ColorProvider,
    val soft: ColorProvider,
    val row: ColorProvider,
    val categories: Map<MailCategory, MosaicPair>,
    val boxes: List<MosaicPair>,
    val selectedFrame: ColorProvider,
    val ai: Map<AiRole, MosaicPair>,
) {
    fun category(category: MailCategory?): MosaicPair =
        categories[category ?: MailCategory.PEOPLE] ?: MosaicPair(ink, background)

    fun ai(role: AiRole): MosaicPair = ai.getValue(role)
}

private class MosaicPair(val back: ColorProvider, val text: ColorProvider)

private fun plain(color: Color) = MosaicPair(ColorProvider(color), ColorProvider(Color.White))

/** The same tiles in the colours of the look of the app. */
private fun colorsOf(palette: LookPalette): MosaicColors {
    val colors = WidgetColors(palette)
    val categories = MailCategory.entries.associateWith { MosaicPair(colors.back(it), colors.text(it)) }
    return MosaicColors(
        background = colors.of { it.bg },
        ink = colors.of { it.ink },
        soft = colors.of { it.soft },
        row = colors.of { it.card },
        categories = categories,
        boxes = stripOrder.map { categories.getValue(it) },
        selectedFrame = colors.of { it.ink },
        ai = AiRole.entries.associateWith { role ->
            MosaicPair(
                colors.of { it.ai(palette.look, role).background },
                colors.of { it.ai(palette.look, role).content },
            )
        },
    )
}

private val classicAi = mapOf(
    AiRole.SAY to plain(Color(0xFF0F766E)),
    AiRole.WARN to plain(Color(0xFFBE185D)),
    AiRole.REPLY to plain(Color(0xFF6D28D9)),
    AiRole.DAY to plain(Color(0xFF1D4ED8)),
    AiRole.CLOCK to plain(Color(0xFFB45309)),
    AiRole.QUIET to plain(Color(0xFF0E7490)),
)

private val vivid = mapOf(
    MailCategory.PEOPLE to Color(0xFF0F766E),
    MailCategory.BANK to Color(0xFFB45309),
    MailCategory.PARCELS to Color(0xFF1D4ED8),
    MailCategory.SERVICES to Color(0xFF475569),
    MailCategory.SOCIAL to Color(0xFF6D28D9),
    MailCategory.PROMO to Color(0xFFBE185D),
)
private val vividBoxes = listOf(Color(0xFF0F766E), Color(0xFF1D4ED8), Color(0xFFB45309), Color(0xFF6D28D9))
private val teal = mapOf(
    MailCategory.PEOPLE to Color(0xFF0B6E66),
    MailCategory.BANK to Color(0xFF0E8278),
    MailCategory.PARCELS to Color(0xFF095C55),
    MailCategory.SERVICES to Color(0xFF14645C),
    MailCategory.SOCIAL to Color(0xFF12968A),
    MailCategory.PROMO to Color(0xFF07504A),
)
private val tealBoxes = listOf(Color(0xFF0B6E66), Color(0xFF0E8278), Color(0xFF095C55), Color(0xFF12968A))

private fun colorsOf(style: MosaicStyle): MosaicColors = when (style) {
    MosaicStyle.LIGHT -> MosaicColors(
        background = ColorProvider(Color(0xFFF4F4F2)),
        ink = ColorProvider(Color(0xFF111827)),
        soft = ColorProvider(Color(0xFF4B5563)),
        row = ColorProvider(Color(0xFFFFFFFF)),
        categories = vivid.mapValues { plain(it.value) },
        boxes = vividBoxes.map(::plain),
        selectedFrame = ColorProvider(Color(0xFF111827)),
        ai = classicAi,
    )

    MosaicStyle.ONE_COLOUR -> MosaicColors(
        background = ColorProvider(Color(0xFF000000)),
        ink = ColorProvider(Color(0xFFFFFFFF)),
        soft = ColorProvider(Color(0xFFC9E7E3)),
        row = ColorProvider(Color(0xFF0B1A18)),
        categories = teal.mapValues { plain(it.value) },
        boxes = tealBoxes.map(::plain),
        selectedFrame = ColorProvider(Color(0xFFFFFFFF)),
        ai = classicAi,
    )

    MosaicStyle.DARK, MosaicStyle.HEADLINE, MosaicStyle.WORD_OF_THE_DAY -> MosaicColors(
        background = ColorProvider(Color(0xFF111827)),
        ink = ColorProvider(Color(0xFFFFFFFF)),
        soft = ColorProvider(Color(0xFFD1D5DB)),
        row = ColorProvider(Color(0xFF1F2937)),
        categories = vivid.mapValues { plain(it.value) },
        boxes = vividBoxes.map(::plain),
        selectedFrame = ColorProvider(Color(0xFFFFFFFF)),
        ai = classicAi,
    )
}

private val GAP = 3.dp
private val NARROW = 200.dp
private val SHORT = 150.dp
private val TALL = 260.dp
private val ROOMY = 200.dp
private val sideOrder = listOf(MailCategory.BANK, MailCategory.PARCELS, MailCategory.SOCIAL, MailCategory.PROMO)
private val smallOrder = listOf(MailCategory.PEOPLE, MailCategory.BANK, MailCategory.PARCELS, MailCategory.PROMO)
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
    // Aux couleurs du thème de l'appli ; ses propres couleurs avec l'aspect Classique.
    val colors = LookStore.palette?.let(::colorsOf) ?: colorsOf(style)
    if (picker.isOpen) {
        BoxMenu(
            picker = picker,
            colors = BoxMenuColors(
                background = colors.background,
                text = colors.ink,
                soft = colors.soft,
                tiles = colors.boxes.map { it.back to it.text },
                selectedFrame = colors.selectedFrame,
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
            .background(colors.background),
    ) {
        val hasHeader = size.height >= SHORT && size.width >= NARROW
        if (hasHeader) Header(colors, intents, picker, data)
        val isTall = size.height >= TALL
        // La hauteur se donne au cadre des tuiles : une part de la place (defaultWeight) ne vaut que dans la colonne.
        val frame = if (isTall) {
            GlanceModifier.fillMaxWidth().height(150.dp).padding(start = GAP, end = GAP, top = GAP)
        } else {
            GlanceModifier.fillMaxWidth().defaultWeight().padding(GAP)
        }
        val tilesModifier = GlanceModifier.fillMaxSize()
        Box(frame) {
            if (style == MosaicStyle.HEADLINE && size.width >= NARROW) {
                HeadlineTiles(colors, data, counts, intents, open, tilesModifier)
            } else {
                CategoryTiles(
                    colors, counts, open, tilesModifier,
                    small = size.width < NARROW,
                    tight = hasHeader && size.height < ROOMY,
                )
            }
        }
        if (isTall) {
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
        GlanceModifier.fillMaxWidth().height(HEADER_HEIGHT).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxButton(picker, colors.ink, GlanceModifier.defaultWeight(), size = 16)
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
            colorFilter = ColorFilter.tint(colors.ink),
        )
    }
}

/** Personnes in big on the left, the four other categories in small on the right; four equal tiles in a [small] one. */
@Composable
private fun CategoryTiles(
    colors: MosaicColors,
    counts: Map<MailCategory, Int>,
    open: Action,
    modifier: GlanceModifier,
    small: Boolean,
    tight: Boolean,
) {
    if (small) {
        // Quatre tuiles égales : avec cinq, les noms n'ont plus la place de s'écrire.
        Column(modifier) {
            smallOrder.chunked(2).forEachIndexed { index, pair ->
                if (index > 0) Spacer(GlanceModifier.height(GAP))
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    CountTile(pair[0], counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(GAP))
                    CountTile(pair[1], counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }
        }
        return
    }
    Row(modifier) {
        CountTile(MailCategory.PEOPLE, counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight(), big = true)
        Spacer(GlanceModifier.width(GAP))
        Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
            sideOrder.chunked(2).forEachIndexed { index, pair ->
                if (index > 0) Spacer(GlanceModifier.height(GAP))
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    CountTile(pair[0], counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight(), tight = tight)
                    Spacer(GlanceModifier.width(GAP))
                    CountTile(pair[1], counts, colors, open, GlanceModifier.defaultWeight().fillMaxHeight(), tight = tight)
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
    val text = colors.category(first?.category).text
    Column(modifier) {
        Column(
            GlanceModifier
                .fillMaxWidth()
                .defaultWeight()
                .background(colors.category(first?.category).back)
                .clickable(if (first != null) actionStartActivity(intents.openMessage(first)) else open)
                .padding(10.dp),
        ) {
            TileText(
                if (first != null) "NON LU · ${first.displayDate}" else unreadLabel(data.unreadCount).uppercase(),
                text,
                11,
                bold = true,
            )
            Spacer(GlanceModifier.defaultWeight())
            if (first != null) {
                TileText(first.displayName, text, 13, bold = true)
                TileText(first.subject, text, 17, bold = true)
            } else {
                TileText(unreadLabel(data.unreadCount), text, 17, bold = true)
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
                        .background(colors.category(category).back)
                        .clickable(open)
                        .padding(horizontal = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TileText((counts[category] ?: 0).toString(), colors.category(category).text, 20, bold = true, center = true)
                    TileText(category.shortLabel(), colors.category(category).text, 10, bold = true, center = true)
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
    tight: Boolean = false,
) {
    Column(
        modifier
            .background(colors.category(category).back)
            .clickable(open)
            .padding(horizontal = 8.dp, vertical = if (tight) 2.dp else 6.dp),
    ) {
        TileText((counts[category] ?: 0).toString(), colors.category(category).text, if (big) 34 else 20, bold = true)
        Spacer(GlanceModifier.defaultWeight())
        TileText(category.shortLabel(), colors.category(category).text, if (big) 14 else 11, bold = true)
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
                style = TextStyle(color = colors.soft, fontSize = 14.sp),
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
            GlanceModifier.width(52.dp).fillMaxHeight().background(colors.category(item.category).back),
            contentAlignment = Alignment.Center,
        ) {
            TileText(initialOf(item.displayName), colors.category(item.category).text, 18, bold = true, center = true)
        }
        Spacer(GlanceModifier.width(GAP))
        Column(
            GlanceModifier
                .defaultWeight()
                .fillMaxHeight()
                .background(colors.row)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(GlanceModifier.fillMaxWidth()) {
                Text(
                    text = item.displayName,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(8.dp))
                Text(
                    text = item.displayDate,
                    style = TextStyle(
                        color = colors.soft,
                        fontSize = 12.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }
            Text(
                text = item.subject,
                style = TextStyle(color = colors.soft, fontSize = 13.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TileText(text: String, color: ColorProvider, size: Int, bold: Boolean = false, center: Boolean = false) {
    Text(
        text = text,
        style = TextStyle(
            color = color,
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
private val HEADER_HEIGHT = 52.dp
private val ACTIONS_HEIGHT = 84.dp
private val BAND_HEIGHT = 46.dp

/** Around the sentence: the gaps, the padding of the tile and its caption. */
private val TEXT_MARGINS = 42.dp

/** One line of the sentence: 17 sp, spaced by 1.15. */
private val LINE_HEIGHT = 23.dp
private const val MAX_LINES = 7

private fun roleOf(kind: MorningBrief.Kind): AiRole = when (kind) {
    MorningBrief.Kind.REPLY -> AiRole.REPLY
    MorningBrief.Kind.PAY -> AiRole.CLOCK
    MorningBrief.Kind.PARCEL -> AiRole.DAY
    MorningBrief.Kind.MEETING -> AiRole.QUIET
}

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
    val say = colors.ai(AiRole.SAY)
    val band = colors.ai(AiRole.WARN)
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(18.dp)
            .background(colors.background),
    ) {
        val hasHeader = size.height >= SHORT && size.width >= NARROW
        if (hasHeader) Header(colors, intents, picker, data)
        val actions = brief?.actions.orEmpty()
        val hasActions = size.height >= WITH_ACTIONS && actions.isNotEmpty()
        // Dans un petit widget, toute la place va à la phrase.
        val hasBand = size.height >= ROOMY
        Column(GlanceModifier.fillMaxWidth().defaultWeight().padding(GAP)) {
            Column(
                GlanceModifier
                    .fillMaxWidth()
                    .defaultWeight()
                    .background(say.back)
                    .clickable(open)
                    .padding(10.dp),
            ) {
                Text(
                    text = captionOf(brief),
                    style = TextStyle(color = say.text, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.defaultWeight())
                val context = LocalContext.current
                val words = brief?.text ?: "Le mot du jour se prépare. Ouvre Mon Courrier une fois pour le lancer."
                AndroidRemoteViews(
                    RemoteViews(context.packageName, R.layout.widget_brief_text).apply {
                        setTextViewText(R.id.widget_brief_text, boldWords(words))
                        colorBriefText()
                        var room = size.height - TEXT_MARGINS
                        if (hasHeader) room -= HEADER_HEIGHT
                        if (hasActions) room -= ACTIONS_HEIGHT + GAP
                        if (hasBand) room -= BAND_HEIGHT + GAP
                        val line = LINE_HEIGHT * context.resources.configuration.fontScale
                        setInt(R.id.widget_brief_text, "setMaxLines", (room / line).toInt().coerceIn(1, MAX_LINES))
                    },
                    GlanceModifier.fillMaxWidth(),
                )
            }
            if (hasActions) {
                Spacer(GlanceModifier.height(GAP))
                Row(GlanceModifier.fillMaxWidth().height(ACTIONS_HEIGHT)) {
                    actions.forEachIndexed { index, action ->
                        if (index > 0) Spacer(GlanceModifier.width(GAP))
                        val pair = colors.ai(roleOf(action.kind))
                        val intent = if (action.kind == MorningBrief.Kind.REPLY) {
                            intents.replyReference(action.reference)
                        } else {
                            intents.openReference(action.reference)
                        }
                        Column(
                            GlanceModifier
                                .defaultWeight()
                                .fillMaxHeight()
                                .background(pair.back)
                                .clickable(if (intent != null) actionStartActivity(intent) else open)
                                .padding(8.dp),
                        ) {
                            Image(
                                ImageProvider(iconOf(action.kind)),
                                action.title,
                                GlanceModifier.size(20.dp),
                                colorFilter = ColorFilter.tint(pair.text),
                            )
                            Spacer(GlanceModifier.defaultWeight())
                            TileText(action.title, pair.text, 13, bold = true)
                            Text(
                                text = action.detail,
                                style = TextStyle(color = pair.text, fontSize = 11.sp),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
            if (hasBand) {
                Spacer(GlanceModifier.height(GAP))
                val promos = brief?.promos ?: 0
                Row(
                    GlanceModifier
                        .fillMaxWidth()
                        .height(BAND_HEIGHT)
                        .background(band.back)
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
                        style = TextStyle(color = band.text, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                    Text(
                        text = "VOIR",
                        style = TextStyle(color = band.text, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** The sentence is an Android view, not a Glance one: its colour is given here, for the light and the dark mode. */
private fun RemoteViews.colorBriefText() {
    val palette = LookStore.palette ?: return
    val day = palette.light.ai(palette.look, AiRole.SAY).content.toArgb()
    val night = palette.dark.ai(palette.look, AiRole.SAY).content.toArgb()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        setColorInt(R.id.widget_brief_text, "setTextColor", day, night)
    } else {
        setTextColor(R.id.widget_brief_text, day)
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
