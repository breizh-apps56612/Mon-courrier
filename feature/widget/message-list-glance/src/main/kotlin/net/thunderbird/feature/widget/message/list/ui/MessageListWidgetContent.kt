package net.thunderbird.feature.widget.message.list.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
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
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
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
import app.k9mail.core.ui.legacy.designsystem.atom.icon.Icons
import com.fsck.k9.ui.messagelist.MorningBrief
import com.fsck.k9.ui.messagelist.WidgetDays
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R
import net.thunderbird.feature.widget.message.list.WidgetMode
import net.thunderbird.feature.widget.message.list.WidgetMailData

private val COMPACT_WIDTH = 200.dp
private val COMPACT_HEIGHT = 150.dp
private const val SUMMARY_CATEGORIES = 3

/**
 * Mon Courrier widget: a colored "counter" card on top (unread count, what they are about, Write button),
 * then the latest mails with a round initial colored by sorting category.
 * When the widget is small, only the counter card is shown.
 */
@Composable
internal fun MessageListWidgetContent(
    data: WidgetMailData,
    isLoaded: Boolean,
    intents: WidgetIntents,
    picker: BoxPicker = BoxPicker.NONE,
    brief: MorningBrief.Brief? = null,
    days: List<WidgetDays.Event> = emptyList(),
) {
    // Mon Courrier : trois looks au choix sur le widget (« ⇆ ») ; le widget d'avant par défaut (choix d'Alexis, 23 déc.).
    when (picker.mode) {
        WidgetMode.WORD_OF_THE_DAY -> {
            MosaicWidget(MosaicStyle.WORD_OF_THE_DAY, data, isLoaded, intents, picker, brief)
            return
        }

        WidgetMode.MOSAIC -> {
            MosaicWidget(MosaicStyle.DARK, data, isLoaded, intents, picker)
            return
        }

        WidgetMode.THEME -> Unit
    }
    val palette = LookStore.palette
    if (palette != null) {
        LookWidget(palette, data, isLoaded, intents, picker, days)
        return
    }
    if (picker.isOpen) {
        BoxMenu(
            picker,
            BoxMenuColors(
                background = ColorProvider(R.color.widget_bg),
                text = WidgetPalette.textPrimary,
                soft = WidgetPalette.textSecondary,
                tiles = listOf(
                    ColorProvider(R.color.widget_avatar_people) to WidgetPalette.white,
                    ColorProvider(R.color.widget_avatar_bank) to WidgetPalette.white,
                    ColorProvider(R.color.widget_avatar_parcels) to WidgetPalette.white,
                    ColorProvider(R.color.widget_avatar_social) to WidgetPalette.white,
                ),
                selectedFrame = WidgetPalette.textPrimary,
                tileRadius = 16,
                gap = 6,
            ),
            cornerRadius = 26,
        )
        return
    }
    val size = LocalSize.current
    val compact = size.width < COMPACT_WIDTH || size.height < COMPACT_HEIGHT

    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_background))
            .cornerRadius(26.dp)
            .padding(8.dp),
    ) {
        if (compact) {
            CompactCounter(data, intents)
        } else {
            HeroCard(data, intents, picker)
            Spacer(GlanceModifier.height(6.dp))
            Shortcuts(intents)
            MailList(data, isLoaded, intents)
        }
    }
}

