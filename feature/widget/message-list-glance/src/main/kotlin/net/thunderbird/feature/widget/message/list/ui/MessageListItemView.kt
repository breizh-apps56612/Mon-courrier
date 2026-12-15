package net.thunderbird.feature.widget.message.list.ui

import android.app.PendingIntent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.PendingIntentCompat
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentHeight
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.fsck.k9.activity.MessageHomeActivity
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.thunderbird.feature.widget.message.list.MessageListItem

@Suppress("LongMethod")
@Composable
internal fun MessageListItemView(item: MessageListItem) {
    val context = LocalContext.current
    val nameWeight = if (item.isRead) FontWeight.Normal else FontWeight.Bold
    val subjectWeight = if (item.isRead) FontWeight.Normal else FontWeight.Medium
    val initial = item.displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Row(
        GlanceModifier
            .fillMaxWidth()
            .wrapContentHeight()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable {
                CoroutineScope(Dispatchers.IO).launch {
                    val intent = MessageHomeActivity.actionDisplayMessageIntent(context, item.messageReference)
                    // Only returns null when using FLAG_NO_CREATE
                    val pendingIntent = checkNotNull(
                        PendingIntentCompat.getActivity(
                            context,
                            Random.nextInt(),
                            intent,
                            PendingIntent.FLAG_UPDATE_CURRENT,
                            false,
                        ),
                    ) {
                        "Failed to create activity PendingIntent"
                    }
                    pendingIntent.send()
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            GlanceModifier
                .size(38.dp)
                .background(Color(item.accountColor))
                .cornerRadius(19.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                initial,
                style = TextStyle(
                    color = androidx.glance.unit.ColorProvider(Color.White),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.displayName,
                    GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = WidgetPalette.textPrimary,
                        fontSize = 15.sp,
                        fontWeight = nameWeight,
                    ),
                    maxLines = 1,
                )
                Spacer(GlanceModifier.width(6.dp))
                if (!item.isRead) {
                    Box(
                        GlanceModifier
                            .size(8.dp)
                            .background(WidgetPalette.accent)
                            .cornerRadius(4.dp),
                    ) {}
                    Spacer(GlanceModifier.width(6.dp))
                }
                Text(
                    item.displayDate,
                    style = TextStyle(color = WidgetPalette.textSecondary, fontSize = 12.sp),
                    maxLines = 1,
                )
            }
            Text(
                item.subject,
                style = TextStyle(
                    color = WidgetPalette.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = subjectWeight,
                ),
                maxLines = 1,
            )
            if (item.preview.isNotBlank()) {
                Text(
                    item.preview,
                    style = TextStyle(color = WidgetPalette.textSecondary, fontSize = 13.sp),
                    maxLines = 1,
                )
            }
        }
    }
}
