package net.thunderbird.feature.widget.message.list

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.CoreResourceProvider
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.activity.MessageHomeActivity.Companion.intentDisplaySearch
import com.fsck.k9.activity.compose.MessageActions
import com.fsck.k9.ui.messagelist.MorningBrief
import com.fsck.k9.ui.messagelist.WidgetDays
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
import net.thunderbird.feature.widget.message.list.ui.BoxChoice
import net.thunderbird.feature.widget.message.list.ui.BoxPicker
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
        // Le mot du jour, written by the app (see MorningBrief); the same for every widget.
        private val brief = MutableStateFlow<MorningBrief.Brief?>(null)

        // The days ahead of Le cadran, written by the app (see WidgetDays); the same for every widget.
        private val days = MutableStateFlow<List<WidgetDays.Event>>(emptyList())

        private val shown = MutableStateFlow<Map<String, WidgetMailData>>(emptyMap())

        // The colours the widget was last drawn with: choosing another theme draws it again.
        @Volatile
        private var shownPalette: LookPalette? = null

        // When each mailbox was last read.
        private val loadedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

        // Which box each widget shows, and which widgets have their list of boxes open (key: appWidgetId).
        private val boxOf = MutableStateFlow<Map<Int, String>>(emptyMap())
        private val menuOpen = MutableStateFlow<Set<Int>>(emptySet())
        private val modeOf = MutableStateFlow<Map<Int, WidgetMode>>(emptyMap())

        /** Opens or closes the list of boxes of a widget. Returns true when it is now open. */
        internal fun toggleMenu(context: Context, appWidgetId: Int): Boolean {
            boxOf.update { it + (appWidgetId to WidgetBoxStore.get(context, appWidgetId)) }
            var opened = false
            menuOpen.update { open ->
                opened = appWidgetId !in open
                if (opened) open + appWidgetId else open - appWidgetId
            }
            return opened
        }

        /** Shows another look on a widget and closes its list of boxes. */
        internal fun showMode(appWidgetId: Int, mode: WidgetMode) {
            modeOf.update { it + (appWidgetId to mode) }
            menuOpen.update { it - appWidgetId }
        }

        /** Shows [box] on a widget and closes its list of boxes. */
        internal fun showBox(context: Context, appWidgetId: Int, box: String) {
            boxOf.update { it + (appWidgetId to box) }
            menuOpen.update { it - appWidgetId }
        }

        private const val FRESH_MS = 5_000L
        private const val MESSAGE_COUNT = 25
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val startBox = WidgetBoxStore.get(context, appWidgetId)
        boxOf.update { it + (appWidgetId to startBox) }
        val startMode = WidgetBoxStore.mode(context, appWidgetId)
        modeOf.update { it + (appWidgetId to startMode) }
        // Just read by the updater: no need to read the whole inbox a second time.
        val readAt = loadedAt[startBox]
        if (readAt == null || SystemClock.elapsedRealtime() - readAt > FRESH_MS) reloadBox(startBox)
        if (brief.value == null) brief.value = MorningBrief.read(context)
        days.value = WidgetDays.read(context)
        MorningBrief.prepare(context)

        provideContent {
            val all by shown.collectAsState()
            val boxes by boxOf.collectAsState()
            val open by menuOpen.collectAsState()
            val word by brief.collectAsState()
            val ahead by days.collectAsState()
            val modes by modeOf.collectAsState()
            val box = boxes[appWidgetId] ?: startBox
            val intents = remember(box) { createIntents(context, box) }
            val picker = boxPicker(context, box, appWidgetId in open, all).copy(mode = modes[appWidgetId] ?: startMode)

            MessageListWidgetContent(
                data = all[box] ?: WidgetMailData.EMPTY,
                isLoaded = all.containsKey(box),
                intents = intents,
                picker = picker,
                brief = word,
                days = ahead,
            )
        }
    }

    /** The mailbox picker: every inbox together, then each address, with their unread counts once read. */
    private fun boxPicker(context: Context, box: String, isOpen: Boolean, all: Map<String, WidgetMailData>): BoxPicker {
        val accounts = runCatching { accountManager.findAll() }.getOrDefault(emptyList())
        val choices = listOf(
            BoxChoice(
                WidgetBoxStore.ALL,
                context.getString(R.string.message_list_glance_widget_box_all),
                all[WidgetBoxStore.ALL]?.unreadCount,
            ),
        ) + accounts.map { account ->
            val key = account.id.toString()
            BoxChoice(key, account.email, all[key]?.unreadCount)
        }
        val label = choices.firstOrNull { it.key == box }?.label ?: choices.first().label
        return BoxPicker(current = box, label = label, choices = choices, isOpen = isOpen)
    }

    /** Reads every box, for the unread counts of the open list of boxes. */
    internal suspend fun reloadAllBoxes() {
        val keys = listOf(WidgetBoxStore.ALL) +
            runCatching { accountManager.findAll() }.getOrDefault(emptyList()).map { it.id.toString() }
        keys.forEach { reloadBox(it) }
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
        val newBrief = MorningBrief.read(context)
        if (newBrief != brief.value) {
            brief.value = newBrief
            changed = true
        }
        val newDays = WidgetDays.read(context)
        if (newDays != days.value) {
            days.value = newDays
            changed = true
        }
        MorningBrief.prepare(context)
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

    /** What the widget shows of a mailbox, and its tap targets, for the preview of the widget. */
    internal suspend fun dataOf(box: String): WidgetMailData = load(box) ?: WidgetMailData.EMPTY

    internal fun createIntents(context: Context, box: String): WidgetIntents {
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
            openReference = { identity ->
                MessageReference.parse(identity)?.let { reference ->
                    MessageHomeActivity.actionDisplayMessageIntent(context, reference).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
            },
            replyReference = { identity ->
                MessageReference.parse(identity)?.let { MessageActions.getActionReplyIntent(context, it) }
            },
            openMessage = { item ->
                MessageHomeActivity.actionDisplayMessageIntent(context, item.messageReference).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            },
        )
    }
}
