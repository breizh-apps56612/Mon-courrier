package net.thunderbird.feature.widget.message.list

import android.content.Context
import androidx.glance.appwidget.updateAll
import app.k9mail.legacy.mailstore.MessageListChangedListener
import app.k9mail.legacy.mailstore.MessageListRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Refreshes the home screen widget when mails arrive or change.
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

    @Synchronized
    fun start() {
        if (started) return
        started = true
        messageListRepository.addListener(listener)
        requestUpdate()
    }

    @Synchronized
    private fun requestUpdate() {
        job?.cancel()
        job = scope.launch {
            delay(DEBOUNCE_MS)
            @Suppress("TooGenericExceptionCaught")
            try {
                MessageListWidget.refreshTick.value = System.nanoTime()
                MessageListWidget().updateAll(context)
            } catch (e: Exception) {
                // A failed refresh only means the widget keeps showing its last content.
            }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 1_500L
    }
}
