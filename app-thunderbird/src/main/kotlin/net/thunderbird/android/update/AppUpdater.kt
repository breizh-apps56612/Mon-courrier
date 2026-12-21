package net.thunderbird.android.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import net.thunderbird.android.BuildConfig
import org.json.JSONArray

/**
 * Mon Courrier keeps itself up to date from the official GitHub Releases of the project.
 *
 * Chain of checks before anything is installed:
 * 1. Only the official repository is asked, over HTTPS, and the APK may only come from GitHub hosts.
 * 2. The SHA-256 of the downloaded APK must equal the digest GitHub computed for the Release asset, and the
 *    `.sha256` file published next to it by the build, when there is one. Any difference: nothing is installed.
 * 3. The APK must have the same package name and the same signing certificate as the installed app.
 * 4. Android itself checks the signature again and refuses an older version code.
 */
object AppUpdater {
    private const val TAG = "MonCourrierUpdate"
    private const val RELEASES_URL = "https://api.github.com/repos/breizh-apps56612/Mon-courrier/releases?per_page=30"
    private const val APK_NAME = "app-thunderbird-foss-debug.apk"
    private val TAG_PATTERN = Regex("^build-(\\d+)$")
    private val ALLOWED_HOSTS = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )
    private const val MAX_APK_BYTES = 400L * 1024 * 1024
    private const val CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000
    private const val TIMEOUT_MS = 30_000

    private const val PREFS = "mon_courrier_mise_a_jour"
    private const val KEY_LAST_CHECK = "derniere_verification"
    private const val KEY_LAST_BUILD = "dernier_build_connu"

    const val CHANNEL_ID = "mon_courrier_mises_a_jour"
    const val NOTIFICATION_ID = 0x4D43

    @Volatile
    private var running = false

    /** The updater only runs in the APKs built by GitHub Actions (they carry a build number). */
    val isEnabled: Boolean
        get() = BuildConfig.MON_COURRIER_BUILD > 0 && BuildConfig.BUILD_TYPE == "debug"

    /** Called when the app process starts. Checks at most every 12 hours, on Wi-Fi, in the background. */
    fun onAppStart(context: Context) {
        if (!isEnabled) return
        val app = context.applicationContext
        announceIfJustUpdated(app)
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < CHECK_INTERVAL_MS) return
        Thread({ checkNow(app) }, "mon-courrier-update").apply { isDaemon = true }.start()
    }

    @Suppress("TooGenericExceptionCaught")
    fun checkNow(context: Context) {
        if (running) return
        running = true
        try {
            if (isMetered(context)) return
            val release = findNewerRelease() ?: run { markChecked(context); return }
            Log.i(TAG, "Nouvelle version disponible : build-${release.build}")
            val apk = download(context, release)
            val actual = sha256(apk)
            val expected = release.expectedSha256s
            if (expected.isEmpty() || expected.any { !it.equals(actual, ignoreCase = true) }) {
                apk.delete()
                Log.w(TAG, "Empreinte SHA-256 différente : attendu $expected, obtenu $actual")
                notify(
                    context,
                    "Mise à jour refusée",
                    "Le fichier de la version build-${release.build} ne correspond pas à son empreinte " +
                        "SHA-256 officielle. Rien n'a été installé.",
                    null,
                )
                markChecked(context)
                return
            }
            if (!hasSameIdentity(context, apk)) {
                apk.delete()
                notify(
                    context,
                    "Mise à jour refusée",
                    "La version build-${release.build} n'est pas signée avec la clé de Mon Courrier. " +
                        "Rien n'a été installé.",
                    null,
                )
                markChecked(context)
                return
            }
            markChecked(context)
            install(context, apk, release.build)
        } catch (e: Exception) {
            // Network errors and the like: try again at the next start of the app.
            Log.w(TAG, "Vérification de mise à jour impossible", e)
        } finally {
            running = false
        }
    }

    private class Release(val build: Int, val apkUrl: String, val size: Long, val expectedSha256s: List<String>)

    private fun findNewerRelease(): Release? {
        val releases = JSONArray(httpGetText(RELEASES_URL))
        var best: Release? = null
        for (i in 0 until releases.length()) {
            val release = releases.getJSONObject(i)
            if (release.optBoolean("draft")) continue
            val build = TAG_PATTERN.find(release.optString("tag_name"))?.groupValues?.get(1)?.toIntOrNull() ?: continue
            if (build <= BuildConfig.MON_COURRIER_BUILD || (best != null && build <= best.build)) continue
            val assets = release.optJSONArray("assets") ?: continue
            var apkUrl: String? = null
            var size = 0L
            val sums = mutableListOf<String>()
            var shaFileUrl: String? = null
            for (j in 0 until assets.length()) {
                val asset = assets.getJSONObject(j)
                when (asset.optString("name")) {
                    APK_NAME -> {
                        apkUrl = asset.optString("browser_download_url")
                        size = asset.optLong("size")
                        val digest = asset.optString("digest")
                        if (digest.startsWith("sha256:")) sums += digest.removePrefix("sha256:")
                    }
                    "$APK_NAME.sha256" -> shaFileUrl = asset.optString("browser_download_url")
                }
            }
            if (apkUrl.isNullOrEmpty()) continue
            if (shaFileUrl != null) {
                val fromFile = httpGetText(shaFileUrl).trim().split(Regex("\\s+")).firstOrNull()
                if (fromFile != null && fromFile.matches(Regex("^[0-9a-fA-F]{64}$"))) sums += fromFile
            }
            best = Release(build, apkUrl, size, sums)
        }
        return best
    }

    private fun open(url: String): HttpURLConnection {
        val parsed = URL(url)
        require(parsed.protocol == "https" && parsed.host in ALLOWED_HOSTS) { "Source non officielle : $url" }
        return (parsed.openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "MonCourrier-updater")
            setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
        }
    }

    /** Follows redirects by hand, so that every hop is checked against the official hosts. */
    private fun connect(url: String): HttpURLConnection {
        var current = url
        repeat(MAX_REDIRECTS) {
            val connection = open(current)
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location") ?: throw IOException("Redirection vide")
                connection.disconnect()
                current = URL(URL(current), location).toString()
            } else if (code == HttpURLConnection.HTTP_OK) {
                return connection
            } else {
                connection.disconnect()
                throw IOException("HTTP $code pour $current")
            }
        }
        throw IOException("Trop de redirections")
    }

    private fun httpGetText(url: String): String {
        val connection = connect(url)
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun download(context: Context, release: Release): File {
        if (release.size > MAX_APK_BYTES) throw IOException("APK trop gros")
        val dir = File(context.cacheDir, "mise_a_jour").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "mon-courrier-build-${release.build}.apk")
        val connection = connect(release.apkUrl)
        try {
            connection.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_APK_BYTES) throw IOException("APK trop gros")
                        output.write(buffer, 0, read)
                    }
                }
            }
        } finally {
            connection.disconnect()
        }
        return file
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun hasSameIdentity(context: Context, apk: File): Boolean {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val archive = pm.getPackageArchiveInfo(apk.absolutePath, flags) ?: return false
        if (archive.packageName != context.packageName) return false
        val installed = pm.getPackageInfo(context.packageName, flags)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val a = archive.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
            val b = installed.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet().orEmpty()
            a.isNotEmpty() && a == b
        } else {
            val a = archive.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
            val b = installed.signatures?.map { it.toCharsString() }?.toSet().orEmpty()
            a.isNotEmpty() && a == b
        }
    }

    private fun install(context: Context, apk: File, build: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
            notify(
                context,
                "Mise à jour prête (build-$build)",
                "Touchez ici et autorisez Mon Courrier à installer ses mises à jour. Ce n'est demandé qu'une fois.",
                intent,
            )
            // The check will run again at the next start of the app, once allowed.
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_LAST_CHECK).apply()
            return
        }
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { output ->
                apk.inputStream().use { it.copyTo(output, BUFFER_SIZE) }
                session.fsync(output)
            }
            val statusIntent = Intent(context, UpdateStatusReceiver::class.java)
                .putExtra(UpdateStatusReceiver.EXTRA_BUILD, build)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pending = PendingIntent.getBroadcast(context, sessionId, statusIntent, flags)
            session.commit(pending.intentSender)
        }
        apk.delete()
    }

    private fun announceIfJustUpdated(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getInt(KEY_LAST_BUILD, 0)
        val current = BuildConfig.MON_COURRIER_BUILD
        if (previous == current) return
        prefs.edit().putInt(KEY_LAST_BUILD, current).apply()
        if (previous in 1 until current) {
            notify(
                context,
                "Mon Courrier est à jour",
                "Version build-$current installée, empreinte SHA-256 vérifiée.",
                null,
            )
        }
    }

    private fun markChecked(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
    }

    private fun isMetered(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return cm.isActiveNetworkMetered
    }

    fun notify(context: Context, title: String, text: String, intent: Intent?) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Mises à jour de Mon Courrier", NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else {
            Notification.Builder(context)
        }
        builder.setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            builder.setContentIntent(PendingIntent.getActivity(context, NOTIFICATION_ID, intent, flags))
        }
        try {
            nm.notify(NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification refusée", e)
        }
    }

    private const val MAX_REDIRECTS = 5
    private const val BUFFER_SIZE = 64 * 1024
}
