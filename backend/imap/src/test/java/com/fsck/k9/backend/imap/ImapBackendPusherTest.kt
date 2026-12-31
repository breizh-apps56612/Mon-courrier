package com.fsck.k9.backend.imap

import assertk.assertThat
import assertk.assertions.isEqualTo
import com.fsck.k9.backend.api.BackendPusherCallback
import com.fsck.k9.mail.power.PowerManager
import com.fsck.k9.mail.power.WakeLock
import com.fsck.k9.mail.store.imap.IdleRefreshManager
import com.fsck.k9.mail.store.imap.IdleRefreshTimer
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import net.thunderbird.components.core.logging.Logger
import org.junit.Test

private const val ATTEMPTS = 2_000
private const val MAX_WAIT_NS = 1_000_000_000L

class ImapBackendPusherTest {
    @Test
    fun `folder set while push starts is listened to`() {
        val deaf = (1..ATTEMPTS).count { !isListeningAfterStart() }

        assertThat(deaf).isEqualTo(0)
    }

    /** The push limit arrives on one thread, the folder to listen to on another one, in any order. */
    private fun isListeningAfterStart(): Boolean {
        val testEnd = CountDownLatch(1)
        val ready = CountDownLatch(1)
        val pusher = createPusher(testEnd)
        val setFolders = thread {
            ready.countDown()
            pusher.updateFolders(listOf("INBOX"))
        }
        ready.await()
        pusher.start()
        setFolders.join()

        return becomesListening(pusher).also {
            pusher.stop()
            testEnd.countDown()
        }
    }

    private fun becomesListening(pusher: ImapBackendPusher): Boolean {
        val end = System.nanoTime() + MAX_WAIT_NS
        while (System.nanoTime() < end) {
            if (pusher.isListening) {
                // The other thread may still take the folder away.
                Thread.sleep(1)
                if (pusher.isListening) return true
            }
            Thread.yield()
        }
        return false
    }

    private fun createPusher(testEnd: CountDownLatch) = ImapBackendPusher(
        imapStore = TestImapStore(),
        powerManager = object : PowerManager {
            override fun newWakeLock(tag: String) = NoWakeLock
        },
        idleRefreshManager = NoTimers,
        pushConfigProvider = object : ImapPushConfigProvider {
            override val maxPushFoldersFlow = MutableStateFlow(10)
            override val idleRefreshMinutesFlow = MutableStateFlow(15)
        },
        callback = object : BackendPusherCallback {
            // The first synchronization lasts until the end of the test, so that no connection is needed.
            override fun onPushEvent(folderServerId: String) = testEnd.await()
            override fun onPushError(exception: Exception) = Unit
            override suspend fun onPushNotSupported() = Unit
        },
        accountId = "account",
        logger = NoLogger,
    )

    /** The shared TestLogger keeps its events in a list that several threads can't fill at once. */
    private object NoLogger : Logger {
        override fun verbose(tag: String, throwable: Throwable?, message: () -> String) = Unit
        override fun debug(tag: String, throwable: Throwable?, message: () -> String) = Unit
        override fun info(tag: String, throwable: Throwable?, message: () -> String) = Unit
        override fun warn(tag: String, throwable: Throwable?, message: () -> String) = Unit
        override fun error(tag: String, throwable: Throwable?, message: () -> String) = Unit
    }

    private object NoWakeLock : WakeLock {
        override fun acquire(timeout: Long) = Unit
        override fun acquire() = Unit
        override fun setReferenceCounted(counted: Boolean) = Unit
        override fun release() = Unit
    }

    private object NoTimers : IdleRefreshManager {
        override fun startTimer(timeout: Long, callback: () -> Unit) = object : IdleRefreshTimer {
            override val isWaiting = true
            override fun cancel() = Unit
        }

        override fun resetTimers() = Unit
    }
}
