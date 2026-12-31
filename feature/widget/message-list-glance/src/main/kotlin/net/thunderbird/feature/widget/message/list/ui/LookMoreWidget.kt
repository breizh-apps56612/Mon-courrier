package net.thunderbird.feature.widget.message.list.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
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
import androidx.glance.unit.ColorProvider
import com.fsck.k9.ui.messagelist.MailCategory
import com.fsck.k9.ui.messagelist.WidgetDays
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R
import net.thunderbird.feature.widget.message.list.WidgetMailData

/*
 * The widgets of Le paysage, Le cadran and La mosaïque: each one is a small copy of the home screen of its look, in
 * three sizes. A container of a widget holds ten elements at most.
 */

internal enum class WidgetSize { SMALL, MEDIUM, LARGE }

internal val DpSize.kind: WidgetSize
    get() = when {
        width < SMALL_WIDTH || height < SMALL_HEIGHT -> WidgetSize.SMALL
        height < LARGE_HEIGHT -> WidgetSize.MEDIUM
        else -> WidgetSize.LARGE
    }

/** The mails that matter most first: someone wrote, then the other unread mails, the adverts, and what was read. */
internal fun important(mails: List<MessageListItem>): List<MessageListItem> = mails.sortedBy { mail ->
    val isAd = mail.category == MailCategory.PROMO || mail.category == MailCategory.SOCIAL
    when {
        mail.isRead -> 3
        mail.category == MailCategory.PEOPLE -> 0
        isAd -> 2
        else -> 1
    }
}

/** The name of the box, the count and the shortcuts, at the top of a large widget. */
@Composable
internal fun Header(
    colors: WidgetColors,
    data: WidgetMailData,
    intents: WidgetIntents,
    picker: BoxPicker,
    title: String = unreadText(data),
) {
    Row(GlanceModifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(GlanceModifier.defaultWeight()) {
            BoxButton(picker, colors.of { it.soft }, GlanceModifier.fillMaxWidth(), size = 13)
            Label(
                title,
                colors.of { it.ink },
                GlanceModifier.clickable(actionStartActivity(intents.openApp)),
                20,
                bold = true,
            )
        }
        IconTap(R.drawable.widget_look_spark, "Assistant", colors.of { it.ink }, intents.assistant)
        IconTap(R.drawable.widget_look_search, "Chercher", colors.of { it.ink }, intents.search)
        Box(GlanceModifier.cornerRadius(16.dp).background(colors.of { it.accent })) {
            IconTap(R.drawable.widget_look_pen, "Écrire", colors.of { it.onAccent }, intents.compose)
        }
    }
}

// --- Le paysage

private const val HILLS = 4
private const val CALM = 3
private val hillHeight = 58.dp
private val waveHeight = 16.dp

private fun LookColors.hill(place: Int): LookPair = if (place < HILLS) scene[place] else scene.last()

/** Le paysage: the sky with the count, then a hill for each mail, the most important one on the nearest. */
@Composable
internal fun PaysageWidget(
    colors: WidgetColors,
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker,
) {
    val size = LocalSize.current
    val kind = size.kind
    val sky = if (kind == WidgetSize.LARGE) 96.dp else 62.dp
    val room = ((size.height - sky) / hillHeight).toInt().coerceIn(1, HILLS)
    val mails = important(data.mails).take(if (kind == WidgetSize.SMALL) 1 else room).reversed()
    val open = actionStartActivity(intents.openApp)
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(26.dp)
            .background(colors.of { it.bg }),
    ) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight().padding(start = 8.dp, end = 8.dp, top = 8.dp).clickable(open)) {
            if (kind == WidgetSize.LARGE) {
                Header(colors, data, intents, picker, unreadText(data) + weather(data.unreadCount))
            } else {
                Label(unreadText(data), colors.of { it.ink }, GlanceModifier.padding(start = 8.dp), 20, bold = true)
            }
        }
        if (mails.isEmpty()) {
            val text = if (isLoaded) "Rien à l'horizon" else "Chargement…"
            Hill(colors, HILLS, isFirst = true, null, text, "", open)
        }
        mails.forEachIndexed { index, mail ->
            Hill(
                colors = colors,
                place = index + HILLS + 1 - mails.size,
                isFirst = index == 0,
                behind = index + HILLS - mails.size,
                name = mail.displayName,
                subject = mail.subject,
                action = actionStartActivity(intents.openMessage(mail)),
            )
        }
    }
}

private fun weather(unread: Int): String = when {
    unread == 0 -> ", grand beau"
    unread <= CALM -> ", temps calme"
    else -> ""
}

