package com.fsck.k9.ui.messagelist

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads the AI model in the background. The bytes are added to a ".part" file, and each new attempt asks the
 * server only for what is missing (HTTP Range): a Wi-Fi cut, a closed app or a restarted phone never starts the
 * 2.5 GB again. The file gets its final name only when it has exactly the expected size.
 */
class ModelDownloadService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Le service passe au premier plan pour ne pas être arrêté quand l'appli est en arrière-plan.
        // S'il ne peut pas (refus du système), le téléchargement continue quand même tant que l'appli vit.
        runCatching {
            createChannel()
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification(ModelDownload.percent()),
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
            )
        }.onFailure { Log.w(TAG, "premier plan refusé : ${it.javaClass.simpleName}") }
        if (ModelDownload.claimWorker()) {
            ModelDownload.running = true
            Thread({
                try {
                    ModelDownload.run(applicationContext) { percent -> updateNotification(percent) }
                } finally {
                    ModelDownload.running = false
                    ModelDownload.waitingWifi = false
                    ModelDownload.releaseWorker()
                    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }, "telechargement-ia").start()
        }
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Téléchargement de l'IA", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun notification(percent: Int) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_download)
        .setContentTitle("Mon Courrier : IA de tri")
        .setContentText(if (ModelDownload.waitingWifi) "En attente du Wi-Fi…" else "Téléchargement du modèle : $percent %")
        .setProgress(100, percent, false)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .build()

    private fun updateNotification(percent: Int) {
        runCatching { getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification(percent)) }
    }

    companion object {
        private const val TAG = "MonCourrierIA"
        private const val CHANNEL_ID = "mon_courrier_ia_telechargement"
        private const val NOTIFICATION_ID = 0x1A

        fun start(context: Context) {
            // Montré tout de suite comme « en cours », le temps que le service démarre.
            ModelDownload.running = true
            runCatching { context.startService(Intent(context, ModelDownloadService::class.java)) }
                .onFailure {
                    Log.w(TAG, "service refusé : ${it.javaClass.simpleName}")
                    ModelDownload.running = false
                    MailAi.downloadPaused("Le téléchargement n'a pas pu démarrer : touche Reprendre.")
                }
        }
    }
}

/** State and steps of the download of the model, shared by the service and the screens. */
internal object ModelDownload {
    private const val TAG = "MonCourrierIA"
    private const val BUFFER = 256 * 1024
    private const val MAX_FAILURES = 10
    private const val WIFI_WAIT_MS = 30 * 60_000L

    @Volatile var running = false
    @Volatile var waitingWifi = false
    @Volatile var stopRequested = false

    private var worker = false

    @Synchronized fun claimWorker(): Boolean = if (worker) false else true.also { worker = true }

    @Synchronized fun releaseWorker() {
        worker = false
    }

    @Volatile var bytes = 0L
        private set

    @Volatile private var model = AiModel.LIGHT

    fun percent(): Int = ((bytes * 100) / model.size).toInt().coerceIn(0, 99)

    fun refreshBytes(model: AiModel, part: File?) {
        if (running) return
        this.model = model
        bytes = part?.takeIf { it.exists() }?.length() ?: 0L
    }

    /** Runs until the model is complete, the download is stopped, or too many attempts failed in a row. */
    fun run(context: Context, onProgress: (Int) -> Unit) {
        stopRequested = false
        model = MailAi.downloadModel
        val dir = context.getExternalFilesDir(null) ?: return MailAi.downloadFailed("Stockage du téléphone introuvable.")
        val part = File(dir, "${model.file}.part")
        val target = File(dir, model.file)
        MailAi.forgetSystemDownload(context, part)
        var failures = 0
        var wifiWaitSince = 0L
        var lastPercent = -1
        while (!stopRequested) {
            val have = if (part.exists()) part.length() else 0L
            bytes = have
            if (have == model.size) {
                if (target.exists()) target.delete()
                if (part.renameTo(target)) MailAi.downloadDone(model) else MailAi.downloadFailed("Impossible de finaliser le modèle.")
                return
            }
            if (have > model.size) {
                part.delete()
                continue
            }
            if (dir.usableSpace < model.size - have + 200L * 1024 * 1024) {
                val needed = (model.size - have) / 100_000_000 / 10.0
                return MailAi.downloadFailed("Pas assez de place : il faut environ ${"%.1f".format(needed)} Go libres.")
            }
            if (!onWifi(context)) {
                if (!waitingWifi) {
                    waitingWifi = true
                    wifiWaitSince = System.currentTimeMillis()
                    onProgress(percent())
                }
                if (System.currentTimeMillis() - wifiWaitSince > WIFI_WAIT_MS) {
                    return MailAi.downloadPaused("Pas de Wi-Fi : le téléchargement reprendra à la prochaine ouverture.")
                }
                Thread.sleep(5_000)
                continue
            }
            waitingWifi = false
            try {
                if (have > 0) Log.i(TAG, "reprise du téléchargement à $have octets")
                if (fetch(context, part, have) { percent ->
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                ) {
                    failures = 0
                }
            } catch (e: IOException) {
                failures++
                Log.w(TAG, "téléchargement coupé (essai $failures) : ${e.javaClass.simpleName}")
                if (failures >= MAX_FAILURES) {
                    return MailAi.downloadPaused(
                        "Téléchargement interrompu à ${percent()} % (connexion instable). " +
                            "Il reprendra là où il s'est arrêté.",
                    )
                }
                Thread.sleep(minOf(60_000L, 2_000L shl minOf(failures, 5)))
            }
        }
    }

    /** One request from the given byte. Returns true when some bytes arrived. */
    private fun fetch(context: Context, part: File, have: Long, onProgress: (Int) -> Unit): Boolean {
        val connection = open(have)
        try {
            val code = connection.responseCode
            val append = when (code) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    val range = connection.getHeaderField("Content-Range").orEmpty()
                    if (!range.startsWith("bytes $have-")) throw IOException("plage inattendue")
                    true
                }
                HttpURLConnection.HTTP_OK -> false // Le serveur renvoie tout le fichier : on repart de zéro.
                416 -> {
                    part.delete()
                    return false
                }
                else -> throw IOException("HTTP $code")
            }
            var written = if (append) have else 0L
            var got = false
            var sinceCheck = 0L
            connection.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(BUFFER)
                    while (!stopRequested) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (written + read > model.size) throw IOException("fichier trop long")
                        output.write(buffer, 0, read)
                        written += read
                        bytes = written
                        got = true
                        sinceCheck += read
                        if (sinceCheck > 16L * 1024 * 1024) {
                            sinceCheck = 0
                            onProgress(percent())
                            if (!onWifi(context)) break // Le Wi-Fi est parti : on attend qu'il revienne.
                        }
                    }
                }
            }
            if (written < model.size && !stopRequested && onWifi(context)) {
                // Le serveur a fermé avant la fin : on compte un échec, l'essai suivant reprendra ici.
                throw IOException("connexion fermée à $written octets")
            }
            return got
        } finally {
            connection.disconnect()
        }
    }

    /** Opens the model URL, following the redirections of Hugging Face, asking only for the missing bytes. */
    private fun open(from: Long): HttpURLConnection {
        var url = URL(model.url)
        repeat(6) {
            val connection = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("Accept-Encoding", "identity")
                if (from > 0) setRequestProperty("Range", "bytes=$from-")
            }
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location") ?: throw IOException("redirection vide")
                connection.disconnect()
                url = URL(url, location)
            } else {
                return connection
            }
        }
        throw IOException("trop de redirections")
    }

    private fun onWifi(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }
}
