package net.thunderbird.feature.widget.message.list

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import com.fsck.k9.ui.messagelist.MorningBrief
import com.fsck.k9.ui.messagelist.WidgetDays
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.feature.widget.message.list.ui.BoxPicker
import net.thunderbird.feature.widget.message.list.ui.MessageListWidgetContent

/**
 * The widget in its three sizes, drawn as on the home screen. Only for the test bench, which cannot put a widget on the
 * home screen: not exported, no button opens it. The extra « mode » is the name of a [WidgetMode].
 */
class WidgetPreviewActivity : Activity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @OptIn(ExperimentalGlanceRemoteViewsApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val density = resources.displayMetrics.density
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
        }
        setContentView(ScrollView(this).apply { addView(column) })
        val mode = WidgetMode.entries.firstOrNull { it.name == intent.getStringExtra("mode") } ?: WidgetMode.THEME
        scope.launch {
            val widget = MessageListWidget()
            val data = withContext(Dispatchers.IO) { widget.dataOf(WidgetBoxStore.ALL) }
            val intents = widget.createIntents(this@WidgetPreviewActivity, WidgetBoxStore.ALL)
            val brief = MorningBrief.read(this@WidgetPreviewActivity)
            val days = WidgetDays.read(this@WidgetPreviewActivity)
            val picker = BoxPicker(WidgetBoxStore.ALL, "Toutes les boîtes", emptyList(), isOpen = false, mode = mode)
            sizes.forEach { size ->
                val views = GlanceRemoteViews().compose(this@WidgetPreviewActivity, size) {
                    MessageListWidgetContent(data, isLoaded = true, intents, picker, brief, days)
                }.remoteViews
                val host = AppWidgetHostView(this@WidgetPreviewActivity)
                host.addView(views.apply(applicationContext, host), FrameLayout.LayoutParams(MATCH, MATCH))
                column.addView(
                    host,
                    LinearLayout.LayoutParams((size.width.value * density).toInt(), (size.height.value * density).toInt())
                        .apply { setMargins(MARGIN, MARGIN, MARGIN, MARGIN) },
                )
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val MATCH = FrameLayout.LayoutParams.MATCH_PARENT
        const val MARGIN = 24
        val sizes = listOf(DpSize(370.dp, 300.dp), DpSize(370.dp, 160.dp), DpSize(170.dp, 130.dp))
    }
}