/** One hill: its wavy top over what is [behind] it (the sky and the sun for the first one), then the mail. */
@Composable
@Suppress("LongParameterList")
private fun Hill(
    colors: WidgetColors,
    place: Int,
    isFirst: Boolean,
    behind: Int?,
    name: String,
    subject: String,
    action: Action,
) {
    val ground = colors.of { it.hill(place).background }
    val text = colors.of { it.hill(place).content }
    // La plus proche touche le bas du widget : son texte garde un peu d'air.
    val bottom = if (place == HILLS) 8.dp else 0.dp
    Column(GlanceModifier.fillMaxWidth().clickable(action)) {
        Box(
            GlanceModifier
                .fillMaxWidth()
                .height(if (isFirst) 34.dp else waveHeight)
                .background(if (isFirst || behind == null) colors.of { it.bg } else colors.of { it.hill(behind).background }),
            contentAlignment = Alignment.BottomStart,
        ) {
            if (isFirst) {
                Row(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.End, verticalAlignment = Alignment.Bottom) {
                    Image(
                        ImageProvider(R.drawable.widget_look_sun),
                        null,
                        GlanceModifier.size(34.dp),
                        colorFilter = ColorFilter.tint(colors.of { it.accent }),
                    )
                    Spacer(GlanceModifier.width(28.dp))
                }
            }
            Image(
                ImageProvider(if (place % 2 == 0) R.drawable.widget_look_hill else R.drawable.widget_look_hill_other),
                null,
                GlanceModifier.fillMaxWidth().height(waveHeight),
                contentScale = ContentScale.FillBounds,
                colorFilter = ColorFilter.tint(ground),
            )
        }
        Column(
            GlanceModifier
                .fillMaxWidth()
                .height(hillHeight - waveHeight + bottom)
                .background(ground)
                .padding(start = 18.dp, end = 18.dp, bottom = bottom),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(name, text, size = if (place == HILLS) 17 else 15, bold = true)
            if (subject.isNotBlank()) Label(subject, text, size = 13)
        }
    }
}

// --- Le cadran

private const val DAYS = 9
private const val HALF_RING = 5
private const val STRIP_DAY = 52
private const val MAX_LINES = 4
private val sideList = 96.dp

/** Le cadran: today and the eight next days in a ring, what comes first in its centre, and the rest beside it. */
@Composable
internal fun CadranWidget(
    colors: WidgetColors,
    data: WidgetMailData,
    intents: WidgetIntents,
    picker: BoxPicker,
    days: List<WidgetDays.Event>,
) {
    val size = LocalSize.current
    val now = System.currentTimeMillis()
    val events = days.filter { it.day(now) in 0 until DAYS }.sortedBy { it.at }
    val first = events.firstOrNull()
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(28.dp)
            .background(colors.of { it.bg })
            .padding(10.dp),
    ) {
        when (size.kind) {
            WidgetSize.SMALL -> Column(
                GlanceModifier.fillMaxSize().clickable(actionStartActivity(intents.openEvent(first))),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Disc(first?.day(now) ?: 0, now, first, isFirst = false, colors, 48.dp, intents)
                Spacer(GlanceModifier.height(4.dp))
                Label(first?.word ?: unreadText(data), colors.of { it.ink }, size = 14, bold = true)
            }

            WidgetSize.MEDIUM -> {
                val shown = ((size.width - 20.dp).value / STRIP_DAY).toInt().coerceIn(3, DAYS)
                Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                    repeat(shown) { day ->
                        Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) {
                            val event = events.firstOrNull { it.day(now) == day }
                            Disc(day, now, event, event != null && event == first, colors, 44.dp, intents)
                        }
                    }
                }
                EventLine(first, now, data, colors, intents)
            }

            WidgetSize.LARGE -> {
                Header(colors, data, intents, picker)
                val height = size.height - 82.dp
                val withList = size.width - 20.dp - height >= sideList
                val side = if (withList) height else minOf(height.value, size.width.value - 20f).dp
                Row(
                    GlanceModifier.fillMaxWidth().defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Ring(side, now, events, data, colors, intents)
                    if (withList) {
                        Spacer(GlanceModifier.width(10.dp))
                        Beside(events.drop(1), now, data, colors, intents, GlanceModifier.defaultWeight())
                    }
                }
            }
        }
    }
}

private fun WidgetIntents.openEvent(event: WidgetDays.Event?): Intent = event?.let { openReference(it.reference) } ?: openApp

