package com.fsck.k9.ui.messagelist

import android.annotation.SuppressLint
import android.content.res.Resources
import android.content.res.Resources.Theme
import android.view.LayoutInflater
import android.view.View
import android.view.View.OnClickListener
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.contacts.ContactPictureLoader
import com.fsck.k9.ui.messagelist.item.BannerInlineListInAppNotificationViewHolder
import com.fsck.k9.ui.messagelist.item.ComposableMessageViewHolder
import com.fsck.k9.ui.messagelist.item.CategoryBarViewHolder
import com.fsck.k9.ui.messagelist.item.DayHeaderViewHolder
import com.fsck.k9.ui.messagelist.item.FooterViewHolder
import com.fsck.k9.ui.messagelist.item.MessageListViewHolder
import com.fsck.k9.ui.messagelist.item.MessageViewHolder
import com.fsck.k9.ui.messagelist.item.MessageViewHolderColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.common.contact.ContactRepository
import net.thunderbird.core.featureflag.FeatureFlagProvider
import net.thunderbird.core.featureflag.FeatureFlagResult
import net.thunderbird.core.featureflag.keys.GeneratedFeatureFlagKey
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.account.avatar.AvatarMonogramCreator
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import net.thunderbird.feature.notification.api.content.InAppNotification
import net.thunderbird.feature.notification.api.ui.action.NotificationAction

private const val FOOTER_ID = 1L
private const val IN_APP_NOTIFICATION_BANNER_INLINE_LIST_ID = -1L

private const val TYPE_MESSAGE = 0
private const val TYPE_FOOTER = 1
private const val TYPE_IN_APP_NOTIFICATION_BANNER_INLINE_LIST = 2
private const val TYPE_CATEGORY_BAR = 3
private const val TYPE_DAY_HEADER = 4
private const val CATEGORY_BAR_ID = -2L

