package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.BatteryManager
import android.os.PowerManager
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * The register of the AI: when it worked, what it read, understood and proposed, and why it stopped. Shown by
 * [AiLiveActivity]. What was done to the mails, with its undo, stays in [ActionJournal].
 *
 * It holds names and subjects, so it stays on the phone: it is written in a folder that neither the backup of Android,
 * nor [SettingsBackup], nor [BancDump] copies.
 */
internal object AiRegister {
    enum class Kind { READ, PROPOSED, ASKED, PAUSED, ERROR, INFO }

    /** In which situation the AI worked. */
    enum class Moment(val label: String) {
        CHARGING("en charge, écran éteint"),
        SCREEN_OFF("écran éteint"),
        IN_USE("écran allumé"),
    }

    /**
     * One line of the register. [because] is the sentence of the mail the AI relies on, [ref] the mail to open,
     * [sorted] the number of mails read by the sorting (0 for everything else).
     */
    data class Entry(
        val at: Long,
        val kind: Kind,
        val title: String,
        val lines: List<String> = emptyList(),
        val because: String = "",
        val ref: String = "",
        val tookMs: Long = 0L,
        val sorted: Int = 0,
        val moment: Moment = Moment.IN_USE,
    )

    private const val TAG = "MonCourrierIA"
    private const val FOLDER = "mon_courrier_registre"
    private const val FILE = "registre.jsonl"
    private const val MAX = 1_500
    private const val KEEP_MS = 30 * 86_400_000L

    @Volatile
    private var appContext: Context? = null

    // Lecture et écriture du fichier, l'une après l'autre, jamais sur le fil de l'écran.
    private val executor = Executors.newSingleThreadExecutor()
    private var isLoaded = false
    private val mutable = MutableStateFlow<List<Entry>>(emptyList())

    /** Every line, newest first. */
    val entries: StateFlow<List<Entry>> = mutable

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        executor.execute { safely { load() } }
    }

    /**
     * Writes a line, from any thread. Does nothing when a line with the same title was written less than [quietMs] ago:
     * a pause that comes back at each touch is told once.
     */
    @Suppress("LongParameterList")
    fun add(
        kind: Kind,
        title: String,
        lines: List<String> = emptyList(),
        because: String = "",
        ref: String = "",
        tookMs: Long = 0L,
        sorted: Int = 0,
        quietMs: Long = 0L,
    ) {
        val context = appContext ?: return
        val entry = Entry(System.currentTimeMillis(), kind, title, lines, because, ref, tookMs, sorted, momentOf(context))
        executor.execute {
            safely {
                load()
                val isRepeated = quietMs > 0 && mutable.value.any { it.title == title && entry.at - it.at in 0 until quietMs }
                if (isRepeated) return@safely
                file(context).appendText(encode(entry) + "\n")
                mutable.value = (listOf(entry) + mutable.value).take(MAX)
            }
        }
    }

    fun clear() {
        val context = appContext ?: return
        executor.execute {
            safely {
                file(context).delete()
                mutable.value = emptyList()
            }
        }
    }

    private fun momentOf(context: Context): Moment {
        val isOn = context.getSystemService(PowerManager::class.java)?.isInteractive != false
        val isCharging = context.getSystemService(BatteryManager::class.java)?.isCharging == true
        return when {
            isOn -> Moment.IN_USE
            isCharging -> Moment.CHARGING
            else -> Moment.SCREEN_OFF
        }
    }

    // Le registre ne doit jamais arrêter l'IA : une écriture ratée est seulement signalée.
    private fun safely(task: () -> Unit) {
        runCatching(task).onFailure { Log.w(TAG, "registre : ${it.javaClass.simpleName}") }
    }

    private fun file(context: Context) = File(File(context.noBackupFilesDir, FOLDER).apply { mkdirs() }, FILE)

    /** Reads the file once, and writes it again without the lines that are too old. */
    private fun load() {
        val context = appContext ?: return
        if (isLoaded) return
        isLoaded = true
        val file = file(context)
        if (!file.exists()) return
        val stored = file.readLines()
        val since = System.currentTimeMillis() - KEEP_MS
        val kept = stored.mapNotNull(::decode).filter { it.at >= since }.takeLast(MAX)
        if (kept.size < stored.size) file.writeText(kept.joinToString("") { encode(it) + "\n" })
        mutable.value = kept.reversed()
    }

    private fun encode(entry: Entry): String = JSONObject()
        .put("at", entry.at)
        .put("kind", entry.kind.name)
        .put("title", entry.title)
        .put("lines", JSONArray(entry.lines))
        .put("because", entry.because)
        .put("ref", entry.ref)
        .put("took", entry.tookMs)
        .put("sorted", entry.sorted)
        .put("moment", entry.moment.name)
        .toString()

    private fun decode(line: String): Entry? = runCatching {
        val json = JSONObject(line)
        val lines = json.getJSONArray("lines")
        Entry(
            at = json.getLong("at"),
            kind = Kind.valueOf(json.getString("kind")),
            title = json.getString("title"),
            lines = (0 until lines.length()).map { lines.getString(it) },
            because = json.getString("because"),
            ref = json.getString("ref"),
            tookMs = json.getLong("took"),
            sorted = json.getInt("sorted"),
            moment = Moment.valueOf(json.getString("moment")),
        )
    }.getOrNull()
}

