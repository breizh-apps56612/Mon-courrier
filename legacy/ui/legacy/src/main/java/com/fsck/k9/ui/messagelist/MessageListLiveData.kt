package com.fsck.k9.ui.messagelist

import androidx.lifecycle.LiveData
import app.k9mail.legacy.mailstore.MessageListChangedListener
import app.k9mail.legacy.mailstore.MessageListRepository
import com.fsck.k9.search.getLegacyAccountUuids
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.feature.account.AccountIdFactory

class MessageListLiveData(
    private val messageListLoader: MessageListLoader,
    private val accountManager: LegacyAccountManager,
    private val messageListRepository: MessageListRepository,
    private val coroutineScope: CoroutineScope,
    val config: MessageListConfig,
    private val prepare: (List<MessageListItem>) -> Unit = {},
) : LiveData<MessageListInfo>() {

    private val messageListChangedListener = MessageListChangedListener {
        loadMessageListAsync()
    }

    // Only one load at a time: during the sync of a big mailbox, every new mail asked for a new full load, and the
    // loads ran side by side (each one holds every mail of the list), until the app ran out of memory (bench, real
    // mailbox, 21 Dec. 2026). Changes that arrive during a load are merged into a single new load afterwards.
    private var loading = false
    private var changedWhileLoading = false

    private fun loadMessageListAsync() {
        coroutineScope.launch(Dispatchers.Main) {
            if (loading) {
                changedWhileLoading = true
                return@launch
            }
            loading = true
            try {
                do {
                    changedWhileLoading = false
                    val messageList = withContext(Dispatchers.IO) {
                        messageListLoader.getMessageList(config).also { prepare(it.messageListItems) }
                    }
                    value = messageList
                    if (changedWhileLoading) delay(RELOAD_PAUSE_MS)
                } while (changedWhileLoading)
            } finally {
                loading = false
            }
        }
    }

    private companion object {
        const val RELOAD_PAUSE_MS = 500L
    }

    override fun onActive() {
        super.onActive()

        registerMessageListChangedListenerAsync()
        loadMessageListAsync()
    }

    override fun onInactive() {
        super.onInactive()
        messageListRepository.removeListener(messageListChangedListener)
    }

    private fun registerMessageListChangedListenerAsync() {
        coroutineScope.launch(Dispatchers.IO) {
            val accountUuids = config.search.getLegacyAccountUuids(accountManager)

            for (accountUuid in accountUuids) {
                messageListRepository.addListener(AccountIdFactory.of(accountUuid), messageListChangedListener)
            }
        }
    }
}
