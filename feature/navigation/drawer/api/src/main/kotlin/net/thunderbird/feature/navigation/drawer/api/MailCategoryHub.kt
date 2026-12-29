package net.thunderbird.feature.navigation.drawer.api

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Link between the side menu and the mail list: the list publishes how many mails each automatic category holds,
 * the menu shows them and tells the list which category the person picked.
 * Categories are identified by the name of the `MailCategory` enum of the list.
 */
object MailCategoryHub {
    data class Entry(val key: String, val label: String)

    val entries: List<Entry> = listOf(
        Entry("PARCELS", "Colis"),
        Entry("BANK", "Banque et factures"),
        Entry("SERVICES", "Services et comptes"),
        Entry("SOCIAL", "Réseaux sociaux"),
        Entry("PROMO", "Promos"),
        Entry("PEOPLE", "Personnes"),
    )

    var counts: Map<String, Int> by mutableStateOf(emptyMap())
        private set

    var unread: Int by mutableStateOf(0)
        private set

    var selected: String? by mutableStateOf(null)
        private set

    /** Set by the main screen: opens the statistics and clean-up screen. */
    var openCleanup: (() -> Unit)? = null

    /** Set by the main screen: opens a tool of Mon Courrier ("search", "attachments" or "tools"). */
    var openTool: ((String) -> Unit)? = null

    /** Set by the main screen: shows the inboxes of all the accounts together. */
    var openUnifiedInbox: (() -> Unit)? = null

    private val listeners = mutableListOf<(String?) -> Unit>()

    /** Called by the list each time it has sorted its mails. */
    fun publish(counts: Map<String, Int>, unread: Int) {
        if (this.counts != counts) this.counts = counts
        if (this.unread != unread) this.unread = unread
    }

    /** Called by the menu when a category is picked (null = everything). */
    fun select(key: String?) {
        selected = key
        listeners.toList().forEach { it(key) }
    }

    /** Called by the list when its own chips change the category, so the menu stays in step. */
    fun mirror(key: String?) {
        if (selected != key) selected = key
    }

    private val rulesListeners = mutableListOf<() -> Unit>()

    /** Called when the person's sorting rules changed, so the list sorts again. */
    fun notifyRulesChanged() {
        rulesListeners.toList().forEach { it() }
    }

    fun addRulesListener(listener: () -> Unit) {
        rulesListeners.add(listener)
    }

    fun removeRulesListener(listener: () -> Unit) {
        rulesListeners.remove(listener)
    }

    fun addListener(listener: (String?) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (String?) -> Unit) {
        listeners.remove(listener)
    }
}
