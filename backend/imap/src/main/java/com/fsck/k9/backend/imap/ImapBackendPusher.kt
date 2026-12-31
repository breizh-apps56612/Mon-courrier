package com.fsck.k9.backend.imap

import com.fsck.k9.backend.api.BackendPusher
import com.fsck.k9.backend.api.BackendPusherCallback
import com.fsck.k9.mail.AuthenticationFailedException
import com.fsck.k9.mail.power.PowerManager
import com.fsck.k9.mail.store.imap.IdleRefreshManager
import com.fsck.k9.mail.store.imap.IdleRefreshTimeoutProvider
import com.fsck.k9.mail.store.imap.IdleRefreshTimer
import com.fsck.k9.mail.store.imap.ImapStore
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.thunderbird.components.core.logging.Logger
import net.thunderbird.core.common.exception.MessagingException

private const val TAG = "ImapBackendPusher"

private const val IO_ERROR_TIMEOUT = 5 * 60 * 1000L

// Mon Courrier: a connection cut by the server or the network comes back at once. Only a second failure soon after waits
// for IO_ERROR_TIMEOUT, so that a server that keeps refusing does not drain the battery.
private const val QUICK_RETRY_DELAY = 3 * 1000L
private const val QUICK_RETRY_FALLBACK = 90 * 1000L
private const val QUICK_RETRY_WINDOW = 3 * 60 * 1000L
private const val UNEXPECTED_ERROR_TIMEOUT = 60 * 60 * 1000L

/**
 * Manages [ImapFolderPusher] instances that listen for changes to individual folders.
 */
