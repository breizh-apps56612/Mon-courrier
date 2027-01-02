package com.fsck.k9.ui.messagelist

import android.content.Context
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the app knows about the person, because they said it in a conversation: names of relatives, contracts, habits. They
 * see it and erase it in « Ce que je sais de toi ». It stays on the phone, in a folder that no backup copies.
 */
internal object PersonalNotes {
    private const val FILE = "mon_courrier_carnet.json"
    private const val MAX_NOTES = 200
    private const val MAX_BOOKS = 6
    private const val MIN_LINES = 3
    private const val ANSWER_MIN = 4L

    private var notes: List<Note>? = null

    private fun file(context: Context) = File(context.noBackupFilesDir, FILE)

    @Synchronized
    fun all(context: Context): List<Note> = notes ?: runCatching {
        val array = JSONArray(file(context).takeIf { it.exists() }?.readText() ?: "[]")
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            Note(o.getLong("id"), o.getString("t"), o.optString("w"), o.optString("m"), o.optBoolean("h"))
        }
    }.getOrDefault(emptyList()).also { notes = it }

    /** Keeps [text]. What was known with the same words, or for the same word, is replaced. Returns the note. */
    @Synchronized
    fun add(context: Context, text: String, byHand: Boolean): Note {
        val before = all(context)
        val note = NoteRules.noteOf(text, maxOf(System.currentTimeMillis(), (before.maxOfOrNull { it.id } ?: 0) + 1), byHand)
        val same = before.filter { TodoRules.plain(it.text) == TodoRules.plain(note.text) || (note.word.isNotEmpty() && it.word == note.word) }
        // Ce que la personne a demandé de retenir n'est jamais remplacé par ce que l'IA a cru comprendre.
        same.firstOrNull { it.byHand && !byHand }?.let { return it }
        write(context, (before - same.toSet() + note).takeLast(MAX_NOTES))
        return note
    }

    @Synchronized
    fun remove(context: Context, note: Note) = write(context, all(context).filter { it.id != note.id })

    @Synchronized
    fun restore(context: Context, list: List<Note>) = write(context, (all(context) + list).distinctBy { it.id }.sortedBy { it.id })

    @Synchronized
    fun clear(context: Context) = write(context, emptyList())

    private fun write(context: Context, list: List<Note>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("id", it.id).put("t", it.text).put("w", it.word).put("m", it.meaning).put("h", it.byHand)) }
        val temp = File(context.noBackupFilesDir, "$FILE.tmp")
        temp.writeText(array.toString())
        temp.renameTo(file(context))
        notes = list
        AnswerShelf.clear(context)
    }

    /** While the phone charges, the AI reads the conversations again: one sentence for the book, and the facts to keep. Blocking. */
    fun write(context: Context, until: Long, stopped: () -> Boolean) {
        val books = AssistantHistory.all(context).filter { it.bookedAt < it.updated && it.lines.size >= MIN_LINES }.take(MAX_BOOKS)
        books.forEach { book ->
            if (stopped() || System.currentTimeMillis() >= until || !MailAi.isActive || !MailAi.mayKeepSorting()) return
            val started = System.currentTimeMillis()
            val reply = ask(NoteRules.question(book.lines)) ?: return
            val said = book.lines.filter { it.fromUser }.joinToString("\n") { it.text }
            val facts = NoteRules.factsIn(reply, said)
            facts.forEach { add(context, it, byHand = false) }
            AssistantHistory.booked(context, book, NoteRules.summaryIn(reply))
            AiRegister.add(
                AiRegister.Kind.READ,
                "Conversation rangée : « ${book.title} »",
                listOf(NoteRules.summaryIn(reply)).filter { it.isNotEmpty() } + facts.map { "Retenu : $it" },
                tookMs = System.currentTimeMillis() - started,
            )
        }
    }

    private fun ask(question: String): String? {
        var reply: String? = null
        val done = CountDownLatch(1)
        MailAi.runOnAiThread {
            try {
                reply = runCatching { MailAi.askInBackground(NoteRules.PROMPT, question) }
                    .onFailure { AiRegister.add(AiRegister.Kind.ERROR, "Conversations à ranger : arrêt (${it.javaClass.simpleName})") }
                    .getOrNull()
            } finally {
                done.countDown()
            }
        }
        return if (done.await(ANSWER_MIN, TimeUnit.MINUTES)) reply else null
    }
}
