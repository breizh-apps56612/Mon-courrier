package com.fsck.k9.ui.messagelist

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.io.BufferedReader
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * The two public lists of fraudulent domains: Red Flag Domains (CC BY-NC-SA 4.0) and Phishing.Database (MIT). Each one
 * is downloaded whole once a day and compared on the phone, so nothing about the mails is ever sent.
 */
internal object ScamBase {
    private const val PREFS = "mon_courrier_bases_arnaque"
    private const val WORK = "mon_courrier_bases_arnaque"
    private const val DIRECTORY = "arnaques"
    private const val TAG = "MonCourrierArnaque"
    private const val TIMEOUT_MS = 20_000
    private const val MAX_BYTES = 60_000_000L
    private const val PERIOD_H = 6L

    // Vérifié toutes les 6 heures, téléchargé une fois par jour : un jour sans Wi-Fi le matin n'est pas un jour perdu.
    private const val FRESH_MS = 20 * 3_600_000L

    private const val RED_FLAG_URL = "https://dl.red.flag.domains/red.flag.domains.txt"
    private const val PHISHING_URL =
        "https://raw.githubusercontent.com/Phishing-Database/Phishing.Database/master/phishing-domains-ACTIVE/"
    private const val PHISHING_MANIFEST = "phishing-domains-ACTIVE.manifest.txt"
    private val partName = Regex("phishing-domains-ACTIVE\\d{1,2}\\.txt")

    // En dessous, le fichier reçu n'est pas la liste (page d'erreur, liste vidée par erreur) : l'ancienne est gardée.
    private val leastDomains = mapOf(ScamSource.RED_FLAG to 1_000, ScamSource.PHISHING to 20_000)

    // Sites partagés par des millions de gens, présents dans ces listes à cause de quelques pages.
    private val sharedSites = setOf("google.com", "youtube.com", "telegra.ph", "github.com", "dropbox.com")

    // Un verrou à part : lire les listes à l'écran ne doit jamais attendre la fin d'un téléchargement.
    private val downloading = Any()

    private var appContext: Context? = null

    @Volatile
    private var loaded: Map<ScamSource, ScamDomains>? = null

    /** Grows when a list changed. */
    @Volatile
    var version = 0
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ScamBaseWorker>(PERIOD_H, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** The list that names [host], or `null`. */
    fun find(host: String): ScamSource? {
        if (host.isBlank()) return null
        val lists = loaded ?: load() ?: return null
        return ScamSource.entries.sortedByDescending { it.points }.firstOrNull { source ->
            val entry = lists[source]?.entryFor(host) ?: return@firstOrNull false
            !isException(entry)
        }
    }

    private fun isException(entry: String): Boolean =
        ScamCheck.isKnownBrand(entry) || entry in SenderInfoDialog.personalProviders ||
            SenderInfoDialog.registrableDomain(entry) in sharedSites

    @Synchronized
    private fun load(): Map<ScamSource, ScamDomains>? {
        loaded?.let { return it }
        val context = appContext ?: return null
        val lists = ScamSource.entries.associateWith { source ->
            runCatching {
                DataInputStream(file(context, source).inputStream().buffered()).use { ScamDomains.read(it) }
            }.getOrDefault(ScamDomains.empty)
        }
        loaded = lists
        return lists
    }

    private fun file(context: Context, source: ScamSource) =
        File(File(context.filesDir, DIRECTORY).apply { mkdirs() }, "${source.name.lowercase()}.bin")

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** When [source] was last checked, 0 if never. */
    fun checkedAt(context: Context, source: ScamSource): Long = prefs(context).getLong("at_${source.name}", 0L)

    fun count(context: Context, source: ScamSource): Int = prefs(context).getInt("count_${source.name}", 0)

    /**
     * Downloads the lists that are a day old. Phishing.Database is big (about 4 MB received), so it waits for a
     * network without a data limit, unless the person asked for it ([force]). Blocking. True when all went well.
     */
    fun update(context: Context, force: Boolean): Boolean = synchronized(downloading) { updateAll(context, force) }

    private fun updateAll(context: Context, force: Boolean): Boolean {
        val app = context.applicationContext
        init(app)
        val metered = app.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered != false
        var ok = true
        ScamSource.entries.forEach { source ->
            val age = System.currentTimeMillis() - checkedAt(app, source)
            if (!force && (age in 0 until FRESH_MS || metered && source == ScamSource.PHISHING)) return@forEach
            runCatching { download(app, source) }.onFailure {
                ok = false
                Log.i(TAG, "${source.label} : échec (${it.javaClass.simpleName}), l'ancienne liste est gardée")
            }
        }
        return ok
    }

    private fun download(context: Context, source: ScamSource) {
        val domains = when (source) {
            ScamSource.RED_FLAG -> open(RED_FLAG_URL).use { ScamDomains.parse(listOf(it)) }
            ScamSource.PHISHING -> {
                val parts = open(PHISHING_URL + PHISHING_MANIFEST).use { it.readLines() }
                    .map { it.trim() }.filter { partName.matches(it) }.distinct()
                val temp = parts.map { part ->
                    File.createTempFile("arnaque", ".txt", context.cacheDir).also { file ->
                        open(PHISHING_URL + part).use { input -> file.bufferedWriter().use { input.copyTo(it) } }
                    }
                }
                try {
                    val readers = temp.map { it.bufferedReader() }
                    try {
                        ScamDomains.parse(readers)
                    } finally {
                        readers.forEach { it.close() }
                    }
                } finally {
                    temp.forEach { it.delete() }
                }
            }
        }
        if (domains.size < leastDomains.getValue(source)) throw IOException("liste trop courte")

        // Écrit à côté puis renommé : une liste à moitié écrite n'est jamais lue.
        val target = file(context, source)
        val part = File(target.path + ".part")
        DataOutputStream(part.outputStream().buffered()).use { domains.write(it) }
        if (!part.renameTo(target)) throw IOException("écriture impossible")
        prefs(context).edit()
            .putLong("at_${source.name}", System.currentTimeMillis())
            .putInt("count_${source.name}", domains.size)
            .apply()
        load()
        loaded = loaded.orEmpty() + (source to domains)
        version++
        ScamStore.onBaseChanged()
        Log.i(TAG, "${source.label} : ${domains.size} domaines")
    }

    private fun open(address: String): BufferedReader {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        // Sans cela, Android donnerait le modèle du téléphone au site.
        connection.setRequestProperty("User-Agent", "Android")
        if (connection.responseCode != HttpURLConnection.HTTP_OK) {
            connection.disconnect()
            throw IOException("réponse ${connection.responseCode}")
        }
        return Limited(connection.inputStream).bufferedReader()
    }

    /** Stops a download that would fill the phone. */
    private class Limited(private val source: InputStream) : InputStream() {
        private var left = MAX_BYTES

        override fun read(): Int = source.read().also { if (it >= 0) spend(1) }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            source.read(buffer, offset, length).also { if (it > 0) spend(it) }

        override fun close() = source.close()

        private fun spend(bytes: Int) {
            left -= bytes
            if (left < 0) throw IOException("fichier trop gros")
        }
    }
}

/** Created by Android in the background, about four times a day. */
class ScamBaseWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        ScamBase.update(applicationContext, force = false)
        return Result.success() // Un échec attend le passage suivant, six heures plus tard.
    }
}