internal class ImapBackendPusher(
    private val imapStore: ImapStore,
    private val powerManager: PowerManager,
    private val idleRefreshManager: IdleRefreshManager,
    private val pushConfigProvider: ImapPushConfigProvider,
    private val callback: BackendPusherCallback,
    private val accountId: String,
    private val logger: Logger,
    backgroundDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BackendPusher, ImapPusherCallback {
    private val coroutineScope = CoroutineScope(backgroundDispatcher)
    private val lock = Any()
    private val pushFolders = mutableMapOf<String, ImapFolderPusher>()
    private var currentFolderServerIds: Collection<String> = emptySet()
    private val pushFolderSleeping = mutableMapOf<String, IdleRefreshTimer>()
    private val lastIoErrorAt = mutableMapOf<String, Long>()

    override val isListening: Boolean
        get() = synchronized(lock) { pushFolders.isNotEmpty() && pushFolderSleeping.values.none { it.isWaiting } }

    private val idleRefreshTimeoutProvider = object : IdleRefreshTimeoutProvider {
        override val idleRefreshTimeoutMs
            get() = currentIdleRefreshMs
    }

    @Volatile
    private var currentMaxPushFolders = 0

    @Volatile
    private var currentIdleRefreshMs = 15 * 60 * 1000L

    override fun start() {
        coroutineScope.launch {
            pushConfigProvider.maxPushFoldersFlow.collect { maxPushFolders ->
                currentMaxPushFolders = maxPushFolders
                updateFolders()
            }
        }

        coroutineScope.launch {
            pushConfigProvider.idleRefreshMinutesFlow.collect { idleRefreshMinutes ->
                currentIdleRefreshMs = idleRefreshMinutes * 60 * 1000L
                refreshFolderTimers()
            }
        }
    }

    private fun refreshFolderTimers() {
        synchronized(lock) {
            for (pushFolder in pushFolders.values) {
                pushFolder.refresh()
            }
        }
    }

    override fun updateFolders(folderServerIds: Collection<String>) {
        logger.verbose(tag = TAG) { "ImapBackendPusher.updateFolders(): $folderServerIds" }

        synchronized(lock) { currentFolderServerIds = folderServerIds }
        updateFolders()
    }

    // Mon Courrier: the list and the limit are read under the same lock that applies them. Read before it, an old empty
    // list could overwrite the inbox at startup, and nothing listened until the next network change.
    private fun updateFolders() {
        val stopFolderPushers: List<ImapFolderPusher>
        val startFolderPushers: List<ImapFolderPusher>
        synchronized(lock) {
            val folderServerIds = currentFolderServerIds
            val maxPushFolders = currentMaxPushFolders
            val pushFolderServerIds = if (folderServerIds.size > maxPushFolders) {
                folderServerIds.take(maxPushFolders).also { pushFolderServerIds ->
                    logger.verbose(tag = TAG) { "..limiting Push to $maxPushFolders folders: $pushFolderServerIds" }
                }
            } else {
                folderServerIds
            }

            val oldRunningFolderServerIds = pushFolders.keys
            val oldFolderServerIds = oldRunningFolderServerIds + pushFolderSleeping.keys
            val removeFolderServerIds = oldFolderServerIds - pushFolderServerIds
            stopFolderPushers = removeFolderServerIds
                .asSequence()
                .onEach { folderServerId -> cancelRetryTimer(folderServerId) }
                .map { folderServerId -> pushFolders.remove(folderServerId) }
                .filterNotNull()
                .toList()

            val startFolderServerIds = pushFolderServerIds - oldRunningFolderServerIds
            startFolderPushers = startFolderServerIds
                .asSequence()
                .filterNot { folderServerId -> isWaitingForRetry(folderServerId) }
                .onEach { folderServerId -> pushFolderSleeping.remove(folderServerId) }
                .map { folderServerId ->
                    createImapFolderPusher(folderServerId).also { folderPusher ->
                        pushFolders[folderServerId] = folderPusher
                    }
                }
                .toList()
        }

        for (folderPusher in stopFolderPushers) {
            folderPusher.stop()
        }

        for (folderPusher in startFolderPushers) {
            folderPusher.start()
        }
    }

    override fun stop() {
        logger.verbose(tag = TAG) { "ImapBackendPusher.stop()" }

        coroutineScope.cancel()

        synchronized(lock) {
            for (pushFolder in pushFolders.values) {
                pushFolder.stop()
            }
            pushFolders.clear()

            for (retryTimer in pushFolderSleeping.values) {
                retryTimer.cancel()
            }
            pushFolderSleeping.clear()

            currentFolderServerIds = emptySet()
        }
    }

    override fun reconnect() {
        logger.verbose(tag = TAG) { "ImapBackendPusher.reconnect()" }

        synchronized(lock) {
            for (pushFolder in pushFolders.values) {
                pushFolder.stop()
            }
            pushFolders.clear()

            for (retryTimer in pushFolderSleeping.values) {
                retryTimer.cancel()
            }
            pushFolderSleeping.clear()
        }

        imapStore.closeAllConnections()

        updateFolders()
    }

    override fun retryNow() {
        val hadSleepingFolders = synchronized(lock) {
            for (retryTimer in pushFolderSleeping.values) {
                retryTimer.cancel()
            }
            pushFolderSleeping.isNotEmpty().also { pushFolderSleeping.clear() }
        }

        if (hadSleepingFolders) updateFolders()
    }

    private fun createImapFolderPusher(folderServerId: String): ImapFolderPusher {
        return ImapFolderPusher(
            imapStore = imapStore,
            powerManager = powerManager,
            idleRefreshManager = idleRefreshManager,
            callback = this,
            accountId = accountId,
            folderServerId = folderServerId,
            idleRefreshTimeoutProvider = idleRefreshTimeoutProvider,
            logger = logger,
        )
    }

    override fun onPushEvent(folderServerId: String) {
        callback.onPushEvent(folderServerId)
        idleRefreshManager.resetTimers()
    }

    override fun onPushError(folderServerId: String, exception: Exception) {
        synchronized(lock) {
            pushFolders.remove(folderServerId)

            when (exception) {
                is AuthenticationFailedException -> {
                    logger.verbose(tag = TAG, throwable = exception) {
                        "Authentication failure when attempting to use IDLE"
                    }
                    // TODO: This could be happening because of too many connections to the host. Ideally we'd want to
                    //  detect this case and use a lower timeout.

                    startRetryTimer(folderServerId, UNEXPECTED_ERROR_TIMEOUT)
                }
                is IOException -> {
                    logger.verbose(tag = TAG, throwable = exception) { "I/O error while trying to use IDLE" }

                    retryAfterIoError(folderServerId)
                }
                is MessagingException -> {
                    logger.verbose(tag = TAG, throwable = exception) { "MessagingException" }

                    if (exception.isPermanentFailure) {
                        startRetryTimer(folderServerId, UNEXPECTED_ERROR_TIMEOUT)
                    } else {
                        retryAfterIoError(folderServerId)
                    }
                }
                else -> {
                    logger.verbose(tag = TAG, throwable = exception) { "Unexpected error" }
                    startRetryTimer(folderServerId, UNEXPECTED_ERROR_TIMEOUT)
                }
            }

            if (pushFolders.isEmpty()) {
                callback.onPushError(exception)
            }
        }
    }

    override fun onPushNotSupported() {
        coroutineScope.launch {
            callback.onPushNotSupported()
        }
    }

    private fun retryAfterIoError(folderServerId: String) {
        val now = System.currentTimeMillis()
        val lastError = lastIoErrorAt.put(folderServerId, now)
        if (lastError != null && now - lastError < QUICK_RETRY_WINDOW) {
            startRetryTimer(folderServerId, IO_ERROR_TIMEOUT)
            return
        }

        // The timer wakes the phone if it falls asleep before the short delay is over.
        startRetryTimer(folderServerId, QUICK_RETRY_FALLBACK)
        coroutineScope.launch {
            delay(QUICK_RETRY_DELAY)
            synchronized(lock) { cancelRetryTimer(folderServerId) }
            updateFolders()
        }
    }

    private fun startRetryTimer(folderServerId: String, timeout: Long) {
        logger.verbose(tag = TAG) { "ImapBackendPusher for folder $folderServerId sleeping for $timeout ms" }
        pushFolderSleeping[folderServerId] = idleRefreshManager.startTimer(timeout, ::restartFolderPushers)
    }

    private fun cancelRetryTimer(folderServerId: String) {
        logger.verbose(tag = TAG) { "Canceling ImapBackendPusher retry timer for folder $folderServerId" }
        pushFolderSleeping.remove(folderServerId)?.cancel()
    }

    private fun isWaitingForRetry(folderServerId: String): Boolean {
        return pushFolderSleeping[folderServerId]?.isWaiting == true
    }

    private fun restartFolderPushers() {
        logger.verbose(tag = TAG) { "Refreshing ImapBackendPusher (at least one retry timer has expired)" }

        updateFolders()
    }
}