/** How the lines of the register are put together for the screen. */
internal object AiRegisterView {
    /** One row: an [entry], or several sorting batches that followed each other ([from] is when the first one ended). */
    data class Row(val entry: AiRegister.Entry, val from: Long)

    data class Total(val mails: Int, val proposals: Int, val tookMs: Long, val chargingMs: Long)

    private const val SAME_SESSION_MS = 15 * 60_000L

    /**
     * The sorting works by batches of ten: the batches of one session become one row. [entries] and the result are
     * newest first; a session never crosses [startOfDay].
     */
    fun rows(entries: List<AiRegister.Entry>, startOfDay: (Long) -> Long): List<Row> {
        val rows = mutableListOf<Row>()
        for (entry in entries) {
            val last = rows.lastOrNull()
            val isSameSession = last != null && last.entry.sorted > 0 && entry.sorted > 0 &&
                last.entry.moment == entry.moment && last.from - entry.at < SAME_SESSION_MS &&
                startOfDay(last.from) == startOfDay(entry.at)
            if (last != null && isSameSession) {
                val sorted = last.entry.sorted + entry.sorted
                val merged = last.entry.copy(
                    title = sortedTitle(sorted),
                    lines = last.entry.lines + entry.lines,
                    tookMs = last.entry.tookMs + entry.tookMs,
                    sorted = sorted,
                )
                rows[rows.lastIndex] = Row(merged, entry.at)
            } else {
                rows += Row(entry, entry.at)
            }
        }
        return rows
    }

    fun sortedTitle(count: Int): String = if (count == 1) "1 mail lu et rangé" else "$count mails lus et rangés"

    fun total(entries: List<AiRegister.Entry>, since: Long): Total {
        val recent = entries.filter { it.at >= since }
        return Total(
            mails = recent.sumOf { it.sorted },
            proposals = recent.count { it.kind == AiRegister.Kind.PROPOSED },
            tookMs = recent.sumOf { it.tookMs },
            chargingMs = recent.filter { it.moment == AiRegister.Moment.CHARGING }.sumOf { it.tookMs },
        )
    }

    /** « 45 s », « 12 min », « 1 h 05 ». */
    fun duration(ms: Long): String {
        val seconds = ms / 1000
        val minutes = seconds / 60
        return when {
            seconds < 60 -> "$seconds s"
            minutes < 60 -> "$minutes min"
            else -> "%d h %02d".format(minutes / 60, minutes % 60)
        }
    }
}
