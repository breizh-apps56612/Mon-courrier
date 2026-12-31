package com.fsck.k9.ui.messagelist

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.notification.NotificationResourceProvider
import com.fsck.k9.notification.SmartNotificationGate
import java.util.Calendar
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import org.json.JSONArray
import org.koin.java.KoinJavaComponent.getKoin

/**
 * Smart notifications: a notification only for the categories the person keeps (by default Personnes, Banque et
 * factures, Colis). The other mails (promos, social networks) are counted and shown in one summary a day.
 */
object SmartNotifications {
    private const val PREFS = "mon_courrier_notif"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "digest_hour"
    private const val KEY_SAMPLES = "digest_samples"
    private val defaultQuiet = setOf(MailCategory.PROMO, MailCategory.SOCIAL)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, value: Boolean) = prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()

    fun notifies(context: Context, category: MailCategory) =
        prefs(context).getBoolean("notify_${category.name}", category !in defaultQuiet)

    fun setNotifies(context: Context, category: MailCategory, value: Boolean) =
        prefs(context).edit().putBoolean("notify_${category.name}", value).apply()

    fun digestHour(context: Context) = prefs(context).getInt(KEY_HOUR, 18)

    fun setDigestHour(context: Context, hour: Int) {
        prefs(context).edit().putInt(KEY_HOUR, hour).apply()
        scheduleDigest(context)
    }

    /** Decides for one new mail. Called by the mail sync, outside the main thread. */
    fun shouldNotify(context: Context, address: String, name: String, subject: String, preview: String): Boolean {
        if (!isEnabled(context)) return true
        // Un code de connexion est attendu tout de suite, même venu d'un réseau social.
        if (CodeRules.find(subject, preview) != null) return true
        val rules = MailRulesStore(context).rules()
        SenderMemory.refresh()
        val sort = MailSorter.sort(address, name, subject, rules, preview)
        val category = sort.category
        if (notifies(context, category)) return true
        // Expéditeur inconnu, sans aucun signe de publicité : c'est peut-être quelqu'un, on ne le fait pas taire.
        val maybeSomeone = sort.source == MailSort.Source.SENDER &&
            MailSorter.writer(address, name, subject, preview) == Writer.UNSURE
        if (maybeSomeone && notifies(context, MailCategory.PEOPLE)) return true
        remember(context, category, name.ifBlank { address }, subject)
        return false
    }

    @Synchronized
    private fun remember(context: Context, category: MailCategory, who: String, subject: String) {
        val p = prefs(context)
        val samples = runCatching { JSONArray(p.getString(KEY_SAMPLES, "[]")) }.getOrDefault(JSONArray())
        val kept = JSONArray().put("${who.cut(40)} : ${subject.cut(60)}")
        for (i in 0 until minOf(samples.length(), 5)) kept.put(samples.getString(i))
        p.edit()
            .putInt("count_${category.name}", p.getInt("count_${category.name}", 0) + 1)
            .putString(KEY_SAMPLES, kept.toString())
            .apply()
    }

    /** How many mails wait for the summary, by category. */
    fun pending(context: Context): Map<MailCategory, Int> {
        val p = prefs(context)
        return MailCategory.entries.associateWith { p.getInt("count_${it.name}", 0) }.filterValues { it > 0 }
    }

    /** Shows the summary of the day, then starts counting again. */
    @Synchronized
    fun postDigest(context: Context) {
        val counts = pending(context)
        if (counts.isEmpty()) return
        val p = prefs(context)
        val samples = runCatching { JSONArray(p.getString(KEY_SAMPLES, "[]")) }.getOrDefault(JSONArray())
        val lines = (0 until samples.length()).map { samples.getString(it) }
        val title = counts.entries.joinToString(", ") { (category, n) -> "$n ${category.label.lowercase()}" }
        MonCourrierNotifications.digest(context, "Résumé du jour : $title", lines)
        val editor = p.edit().remove(KEY_SAMPLES)
        MailCategory.entries.forEach { editor.remove("count_${it.name}") }
        editor.apply()
    }

    fun scheduleDigest(context: Context) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, digestHour(context))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        alarms.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            next,
            AlarmManager.INTERVAL_DAY,
            LaterAlarms.pending(context, MonCourrierReceiver.ACTION_DIGEST, "jour"),
        )
    }
}

