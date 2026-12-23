package net.thunderbird.feature.widget.message.list

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback

/** The « ⇆ » button of the widget: shows the next look (widget of before, Mot du jour, Mosaïque) and remembers it. */
class WidgetModeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val mode = WidgetBoxStore.mode(context, appWidgetId).next
        WidgetBoxStore.setMode(context, appWidgetId, mode)
        MessageListWidget.showMode(appWidgetId, mode)
        MessageListWidget().update(context, glanceId)
    }
}