@Suppress("LongParameterList")
class MessageListAdapter internal constructor(
    private val theme: Theme,
    private val res: Resources,
    private val layoutInflater: LayoutInflater,
    private val contactsPictureLoader: ContactPictureLoader,
    private val listItemListener: MessageListItemActionListener,
    private val appearance: () -> MessageListAppearance,
    private val themeProvider: FeatureThemeProvider,
    private val featureFlagProvider: FeatureFlagProvider,
    private val contactRepository: ContactRepository,
    private val avatarMonogramCreator: AvatarMonogramCreator,
    private val formatDate: (Long) -> String,
) : RecyclerView.Adapter<MessageListViewHolder>() {

    val colors: MessageViewHolderColors = MessageViewHolderColors.resolveColors(theme)

    var viewItems: List<MessageListViewItem> = emptyList()
        @SuppressLint("NotifyDataSetChanged")
        set(value) {
            val oldMessageList = field

            rawItems = value.filter {
                it !is MessageListViewItem.CategoryBar && it !is MessageListViewItem.DayHeader
            }
            val decorated = decorate(rawItems)
            field = decorated
            val messages = decorated.filterMessageListItem()
            accountUuids = messages.map { it.account.id.toString() }.toSet()
            messagesMap = messages.associateBy { it.key }
            positions = null

            if (selected.isNotEmpty()) {
                val keys = messagesMap.keys
                selected = selected.intersect(keys)
            }

            val diffResult = DiffUtil.calculateDiff(
                MessageListDiffCallback(oldMessageList = oldMessageList, newMessageList = decorated),
            )
            diffResult.dispatchUpdatesTo(this)
        }

    /** Mon Courrier : les mails triés, lus par les écrans d'accueil des thèmes Casiers et Un par un. */
    internal var sorted: SortedMails? by mutableStateOf(null)
        private set

    private var rawItems: List<MessageListViewItem> = emptyList()

    /** Every item given to the list, including the mails the chips hide. [viewItems] only has the ones shown. */
    val allItems: List<MessageListViewItem> get() = rawItems
    private var filter = MailFilter()
    private val rulesStore by lazy { MailRulesStore(layoutInflater.context) }

    private fun updateFilter(newFilter: MailFilter) {
        filter = newFilter
        MailCategoryHub.mirror(newFilter.category?.name)
        viewItems = rawItems
    }

    private val menuListener: (String?) -> Unit = { key ->
        val category = key?.let { name -> MailCategory.entries.firstOrNull { it.name == name } }
        if (filter.category != category) filter = filter.copy(category = category, sub = null, detail = null)
        viewItems = rawItems
    }

    private var scamVersion = ScamStore.version
    private val rulesListener: () -> Unit = {
        reapplyRules()
        if (scamVersion != ScamStore.version) {
            // Les mails n'ont pas changé, seulement leur alerte arnaque : la liste ne le verrait pas seule.
            scamVersion = ScamStore.version
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        MailCategoryHub.addListener(menuListener)
        MailCategoryHub.addRulesListener(rulesListener)
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        MailCategoryHub.removeListener(menuListener)
        MailCategoryHub.removeRulesListener(rulesListener)
        sortJob?.cancel()
        super.onDetachedFromRecyclerView(recyclerView)
    }

    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var sortJob: Job? = null

    /** Sorts again after a change of the rules, the AI or the waiting bin; the slow part runs in the background. */
    private fun reapplyRules() {
        sortJob?.cancel()
        if (MailSorter.isWarm(rulesStore.rules())) {
            viewItems = rawItems
            return
        }
        val items = rawItems.filterMessageListItem()
        sortJob = background.launch {
            MailSorter.warmUp(items, rulesStore.rules())
            withContext(Dispatchers.Main) { viewItems = rawItems }
        }
    }

    /** Adds the chips and the day titles around the mails, and hides the mails that the chips filter out. */
    private fun decorate(raw: List<MessageListViewItem>): List<MessageListViewItem> =
        try {
            decorateUnsafe(raw)
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            // Sorting must never break the list: show the mails as they are.
            raw
        }

    private fun decorateUnsafe(raw: List<MessageListViewItem>): List<MessageListViewItem> {
        val allMessages = raw.filterIsInstance<MessageListViewItem.Message>().filter { !DeferredTrash.isHidden(it.item) && !Snooze.isHidden(it.item) }
        if (allMessages.isEmpty()) {
            sorted = SortedMails(emptyList(), emptyMap())
            return raw.filter { it !is MessageListViewItem.Message }
        }

        InboxSnapshot.items = allMessages.map { it.item }
        val rules = rulesStore.rules()
        val sorts = allMessages.associate { it.item.uniqueId to MailSorter.sort(it.item, rules) }
        sorted = SortedMails(InboxSnapshot.items, sorts)
        MailTodo.refreshSoon()
        if (MailAi.isActive) {
            // Les mails pas encore vus par l'IA partent en arrière-plan, les plus récents d'abord.
            val unsorted = allMessages.filter {
                val source = sorts[it.item.uniqueId]?.source
                source == MailSort.Source.KEYWORDS || source == MailSort.Source.SENDER
            } +
                // Puis ceux rangés avant les sous-sous-filtres, pour leur donner un troisième niveau précis.
                allMessages.filter {
                    sorts[it.item.uniqueId]?.source == MailSort.Source.AI && MailAi.needsDetail(
                        it.item.displayAddress?.address.orEmpty(),
                        it.item.displayName.toString(),
                        it.item.subject.orEmpty(),
                    )
                }
            background.launch {
                MailAi.enqueue(
                    unsorted.map {
                        MailAi.MailForAi(
                            sender = it.item.displayAddress?.address.orEmpty(),
                            name = it.item.displayName.toString(),
                            subject = it.item.subject.orEmpty(),
                            preview = it.item.previewText,
                        )
                    },
                )
            }
        }
        MailCategoryHub.publish(
            counts = sorts.values.groupingBy { it.category.name }.eachCount(),
            unread = allMessages.count { !it.item.isRead },
        )
        val selectedCategory = filter.category
        val selectedSub = filter.sub
        val bar = MessageListViewItem.CategoryBar(
            selected = filter,
            unreadCount = allMessages.count { !it.item.isRead },
            counts = sorts.values.groupingBy { it.category }.eachCount(),
            starredCount = allMessages.count { it.item.isStarred },
            extraState = "${MailAi.isActive}|${MailAi.isModelReady}|${MailAi.downloadProgress()}|${DeferredTrash.count}",
            attachmentCount = allMessages.count { it.item.hasAttachments },
            subCounts = if (selectedCategory == null) {
                emptyList()
            } else {
                val inCategory = sorts.values.filter { it.category == selectedCategory }.groupingBy { it.sub }.eachCount()
                // Ordre alphabétique, « Autres » en dernier.
                MailSorter.alphabetical(inCategory.keys).map { it to (inCategory[it] ?: 0) }
            },
            detailCounts = if (selectedCategory == null || selectedSub == null) {
                emptyList()
            } else {
                val inSub = sorts.values.filter { it.category == selectedCategory && it.sub == selectedSub }
                    .groupingBy { it.detail }.eachCount()
                MailSorter.alphabetical(inSub.keys).map { it to (inSub[it] ?: 0) }
            },
        )

        val today = dayNumber(System.currentTimeMillis())
        var barAdded = false
        var lastDay = Long.MIN_VALUE
        val result = mutableListOf<MessageListViewItem>()
        for (item in raw) {
            if (item !is MessageListViewItem.Message) {
                result.add(item)
                continue
            }
            if (!barAdded) {
                result.add(bar)
                barAdded = true
            }
            val sort = sorts[item.item.uniqueId] ?: continue // Mail dans la corbeille d'attente.
            if (!MailSorter.matches(filter, item.item, sort)) continue

            val day = dayNumber(item.item.messageDate)
            if (day != lastDay) {
                lastDay = day
                result.add(MessageListViewItem.DayHeader(dayLabel(day, today, item.item.messageDate)))
            }
            result.add(item)
        }
        return result
    }

    private fun dayNumber(time: Long): Long {
        val offset = java.util.TimeZone.getDefault().getOffset(time)
        return Math.floorDiv(time + offset, 86_400_000L)
    }

    private fun dayLabel(day: Long, today: Long, time: Long): String = when (today - day) {
        0L -> "Aujourd'hui"
        1L -> "Hier"
        else -> {
            // L'année n'apparaît que pour les mails d'une autre année.
            val calendar = java.util.Calendar.getInstance()
            val thisYear = calendar.get(java.util.Calendar.YEAR)
            calendar.timeInMillis = time
            val pattern = if (calendar.get(java.util.Calendar.YEAR) == thisYear) "EEEE d MMMM" else "EEEE d MMMM yyyy"
            java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(time)
                .replaceFirstChar { it.uppercase() }
        }
    }

    private val timeFormat = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)

    private val messages get() = viewItems.filterMessageListItem()
    private var messagesMap = emptyMap<MessageListItemKey, MessageListItem>()
    private var accountUuids = emptySet<String>()

    // Built on first use. Searching the whole list for each mail made « select all » very slow on a big mailbox.
    private var positions: Map<MessageListItemKey, Int>? = null

    var activeMessage: MessageReference? = null
        set(value) {
            if (value == field) return

            val oldPosition = getPosition(field)
            val newPosition = getPosition(value)

            field = value

            oldPosition?.let { position -> notifyItemChanged(position) }
            newPosition?.let { position -> notifyItemChanged(position) }
        }

    var selected: Set<MessageListItemKey> = emptySet()
        private set(value) {
            if (value == field) return

            // Selection removed
            field.asSequence()
                .filter { key -> key !in value }
                .mapNotNull { key -> messagesMap[key] }
                .mapNotNull { messageListItem -> getPosition(messageListItem) }
                .forEach { position ->
                    notifyItemChanged(position)
                }

            // Selection added
            value.asSequence()
                .filter { key -> key !in field }
                .mapNotNull { key -> messagesMap[key] }
                .mapNotNull { messageListItem -> getPosition(messageListItem) }
                .forEach { position ->
                    notifyItemChanged(position)
                }

            field = value
            selectedCount = calculateSelectionCount()
        }

    val selectedMessages: List<MessageListItem>
        get() = selected.map { messagesMap[it]!! }

    val isAllSelected: Boolean
        get() = selected.isNotEmpty() && selected.size == messages.size

    var selectedCount: Int = 0
        private set

    private val messageClickedListener = OnClickListener { view: View ->
        val messageListItem = getItemFromView(view) ?: return@OnClickListener
        listItemListener.onMessageClicked(messageListItem)
    }

    private val messageLongClickedListener = OnLongClickListener { view: View ->
        getItemFromView(view)?.let { messageListItem ->
            listItemListener.onToggleMessageSelection(messageListItem)
        }
        true
    }

    private val footerClickListener = OnClickListener {
        listItemListener.onFooterClicked()
    }

    private val starClickListener = OnClickListener { view: View ->
        val parentView = view.parent as View
        val messageListItem = getItemFromView(parentView) ?: return@OnClickListener
        listItemListener.onToggleMessageFlag(messageListItem)
    }

    private val contactPictureContainerClickListener = OnClickListener { view: View ->
        val parentView = view.parent as View
        val messageListItem = getItemFromView(parentView) ?: return@OnClickListener
        listItemListener.onToggleMessageSelection(messageListItem)
    }

    private val isInAppNotificationEnabled: Boolean
        get() = featureFlagProvider
            .provide(GeneratedFeatureFlagKey.DISPLAY_IN_APP_NOTIFICATIONS) == FeatureFlagResult.Enabled

    init {
        setHasStableIds(true)
    }

    override fun getItemCount(): Int = viewItems.size

    override fun getItemId(position: Int): Long {
        return viewItems[position].viewId
    }

    override fun getItemViewType(position: Int): Int {
        return viewItems[position].viewType
    }

    fun refreshFormattedDates() {
        notifyItemRangeChanged(0, itemCount)
    }

    private fun getItem(position: Int): MessageListItem = (viewItems[position] as MessageListViewItem.Message).item

    fun getItemByKey(key: MessageListItemKey): MessageListItem? {
        return messagesMap[key]
    }

    fun getItem(messageReference: MessageReference): MessageListItem? {
        return viewItems
            .filterMessageListItem()
            .firstOrNull {
                it.account.id == messageReference.accountId &&
                    it.folderId == messageReference.folderId &&
                    it.messageUid == messageReference.uid
            }
    }

    fun getPosition(messageListItem: MessageListItem): Int? {
        val known = positions ?: buildMap {
            viewItems.forEachIndexed { index, item ->
                if (item is MessageListViewItem.Message) put(item.item.key, index)
            }
        }.also { positions = it }
        return known[messageListItem.key]
    }

    private fun getPosition(messageReference: MessageReference?): Int? {
        if (messageReference == null) return null

        return viewItems
            .map { (it as? MessageListViewItem.Message)?.item }
            .indexOfFirst {
                it != null &&
                    messageReference.equals(it.account.id, it.folderId, it.messageUid)
            }
            .takeIf { it != -1 }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MessageListViewHolder {
        return when (viewType) {
            TYPE_MESSAGE -> {
                val result = featureFlagProvider.provide(GeneratedFeatureFlagKey.USE_COMPOSE_FOR_MESSAGE_LIST_ITEMS)
                if (result.isEnabled()) {
                    createComposableMessageViewHolder(parent)
                } else {
                    createMessageViewHolder(parent)
                }
            }

            TYPE_FOOTER -> FooterViewHolder.create(layoutInflater, parent, footerClickListener)

            TYPE_CATEGORY_BAR -> CategoryBarViewHolder.create(
                context = parent.context,
                onFilterSelected = { updateFilter(it) },
                onRulesChanged = { reapplyRules() },
            )

            TYPE_DAY_HEADER -> DayHeaderViewHolder.create(parent.context)

            TYPE_IN_APP_NOTIFICATION_BANNER_INLINE_LIST if isInAppNotificationEnabled ->
                BannerInlineListInAppNotificationViewHolder(
                    view = ComposeView(context = parent.context),
                    eventFilter = listItemListener::filterInAppNotificationEvents,
                    onNotificationActionClick = listItemListener::onNotificationActionClicked,
                )

            else -> error("Unsupported type: $viewType")
        }
    }

    private fun createMessageViewHolder(parent: ViewGroup): MessageViewHolder =
        MessageViewHolder.create(
            layoutInflater = layoutInflater,
            parent = parent,
            appearance = appearance,
            res = res,
            contactsPictureLoader = contactsPictureLoader,
            colors = colors,
            theme = theme,
            onClickListener = messageClickedListener,
            onLongClickListener = messageLongClickedListener,
            contactPictureContainerClickListener = contactPictureContainerClickListener,
            starClickListener = starClickListener,
        )

    private fun createComposableMessageViewHolder(parent: ViewGroup): MessageListViewHolder =
        ComposableMessageViewHolder.create(
            context = parent.context,
            themeProvider = themeProvider,
            contactRepository = contactRepository,
            avatarMonogramCreator = avatarMonogramCreator,
            onClick = { listItemListener.onMessageClicked(it) },
            onLongClick = { listItemListener.onToggleMessageSelection(it) },
            onFavouriteClick = { listItemListener.onToggleMessageFlag(it) },
            onAvatarClick = { listItemListener.onToggleMessageSelection(it) },
            appearance = appearance,
        )

    override fun onBindViewHolder(holder: MessageListViewHolder, position: Int) {
        when (val viewType = getItemViewType(position)) {
            TYPE_IN_APP_NOTIFICATION_BANNER_INLINE_LIST if isInAppNotificationEnabled ->
                (holder as BannerInlineListInAppNotificationViewHolder).bind()

            TYPE_MESSAGE -> {
                val messageListItem = getItem(position)
                val formattedMessageListItem = messageListItem.withFormattedDate()
                val result = featureFlagProvider.provide(GeneratedFeatureFlagKey.USE_COMPOSE_FOR_MESSAGE_LIST_ITEMS)
                if (result.isEnabled()) {
                    val messageViewHolder = holder as ComposableMessageViewHolder
                    messageViewHolder.bind(
                        item = formattedMessageListItem,
                        isActive = isActiveMessage(messageListItem),
                        isSelected = isSelected(messageListItem),
                    )
                } else {
                    val messageViewHolder = holder as MessageViewHolder
                    messageViewHolder.bind(
                        messageListItem = formattedMessageListItem,
                        isActive = isActiveMessage(messageListItem),
                        isSelected = isSelected(messageListItem),
                    )
                }
            }

            TYPE_CATEGORY_BAR -> {
                (holder as CategoryBarViewHolder).bind(viewItems[position] as MessageListViewItem.CategoryBar)
            }

            TYPE_DAY_HEADER -> {
                (holder as DayHeaderViewHolder).bind((viewItems[position] as MessageListViewItem.DayHeader).label)
            }

            TYPE_FOOTER -> {
                val footerViewHolder = holder as FooterViewHolder
                val footer = viewItems[position] as MessageListViewItem.Footer
                footerViewHolder.bind(footer.text)
            }

            else -> {
                error("Unsupported type: $viewType")
            }
        }
    }

    private fun isActiveMessage(item: MessageListItem): Boolean {
        val activeMessage = this.activeMessage ?: return false

        return item.account.id == activeMessage.accountId &&
            item.folderId == activeMessage.folderId &&
            item.messageUid == activeMessage.uid
    }

    private fun MessageListItem.withFormattedDate(): MessageListItem {
        // Le jour est déjà dans le titre au-dessus des mails : on affiche seulement l'heure.
        // La phrase de l'IA remplace les premiers mots du mail dès qu'elle l'a lu.
        val understood = MailInsight.sentence(messageReference.toIdentityString())?.takeIf { !ScamStore.isSuspicious(this) }
        return copy(
            displayMessageDateTime = timeFormat.format(java.util.Date(messageDate)),
            previewText = understood?.let { "✦ $it" } ?: previewText,
        )
    }

    fun isSelected(item: MessageListItem): Boolean {
        return item.key in selected
    }

    fun toggleSelection(item: MessageListItem) {
        if (messagesMap[item.key] == null) {
            // MessageListItem is no longer in the list
            return
        }

        if (item.key in selected) {
            deselectMessage(item)
        } else {
            selectMessage(item)
        }
    }

    fun selectMessage(item: MessageListItem) {
        selected = selected + item.key
    }

    fun deselectMessage(item: MessageListItem) {
        selected = selected - item.key
    }

    fun selectAll() {
        val keys = messagesMap.keys.toSet()
        selected = keys
    }

    fun clearSelected() {
        selected = emptySet()
    }

    fun restoreSelected(selectedKeys: Set<MessageListItemKey>) {
        if (selectedKeys.isEmpty()) {
            clearSelected()
        } else {
            val keys = messagesMap.keys
            selected = selectedKeys.intersect(keys)
        }
    }

    private fun calculateSelectionCount(): Int {
        return when {
            selected.isEmpty() -> 0
            !appearance().showingThreadedList -> selected.size
            else ->
                viewItems
                    .asSequence()
                    .filterIsInstance<MessageListViewItem.Message>()
                    .map { it.item }
                    .filter { it.key in selected }
                    .sumOf { it.threadCount.coerceAtLeast(1) }
        }
    }

    private fun getItemFromView(view: View): MessageListItem? {
        if (featureFlagProvider.provide(GeneratedFeatureFlagKey.USE_COMPOSE_FOR_MESSAGE_LIST_ITEMS).isEnabled()) {
            val messageViewHolder = view.tag as ComposableMessageViewHolder
            return messageViewHolder.itemKey?.let { getItemByKey(it) }
        } else {
            val messageViewHolder = view.tag as MessageViewHolder
            return messageViewHolder.itemKey?.let { getItemByKey(it) }
        }
    }

    private fun List<MessageListViewItem>.filterMessageListItem(): List<MessageListItem> =
        filterIsInstance<MessageListViewItem.Message>()
            .map { it.item }
}

private class MessageListDiffCallback(
    private val oldMessageList: List<MessageListViewItem>,
    private val newMessageList: List<MessageListViewItem>,
) : DiffUtil.Callback() {
    override fun getOldListSize(): Int = oldMessageList.size

    override fun getNewListSize(): Int = newMessageList.size

    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        val oldItem = oldMessageList[oldItemPosition]
        val newItem = newMessageList[newItemPosition]
        return when (oldItem) {
            is MessageListViewItem.InAppNotificationBannerList
                if newItem is MessageListViewItem.InAppNotificationBannerList -> true

            is MessageListViewItem.Message
                if newItem is MessageListViewItem.Message -> oldItem.item.key == newItem.item.key

            is MessageListViewItem.Footer if newItem is MessageListViewItem.Footer -> true
            is MessageListViewItem.CategoryBar if newItem is MessageListViewItem.CategoryBar -> true
            is MessageListViewItem.DayHeader
                if newItem is MessageListViewItem.DayHeader -> oldItem.label == newItem.label

            else -> false
        }
    }

    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        return oldMessageList[oldItemPosition] == newMessageList[newItemPosition]
    }
}

