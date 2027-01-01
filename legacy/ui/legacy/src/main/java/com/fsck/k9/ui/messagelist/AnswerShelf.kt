package com.fsck.k9.ui.messagelist

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * The answers already found: the same question on the same mails does not wake the AI again. An answer is no longer given
 * as soon as a mail arrives, is read or leaves, when the day changes, or when the app is updated.
 */
internal object AnswerShelf {
    private const val FILE = "mon_courrier_reponses.json"
    private const val MAX_KEPT = 60
    private const val MAX_MAILS = 300

    class Kept(val at: Long, val text: String, val title: String, val mails: List<String>)

    private fun file(context: Context) = File(context.noBackupFilesDir, FILE)

    private val again = Regex("^\\s*(refais|recommence|recalcule)\\s*:\\s*", RegexOption.IGNORE_CASE)

    /** The button under a kept answer. */
    fun redo(question: String) = "Refais : $question"

    /** The question without « Refais : ». Null when it does not ask to do it again. */
    fun redone(question: String): String? = again.find(question)?.let { question.substring(it.range.last + 1) }

    private fun key(question: String) = TodoRules.plain(question).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.joinToString(" ")

    /** Changes with the mails, the day and the version of the app. */
    fun stamp(context: Context, mails: List<MessageListItem>): String {
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
        val seen = mails.sumOf { (it.messageReference.toIdentityString().hashCode() * if (it.isRead) 31L else 17L) }
        return "${SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())}-$version-${mails.size}-$seen"
    }

    @Synchronized
    fun get(context: Context, question: String, stamp: String): Kept? = read(context).firstOrNull { it.optString("q") == key(question) && it.optString("s") == stamp }?.let { o ->
        val refs = o.getJSONArray("r")
        Kept(o.getLong("at"), o.getString("t"), o.optString("c"), List(refs.length()) { refs.getString(it) })
    }

    /** Keeps an answer that only looked in the mails. Nothing else: a poem asked twice must be another one. */
    @Synchronized
    fun put(context: Context, question: String, stamp: String, entry: ChatEntry) {
        val card = entry.actions.singleOrNull()?.takeIf { it.kind == ActionKind.SEARCH && it.files.isEmpty() } ?: return
        if (card.mails.isEmpty() || card.mails.size > MAX_MAILS || entry.choices.isNotEmpty() || "À vérifier" in entry.text) return
        val refs = JSONArray(card.mails.map { it.messageReference.toIdentityString() })
        val json = JSONObject().put("q", key(question)).put("s", stamp).put("at", System.currentTimeMillis()).put("t", entry.text).put("c", card.title).put("r", refs)
        val kept = listOf(json) + read(context).filter { it.optString("s") == stamp && it.optString("q") != key(question) }
        runCatching { file(context).writeText(JSONArray(kept.take(MAX_KEPT)).toString()) }
    }

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }

    private fun read(context: Context): List<JSONObject> = runCatching {
        val array = JSONArray(file(context).takeIf { it.exists() }?.readText() ?: return emptyList())
        List(array.length()) { array.getJSONObject(it) }
    }.getOrDefault(emptyList())
}
