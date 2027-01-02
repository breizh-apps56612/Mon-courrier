package com.fsck.k9.ui.messagelist

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import app.k9mail.legacy.mailstore.MessageStoreManager
import app.k9mail.legacy.message.controller.SimpleMessagingListener
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.controller.push.PushController
import com.fsck.k9.notification.PushNotificationState
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.core.android.account.LegacyAccount
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.android.network.ConnectivityManager
import net.thunderbird.core.common.mail.Protocols
import net.thunderbird.feature.account.AccountId
import net.thunderbird.feature.mail.folder.FolderId
import org.koin.java.KoinJavaComponent.getKoin

/**
 * « Synchronisation en direct » (Alexis, 30 déc. 2026) : ce qui change sur le serveur se voit sans rafraîchir.
 *
 * La boîte de réception est déjà écoutée en permanence (voir [InboxPush]). Ici, seulement quand l'appli est à l'écran :
 * une relève à l'ouverture, une relève rapprochée des boîtes dont l'écoute ne marche pas et du dossier affiché, et une
 * relève de sécurité, plus espacée, des boîtes écoutées. Rien ne tourne quand l'appli est cachée.
 */
internal object LiveSync {
    private const val TICK_MS = 5_000L
    private const val QUICK_MS = 30_000L
    private const val SAFETY_MS = 120_000L
    private const val MAX_WAIT_MS = 600_000L
    private const val REOPEN_MS = 10_000L
    private const val STUCK_MS = 60_000L
    private const val MAX_DOUBLINGS = 5

    private data class Box(val accountId: AccountId, val folderId: FolderId)

    private class Track {
        @Volatile var running = false

        @Volatile var startedAt = 0L

        @Volatile var endedAt = 0L

        @Volatile var failures = 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tracks = ConcurrentHashMap<Box, Track>()
    private var visibleScreens = 0
    private var loop: Job? = null

    @Volatile
    private var shownBox: Box? = null

