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
    private const val MAX_TRACE = 400_000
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

    /** The names of the libraries and functions of the trace, which is a binary file. */
    @RequiresApi(Build.VERSION_CODES.R)
    private fun nativeFrames(stop: ApplicationExitInfo): List<String> = runCatching {
        val bytes = stop.traceInputStream?.use { it.readNBytesCompat(MAX_TRACE) } ?: return@runCatching emptyList<String>()
        val text = String(bytes, Charsets.ISO_8859_1)
        val signal = Regex("SIG[A-Z]{3,5}").find(text)?.value
        val names = Regex("[A-Za-z0-9_.+-]+\\.so|(?:litert|nativeC|nativeD|nativeS)[A-Za-z0-9_:]{4,60}").findAll(text)
            .map { it.value }.distinct().take(MAX_FRAMES).toList()
        listOfNotNull(signal) + names
    }.getOrDefault(emptyList())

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
