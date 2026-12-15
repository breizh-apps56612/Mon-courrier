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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.k9mail.core.ui.legacy.designsystem.atom.icon.Icons
import com.fsck.k9.activity.MessageCompose
import kotlin.random.Random.Default.nextInt
import kotlinx.collections.immutable.ImmutableList
import net.thunderbird.feature.widget.message.list.MessageListItem
import net.thunderbird.feature.widget.message.list.R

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
            .background(WidgetPalette.background)
            .cornerRadius(24.dp),
    ) {
        Row(
            GlanceModifier
                .fillMaxWidth()
                .background(WidgetPalette.header)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clickable { onOpenApp() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                context.getString(R.string.message_list_glance_widget_inbox_title),
                style = TextStyle(
                    color = WidgetPalette.textPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (unreadCount > 0) {
                Spacer(GlanceModifier.width(8.dp))
                Box(
                    GlanceModifier
                        .background(WidgetPalette.badge)
                        .cornerRadius(10.dp)
                        .padding(horizontal = 7.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        unreadCount.toString(),
                        style = TextStyle(
                            color = WidgetPalette.onBadge,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Box(
                GlanceModifier
                    .size(36.dp)
                    .background(WidgetPalette.accent)
                    .cornerRadius(18.dp)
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
                    GlanceModifier.size(20.dp),
                    colorFilter = ColorFilter.tint(WidgetPalette.onAccent),
                )
            }
        }
        LazyColumn(GlanceModifier.fillMaxSize()) {
            items(mails) {
                Column {
                    MessageListItemView(it)
                    Spacer(
                        GlanceModifier.height(1.dp).fillMaxWidth().background(WidgetPalette.divider),
                    )
                }
            }
        }
    }
}