    fun init(context: Context) {
        val app = context.applicationContext as? Application ?: return
        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(activity: Activity) {
                    visibleScreens++
                    if (visibleScreens == 1) {
                        start()
                        FileMemory.soon(app)
                    }
                }

                override fun onActivityStopped(activity: Activity) {
                    visibleScreens = (visibleScreens - 1).coerceAtLeast(0)
                    if (visibleScreens == 0) {
                        loop?.cancel()
                        loop = null
                    }
                }

                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityResumed(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    /** The folder on screen, or nulls for a list that is not one folder. */
    fun shown(accountId: AccountId?, folderId: FolderId?) {
        shownBox = if (accountId != null && folderId != null) Box(accountId, folderId) else null
    }

    fun hidden(accountId: AccountId?, folderId: FolderId?) {
        // The next list may already be on screen.
        val box = shownBox ?: return
        if (box.accountId == accountId && box.folderId == folderId) shownBox = null
    }

    /** Whether the synchronisation running on this folder was started here, without the person asking. */
    fun isQuiet(accountId: AccountId, folderId: FolderId): Boolean = tracks[Box(accountId, folderId)]?.running == true

    private fun start() {
        loop?.cancel()
        loop = scope.launch {
            runCatching { getKoin().get<PushController>().retryNow() }
            var opening = true
            while (isActive) {
                val atOpening = opening
                runCatching { check(atOpening) }
                opening = false
                delay(TICK_MS)
            }
        }
    }

    private fun check(opening: Boolean) {
        if (!getKoin().get<ConnectivityManager>().isNetworkAvailable()) return
        val push = getKoin().get<PushController>()
        val accounts = getKoin().get<LegacyAccountManager>().findAll().filter { it.isOnline() }
        for (account in accounts) {
            val inbox = account.inboxFolderId?.let { Box(account.id, it) }
            val shown = shownBox?.takeIf { it.accountId == account.id && it != inbox }
            if (inbox != null) {
                val quick = account.isImap() && !push.isListening(account.id)
                checkBox(inbox, if (quick) QUICK_MS else SAFETY_MS, opening)
            }
            if (shown != null && account.isImap()) checkBox(shown, QUICK_MS, opening)
        }
    }

    private fun LegacyAccount.isImap() = incomingServerSettings.type == Protocols.IMAP

    /** The demo account has no server: reading it again would bring its deleted mails back. */
    private fun LegacyAccount.isOnline() = isImap() || incomingServerSettings.type == Protocols.POP3

    private fun checkBox(box: Box, every: Long, opening: Boolean) {
        val track = tracks.getOrPut(box) { Track() }
        val now = SystemClock.elapsedRealtime()
        if (track.running) {
            // A refused password ends without a word: it counts as a failure, so that it is not tried in a loop.
            if (now - track.startedAt < STUCK_MS) return
            track.failures++
            track.endedAt = now
            track.running = false
        }
        val wait = (every shl track.failures.coerceAtMost(MAX_DOUBLINGS)).coerceAtMost(MAX_WAIT_MS)
        val needed = if (opening && track.failures == 0) REOPEN_MS else wait
        if (track.endedAt != 0L && now - track.endedAt < needed) return

        track.startedAt = now
        track.running = true
        fun ended(success: Boolean) {
            if (!track.running) return
            track.endedAt = SystemClock.elapsedRealtime()
            track.failures = if (success) 0 else track.failures + 1
            track.running = false
        }
        getKoin().get<MessagingController>().synchronizeMailbox(
            box.accountId,
            box.folderId,
            true,
            object : SimpleMessagingListener() {
                override fun synchronizeMailboxFinished(accountId: AccountId, folderId: FolderId) = ended(true)
                override fun synchronizeMailboxFailed(accountId: AccountId, folderId: FolderId, message: String?) =
                    ended(false)
            },
        )
    }

    /** What « Synchronisation en direct » tells, in plain words. Blocking. */
    fun report(context: Context): String {
        val push = getKoin().get<PushController>()
        val stores = getKoin().get<MessageStoreManager>()
        val lines = getKoin().get<LegacyAccountManager>().findAll().map { account ->
            val inbox = account.inboxFolderId
            val folder = inbox?.let { id ->
                runCatching {
                    stores.getMessageStore(account.id).getFolder(id) { it.isPushEnabled to (it.lastChecked ?: 0L) }
                }.getOrNull()
            }
            val how = when {
                !account.isOnline() -> "compte de démonstration, sans serveur."
                !account.isImap() -> "ce type de compte (POP3) ne permet pas le direct. Relevé toutes les 2 min quand l'appli est ouverte."
                inbox == null -> "première synchronisation pas encore faite."
                push.isListening(account.id) -> "✓ en direct. Le serveur prévient l'appli à chaque changement."
                folder?.first != true ->
                    "pas en direct : l'écoute est coupée, soit dans les réglages du dossier, soit parce que le serveur " +
                        "ne la propose pas. Relevé toutes les 30 s quand l'appli est ouverte."
                else -> "pas en direct pour l'instant : ${why(push.state)}. Relevé toutes les 30 s quand l'appli est ouverte."
            }
            val last = folder?.second?.takeIf { it > 0L }
                ?.let { "\nDernière relève : ${android.text.format.DateUtils.getRelativeTimeSpanString(it)}" }.orEmpty()
            "${account.email}\n$how$last"
        }
        val battery = if (isBatteryFree(context)) {
            "Batterie : Android laisse l'appli travailler en arrière-plan sans restriction."
        } else {
            "Batterie : Android peut retarder les mails quand le téléphone dort longtemps. Pour l'éviter : bouton " +
                "« Batterie », puis « Utilisation de la batterie » et « Sans restriction ». Cela peut consommer un peu plus."
        }
        return (lines.ifEmpty { listOf("Aucun compte.") } + battery).joinToString("\n\n")
    }

    private fun why(state: PushNotificationState) = when (state) {
        PushNotificationState.WAIT_NETWORK -> "pas de réseau"
        PushNotificationState.WAIT_BACKGROUND_SYNC -> "la synchronisation automatique est coupée dans Android"
        PushNotificationState.ALARM_PERMISSION_MISSING -> "il manque l'autorisation « Alarmes et rappels »"
        PushNotificationState.INITIALIZING -> "la connexion démarre"
        PushNotificationState.LISTENING -> "la connexion au serveur a été coupée, l'appli réessaie"
    }

    fun isBatteryFree(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true
}

/** The window « Synchronisation en direct », opened from « Mes outils » or by the Assistant. */
internal object LiveSyncView {
    fun show(activity: Activity) {
        CoroutineScope(Dispatchers.Main).launch {
            val text = withContext(Dispatchers.IO) {
                runCatching { LiveSync.report(activity) }.getOrElse { "État illisible : ${it.message}" }
            }
            if (activity.isFinishing || activity.isDestroyed) return@launch
            val dialog = MaterialAlertDialogBuilder(activity)
                .setTitle("Synchronisation en direct")
                .setMessage(text)
                .setPositiveButton("Fermer", null)
            if (!LiveSync.isBatteryFree(activity)) {
                dialog.setNeutralButton("Batterie") { _, _ ->
                    runCatching {
                        activity.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${activity.packageName}")),
                        )
                    }
                }
            }
            dialog.show()
        }
    }
}
