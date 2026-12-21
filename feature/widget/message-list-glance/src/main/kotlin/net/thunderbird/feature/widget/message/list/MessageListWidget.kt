package net.thunderbird.feature.widget.message.list

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.fsck.k9.CoreResourceProvider
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.activity.MessageHomeActivity.Companion.intentDisplaySearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.SortType
import net.thunderbird.core.preference.GeneralSettingsManager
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

    override val sizeMode: SizeMode = SizeMode.Exact

    companion object {
        @Volatile
        private var lastData = WidgetMailData.EMPTY

        @Volatile
        private var hasLoaded = false

        internal val refreshTick = MutableStateFlow(0L)
        private const val MESSAGE_COUNT = 25
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val startTick = refreshTick.value
        val initial = load() ?: lastData
        val intents = createIntents(context)

        provideContent {
            var data by remember { mutableStateOf(initial) }
            val tick by refreshTick.collectAsState()

            LaunchedEffect(tick) {
                if (tick != startTick) {
                    load()?.let { data = it }
                }
            }

            MessageListWidgetContent(
                data = data,
                isLoaded = hasLoaded,
                intents = intents,
            )
        }
    }

    private suspend fun load(): WidgetMailData? = withContext(Dispatchers.IO) {
        val unifiedInboxSearch = createUnifiedInboxSearch(
            title = coreResourceProvider.unifiedInboxTitle(),
            detail = coreResourceProvider.unifiedInboxDetail(),
        ).relatedSearch
        val messageListConfig = MessageListConfig(
            search = unifiedInboxSearch,
            showingThreadedList = generalSettingsManager.getConfig()
                .display.inboxSettings.isThreadedViewEnabled,
            sortType = SortType.SORT_DATE,
            sortAscending = false,
            sortDateAscending = false,
        )
        messageListLoader.getWidgetData(messageListConfig, MESSAGE_COUNT)?.also {
            lastData = it
            hasLoaded = true
        }
    }

    private fun createIntents(context: Context): WidgetIntents {
        val unifiedFoldersSearch = createUnifiedInboxSearch(
            title = coreResourceProvider.unifiedInboxTitle(),
            detail = coreResourceProvider.unifiedInboxDetail(),
        )
        val openApp = intentDisplaySearch(
            context = context,
            search = unifiedFoldersSearch.relatedSearch,
            noThreading = true,
            newTask = true,
            clearTop = true,
        )
        val compose = Intent(context, MessageCompose::class.java).apply {
            action = MessageCompose.ACTION_COMPOSE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        fun tool(name: String) = Intent(openApp).apply {
            putExtra(MessageHomeActivity.EXTRA_WIDGET_TOOL, name)
            // A different address per shortcut, so Android keeps one tap target for each.
            data = Uri.parse("moncourrier://widget/$name")
        }
        return WidgetIntents(
            openApp = openApp,
            assistant = tool(MessageHomeActivity.WIDGET_TOOL_ASSISTANT),
            search = tool(MessageHomeActivity.WIDGET_TOOL_SEARCH),
            attachments = tool(MessageHomeActivity.WIDGET_TOOL_ATTACHMENTS),
            tools = tool(MessageHomeActivity.WIDGET_TOOL_TOOLS),
            compose = compose,
            openMessage = { item ->
                MessageHomeActivity.actionDisplayMessageIntent(context, item.messageReference).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            },
        )
    }
}
