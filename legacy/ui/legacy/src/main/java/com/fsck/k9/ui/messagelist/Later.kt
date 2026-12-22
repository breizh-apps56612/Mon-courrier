package com.fsck.k9.ui.messagelist

import android.app.AlarmManager
import android.app.DatePickerDialog
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.widget.Toast
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.mail.Message
import com.fsck.k9.mail.internet.MimeMessage
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import net.thunderbird.components.core.logging.Logger
import net.thunderbird.core.common.mail.Flag
import net.thunderbird.feature.account.AccountIdFactory
import org.json.JSONObject
import org.koin.java.KoinJavaComponent.getKoin
import net.thunderbird.feature.mail.message.MessageId

/** Called with the time the person picked, in milliseconds. */
fun interface OnTimePicked {
    fun onPicked(at: Long)
}

/** Asks "when?" with quick choices (in 3 hours, this evening, tomorrow morning…) or a date and a time. */
object LaterPicker {
    private val format = SimpleDateFormat("EEEE d MMMM 'à' HH'h'mm", Locale.FRENCH)

    fun label(at: Long): String = format.format(Date(at))

    fun pick(context: Context, title: String, onPicked: OnTimePicked) {
        val now = Calendar.getInstance()
        val choices = mutableListOf<Pair<String, Long>>()
        choices += "Dans 3 heures" to now.timeInMillis + 3 * 3_600_000L
        if (now.get(Calendar.HOUR_OF_DAY) < 17) choices += "Ce soir à 18 h" to at(0, 18)
        choices += "Demain matin à 8 h" to at(1, 8)
        val toSaturday = (Calendar.SATURDAY - now.get(Calendar.DAY_OF_WEEK) + 7) % 7
        if (toSaturday > 1) choices += "Samedi matin à 9 h" to at(toSaturday, 9)
        val toMonday = (Calendar.MONDAY - now.get(Calendar.DAY_OF_WEEK) + 7) % 7
        if (toMonday > 1) choices += "Lundi matin à 8 h" to at(toMonday, 8)
        choices += "Dans une semaine" to at(7, 8)
        val labels = choices.map { (name, time) -> "$name\n${label(time)}" } + "Choisir le jour et l'heure…"
        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setItems(labels.toTypedArray()) { _, which ->
                if (which < choices.size) onPicked.onPicked(choices[which].second) else pickExact(context, onPicked)
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun at(daysAhead: Int, hour: Int): Long = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, daysAhead)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun pickExact(context: Context, onPicked: OnTimePicked) {
        val c = Calendar.getInstance()
        DatePickerDialog(context, { _, year, month, day ->
            TimePickerDialog(context, { _, hour, minute ->
                val chosen = Calendar.getInstance().apply {
                    set(year, month, day, hour, minute, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                if (chosen <= System.currentTimeMillis()) {
                    Toast.makeText(context, "Cette heure est déjà passée.", Toast.LENGTH_SHORT).show()
                } else {
                    onPicked.onPicked(chosen)
                }
            }, 8, 0, true).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000
        }.show()
    }
}

/** Alarms of Mon Courrier: exact when the phone allows it, otherwise within a few minutes. */
internal object LaterAlarms {
    fun set(context: Context, at: Long, intent: PendingIntent) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        if (exact) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    fun cancel(context: Context, intent: PendingIntent) {
        context.getSystemService(AlarmManager::class.java)?.cancel(intent)
    }

    fun pending(context: Context, action: String, key: String): PendingIntent {
        val intent = Intent(context, MonCourrierReceiver::class.java).setAction(action).putExtra(MonCourrierReceiver.EXTRA_KEY, key)
        return PendingIntent.getBroadcast(
            context,
            (action + key).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

/**
 * "Remind me later" on a mail: the mail leaves the list until the chosen time, then comes back as unread with a
 * notification. Nothing changes on the server.
 */
object Snooze {
    private const val PREFS = "mon_courrier_snooze"

    data class Entry(val reference: String, val at: Long, val who: String, val subject: String)

    private var prefs: SharedPreferences? = null

    @Volatile
    private var hidden: Set<String> = emptySet()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            hidden = p.all.keys.toSet()
            prefs = p
        }
    }

    fun isHidden(item: MessageListItem): Boolean =
        hidden.isNotEmpty() && item.messageReference.toIdentityString() in hidden

    /** Same check from a mail reference (used by the home screen widget). */
    fun isHidden(reference: MessageReference): Boolean =
        hidden.isNotEmpty() && reference.toIdentityString() in hidden

    val count: Int get() = hidden.size

    fun entries(): List<Entry> = prefs?.all.orEmpty().mapNotNull { (key, value) ->
        runCatching {
            val json = JSONObject(value as String)
            Entry(key, json.getLong("at"), json.optString("who"), json.optString("subject"))
        }.getOrNull()
    }.sortedBy { it.at }

    /** Puts the mail aside until [at]. */
    fun add(context: Context, reference: MessageReference, who: String, subject: String, at: Long) {
        init(context)
        val key = reference.toIdentityString()
        val json = JSONObject().put("at", at).put("who", who.take(80)).put("subject", subject.take(120))
        prefs?.edit()?.putString(key, json.toString())?.apply()
        refresh()
        LaterAlarms.set(context, at, LaterAlarms.pending(context, MonCourrierReceiver.ACTION_SNOOZE, key))
        ActionJournal.add(context, ActionJournal.Kind.INFO, "Rappel le ${LaterPicker.label(at)} : ${who.take(40)}")
    }

    /** Asks when, then puts the mail aside. */
    fun ask(context: Context, reference: MessageReference, who: String, subject: String) {
        LaterPicker.pick(context, "Me le rappeler quand ?") { at ->
            add(context, reference, who, subject, at)
            Toast.makeText(
                context,
                "Ce mail revient ${LaterPicker.label(at)}, avec une notification.",
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    /** The mail comes back now: in the list, unread, with a notification. */
    fun wake(context: Context, key: String, notify: Boolean = true) {
        init(context)
        val entry = entries().firstOrNull { it.reference == key }
        prefs?.edit()?.remove(key)?.apply()
        refresh()
        LaterAlarms.cancel(context, LaterAlarms.pending(context, MonCourrierReceiver.ACTION_SNOOZE, key))
        val reference = MessageReference.parse(key) ?: return
        runCatching {
            getKoin().get<MessagingController>()
                .setFlag(reference.accountId, reference.folderId, reference.uid, Flag.SEEN, false)
        }
        if (notify && entry != null) MonCourrierNotifications.reminder(context, reference, entry.who, entry.subject)
    }

    /** At start-up: wakes the mails whose time has passed (phone switched off) and sets the other alarms again. */
    fun reschedule(context: Context) {
        init(context)
        val now = System.currentTimeMillis()
        entries().forEach { entry ->
            if (entry.at <= now) {
                wake(context, entry.reference)
            } else {
                LaterAlarms.set(
                    context,
                    entry.at,
                    LaterAlarms.pending(context, MonCourrierReceiver.ACTION_SNOOZE, entry.reference),
                )
            }
        }
    }

    private fun refresh() {
        hidden = prefs?.all?.keys?.toSet().orEmpty()
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            net.thunderbird.feature.navigation.drawer.api.MailCategoryHub.notifyRulesChanged()
        }
    }
}

/**
 * Scheduled sending. The finished mail is kept in the app (a .eml file) and sent at the chosen time. Until then it
 * can be sent at once, or cancelled (it then goes back to the drafts).
 */
object ScheduledSend {
    private const val PREFS = "mon_courrier_scheduled"

    data class Entry(
        val id: String,
        val accountId: String,
        val at: Long,
        val to: String,
        val subject: String,
        val related: String?,
        val relatedFlag: String?,
    )

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun file(context: Context, id: String) =
        File(File(context.applicationContext.filesDir, "mon_courrier_programmes").apply { mkdirs() }, "$id.eml")

    fun entries(context: Context): List<Entry> = prefs(context).all.mapNotNull { (key, value) ->
        runCatching {
            val json = JSONObject(value as String)
            Entry(
                id = key,
                accountId = json.getString("account"),
                at = json.getLong("at"),
                to = json.optString("to"),
                subject = json.optString("subject"),
                related = json.optString("related").ifBlank { null },
                relatedFlag = json.optString("flag").ifBlank { null },
            )
        }.getOrNull()
    }.sortedBy { it.at }

    /**
     * Called by the writing screen instead of sending. Runs in the background, like a normal sending: the mail is
     * written to the app's storage, the draft it came from is removed, and the alarm is set.
     */
    @JvmStatic
    fun schedule(
        context: Context,
        accountId: String,
        message: Message,
        draftId: MessageId?,
        at: Long,
        related: MessageReference?,
        relatedFlag: Flag?,
    ) {
        val app = context.applicationContext
        val id = System.currentTimeMillis().toString()
        Thread {
            try {
                file(app, id).outputStream().use { message.writeTo(it) }
                val json = JSONObject()
                    .put("account", accountId)
                    .put("at", at)
                    .put("to", message.getRecipients(Message.RecipientType.TO).joinToString { it.personal ?: it.address })
                    .put("subject", message.subject.orEmpty())
                    .put("related", related?.toIdentityString().orEmpty())
                    .put("flag", relatedFlag?.name.orEmpty())
                prefs(app).edit().putString(id, json.toString()).commit()
                LaterAlarms.set(app, at, LaterAlarms.pending(app, MonCourrierReceiver.ACTION_SEND, id))
                if (draftId != null) {
                    getKoin().get<MessagingController>()
                        .deleteDraftSkippingTrashFolder(AccountIdFactory.of(accountId), draftId)
                }
                ActionJournal.add(app, ActionJournal.Kind.INFO, "Envoi programmé le ${LaterPicker.label(at)} : ${message.subject.orEmpty().take(40)}")
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                file(app, id).delete()
                prefs(app).edit().remove(id).apply()
                MonCourrierNotifications.info(app, "Envoi programmé impossible", "Le mail n'a pas pu être gardé : ${e.message}")
            }
        }.start()
    }

    private fun load(context: Context, id: String): MimeMessage? = runCatching {
        file(context, id).inputStream().use { MimeMessage.parseMimeMessage(it, true, getKoin().get<Logger>()) }
    }.getOrNull()

    /** Sends the mail now. Blocking: call it outside the main thread. Returns false if the mail could not be read. */
    fun sendNow(context: Context, id: String): Boolean {
        val app = context.applicationContext
        val entry = entries(app).firstOrNull { it.id == id } ?: return false
        val message = load(app, id)
        LaterAlarms.cancel(app, LaterAlarms.pending(app, MonCourrierReceiver.ACTION_SEND, id))
        prefs(app).edit().remove(id).commit()
        if (message == null) {
            file(app, id).delete()
            MonCourrierNotifications.info(app, "Envoi programmé impossible", "Le mail « ${entry.subject} » n'a pas pu être relu.")
            return false
        }
        val controller = getKoin().get<MessagingController>()
        val accountId = AccountIdFactory.of(entry.accountId)
        // Date d'envoi = maintenant, pas l'heure où le mail a été écrit.
        message.setSentDate(Date(), false)
        controller.sendMessage(accountId, message, null, null)
        val related = MessageReference.parse(entry.related)
        val flag = entry.relatedFlag?.let { name -> Flag.entries.firstOrNull { it.name == name } }
        if (related != null && flag != null) controller.setFlag(related.accountId, related.folderId, related.uid, flag, true)
        file(app, id).delete()
        ActionJournal.add(app, ActionJournal.Kind.INFO, "Mail programmé envoyé : ${entry.subject.take(40)}")
        MonCourrierNotifications.info(app, "Mail programmé envoyé", "« ${entry.subject} » à ${entry.to}")
        return true
    }

    /** Cancels the sending and puts the mail back in the drafts. Blocking: call it outside the main thread. */
    fun cancelToDrafts(context: Context, id: String): Boolean {
        val app = context.applicationContext
        val entry = entries(app).firstOrNull { it.id == id } ?: return false
        LaterAlarms.cancel(app, LaterAlarms.pending(app, MonCourrierReceiver.ACTION_SEND, id))
        val message = load(app, id)
        val saved = message != null && runCatching {
            getKoin().get<MessagingController>().saveDraft(AccountIdFactory.of(entry.accountId), message, null, null)
        }.getOrNull() != null
        if (saved) {
            prefs(app).edit().remove(id).commit()
            file(app, id).delete()
            ActionJournal.add(app, ActionJournal.Kind.INFO, "Envoi programmé annulé, remis en brouillon : ${entry.subject.take(40)}")
        }
        return saved
    }

    fun reschedule(context: Context) {
        val now = System.currentTimeMillis()
        entries(context).forEach { entry ->
            if (entry.at <= now) {
                Thread { sendNow(context, entry.id) }.start()
            } else {
                LaterAlarms.set(context, entry.at, LaterAlarms.pending(context, MonCourrierReceiver.ACTION_SEND, entry.id))
            }
        }
    }
}
