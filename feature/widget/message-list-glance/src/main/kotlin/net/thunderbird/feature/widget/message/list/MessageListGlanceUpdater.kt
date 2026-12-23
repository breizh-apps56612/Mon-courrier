package net.thunderbird.feature.widget.message.list

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import app.k9mail.legacy.mailstore.MessageListChangedListener
import app.k9mail.legacy.mailstore.MessageListRepository
import com.fsck.k9.ui.messagelist.MorningBrief
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub

/**
 * Refreshes the home screen widget when mails arrive or change, and when sorting, the waiting bin or "later"
 * change in the app.
 * Changes often come in bursts, so the refresh waits a moment and runs once.
 */
class MessageListGlanceUpdater(
    private val context: Context,
    private val messageListRepository: MessageListRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var started = false
    private val listener = MessageListChangedListener { requestUpdate() }

    // Rules, AI sorting, waiting bin and "later" change nothing on the server: the app announces them here.
    private val rulesListener: () -> Unit = { requestUpdate() }

    @Synchronized
    fun start() {
        if (started) return
        started = true
        messageListRepository.addListener(listener)
        MailCategoryHub.addRulesListener(rulesListener)
        MorningBrief.addListener(rulesListener)
        requestUpdate()
    }

    @Synchronized
    private fun requestUpdate() {
        job?.cancel()
        job = scope.launch {
            delay(DEBOUNCE_MS)
            @Suppress("TooGenericExceptionCaught")
            try {
                val widget = MessageListWidget()
                // No widget on the home screen: nothing to read.
                val placed = GlanceAppWidgetManager(context).getGlanceIds(MessageListWidget::class.java)
                if (placed.isNotEmpty() && widget.reload(context)) widget.updateAll(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed refresh only means the widget keeps showing its last content.
            }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 1_500L
    }
}
