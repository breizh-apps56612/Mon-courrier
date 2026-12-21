package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.controller.MessagingController
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import org.json.JSONObject

/**
 * The waiting bin of Mon Courrier. A mail deleted in the app is only hidden: nothing changes on the server, and it
 * can be restored at any time. Nothing is ever deleted on its own: the person empties the bin by hand.
 */
object DeferredTrash {
    private const val PREFS = "mon_courrier_trash"
    private const val DAY_MS = 86_400_000L

    /** A mail waiting in the bin, with what is needed to show it. */
    data class Entry(val reference: String, val deletedAt: Long, val who: String, val subject: String) {
        val daysAgo: Int get() = ((System.currentTimeMillis() - deletedAt) / DAY_MS).toInt().coerceAtLeast(0)
    }

    private var prefs: SharedPreferences? = null

    @Volatile
    private var hidden: Set<String> = emptySet()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            hidden = p.all.keys.toSet()
            prefs = p
        }
    }

    /** True when this mail is in the waiting bin and must not appear in the list. */
    fun isHidden(item: MessageListItem): Boolean =
        hidden.isNotEmpty() && item.messageReference.toIdentityString() in hidden

    /** Same check from a mail reference (used by the home screen widget). */
    fun isHidden(reference: MessageReference): Boolean =
        hidden.isNotEmpty() && reference.toIdentityString() in hidden

    val count: Int get() = hidden.size

    fun entries(): List<Entry> = prefs?.all.orEmpty().mapNotNull { (key, value) ->
        runCatching {
            val json = JSONObject(value as String)
            Entry(key, json.getLong("at"), json.optString("who"), json.optString("subject"))
        }.getOrNull()
    }.sortedByDescending { it.deletedAt }

    /** Puts these mails in the waiting bin. Returns their keys, so the action can be undone. */
    fun add(items: List<MessageListItem>): List<String> {
        val editor = prefs?.edit() ?: return emptyList()
        val now = System.currentTimeMillis()
        val keys = items.map { item ->
            val key = item.messageReference.toIdentityString()
            val json = JSONObject()
                .put("at", now)
                .put("who", item.displayName.toString().take(80))
                .put("subject", item.subject.orEmpty().take(120))
            editor.putString(key, json.toString())
            key
        }
        editor.apply()
        refresh()
        return keys
    }

    /** Takes these mails out of the waiting bin: they come back in the list. */
    fun restore(keys: Collection<String>) {
        val editor = prefs?.edit() ?: return
        keys.forEach { editor.remove(it) }
        editor.apply()
        refresh()
    }

    /**
     * Really deletes these mails (moved to the trash of the mailbox). Only called after the person asked for it
     * and confirmed: Alexis wants no deletion without an explicit gesture. Returns false when it failed.
     */
    fun deleteForGood(keys: Collection<String>, controller: MessagingController): Boolean {
        val references = keys.mapNotNull { MessageReference.parse(it) }
        try {
            if (references.isNotEmpty()) controller.deleteMessages(references)
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            return false
        }
        restore(keys)
        return true
    }

    private fun refresh() {
        hidden = prefs?.all?.keys?.toSet().orEmpty()
        MailCategoryHub.notifyRulesChanged()
    }
}
