package com.fsck.k9.ui.messagelist

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.widget.Toast
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.helper.HttpsUnsubscribeUri
import com.fsck.k9.helper.ListUnsubscribeHelper
import com.fsck.k9.helper.MailtoUnsubscribeUri
import com.fsck.k9.helper.UnsubscribeUri
import com.fsck.k9.mail.FetchProfile
import com.fsck.k9.mailstore.LocalStoreProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Reminders found in the mails: a deadline word near a date ("à payer avant le 5 janvier"). */
internal object Reminders {
    private const val DAY_MS = 24L * 60 * 60 * 1000

    data class Reminder(val mail: MessageListItem, val date: Long, val what: String)

    private val months = listOf(
        "janvier", "février", "mars", "avril", "mai", "juin",
        "juillet", "août", "septembre", "octobre", "novembre", "décembre",
    )
    private val keywords = Regex(
        """(payer|à régler|avant le|au plus tard|échéance|date limite|prélèvement|prélevé|expire|""" +
            """rendez-vous|rdv|livraison prévue|livré le|à rendre|inscription)""",
        RegexOption.IGNORE_CASE,
    )
    private val numeric = Regex("""\b(\d{1,2})[/.](\d{1,2})(?:[/.](\d{2,4}))?\b""")
    private val written = Regex(
        """\b(\d{1,2})(?:er)? (${months.joinToString("|")})(?: (\d{4}))?\b""",
        RegexOption.IGNORE_CASE,
    )

    fun find(mails: List<MessageListItem>, now: Long = System.currentTimeMillis()): List<Reminder> =
        mails.filter { now - it.messageDate < 60 * DAY_MS }.mapNotNull { mail ->
            val text = "${mail.subject.orEmpty()} ${mail.previewText}"
            val keyword = keywords.find(text) ?: return@mapNotNull null
            val date = dateIn(text, mail.messageDate) ?: return@mapNotNull null
            if (date < now - DAY_MS) return@mapNotNull null
            Reminder(mail, date, keyword.value.lowercase())
        }.sortedBy { it.date }

    private fun dateIn(text: String, sent: Long): Long? {
        val calendar = Calendar.getInstance().apply { timeInMillis = sent }
        val sentYear = calendar.get(Calendar.YEAR)
        written.find(text)?.let { m ->
            val month = months.indexOf(m.groupValues[2].lowercase())
            val day = m.groupValues[1].toInt()
            val year = m.groupValues[3].toIntOrNull()
            return at(day, month, year, sentYear, sent)
        }
        numeric.find(text)?.let { m ->
            val day = m.groupValues[1].toInt()
            val month = m.groupValues[2].toInt() - 1
            val year = m.groupValues[3].toIntOrNull()?.let { if (it < 100) 2000 + it else it }
            return at(day, month, year, sentYear, sent)
        }
        return null
    }

    private fun at(day: Int, month: Int, year: Int?, sentYear: Int, sent: Long): Long? {
        if (day !in 1..31 || month !in 0..11) return null
        val calendar = Calendar.getInstance().apply {
            clear()
            set(year ?: sentYear, month, day, 9, 0)
        }
        // Sans année, une date avant l'envoi du mail est l'année suivante (mail de décembre pour janvier).
        if (year == null && calendar.timeInMillis < sent - DAY_MS) calendar.add(Calendar.YEAR, 1)
        return calendar.timeInMillis
    }

    fun show(activity: Activity, mails: List<MessageListItem>) {
        val found = find(mails)
        if (found.isEmpty()) {
            MaterialAlertDialogBuilder(activity)
                .setTitle("Rappels")
                .setMessage("Je n'ai trouvé aucune date limite à venir dans tes mails des 60 derniers jours.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val format = SimpleDateFormat("EEEE d MMMM", Locale.FRENCH)
        val labels = found.map { r ->
            "${format.format(Date(r.date))} · ${r.what}\n${r.mail.displayName} : ${r.mail.subject.orEmpty().take(60)}"
        }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle("Rappels repérés (${found.size})")
            .setItems(labels) { _, which -> addToCalendar(activity, found[which]) }
            .setPositiveButton("Fermer", null)
            .show()
        Toast.makeText(activity, "Touche un rappel pour l'ajouter à ton agenda.", Toast.LENGTH_SHORT).show()
    }

    private fun addToCalendar(activity: Activity, reminder: Reminder) {
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, "${reminder.what.replaceFirstChar { it.uppercase() }} : " +
                reminder.mail.subject.orEmpty().take(80))
            .putExtra(CalendarContract.Events.DESCRIPTION, "Mail de ${reminder.mail.displayName}")
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, reminder.date)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, reminder.date + 30 * 60 * 1000)
        try {
            activity.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, "Aucune application d'agenda trouvée.", Toast.LENGTH_LONG).show()
        }
    }
}