@Composable
@Suppress("LongParameterList")
private fun Ring(
    side: Dp,
    now: Long,
    events: List<WidgetDays.Event>,
    data: WidgetMailData,
    colors: WidgetColors,
    intents: WidgetIntents,
) {
    val big = side * 0.22f
    val small = side * 0.17f
    val radius = (side - big) / 2
    val first = events.firstOrNull()
    Box(GlanceModifier.size(side), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(R.drawable.widget_look_ring),
            null,
            GlanceModifier.size(radius * 2 + 8.dp),
            colorFilter = ColorFilter.tint(colors.of { it.back2 }),
        )
        Column(
            GlanceModifier
                .width(radius * 2 - big - 4.dp)
                .clickable(actionStartActivity(intents.openEvent(first))),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val soft = colors.of { it.soft }
            Label(first?.whenLabel(now) ?: "Tes jours", soft, GlanceModifier.fillMaxWidth(), 11, true, align = TextAlign.Center)
            Label(
                first?.word ?: "Rien de prévu",
                colors.of { it.ink },
                GlanceModifier.fillMaxWidth(),
                15,
                bold = true,
                maxLines = 2,
                align = TextAlign.Center,
            )
            Label(first?.who ?: unreadText(data), soft, GlanceModifier.fillMaxWidth(), 11, align = TextAlign.Center)
        }
        // Deux moitiés : un cadre du widget ne tient que dix éléments.
        listOf(0 until HALF_RING, HALF_RING until DAYS).forEach { half ->
            Box(GlanceModifier.size(side), contentAlignment = Alignment.TopStart) {
                half.forEach { day ->
                    val event = events.firstOrNull { it.day(now) == day }
                    val disc = if (event != null) big else small
                    val angle = 2 * PI * day / DAYS - PI / 2
                    Box(
                        GlanceModifier.padding(
                            start = side / 2 + radius * cos(angle).toFloat() - disc / 2,
                            top = side / 2 + radius * sin(angle).toFloat() - disc / 2,
                        ),
                    ) { Disc(day, now, event, event != null && event == first, colors, disc, intents) }
                }
            }
        }
    }
}

/** One day: in the colour of what it holds, framed when it is the one told in the centre. */
@Composable
@Suppress("LongParameterList")
private fun Disc(
    day: Int,
    now: Long,
    event: WidgetDays.Event?,
    isFirst: Boolean,
    colors: WidgetColors,
    size: Dp,
    intents: WidgetIntents,
) {
    val date = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, day)
    }
    val back: ColorProvider
    val text: ColorProvider
    when {
        event != null -> {
            back = colors.back(event.category)
            text = colors.text(event.category)
        }

        day == 0 -> {
            back = colors.of { it.ink }
            text = colors.of { it.bg }
        }

        else -> {
            back = colors.of { it.back1 }
            text = colors.of { it.soft }
        }
    }
    val frame = if (isFirst) 3.dp else 0.dp
    Box(
        GlanceModifier
            .size(size)
            .cornerRadius(size / 2)
            .background(if (isFirst) colors.of { it.ink } else back)
            .clickable(actionStartActivity(intents.openEvent(event)))
            .padding(frame),
    ) {
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(size / 2 - frame).background(back),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val number = (size.value * 0.36f).toInt()
            Label(date.get(Calendar.DAY_OF_MONTH).toString(), text, size = number, bold = true)
            // Sur un petit disque, le nom du jour serait illisible.
            if (size >= 42.dp) {
                val name = if (day == 0) "auj." else SimpleDateFormat("EEE", Locale.FRENCH).format(date.time)
                Label(name, text, size = 10, bold = true)
            }
        }
    }
}

@Composable
private fun EventLine(
    event: WidgetDays.Event?,
    now: Long,
    data: WidgetMailData,
    colors: WidgetColors,
    intents: WidgetIntents,
) {
    Column(
        GlanceModifier
            .fillMaxWidth()
            .cornerRadius(18.dp)
            .background(colors.of { it.card })
            .clickable(actionStartActivity(intents.openEvent(event)))
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        val title = event?.let { "${it.whenLabel(now)} : ${it.word}" } ?: "Rien de prévu"
        Label(title, colors.of { it.ink }, size = 14, bold = true)
        Label(event?.who ?: unreadText(data), colors.of { it.soft }, size = 12)
    }
}

