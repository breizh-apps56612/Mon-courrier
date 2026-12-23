package net.thunderbird.feature.widget.message.list

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.fsck.k9.CoreResourceProvider
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.activity.MessageHomeActivity.Companion.intentDisplaySearch
import com.fsck.k9.activity.compose.MessageActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.android.account.SortType
import net.thunderbird.core.preference.GeneralSettingsManager
import net.thunderbird.feature.account.AccountIdFactory
import net.thunderbird.feature.navigation.drawer.api.look.LookPalette
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.search.legacy.LocalMessageSearch
import net.thunderbird.feature.search.legacy.SearchAccount.Companion.createUnifiedInboxSearch
import net.thunderbird.feature.widget.message.list.ui.MessageListWidgetContent
import net.thunderbird.feature.widget.message.list.ui.WidgetIntents
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * The Mon Courrier home screen widget.
 *
 * Stability rules:
 * - Mails are read before the first frame, so the widget never shows "no mails" while loading.
 * - A failed read keeps the last content instead of emptying the widget.
 * - Taps use real activity intents attached to the widget (no code run in the background), so they
 *   keep working when the app process has been stopped by Android.
 */
internal class MessageListWidget : GlanceAppWidget(), KoinComponent {

    private val messageListLoader: MessageListLoader by inject()
    private val coreResourceProvider: CoreResourceProvider by inject()
    private val generalSettingsManager: GeneralSettingsManager by inject()
    private val accountManager: LegacyAccountManager by inject()

    override val sizeMode: SizeMode = SizeMode.Exact

    companion object {
        // What each mailbox shows (key: WidgetBoxStore value). A widget on screen follows its box on its own.
        private val shown = MutableStateFlow<Map<String, WidgetMailData>>(emptyMap())

        // The colours the widget was last drawn with: choosing another theme draws it again.
        @Volatile
        private var shownPalette: LookPalette? = null

        // When each mailbox was last read.
        private val loadedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

        private const val FRESH_MS = 5_000L
        private const val MESSAGE_COUNT = 25
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val box = WidgetBoxStore.get(context, appWidgetId)
        // Just read by the updater: no need to read the whole inbox a second time.
        val readAt = loadedAt[box]
        if (readAt == null || SystemClock.elapsedRealtime() - readAt > FRESH_MS) reloadBox(box)
        val intents = createIntents(context, box)

        provideContent {
            val all by shown.collectAsState()

            MessageListWidgetContent(
                data = all[box] ?: WidgetMailData.EMPTY,
                isLoaded = all.containsKey(box),
                intents = intents,
            )
        }
    }

    /**
     * Reads again the mailboxes shown by the widgets on the home screen. Returns false when they would show exactly
     * the same thing: sending them again to the home screen makes Android build all their rows again, which stutters.
     */
    internal suspend fun reload(context: Context): Boolean {
        val manager = GlanceAppWidgetManager(context)
        val boxes = manager.getGlanceIds(MessageListWidget::class.java)
            .map { WidgetBoxStore.get(context, manager.getAppWidgetId(it)) }
            .toSet()
        val palette = LookStore.palette
        var changed = palette != shownPalette
        boxes.forEach { box -> if (reloadBox(box)) changed = true }
        shownPalette = palette
        return changed
    }

    /** Reads one mailbox again. Returns true when what it shows changed. */
    internal suspend fun reloadBox(box: String): Boolean {
        val data = load(box) ?: return false
        loadedAt[box] = SystemClock.elapsedRealtime()
        if (shown.value[box] == data) return false
        shown.update { it + (box to data) }
        return true
    }

    /** The account of a mailbox, or null for every inbox together (or an account that was removed). */
    private fun accountOf(box: String): LegacyAccount? {
        if (box == WidgetBoxStore.ALL) return null
        return runCatching { accountManager.findById(AccountIdFactory.of(box)) }.getOrNull()
    }

    private fun searchOf(box: String): LocalMessageSearch {
        val account = accountOf(box)
        val inbox = account?.inboxFolderId
        if (account == null || inbox == null) {
            return createUnifiedInboxSearch(
                title = coreResourceProvider.unifiedInboxTitle(),
                detail = coreResourceProvider.unifiedInboxDetail(),
            ).relatedSearch
        }
        return LocalMessageSearch().apply {
            id = account.id
            addAccountId(account.id)
            addAllowedFolder(inbox)
        }
    }

    private suspend fun load(box: String): WidgetMailData? = withContext(Dispatchers.IO) {
        val messageListConfig = MessageListConfig(
            search = searchOf(box),
            showingThreadedList = generalSettingsManager.getConfig()
                .display.inboxSettings.isThreadedViewEnabled,
            sortType = SortType.SORT_DATE,
            sortAscending = false,
            sortDateAscending = false,
        )
        val boxName = accountOf(box)?.let { account -> account.profile.name.trim().ifEmpty { account.email } }
        messageListLoader.getWidgetData(messageListConfig, MESSAGE_COUNT)?.copy(boxName = boxName)
    }

    private fun createIntents(context: Context, box: String): WidgetIntents {
        val openApp = intentDisplaySearch(
            context = context,
            search = searchOf(box),
            noThreading = true,
            newTask = true,
            clearTop = true,
        ).apply {
            // One tap target per mailbox, so two widgets on two boxes open each their own.
            data = Uri.parse("moncourrier://widget/box/${box.ifEmpty { "all" }}")
        }
        val compose = Intent(context, MessageCompose::class.java).apply {
            action = MessageCompose.ACTION_COMPOSE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        fun tool(name: String) = Intent(openApp).apply {
            putExtra(MessageHomeActivity.EXTRA_WIDGET_TOOL, name)
            // A different address per shortcut, so Android keeps one tap target for each.
            data = Uri.parse("moncourrier://widget/$name/${box.ifEmpty { "all" }}")
        }
        return WidgetIntents(
            openApp = openApp,
            assistant = tool(MessageHomeActivity.WIDGET_TOOL_ASSISTANT),
            search = tool(MessageHomeActivity.WIDGET_TOOL_SEARCH),
            attachments = tool(MessageHomeActivity.WIDGET_TOOL_ATTACHMENTS),
            tools = tool(MessageHomeActivity.WIDGET_TOOL_TOOLS),
            compose = compose,
            reply = { item -> MessageActions.getActionReplyIntent(context, item.messageReference) },
            openMessage = { item ->
                MessageHomeActivity.actionDisplayMessageIntent(context, item.messageReference).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            },
        )
    }
}
