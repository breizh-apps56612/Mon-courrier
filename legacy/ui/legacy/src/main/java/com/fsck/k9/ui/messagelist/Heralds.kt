package com.fsck.k9.ui.messagelist

import android.content.Context
import android.util.Log
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * A notification the AI prepared ahead of time. It is shown at [at] and is worthless after [until]. [ref] is the mail,
 * [place] what to show on the map, [hasFile] says a ticket can be opened, [contract] that a letter can be prepared.
 */
internal data class Herald(
    val key: String,
    val at: Long,
    val until: Long,
    val title: String,
    val lines: List<String>,
    val ref: String,
    val place: String = "",
    val hasFile: Boolean = false,
    val contract: Boolean = false,
)

/**
 * The notifications « Le jour J » and « Le gardien des contrats » planned. They are kept on the phone with their text, so
 * that the alarm shows them at once, without reading the mails again. Each is shown once.
 *
 * The file names people and places: it is in a folder that no backup copies.
 */
internal object Heralds {
    enum class Owner { DAY, CONTRACT }

    private const val TAG = "MonCourrierAnnonces"
    private const val FILE = "mon_courrier_annonces.json"
    private const val ALARM = "suivante"
    private const val MAX_APART = 2
    private const val KEEP_SHOWN_MS = 400 * TodoRules.DAY_MS

    private fun file(context: Context) = File(context.noBackupFilesDir, FILE)

    private fun read(context: Context): JSONObject =
        runCatching { JSONObject(file(context).readText()) }.getOrDefault(JSONObject())

    /** Replaces what [owner] had planned, shows what is due and sets the alarm for the next one. */
    @Synchronized
    fun plan(context: Context, owner: Owner, heralds: List<Herald>) {
        val json = read(context).put(owner.name, JSONArray(heralds.map(::encode)))
        runCatching { file(context).writeText(json.toString()) }
        ring(context)
    }

    /** Called by the alarm, and when the phone starts. */
    @Synchronized
    fun ring(context: Context) {
        val now = System.currentTimeMillis()
        val json = read(context)
        val shown = json.optJSONObject("shown") ?: JSONObject()
        val planned = Owner.entries.flatMap { owner ->
            val list = json.optJSONArray(owner.name) ?: JSONArray()
            (0 until list.length()).mapNotNull { i -> runCatching { owner to decode(list.getJSONObject(i)) }.getOrNull() }
        }.filter { (_, herald) -> herald.until > now && !shown.has(herald.key) }
        val (due, later) = planned.partition { it.second.at <= now }
        // À la première lecture d'une boîte, plusieurs contrats arrivent ensemble : une seule notification les annonce.
        val contracts = due.filter { it.first == Owner.CONTRACT }.map { it.second }
        val isGrouped = contracts.size > MAX_APART
        if (isGrouped) MonCourrierNotifications.contracts(context, contracts.map { it.title })
        due.forEach { (owner, herald) ->
            if (owner != Owner.CONTRACT || !isGrouped) MonCourrierNotifications.herald(context, owner, herald)
            shown.put(herald.key, now)
            AiRegister.init(context)
            AiRegister.add(AiRegister.Kind.PROPOSED, "Notification : ${herald.title}", herald.lines, ref = herald.ref)
        }
        shown.keys().asSequence().toList().filter { now - shown.optLong(it) > KEEP_SHOWN_MS }.forEach { shown.remove(it) }
        if (due.isNotEmpty()) runCatching { file(context).writeText(json.put("shown", shown).toString()) }
        val alarm = LaterAlarms.pending(context, MonCourrierReceiver.ACTION_HERALD, ALARM)
        val next = later.minOfOrNull { it.second.at }
        if (next != null) LaterAlarms.set(context, next, alarm) else LaterAlarms.cancel(context, alarm)
        Log.i(TAG, "${due.size} annonces montrées, ${later.size} à venir")
    }

    private fun encode(herald: Herald) = JSONObject().put("key", herald.key).put("at", herald.at).put("until", herald.until)
        .put("title", herald.title).put("lines", JSONArray(herald.lines)).put("ref", herald.ref).put("place", herald.place)
        .put("file", herald.hasFile).put("contract", herald.contract)

    private fun decode(json: JSONObject): Herald {
        val lines = json.getJSONArray("lines")
        return Herald(
            key = json.getString("key"),
            at = json.getLong("at"),
            until = json.getLong("until"),
            title = json.getString("title"),
            lines = (0 until lines.length()).map { lines.getString(it) },
            ref = json.getString("ref"),
            place = json.optString("place"),
            hasFile = json.optBoolean("file"),
            contract = json.optBoolean("contract"),
        )
    }
}

/**
 * Asks the AI one question after the other, when the phone is quiet (same rules as the sorting). [next] gives the next
 * question, or null when there is none; it is asked again after each answer. After a failure of the model, waits for the
 * next [go].
 */
internal class QuietQuestions(private val next: () -> Question?) {
    /** [onReply] receives the answer and how long it took. */
    class Question(val prompt: String, val text: String, val onReply: (String, Long) -> Unit)

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private val retry = Runnable { go() }

    private val isAsking = java.util.concurrent.atomic.AtomicBoolean(false)

    fun go() {
        if (!MailAi.isActive || !isAsking.compareAndSet(false, true)) return
        MailAi.runOnAiThread {
            val started = System.currentTimeMillis()
            val result = runCatching {
                val question = next() ?: return@runCatching null
                val reply = MailAi.askInBackground(question.prompt, question.text)
                reply?.let { question.onReply(it, System.currentTimeMillis() - started) }
                reply != null
            }
            isAsking.set(false)
            result.onFailure { Log.w("MonCourrierIA", "question abandonnée : ${it.javaClass.simpleName}") }
            main.removeCallbacks(retry)
            // Interrompue par la personne : l'IA reprend plus tard. Plus rien à demander : elle s'arrête.
            when (result.getOrNull()) {
                true -> go()
                false -> main.postDelayed(retry, RETRY_MS)
                null -> Unit
            }
        }
    }

    private companion object {
        const val RETRY_MS = 11_000L
    }
}