@Composable
private fun HeroCard(data: WidgetMailData, intents: WidgetIntents, picker: BoxPicker) {
    val context = LocalContext.current
    Row(
        GlanceModifier
            .fillMaxWidth()
            .background(ImageProvider(R.drawable.widget_hero))
            .cornerRadius(20.dp)
            .clickable(actionStartActivity(intents.openApp))
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(GlanceModifier.defaultWeight()) {
            BoxButton(picker, WidgetPalette.onHero, GlanceModifier.fillMaxWidth(), size = 13)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = data.unreadCount.toString(),
                    style = TextStyle(color = WidgetPalette.onHero, fontSize = 30.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = context.getString(
                        if (data.unreadCount == 1) {
                            R.string.message_list_glance_widget_unread_one
                        } else {
                            R.string.message_list_glance_widget_unread_many
                        },
                    ),
                    modifier = GlanceModifier.padding(bottom = 5.dp),
                    style = TextStyle(color = WidgetPalette.onHero, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1,
                )
            }
            Text(
                text = summary(data, context.getString(R.string.message_list_glance_widget_all_read)),
                style = TextStyle(color = WidgetPalette.onHeroSoft, fontSize = 12.sp),
                maxLines = 1,
            )
        }
        Box(
            GlanceModifier
                .size(44.dp)
                .background(ImageProvider(R.drawable.widget_hero_button))
                .cornerRadius(22.dp)
                .clickable(actionStartActivity(intents.compose)),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(Icons.Outlined.Edit),
                context.getString(R.string.message_list_glance_widget_compose_action),
                GlanceModifier.size(22.dp),
                colorFilter = ColorFilter.tint(WidgetPalette.heroButtonIcon),
            )
        }
    }
}

@Composable
private fun BrandLine(boxName: String?) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            ImageProvider(Icons.Outlined.Mail),
            null,
            GlanceModifier.size(14.dp),
            colorFilter = ColorFilter.tint(WidgetPalette.onHeroSoft),
        )
        Spacer(GlanceModifier.width(5.dp))
        Text(
            text = boxName ?: context.getString(R.string.message_list_glance_widget_brand),
            style = TextStyle(color = WidgetPalette.onHeroSoft, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        Spacer(GlanceModifier.width(5.dp))
        Box(
            GlanceModifier.size(6.dp).background(ImageProvider(R.drawable.widget_dot)).cornerRadius(3.dp),
        ) {}
    }
}

/** The tools of Mon Courrier, one tap away: Assistant, Chercher, Fichiers, Outils. */
@Composable
private fun Shortcuts(intents: WidgetIntents) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth()) {
        ShortcutTile("✨", context.getString(R.string.message_list_glance_widget_assistant), intents.assistant)
        Spacer(GlanceModifier.width(6.dp))
        ShortcutTile("🔎", context.getString(R.string.message_list_glance_widget_search), intents.search)
        Spacer(GlanceModifier.width(6.dp))
        ShortcutTile("📎", context.getString(R.string.message_list_glance_widget_files), intents.attachments)
        Spacer(GlanceModifier.width(6.dp))
        ShortcutTile("🧰", context.getString(R.string.message_list_glance_widget_tools), intents.tools)
    }
}

@Composable
private fun RowScope.ShortcutTile(emoji: String, label: String, intent: Intent) {
    Column(
        GlanceModifier
            .defaultWeight()
            .background(ImageProvider(R.drawable.widget_chip))
            .cornerRadius(14.dp)
            .clickable(actionStartActivity(intent))
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = emoji,
            style = TextStyle(fontSize = 15.sp, textAlign = TextAlign.Center),
            maxLines = 1,
        )
        Text(
            text = label,
            style = TextStyle(
                color = WidgetPalette.textPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
        )
    }
}

private fun summary(data: WidgetMailData, allRead: String): String {
    if (data.unreadCount == 0) return allRead
    return data.unreadByCategory
        .take(SUMMARY_CATEGORIES)
        .joinToString(" · ") { (category, count) -> "${category.shortLabel()} $count" }
}

@Composable
private fun MailList(data: WidgetMailData, isLoaded: Boolean, intents: WidgetIntents) {
    val context = LocalContext.current
    if (data.mails.isEmpty()) {
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                context.getString(
                    if (isLoaded) R.string.message_list_glance_widget_empty else R.string.message_list_glance_widget_loading,
                ),
                style = TextStyle(color = WidgetPalette.textSecondary, fontSize = 14.sp, textAlign = TextAlign.Center),
            )
        }
        return
    }
    Spacer(GlanceModifier.height(4.dp))
    LazyColumn(GlanceModifier.fillMaxSize()) {
        items(data.mails, itemId = { it.uniqueId }) { item ->
            MailRow(item, intents)
        }
    }
}