/** Newsletters that are never opened, with the unsubscribe link of their last mail. */
internal object Unsubscribe {
    data class Candidate(val name: String, val mails: List<MessageListItem>, val unread: Int)

    fun candidates(mails: List<MessageListItem>): List<Candidate> =
        mails.groupBy { it.displayAddress?.address.orEmpty().lowercase() }
            .filterKeys { it.isNotBlank() }
            .map { (_, list) -> Candidate(list.first().displayName.toString(), list, list.count { !it.isRead }) }
            .filter { it.mails.size >= 3 && it.unread * 10 >= it.mails.size * 8 }
            .sortedByDescending { it.mails.size }

    fun show(activity: Activity, mails: List<MessageListItem>, localStores: LocalStoreProvider) {
        val list = candidates(mails)
        if (list.isEmpty()) {
            MaterialAlertDialogBuilder(activity)
                .setTitle("Désabonnement")
                .setMessage("Aucun expéditeur dont tu n'ouvres jamais les mails (3 mails ou plus, 80 % non lus).")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val labels = list.map { "${it.name}\n${it.mails.size} mails, ${it.unread} jamais ouverts" }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle("Jamais ouverts (${list.size})")
            .setItems(labels) { _, which -> choose(activity, list[which], localStores) }
            .setPositiveButton("Fermer", null)
            .show()
    }

    private fun choose(activity: Activity, candidate: Candidate, localStores: LocalStoreProvider) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(candidate.name)
            .setMessage(
                "${candidate.mails.size} mails, ${candidate.unread} jamais ouverts.\n\n" +
                    "« Se désabonner » ouvre le lien de désabonnement de son dernier mail : rien n'est fait sans toi. " +
<<<<<<< HEAD
                    "Tu peux aussi mettre ses mails à supprimer (restaurables ${DeferredTrash.KEEP_DAYS} jours).",
=======
                    "Tu peux aussi mettre ses mails dans « À supprimer » (restaurables, rien n'est effacé sans toi).",
>>>>>>> claude/project-thread-n1hyok
            )
            .setPositiveButton("Se désabonner") { _, _ -> openLink(activity, candidate, localStores) }
            .setNeutralButton("Supprimer ses mails") { _, _ ->
                DeferredTrash.init(activity)
                val keys = DeferredTrash.add(candidate.mails)
                ActionJournal.add(
                    activity,
                    ActionJournal.Kind.DELETE,
                    "${candidate.name} : ${candidate.mails.size} mails mis à supprimer",
                    refs = keys,
                )
<<<<<<< HEAD
                Toast.makeText(activity, "Supprimés dans ${DeferredTrash.KEEP_DAYS} jours.", Toast.LENGTH_SHORT).show()
=======
                Toast.makeText(activity, "Mis dans « À supprimer ».", Toast.LENGTH_SHORT).show()
>>>>>>> claude/project-thread-n1hyok
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun openLink(activity: Activity, candidate: Candidate, localStores: LocalStoreProvider) {
        val latest = candidate.mails.maxByOrNull { it.messageDate } ?: return
        val main = Handler(Looper.getMainLooper())
        Thread {
            // Lit l'en-tête List-Unsubscribe du dernier mail, hors du fil de l'écran.
            val uri: UnsubscribeUri? = runCatching {
                val reference = latest.messageReference
                val folder = localStores.getInstance(reference.accountId).getFolder(reference.folderId)
                folder.open()
                val message = folder.getMessage(reference.uid) ?: return@runCatching null
                folder.fetch(listOf(message), FetchProfile().apply { add(FetchProfile.Item.BODY) }, null)
                ListUnsubscribeHelper.getPreferredListUnsubscribeUri(message)
            }.getOrNull()
            main.post {
                val intent = when (uri) {
                    is MailtoUnsubscribeUri -> Intent(activity, MessageCompose::class.java).apply {
                        action = Intent.ACTION_VIEW
                        data = uri.uri
                        putExtra(MessageCompose.EXTRA_ACCOUNT, latest.messageReference.accountId.toString())
                    }
                    is HttpsUnsubscribeUri -> Intent(Intent.ACTION_VIEW, uri.uri)
                    else -> null
                }
                if (intent == null) {
                    Toast.makeText(
                        activity,
                        "Pas de lien de désabonnement dans ses mails. Tu peux créer un filtre ou les supprimer.",
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    runCatching { activity.startActivity(intent) }
                    ActionJournal.add(activity, ActionJournal.Kind.INFO, "Désabonnement demandé : ${candidate.name}")
                }
            }
        }.start()
    }
}
