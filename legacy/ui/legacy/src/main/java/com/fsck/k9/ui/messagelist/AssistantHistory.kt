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
    private const val MAX_CONVERSATIONS = 50
    private const val MAX_MESSAGES = 200

    data class Line(val fromUser: Boolean, val text: String)

    data class Saved(val id: Long, val updated: Long, val title: String, val lines: List<Line>)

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
            )
        }.sortedByDescending { it.updated }
    }.getOrDefault(emptyList())

    /** Saves or replaces the conversation [id]. A conversation with no message from the person is not kept. */
    @Synchronized
    fun save(context: Context, id: Long, lines: List<Line>) {
        if (lines.none { it.fromUser }) return
        val title = lines.first { it.fromUser }.text.replace('\n', ' ').take(60)
        val kept = all(context).filter { it.id != id }
        val list = (listOf(Saved(id, System.currentTimeMillis(), title, lines.takeLast(MAX_MESSAGES))) + kept)
            .take(MAX_CONVERSATIONS)
        write(context, list)
    }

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
            array.put(JSONObject().put("id", saved.id).put("at", saved.updated).put("title", saved.title).put("m", lines))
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