/** The notifications that Mon Courrier adds itself: the summary of the day, the reminders, the sent mails. */
object MonCourrierNotifications {
    private const val CHANNEL_DIGEST = "mon_courrier_resume"
    private const val CHANNEL_REMINDER = "mon_courrier_rappels"
    private const val CHANNEL_DAY = "mon_courrier_jour_j"
    private const val CHANNEL_CONTRACT = "mon_courrier_contrats"
    private const val AUTO_DELETE_ID = 7_004

    private fun channels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DIGEST, "Résumé du jour", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Une notification par jour pour les promos et les réseaux sociaux"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDER, "Rappels et envois programmés", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Les mails à revoir plus tard et les mails programmés"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_DAY, "Le jour J", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Le matin d'un rendez-vous ou d'un voyage : l'heure, l'adresse, les papiers et le billet"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_CONTRACT, "Le gardien des contrats", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Avant un renouvellement, une fin d'essai ou une hausse de prix"
            },
        )
    }

    private fun icon(): Int = runCatching { getKoin().get<NotificationResourceProvider>().iconNewMail }
        .getOrDefault(android.R.drawable.ic_dialog_email)

    private fun open(context: Context, intent: Intent, code: Int) = PendingIntent.getActivity(
        context,
        code,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun post(context: Context, id: Int, builder: NotificationCompat.Builder) {
        runCatching { NotificationManagerCompat.from(context).notify(id, builder.build()) }
    }

    fun digest(context: Context, title: String, lines: List<String>) {
        channels(context)
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        lines.forEach { style.addLine(it) }
        val builder = NotificationCompat.Builder(context, CHANNEL_DIGEST)
            .setSmallIcon(icon())
            .setContentTitle(title)
            .setContentText(lines.firstOrNull() ?: "Touche pour voir tes mails")
            .setStyle(style)
            .setAutoCancel(true)
            .setContentIntent(open(context, Intent(context, MessageHomeActivity::class.java), 7_001))
        post(context, 7_001, builder)
    }

    fun unsubscribe(context: Context, title: String, names: String) {
        channels(context)
        val text = "$names. Touche pour t'en désabonner."
        val builder = NotificationCompat.Builder(context, CHANNEL_DIGEST)
            .setSmallIcon(icon())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open(context, Intent(context, UnsubscribeActivity::class.java), 7_003))
        post(context, 7_003, builder)
    }

    /** What the automatic deletion just did, with a button to undo it. */
    fun autoDeleted(context: Context, title: String, text: String, journalId: Long) {
        val undo = LaterAlarms.pending(context, MonCourrierReceiver.ACTION_UNDO_AUTO, journalId.toString())
        post(context, AUTO_DELETE_ID, autoDelete(context, title, text).addAction(0, "Tout remettre", undo))
    }

    /** Too many mails for one pass: nothing was moved, the person decides. */
    fun autoDeleteAsks(context: Context, title: String, text: String) =
        post(context, AUTO_DELETE_ID, autoDelete(context, title, text))

    fun cancelAutoDelete(context: Context) = NotificationManagerCompat.from(context).cancel(AUTO_DELETE_ID)

    private fun autoDelete(context: Context, title: String, text: String): NotificationCompat.Builder {
        channels(context)
        return NotificationCompat.Builder(context, CHANNEL_DIGEST)
            .setSmallIcon(icon())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open(context, Intent(context, AutoDeleteActivity::class.java), AUTO_DELETE_ID))
    }

    /** What the AI prepared for a day or a contract, with the actions that go with it. */
    internal fun herald(context: Context, owner: Heralds.Owner, herald: Herald) {
        channels(context)
        val reference = MessageReference.parse(herald.ref) ?: return
        val code = herald.key.hashCode()
        val mail = open(context, MessageHomeActivity.actionDisplayMessageIntent(context, reference), code)
        val builder = NotificationCompat.Builder(context, if (owner == Heralds.Owner.DAY) CHANNEL_DAY else CHANNEL_CONTRACT)
            .setSmallIcon(icon())
            .setContentTitle(herald.title)
            .setContentText(herald.lines.firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(herald.lines.joinToString("\n")))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(mail)
        if (herald.place.isNotEmpty()) builder.addAction(0, "Y aller", open(context, mapIntent(herald.place), code + 1))
        if (herald.hasFile) builder.addAction(0, "Voir le billet ou fichier", open(context, TodoActivity.fileIntent(context, herald.ref), code + 2))
        if (herald.contract) builder.addAction(0, "Préparer la résiliation", open(context, TodoActivity.contractIntent(context, herald.ref), code + 3))
        post(context, code, builder)
    }

    /** Several announcements found together. */
    fun contracts(context: Context, sentences: List<String>) {
        channels(context)
        val title = "${sentences.size} contrats à surveiller"
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        sentences.forEach { style.addLine(it) }
        val builder = NotificationCompat.Builder(context, CHANNEL_CONTRACT)
            .setSmallIcon(icon())
            .setContentTitle(title)
            .setContentText(sentences.first())
            .setStyle(style)
            .setAutoCancel(true)
            .setContentIntent(open(context, Intent(context, TodoActivity::class.java), 7_005))
        post(context, 7_005, builder)
    }

    fun reminder(
        context: Context,
        reference: MessageReference,
        who: String,
        subject: String,
        title: String = "⏰ À revoir : $who",
    ) {
        channels(context)
        val intent = MessageHomeActivity.actionDisplayMessageIntent(context, reference)
        val code = reference.toIdentityString().hashCode()
        val builder = NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(icon())
            .setContentTitle(title)
            .setContentText(subject.ifBlank { "(sans objet)" })
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open(context, intent, code))
        post(context, code, builder)
    }

    fun info(context: Context, title: String, text: String) {
        channels(context)
        val builder = NotificationCompat.Builder(context, CHANNEL_REMINDER)
            .setSmallIcon(icon())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open(context, Intent(context, MessageHomeActivity::class.java), 7_002))
        post(context, (title + text).hashCode(), builder)
    }
}

