package net.thunderbird.feature.widget.message.list.ui

import android.app.PendingIntent
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.PendingIntentCompat
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import app.k9mail.core.ui.legacy.designsystem.atom.icon.Icons
import com.fsck.k9.activity.MessageCompose
import kotlin.random.Random.Default.nextInt
import kotlinx.collections.immutable.ImmutableList
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R

@Suppress("LongMethod")
@Composable
internal fun MessageListWidgetContent(
    mails: ImmutableList<MessageListItem>,
    onOpenApp: () -> Unit,
) {
    val context = LocalContext.current
    val unreadCount = mails.count { !it.isRead }

    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_background))
            .cornerRadius(28.dp),
    ) {
        Row(
            GlanceModifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 14.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(GlanceModifier.defaultWeight().clickable { onOpenApp() }) {
                Text(
                    context.getString(R.string.message_list_glance_widget_inbox_title),
                    style = TextStyle(
                        color = WidgetPalette.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                Text(
                    text = if (unreadCount > 0) {
                        context.getString(R.string.message_list_glance_widget_unread_count, unreadCount)
                    } else {
                        context.getString(R.string.message_list_glance_widget_all_read)
                    },
                    style = TextStyle(
                        color = if (unreadCount > 0) WidgetPalette.accent else WidgetPalette.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
            Box(
                GlanceModifier
                    .size(44.dp)
                    .background(ImageProvider(R.drawable.widget_fab))
                    .clickable {
                        val intent = Intent(context, MessageCompose::class.java).apply {
                            action = MessageCompose.ACTION_COMPOSE
                        }
                        // Only returns null when using FLAG_NO_CREATE
                        val pendingIntent = checkNotNull(
                            PendingIntentCompat.getActivity(
                                context,
                                nextInt(),
                                intent,
                                PendingIntent.FLAG_UPDATE_CURRENT,
                                false,
                            ),
                        ) {
                            "Failed to create activity PendingIntent"
                        }
                        pendingIntent.send()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    ImageProvider(Icons.Outlined.Edit),
                    context.getString(R.string.message_list_glance_widget_compose_action),
                    GlanceModifier.size(22.dp),
                    colorFilter = ColorFilter.tint(WidgetPalette.onAccent),
                )
            }
        }
        if (mails.isEmpty()) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    context.getString(R.string.message_list_glance_widget_empty),
                    style = TextStyle(
                        color = WidgetPalette.textSecondary,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        } else {
            LazyColumn(GlanceModifier.fillMaxSize().padding(horizontal = 10.dp)) {
                items(mails) {
                    Box(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        MessageListItemView(it)
                    }
                }
            }
        }
    }
}
