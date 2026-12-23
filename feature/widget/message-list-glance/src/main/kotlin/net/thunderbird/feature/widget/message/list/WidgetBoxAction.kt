package net.thunderbird.feature.widget.message.list

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import net.thunderbird.feature.widget.message.list.ui.boxKey

/**
 * Taps on the mailbox picker of the widget. Without a box: opens or closes the list. With a box: shows that box,
 * remembers it for this widget and closes the list. Runs in the app even when it was stopped by Android.
 */
class WidgetBoxAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
        val widget = MessageListWidget()
        val box = parameters[boxKey]
        if (box == null) {
            val opened = MessageListWidget.toggleMenu(context, appWidgetId)
            widget.update(context, glanceId)
            // The unread count of each box, for the open list.
            if (opened) widget.reloadAllBoxes()
        } else {
            WidgetBoxStore.set(context, appWidgetId, box)
            MessageListWidget.showBox(context, appWidgetId, box)
            widget.update(context, glanceId)
            widget.reloadBox(box)
        }
        widget.update(context, glanceId)
    }
}