interface MessageListItemActionListener {
    fun onMessageClicked(messageListItem: MessageListItem)
    fun onToggleMessageSelection(item: MessageListItem)
    fun onToggleMessageFlag(item: MessageListItem)
    fun onFooterClicked()
    fun filterInAppNotificationEvents(notification: InAppNotification): Boolean
    fun onNotificationActionClicked(action: NotificationAction)
}

sealed interface MessageListViewItem {
    val viewId: Long
    val viewType: Int

    data object InAppNotificationBannerList : MessageListViewItem {
        override val viewId: Long = IN_APP_NOTIFICATION_BANNER_INLINE_LIST_ID
        override val viewType: Int = TYPE_IN_APP_NOTIFICATION_BANNER_INLINE_LIST
    }

    data class Message(val item: MessageListItem) : MessageListViewItem {
        override val viewId: Long get() = item.uniqueId
        override val viewType: Int = TYPE_MESSAGE
    }

    data class CategoryBar(
        val selected: MailFilter,
        val unreadCount: Int,
        val counts: Map<MailCategory, Int>,
        val starredCount: Int = 0,
        val attachmentCount: Int = 0,
        val subCounts: List<Pair<String, Int>> = emptyList(),
        val detailCounts: List<Pair<String, Int>> = emptyList(),
        // État de l'IA et de la corbeille d'attente : la rangée de pastilles se redessine quand il change.
        val extraState: String = "",
    ) : MessageListViewItem {
        override val viewId: Long = CATEGORY_BAR_ID
        override val viewType: Int = TYPE_CATEGORY_BAR
    }

    data class DayHeader(val label: String) : MessageListViewItem {
        override val viewId: Long = -1_000_000L - Math.abs(label.hashCode().toLong())
        override val viewType: Int = TYPE_DAY_HEADER
    }

    data class Footer(val text: String) : MessageListViewItem {
        override val viewId: Long = FOOTER_ID
        override val viewType: Int = TYPE_FOOTER
    }
}
