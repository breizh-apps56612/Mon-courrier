package com.fsck.k9.ui.messagelist

import android.content.Context
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * The past conversations with the assistant, kept in a private file of the app on the phone (never sent anywhere).
 * Each conversation keeps its messages as text; the action cards are kept as one line that says what happened.
 */
internal object AssistantHistory {
    private const val FILE = "assistant_historique.json"
    private const val MAX_CONVERSATIONS = 200
    private const val MAX_MESSAGES = 200

    data class Line(val fromUser: Boolean, val text: String)

    /** [summary] is the sentence of the AI on this conversation, and [bookedAt] the [updated] it had when the AI read it. */
    data class Saved(val id: Long, val updated: Long, val title: String, val lines: List<Line>, val summary: String = "", val bookedAt: Long = 0)

    private fun file(context: Context) = File(context.filesDir, FILE)

    @Synchronized
    fun all(context: Context): List<Saved> = runCatching {
        val array = JSONArray(file(context).takeIf { it.exists() }?.readText() ?: return emptyList())
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            val lines = o.getJSONArray("m")
            Saved(
                id = o.getLong("id"),
                updated = o.getLong("at"),
                title = o.optString("title"),
                lines = (0 until lines.length()).map { j ->
                    val l = lines.getJSONObject(j)
                    Line(l.optBoolean("u"), l.optString("t"))
                },
                summary = o.optString("s"),
                bookedAt = o.optLong("b"),
            )
        }.sortedByDescending { it.updated }
    }.getOrDefault(emptyList())

    /** Saves or replaces the conversation [id]. A conversation with no message from the person is not kept. */
    @Synchronized
    fun save(context: Context, id: Long, lines: List<Line>) {
        if (lines.none { it.fromUser }) return
        val title = lines.first { it.fromUser }.text.replace('\n', ' ').cut(60)
        val before = all(context)
        val old = before.firstOrNull { it.id == id }
        // Rien de nouveau : la date et le résumé restent, l'IA n'a pas à relire.
        if (old?.lines == lines.takeLast(MAX_MESSAGES)) return
        val kept = before.filter { it.id != id }
        val list = (listOf(Saved(id, System.currentTimeMillis(), title, lines.takeLast(MAX_MESSAGES), old?.summary.orEmpty(), old?.bookedAt ?: 0)) + kept)
            .take(MAX_CONVERSATIONS)
        write(context, list)
    }

    /** The AI read [book]: [summary] is kept with it, unless the conversation went on meanwhile. */
    @Synchronized
    fun booked(context: Context, book: Saved, summary: String) = write(
        context,
        all(context).map { if (it.id == book.id) it.copy(summary = summary.ifEmpty { it.summary }, bookedAt = book.updated) else it },
    )

    @Synchronized
    fun delete(context: Context, id: Long) = write(context, all(context).filter { it.id != id })

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }

    private fun write(context: Context, list: List<Saved>) {
        val array = JSONArray()
        list.forEach { saved ->
            val lines = JSONArray()
            saved.lines.forEach { lines.put(JSONObject().put("u", it.fromUser).put("t", it.text)) }
            array.put(JSONObject().put("id", saved.id).put("at", saved.updated).put("title", saved.title).put("m", lines).put("s", saved.summary).put("b", saved.bookedAt))
        }
        val target = file(context)
        val temp = File(target.parentFile, "$FILE.tmp")
        temp.writeText(array.toString())
        temp.renameTo(target)
    }

    /** The end of a past conversation, given to the model so it can go on where it stopped. */
    fun recap(lines: List<Line>): String {
        val text = lines.drop(1).joinToString("\n") { (if (it.fromUser) "Personne : " else "Assistant : ") + it.text }
        return text.takeLast(3_000)
    }
}
