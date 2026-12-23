package net.thunderbird.feature.widget.message.list

import android.app.Activity
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.thunderbird.core.android.account.LegacyAccountManager
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Asks which mailbox the widget shows: every inbox together, or one account. Opens when the widget is put on the
 * home screen, and again from the widget settings (long press on the widget, then "Settings").
 */
class WidgetBoxActivity : Activity(), KoinComponent {

    private val accountManager: LegacyAccountManager by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Leaving without a choice must not put a half-set widget on the home screen.
        setResult(RESULT_CANCELED, resultIntent(appWidgetId))
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val accounts = accountManager.findAll()
        val boxes = listOf(WidgetBoxStore.ALL) + accounts.map { it.id.toString() }
        val labels = listOf(getString(R.string.message_list_glance_widget_box_all)) + accounts.map { account ->
            val name = account.profile.name.trim()
            when {
                name.isEmpty() || name == account.email -> account.email
                else -> "$name\n${account.email}"
            }
        }
        val current = boxes.indexOf(WidgetBoxStore.get(this, appWidgetId)).coerceAtLeast(0)

        AlertDialog.Builder(this, dialogTheme())
            .setTitle(R.string.message_list_glance_widget_box_title)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                choose(appWidgetId, boxes[which])
                dialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel) { dialog, _ -> dialog.dismiss() }
            .setOnDismissListener { finish() }
            .show()
    }

    private fun choose(appWidgetId: Int, box: String) {
        WidgetBoxStore.set(this, appWidgetId, box)
        MessageListWidget.showBox(this, appWidgetId, box)
        setResult(RESULT_OK, resultIntent(appWidgetId))
        val context = applicationContext
        scope.launch {
            @Suppress("TooGenericExceptionCaught")
            try {
                val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
                val widget = MessageListWidget()
                widget.reloadBox(box)
                widget.update(context, glanceId)
            } catch (e: Exception) {
                // The widget shows the chosen box at its next refresh.
            }
        }
    }

    private fun resultIntent(appWidgetId: Int) =
        Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

    private fun dialogTheme(): Int {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        return if (night) {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
