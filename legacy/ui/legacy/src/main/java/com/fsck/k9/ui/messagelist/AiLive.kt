package com.fsck.k9.ui.messagelist

import android.os.SystemClock
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the AI is doing right now, for the "AI live" screen. Kept in memory only: nothing here is written to disk or
 * to the logs. What it did before is in [AiRegister].
 */
internal object AiLive {
    enum class Phase { IDLE, LOADING, READING, WRITING, PAUSED }

    data class Item(val who: String, val subject: String, val result: MailSort? = null)

    data class Decision(val who: String, val subject: String, val sort: MailSort, val at: Long)

    data class State(
        val phase: Phase = Phase.IDLE,
        val batch: List<Item> = emptyList(),
        val stream: String = "",
        val batchStarted: Long = 0L,
        val firstTokenAt: Long = 0L,
        val batchesDone: Int = 0,
        val mailsDone: Int = 0,
        val busyMs: Long = 0L,
        val lastLoadMs: Long = 0L,
        val recent: List<Decision> = emptyList(),
    )

    private val mutable = MutableStateFlow(State())
    val state: StateFlow<State> = mutable

    private fun update(change: (State) -> State) {
        synchronized(this) { mutable.value = change(mutable.value) }
    }

    fun loading() = update { it.copy(phase = Phase.LOADING) }

    fun loaded(ms: Long) = update { it.copy(lastLoadMs = ms) }

    /**
     * The loading is over, done or failed. Only the sorting has a batch to read: a loading asked by the assistant or a
     * summary goes back to rest, otherwise « Chargement » stayed on the screen for ever.
     */
    fun loadingOver(paused: Boolean) = update {
        when {
            it.phase != Phase.LOADING -> it
            it.batch.isNotEmpty() -> it.copy(phase = Phase.READING)
            else -> it.copy(phase = if (paused) Phase.PAUSED else Phase.IDLE)
        }
    }

    fun idle(paused: Boolean) = update { it.copy(phase = if (paused) Phase.PAUSED else Phase.IDLE, batch = emptyList()) }

    fun batchStarted(mails: List<MailAi.MailForAi>) = update {
        it.copy(
            phase = Phase.READING,
            batch = mails.map { m -> Item(m.name.ifBlank { m.sender }, m.subject) },
            stream = "",
            batchStarted = System.currentTimeMillis(),
            firstTokenAt = 0L,
        )
    }

    /** Called with the whole reply written so far: each finished line gives the answer for one mail. */
    fun streamed(text: String, parse: (String, Int) -> List<MailSort?>) = update { s ->
        val answers = parse(text.substringBeforeLast('\n', ""), s.batch.size)
        s.copy(
            phase = Phase.WRITING,
            stream = text,
            firstTokenAt = if (s.firstTokenAt == 0L) System.currentTimeMillis() else s.firstTokenAt,
            batch = s.batch.mapIndexed { i, item -> item.copy(result = answers.getOrNull(i) ?: item.result) },
        )
    }

    fun batchDone(answers: List<MailSort?>) = update { s ->
        val now = System.currentTimeMillis()
        val batch = s.batch.mapIndexed { i, item -> item.copy(result = answers.getOrNull(i)) }
        val decisions = batch.mapNotNull { item -> item.result?.let { Decision(item.who, item.subject, it, now) } }
        s.copy(
            batch = batch,
            batchesDone = s.batchesDone + 1,
            mailsDone = s.mailsDone + decisions.size,
            busyMs = s.busyMs + (now - s.batchStarted),
            recent = (decisions.reversed() + s.recent).take(RECENT),
        )
    }

    private const val RECENT = 40
}

/**
 * Sends a message and waits for the whole reply, giving the text written so far to [onText] as the model writes
 * it (at most about ten times a second).
 */
internal fun Conversation.sendStreaming(text: String, onText: (String) -> Unit): String {
    val reply = StringBuilder()
    val done = CountDownLatch(1)
    var failure: Throwable? = null
    var lastShown = 0L
    val asked = SystemClock.elapsedRealtime()
    var firstAt = 0L
    sendMessageStream(
        text.forModel(),
        object : MessageCallback {
            override fun onMessage(message: Message) {
                val chunk = message.toString()
                if (chunk.isEmpty()) return
                if (firstAt == 0L) firstAt = SystemClock.elapsedRealtime()
                MailAi.gpuWorks()
                val snapshot = synchronized(reply) {
                    reply.append(chunk)
                    reply.toString()
                }
                val now = System.currentTimeMillis()
                if (now - lastShown > 100 || chunk.contains('\n')) {
                    lastShown = now
                    onText(snapshot)
                }
            }

            override fun onDone() {
                done.countDown()
            }

            override fun onError(throwable: Throwable) {
                failure = throwable
                done.countDown()
            }
        },
    )
    var isLoop = false
    val limit = asked + TimeUnit.MINUTES.toMillis(10)
    while (!done.await(1, TimeUnit.SECONDS)) {
        if (SystemClock.elapsedRealtime() > limit) {
            runCatching { cancelProcess() }
            error("pas de réponse après 10 minutes")
        }
        // Le petit modèle répète parfois la même phrase sans fin : il est arrêté, au lieu de faire attendre dix minutes.
        if (AssistantCheck.loopStart(synchronized(reply) { reply.toString() }) != null) {
            isLoop = true
            runCatching { cancelProcess() }
            done.await(20, TimeUnit.SECONDS)
            break
        }
    }
    failure?.takeUnless { isLoop }?.let {
        MailAi.gpuFailed()
        throw it
    }
    val all = synchronized(reply) { reply.toString() }.let { said -> AssistantCheck.loopStart(said)?.let { said.cut(it) } ?: said }
    if (firstAt > 0) AiMeasure.answered(firstAt - asked, SystemClock.elapsedRealtime() - firstAt, all.length)
    onText(all)
    return all
}