@Composable
private fun MailRow(item: MessageListItem, intents: WidgetIntents) {
    val unread = !item.isRead
    Row(
        GlanceModifier
            .fillMaxWidth()
            .clickable(actionStartActivity(intents.openMessage(item)))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            GlanceModifier
                .size(36.dp)
                // Already a round picture: clipping it again (cornerRadius) would slow the scrolling down.
                .background(ImageProvider(item.category.avatarBackground())),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initialOf(item.displayName),
                style = TextStyle(
                    color = WidgetPalette.white,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.displayName,
                    GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = WidgetPalette.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    item.displayDate,
                    style = TextStyle(
                        color = if (unread) WidgetPalette.accent else WidgetPalette.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.subject,
                    GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = if (unread) WidgetPalette.textPrimary else WidgetPalette.textSecondary,
                        fontSize = 13.sp,
                    ),
                    maxLines = 1,
                )
                if (item.hasAttachments) {
                    Spacer(GlanceModifier.width(4.dp))
                    Image(
                        ImageProvider(Icons.Outlined.Attachment),
                        null,
                        GlanceModifier.size(13.dp),
                        colorFilter = ColorFilter.tint(WidgetPalette.textSecondary),
                    )
                }
                if (unread) {
                    Spacer(GlanceModifier.width(6.dp))
                    Image(ImageProvider(R.drawable.widget_dot), null, GlanceModifier.size(8.dp))
                }
            }
        }
    }
}

/** Small widget: only the counter, the latest unread sender and the Write button. */
@Composable
private fun CompactCounter(data: WidgetMailData, intents: WidgetIntents) {
    val context = LocalContext.current
    val latestUnread = data.mails.firstOrNull { !it.isRead }
    Column(
        GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_hero))
            .cornerRadius(20.dp)
            .clickable(actionStartActivity(intents.openApp))
            .padding(12.dp),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.defaultWeight()) { BrandLine(data.boxName) }
            Box(
                GlanceModifier
                    .size(32.dp)
                    .background(ImageProvider(R.drawable.widget_hero_button))
                    .cornerRadius(16.dp)
                    .clickable(actionStartActivity(intents.assistant)),
                contentAlignment = Alignment.Center,
            ) {
                Text("✨", style = TextStyle(fontSize = 14.sp, textAlign = TextAlign.Center), maxLines = 1)
            }
            Spacer(GlanceModifier.width(6.dp))
            Box(
                GlanceModifier
                    .size(32.dp)
                    .background(ImageProvider(R.drawable.widget_hero_button))
                    .cornerRadius(16.dp)
                    .clickable(actionStartActivity(intents.compose)),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    ImageProvider(Icons.Outlined.Edit),
                    context.getString(R.string.message_list_glance_widget_compose_action),
                    GlanceModifier.size(16.dp),
                    colorFilter = ColorFilter.tint(WidgetPalette.heroButtonIcon),
                )
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Text(
            text = data.unreadCount.toString(),
            style = TextStyle(color = WidgetPalette.onHero, fontSize = 34.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Text(
            text = if (data.unreadCount == 0) {
                context.getString(R.string.message_list_glance_widget_all_read)
            } else {
                latestUnread?.displayName ?: context.getString(R.string.message_list_glance_widget_unread_many)
            },
            style = TextStyle(color = WidgetPalette.onHeroSoft, fontSize = 12.sp),
            maxLines = 1,
        )
    }
}

private fun initialOf(name: String): String {
    val letter = name.firstOrNull { it.isLetterOrDigit() } ?: return "?"
    return letter.uppercaseChar().toString()
}
