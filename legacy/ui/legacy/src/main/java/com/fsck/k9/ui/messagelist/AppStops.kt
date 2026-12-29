package com.fsck.k9.ui.messagelist

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.File

/**
 * Writes in the register of the AI why the app stopped by itself, at its next start. A crash inside the library of the
 * model leaves no message: without this, nobody can tell it from a lack of memory. Everything stays on the phone.
 */
internal object AppStops {
    private const val PREFS = "mon_courrier_arrets"
    private const val KEY_SEEN = "vu"
    private const val FILE = "mon_courrier_dernier_plantage.txt"
    private const val MAX_STOPS = 5
    private const val MAX_FRAMES = 8
    private const val MAX_TRACE = 6_000_000
    private const val MAX_ABORT = 220
    private const val MAX_NATIVE_FRAMES = 14
    private const val FOREGROUND = ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private fun file(context: Context) = File(context.noBackupFilesDir, FILE)

    /** Keeps where an error happened (never its message, which may hold words of a mail), then lets it go on. */
    fun watch(context: Context) {
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, problem ->
            runCatching {
                val root = generateSequence(problem) { it.cause }.last()
                val frames = root.stackTrace.take(MAX_FRAMES).joinToString("\n") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                file(context).writeText("${root.javaClass.simpleName}\n$frames")
            }
            next?.uncaughtException(thread, problem)
        }
    }

    /** Blocking. */
    fun note(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) noteNew(context)
    }

    /** Why the app stopped the last time: [closed] by the person or for an update, or on a real problem. */
    data class Stop(val closed: Boolean, val lowMemory: Boolean, val background: Boolean, val why: String, val usedMb: Long)

    /** The last stop of the app after [since], as Android tells it, or null when it kept nothing. */
    fun last(context: Context, since: Long = 0L): Stop? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val stop = runCatching {
            context.getSystemService(ActivityManager::class.java)
                ?.getHistoricalProcessExitReasons(null, 0, 1)?.firstOrNull()
        }.getOrNull()?.takeIf { it.timestamp >= since } ?: return null
        val closed = stop.reason in setOf(
            ApplicationExitInfo.REASON_USER_REQUESTED,
            ApplicationExitInfo.REASON_USER_STOPPED,
            REASON_PACKAGE_STATE_CHANGE,
            REASON_PACKAGE_UPDATED,
        )
        val why = when (stop.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "le téléphone n'avait plus assez de mémoire"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "le moteur de l'IA a planté"
            ApplicationExitInfo.REASON_CRASH -> "une erreur de l'appli"
            ApplicationExitInfo.REASON_ANR -> "l'écran ne répondait plus"
            ApplicationExitInfo.REASON_SIGNALED -> "arrêt forcé par Android (signal ${stop.status})"
            else -> if (closed) "l'appli a été fermée ou mise à jour" else "arrêt par Android (code ${stop.reason})"
        }
        return Stop(
            closed = closed,
            lowMemory = stop.reason == ApplicationExitInfo.REASON_LOW_MEMORY,
            background = stop.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE,
            why = why,
            usedMb = stop.rss / 1024,
        )
    }

    // Constantes d'Android 14, écrites ici pour les versions plus anciennes.
    private const val REASON_PACKAGE_STATE_CHANGE = 15
    private const val REASON_PACKAGE_UPDATED = 16

    @RequiresApi(Build.VERSION_CODES.R)
    private fun noteNew(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getLong(KEY_SEEN, 0L)
        val stops = context.getSystemService(ActivityManager::class.java)
            ?.getHistoricalProcessExitReasons(null, 0, MAX_STOPS).orEmpty().filter { it.timestamp > seen }
        if (stops.isEmpty()) return
        prefs.edit().putLong(KEY_SEEN, stops.maxOf { it.timestamp }).apply()
        AiRegister.init(context)
        stops.sortedBy { it.timestamp }.forEach { stop ->
            val (why, details) = when (stop.reason) {
                ApplicationExitInfo.REASON_CRASH -> "une erreur de l'appli" to
                    runCatching { file(context).readText().lines() }.getOrDefault(emptyList<String>())
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "un plantage du moteur de l'IA ou du système" to nativeFrames(stop)
                ApplicationExitInfo.REASON_ANR -> "l'écran ne répondait plus" to listOf(stop.description.orEmpty().take(200))
                ApplicationExitInfo.REASON_LOW_MEMORY ->
                    if (stop.importance <= FOREGROUND) "plus assez de mémoire" to emptyList<String>() else return@forEach
                else -> return@forEach
            }
            val at = java.text.SimpleDateFormat("d MMMM, HH:mm:ss", java.util.Locale.FRENCH).format(java.util.Date(stop.timestamp))
            val memory = "Mémoire utilisée : ${stop.rss / 1024} Mo"
            AiRegister.add(AiRegister.Kind.ERROR, "L'appli s'est arrêtée le $at : $why", listOf(memory) + details.filter { it.isNotBlank() })
        }
    }

    /** The reason of the abort, then the calls of the thread that stopped the app (Android's tombstone.proto). */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun nativeFrames(stop: ApplicationExitInfo): List<String> = runCatching {
        val bytes = stop.traceInputStream?.use { it.readNBytesCompat(MAX_TRACE) } ?: return@runCatching emptyList<String>()
        val stone = fields(bytes)
        val guilty = stone.firstOrNull { it.number == 6 }?.value ?: 0L
        val signal = stone.firstOrNull { it.number == 10 }?.let { fields(it.bytes).firstOrNull { f -> f.number == 2 }?.text() }
        val abort = stone.firstOrNull { it.number == 14 }?.text()?.take(MAX_ABORT)
        val thread = stone.filter { it.number == 16 }.map { fields(it.bytes) }
            .firstOrNull { entry -> entry.firstOrNull { it.number == 1 }?.value == guilty }
            ?.firstOrNull { it.number == 2 }?.let { fields(it.bytes) }.orEmpty()
        val name = thread.firstOrNull { it.number == 2 }?.text()
        val calls = thread.filter { it.number == 4 }.take(MAX_NATIVE_FRAMES).map { frame ->
            val parts = fields(frame.bytes)
            val file = parts.firstOrNull { it.number == 6 }?.text().orEmpty().substringAfterLast('/')
            val call = parts.firstOrNull { it.number == 4 }?.text().orEmpty().take(70)
            val at = java.lang.Long.toHexString(parts.firstOrNull { it.number == 1 }?.value ?: 0L)
            "$file $at $call".trim()
        }
        listOfNotNull(signal, abort?.let { "Raison : $it" }, name?.let { "Fil : $it" }) + calls
    }.getOrElse { listOf("Rapport illisible : ${it.javaClass.simpleName}") }

    private class Field(val number: Int, val value: Long, val bytes: ByteArray) {
        fun text() = String(bytes, Charsets.UTF_8)
    }

    /** Reads one level of a protobuf message. Stops at the first thing it does not know, or where the file was cut. */
    private fun fields(bytes: ByteArray): List<Field> {
        val out = mutableListOf<Field>()
        var at = 0
        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (at < bytes.size && shift < 64) {
                val b = bytes[at++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) break
                shift += 7
            }
            return result
        }
        while (at < bytes.size) {
            val tag = varint()
            val number = (tag ushr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> out.add(Field(number, varint(), ByteArray(0)))
                1 -> at += 8
                2 -> {
                    val size = varint()
                    if (size < 0 || size > bytes.size - at) return out
                    out.add(Field(number, 0L, bytes.copyOfRange(at, at + size.toInt())))
                    at += size.toInt()
                }
                5 -> at += 4
                else -> return out
            }
        }
        return out
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (out.size() < max) {
            val count = read(buffer)
            if (count < 0) break
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }
}
