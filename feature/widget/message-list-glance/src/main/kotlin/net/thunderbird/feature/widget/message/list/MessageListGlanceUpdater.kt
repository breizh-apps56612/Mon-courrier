package net.thunderbird.feature.widget.message.list

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import app.k9mail.legacy.mailstore.MessageListChangedListener
import app.k9mail.legacy.mailstore.MessageListRepository
import com.fsck.k9.ui.messagelist.MorningBrief
import com.fsck.k9.ui.messagelist.WidgetDays
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub

/**
 * Refreshes the home screen widget when mails arrive or change, and when sorting, the waiting bin or "later"
 * change in the app.
 * Changes often come in bursts, so the refresh gathers them for a moment and runs once.
 */
class MessageListGlanceUpdater(
    private val context: Context,
    private val messageListRepository: MessageListRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private var started = false
    private val listener = MessageListChangedListener { requestUpdate() }

    // Rules, AI sorting, waiting bin and "later" change nothing on the server: the app announces them here.
    private val rulesListener: () -> Unit = { requestUpdate() }

    @Synchronized
    fun start() {
        if (started) return
        started = true
        scope.launch { refreshOnRequest() }
        messageListRepository.addListener(listener)
        MailCategoryHub.addRulesListener(rulesListener)
        MorningBrief.addListener(rulesListener)
        WidgetDays.addListener(rulesListener)
        requestUpdate()
    }

    private fun requestUpdate() {
        requests.trySend(Unit)
    }

    /**
     * One refresh at a time, never stopped halfway: a change that arrives during a refresh asks for another one right
     * after. Before, it cancelled the running refresh, whose mails were already noted as shown: the widget could then
     * stay on its old content until the next mail.
     */
    private suspend fun refreshOnRequest() {
        var unsent = false
        while (true) {
            requests.receive()
            delay(GATHER_MS)
            // What arrived during the wait is read by this refresh.
            requests.tryReceive()
            @Suppress("TooGenericExceptionCaught")
            try {
                val widget = MessageListWidget()
                // No widget on the home screen: nothing to read.
                val placed = GlanceAppWidgetManager(context).getGlanceIds(MessageListWidget::class.java)
                if (placed.isNotEmpty()) {
                    if (widget.reload(context)) unsent = true
                    if (unsent) widget.updateAll(context)
                }
                unsent = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The widget keeps its last content, and the next change sends everything again.
                unsent = true
            }
            delay(PAUSE_MS)
        }
    }

    private companion object {
        /** A mail comes with several changes in a row: they make one refresh. */
        const val GATHER_MS = 400L

        /** During a long synchronisation, at most one refresh in this time. */
        const val PAUSE_MS = 1_500L
    }
}