/** Wakes Mon Courrier for the summary of the day, the reminders and the scheduled mails. */
class MonCourrierReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val key = intent.getStringExtra(EXTRA_KEY).orEmpty()
        when (intent.action) {
            ACTION_DIGEST -> {
                SmartNotifications.postDigest(app)
                val pending = goAsync()
                Thread {
                    try {
                        runCatching { UnsubscribeProposals.notifyNew(app) }
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
            ACTION_SNOOZE -> Snooze.wake(app, key)
            ACTION_UNDO_AUTO -> AutoDelete.undo(app, key.toLongOrNull() ?: return) {}
            ACTION_TODO -> MailTodo.ring(app, key)
            ACTION_HERALD -> Heralds.ring(app)
            ACTION_COPY_CODE -> LoginCodes.copy(app, key)
            ACTION_SEND -> {
                val pending = goAsync()
                Thread {
                    try {
                        ScheduledSend.sendNow(app, key)
                        // Laisse le temps à l'envoi, qui se fait en arrière-plan.
                        Thread.sleep(8_000)
                    } finally {
                        pending.finish()
                    }
                }.start()
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> MonCourrierApp.init(app)
        }
    }

    companion object {
        const val EXTRA_KEY = "key"
        const val ACTION_DIGEST = "net.moncourrier.DIGEST"
        const val ACTION_SNOOZE = "net.moncourrier.SNOOZE"
        const val ACTION_TODO = "net.moncourrier.TODO"
        const val ACTION_HERALD = "net.moncourrier.HERALD"
        const val ACTION_COPY_CODE = "net.moncourrier.COPY_CODE"
        const val ACTION_UNDO_AUTO = "net.moncourrier.UNDO_AUTO"
        const val ACTION_SEND = "net.moncourrier.SEND"
    }
}

/** Starts the parts of Mon Courrier that work without the screen. Called when the app starts. */
object MonCourrierApp {
    @Volatile
    private var started = false

    @JvmStatic
    fun init(context: Context) {
        val app = context.applicationContext
        LookStore.init(app)
        MailTodo.init(app)
        SmartNotificationGate.decide = { address, name, subject, preview ->
            SmartNotifications.shouldNotify(app, address, name, subject, preview)
        }
        SmartNotificationGate.style = { address, name, subject, preview -> styleOf(app, address, name, subject, preview) }
        SmartNotificationGate.code = { reference, address, name, subject, preview ->
            LoginCodes.find(app, reference, address, name, subject, preview)
        }
        if (started) return
        started = true
        AppStops.watch(app)
        LiveSync.init(app)
        Thread {
            runCatching { AppStops.note(app) }
            runCatching { SmartNotifications.scheduleDigest(app) }
            runCatching { Snooze.reschedule(app) }
            runCatching { ScheduledSend.reschedule(app) }
            runCatching { MailTodo.reschedule(app) }
            runCatching { Heralds.ring(app) }
            runCatching { InboxPush.apply(app) }
            runCatching { NightSort.schedule(app) }
            runCatching { ScamBase.schedule(app) }
            runCatching { AutoDelete.schedule(app) }
        }.start()
    }

    /** Thèmes Casiers et Un par un : la notification prend la couleur et le nom de la catégorie du mail. */
    private fun styleOf(
        context: Context,
        address: String,
        name: String,
        subject: String,
        preview: String,
    ): SmartNotificationGate.Style? {
        MailRulesStore(context) // Prépare les listes.
        if (ScamStore.isSuspicious(address, name, subject, preview)) {
            return SmartNotificationGate.Style(ScamView.AMBER, ScamStore.LABEL)
        }
        val palette = LookStore.palette ?: return null
        val category = MailSorter.sort(address, name, subject, MailRulesStore(context).rules(), preview).category
        val color = palette.light.category(category.name).background
        return SmartNotificationGate.Style(color.toArgb(), category.label)
    }

    /** Push de la boîte de réception pour un compte ajouté depuis le démarrage (voir [InboxPush]). */
    @JvmStatic
    fun onListShown(context: Context) {
        val app = context.applicationContext
        Thread {
            runCatching { InboxPush.apply(app) }
            runCatching { WritingStyle.refreshSent(app) }
        }.start()
    }
}

/** « Le code en un geste »: the login code of a new mail, in its notification, with a button to copy it. */
internal object LoginCodes {
    private const val QUIET_MS = 60_000L

    /** Called while the notification is made, outside the main thread. */
    fun find(
        context: Context,
        reference: MessageReference,
        address: String,
        name: String,
        subject: String,
        preview: String,
    ): SmartNotificationGate.Code? {
        MailRulesStore(context) // Prépare les listes.
        // Une arnaque peut imiter un mail de code : elle n'a droit à aucun bouton.
        if (ScamStore.isSuspicious(address, name, subject, preview)) return null
        val code = CodeRules.find(subject, preview)
            ?: runCatching { LocalMails.textOf(reference) }.getOrNull()?.let { CodeRules.find(subject, it) }
            ?: return null
        AiRegister.init(context)
        // Le code lui-même n'est jamais écrit dans le registre.
        AiRegister.add(
            AiRegister.Kind.INFO,
            "Code de connexion montré dans la notification : ${name.ifBlank { address }.cut(40)}",
            listOf("Repéré par ses mots, sans l'IA, pour être là tout de suite."),
            ref = reference.toIdentityString(),
            quietMs = QUIET_MS,
        )
        return SmartNotificationGate.Code(
            CodeRules.spaced(code),
            LaterAlarms.pending(context, MonCourrierReceiver.ACTION_COPY_CODE, code),
        )
    }

    fun copy(context: Context, code: String) {
        if (code.isEmpty()) return
        val clip = ClipData.newPlainText("Code", code)
        // Android cache alors le code dans l'aperçu du presse-papiers.
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
        Toast.makeText(context, "Code copié", Toast.LENGTH_SHORT).show()
    }
}