/** Beside the ring: the next days first, then the mails that matter. */
@Composable
@Suppress("LongParameterList")
private fun Beside(
    events: List<WidgetDays.Event>,
    now: Long,
    data: WidgetMailData,
    colors: WidgetColors,
    intents: WidgetIntents,
    modifier: GlanceModifier,
) {
    val next = events.take(2).map { Triple(it.whenLabel(now), it.word, intents.openEvent(it)) }
    val dated = events.mapTo(HashSet()) { it.reference }
    val mails = important(data.mails).filter { it.messageReference.toIdentityString() !in dated }
        .take(MAX_LINES - 1 - next.size)
        .map { Triple(it.displayName, it.subject, intents.openMessage(it)) }
    Column(modifier) {
        (next + mails).forEach { (title, detail, intent) ->
            Column(
                GlanceModifier.fillMaxWidth().clickable(actionStartActivity(intent)).padding(vertical = 5.dp),
            ) {
                Label(title, colors.of { it.ink }, size = 13, bold = true)
                Label(detail, colors.of { it.soft }, size = 12, maxLines = 2)
            }
        }
    }
}

// --- La mosaïque

private val tileGap = 6.dp

/** La mosaïque: the wide tile of the most important mail, a tile for each of the next ones, and the whole box. */
@Composable
internal fun MosaiqueWidget(
    colors: WidgetColors,
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker,
) {
    val size = LocalSize.current
    val mails = important(data.mails)
    val fill = GlanceModifier.fillMaxSize()
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .cornerRadius(28.dp)
            .background(colors.of { it.bg })
            .padding(8.dp),
    ) {
        when (size.kind) {
            WidgetSize.SMALL -> AllTile(colors, data, intents, fill)
            WidgetSize.MEDIUM -> Row(fill) {
                WideTile(colors, mails.firstOrNull(), isLoaded, intents, GlanceModifier.defaultWeight().fillMaxHeight())
                Spacer(GlanceModifier.width(tileGap))
                AllTile(colors, data, intents, GlanceModifier.width(104.dp).fillMaxHeight())
            }

            WidgetSize.LARGE -> {
                Header(colors, data, intents, picker)
                Spacer(GlanceModifier.height(tileGap))
                WideTile(colors, mails.firstOrNull(), isLoaded, intents, GlanceModifier.fillMaxWidth().height(82.dp))
                val rows = ((size.height - 160.dp).value / 84).toInt().coerceIn(1, 4)
                // La dernière place est pour toute la boîte.
                val tiles = mails.drop(1).take(rows * 2 - 1) + listOf(null)
                tiles.chunked(2).forEach { pair ->
                    Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        Spacer(GlanceModifier.height(tileGap))
                        Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                            pair.forEachIndexed { index, mail ->
                                if (index > 0) Spacer(GlanceModifier.width(tileGap))
                                val place = GlanceModifier.defaultWeight().fillMaxHeight()
                                if (mail == null) AllTile(colors, data, intents, place) else MailTile(colors, mail, intents, place)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WideTile(
    colors: WidgetColors,
    mail: MessageListItem?,
    isLoaded: Boolean,
    intents: WidgetIntents,
    modifier: GlanceModifier,
) {
    val text = colors.of { it.scene.first().content }
    Column(
        modifier
            .cornerRadius(20.dp)
            .background(colors.of { it.scene.first().background })
            .clickable(actionStartActivity(if (mail != null) intents.openMessage(mail) else intents.openApp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mail == null) {
            Label(if (isLoaded) "Rien à savoir" else "Chargement…", text, size = 18, bold = true)
        } else {
            Label("${mail.displayName}, ${mail.displayDate}", text, size = 13)
            Label(mail.subject, text, size = 17, bold = true, maxLines = 2)
        }
    }
}

@Composable
private fun MailTile(colors: WidgetColors, mail: MessageListItem, intents: WidgetIntents, modifier: GlanceModifier) {
    val text = colors.text(mail.category)
    Column(
        modifier
            .cornerRadius(20.dp)
            .background(colors.back(mail.category))
            .clickable(actionStartActivity(intents.openMessage(mail)))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(mail.displayName, text, size = 12)
        Label(mail.subject, text, size = 14, bold = true, maxLines = 2)
    }
}

@Composable
private fun AllTile(colors: WidgetColors, data: WidgetMailData, intents: WidgetIntents, modifier: GlanceModifier) {
    Column(
        modifier
            .cornerRadius(20.dp)
            .background(colors.of { it.card })
            .clickable(actionStartActivity(intents.openApp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(data.unreadCount.toString(), colors.of { it.ink }, size = 28, bold = true)
        Label(if (data.unreadCount == 1) "non lu" else "non lus", colors.of { it.soft }, size = 13)
    }
}
