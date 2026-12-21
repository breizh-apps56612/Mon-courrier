package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.controller.MessagingController
import net.thunderbird.core.common.mail.Flag
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import org.json.JSONArray
import org.json.JSONObject

/**
 * Every action done by the AI or by the cleanup screen, with what is needed to undo it later, even after the app
 * was closed: the filters added, the mails marked as read, and the mails put in the waiting bin. Archiving has no
 * undo. Kept on the phone only.
 */
internal object ActionJournal {
    private const val PREFS = "mon_courrier_journal"
    private const val KEY = "entries"
    private const val MAX = 100

    enum class Kind { RULE, MARK_READ, ARCHIVE, DELETE, INFO }

    data class Entry(
        val id: Long,
        val at: Long,
        val kind: Kind,
        val title: String,
        val refs: List<String>,
        val rule: String?,
        val undone: Boolean,
    ) {
        val canUndo: Boolean get() = !undone && kind != Kind.ARCHIVE && kind != Kind.INFO
    }

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun all(context: Context): List<Entry> = runCatching {
        val array = JSONArray(prefs(context).getString(KEY, "[]"))
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val refs = o.optJSONArray("refs") ?: JSONArray()
            Entry(
                id = o.getLong("id"),
                at = o.getLong("at"),
                kind = Kind.valueOf(o.getString("kind")),
                title = o.optString("title"),
                refs = (0 until refs.length()).map { refs.getString(it) },
                rule = o.optString("rule").ifBlank { null },
                undone = o.optBoolean("undone"),
            )
        }
    }.getOrDefault(emptyList())

    /** Writes an action in the journal and returns its id. */
    @Synchronized
    fun add(context: Context, kind: Kind, title: String, refs: List<String> = emptyList(), rule: String? = null): Long {
        val id = System.currentTimeMillis()
        val entry = Entry(id, id, kind, title, refs, rule, undone = false)
        write(context, (listOf(entry) + all(context)).take(MAX))
        return id
    }

    @Synchronized
    fun markUndone(context: Context, id: Long) {
        write(context, all(context).map { if (it.id == id) it.copy(undone = true) else it })
    }

    /** Undoes an action. Call it on the main thread; [done] is called on the main thread too. */
    fun undo(context: Context, entry: Entry, controller: MessagingController, done: (Boolean) -> Unit) {
        if (!entry.canUndo) return done(false)
        val app = context.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        if (entry.kind == Kind.MARK_READ) {
            // Écrit dans la base des mails : jamais sur le fil de l'écran.
            Thread {
                val ok = runCatching {
                    entry.refs.mapNotNull { MessageReference.parse(it) }.forEach { ref ->
                        controller.setFlag(ref.accountId, ref.folderId, ref.uid, Flag.SEEN, false)
                    }
                }.isSuccess
                if (ok) markUndone(app, entry.id)
                main.post { done(ok) }
            }.start()
            return
        }
        val ok = runCatching {
            when (entry.kind) {
                Kind.RULE -> entry.rule?.let { removeRule(app, it) }
                Kind.DELETE -> {
                    DeferredTrash.init(app)
                    DeferredTrash.restore(entry.refs)
                }
                else -> Unit
            }
        }.isSuccess
        if (ok) markUndone(app, entry.id)
        done(ok)
    }

    /** Removes the first line equal to [line] from the rules of the person. */
    fun removeRule(context: Context, line: String) {
        val store = MailRulesStore(context)
        var removed = false
        store.text = store.text.lines().filter { l ->
            if (!removed && l.trim() == line.trim()) {
                removed = true
                false
            } else {
                true
            }
        }.joinToString("\n")
        MailCategoryHub.notifyRulesChanged()
    }

    private fun write(context: Context, list: List<Entry>) {
        val array = JSONArray()
        list.forEach { e ->
            array.put(
                JSONObject()
                    .put("id", e.id)
                    .put("at", e.at)
                    .put("kind", e.kind.name)
                    .put("title", e.title)
                    .put("refs", JSONArray(e.refs))
                    .put("rule", e.rule.orEmpty())
                    .put("undone", e.undone),
            )
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }
}
