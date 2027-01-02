package com.fsck.k9.ui.messagelist

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Sorting while the phone charges with its screen off: the AI reads every mail kept on the phone that it has not
 * sorted yet, then the ones it sorted before a correction of the person that may change its answer.
 */
internal object NightSort {
    private const val PREFS = "mon_courrier_nuit"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_AT = "last_at"
    private const val KEY_READ = "last_read"
    private const val KEY_MOVED = "last_moved"
    private const val KEY_LEFT = "last_left"
    private const val WORK = "mon_courrier_tri_de_nuit"
    private const val SAME_NIGHT_MS = 3 * 3_600_000L
    private const val START_DELAY_MIN = 2L
    private const val PERIOD_MIN = 60L
    private const val READ_START_MS = 5_000L
    private const val READ_CHECK_MS = 1_000L

    // Le système arrête une tâche de fond au bout de 10 minutes : le tri avance par tranches.
    private const val SLICE_MS = 8 * 60_000L
    private const val FILES_MS = 3 * 60_000L

    data class Report(val at: Long, val read: Int, val moved: Int, val left: Int)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
        if (value) schedule(context) else WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    /** Asks Android to wake the sorting each hour the phone is charging. Does nothing when it is already asked. */
    fun schedule(context: Context) {
        if (!isEnabled(context)) return
        val request = PeriodicWorkRequestBuilder<NightSortWorker>(PERIOD_MIN, TimeUnit.MINUTES)
            .setInitialDelay(START_DELAY_MIN, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.SECONDS)
            .setConstraints(Constraints.Builder().setRequiresCharging(true).setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** What the last night did, or null. */
    fun report(context: Context): Report? {
        val p = prefs(context)
        val at = p.getLong(KEY_AT, 0L)
        if (at == 0L) return null
        return Report(at, p.getInt(KEY_READ, 0), p.getInt(KEY_MOVED, 0), p.getInt(KEY_LEFT, 0))
    }

    /** Sorts for a few minutes. Returns true when there is more to do right after. Blocking. */
    fun run(context: Context, stopped: () -> Boolean): Boolean {
        val rules = MailRulesStore(context).rules() // Prépare aussi l'IA et les corrections.
        val until = System.currentTimeMillis() + SLICE_MS
        // Les pièces jointes se lisent sans l'IA : même si elle n'est pas installée.
        val hasFilesLeft = isEnabled(context) && runCatching {
            FileMemory.read(context, System.currentTimeMillis() + FILES_MS, { stopped() || !MailAi.mayKeepSorting() }, isCharging = true)
        }.onFailure { Log.w("MonCourrierIA", "pièces jointes : ${it.javaClass.simpleName}") }.getOrDefault(false)
        if (!isEnabled(context) || !MailAi.isActive || !MailAi.mayKeepSorting()) {
            val reason = MailAi.pauseReason()
            if (MailAi.isActive && reason != null) {
                AiRegister.add(AiRegister.Kind.PAUSED, "Tri pendant la charge reporté : $reason", quietMs = SAME_NIGHT_MS)
            }
            Log.i("MonCourrierIA", "tri de nuit reporté : IA active ${MailAi.isActive}, téléphone libre ${MailAi.mayKeepSorting()}")
            return hasFilesLeft && MailAi.mayKeepSorting()
        }
        val mails = LocalMails.load().filter { mail ->
            MailSorter.sort(mail, rules).source != MailSort.Source.RULE &&
                MailLessons.book.exact(mail.displayAddress?.address.orEmpty(), mail.subject.orEmpty()) == null
        }
        val before = mails.map { MailSorter.sort(it, rules) }
        val pass = MailAi.sortWhileCharging(mails.map { it.forAi() }, until, stopped)
        val moved = mails.indices.count { i ->
            val after = MailSorter.sort(mails[i], rules)
            after.category != before[i].category || after.sub != before[i].sub
        }
        Log.i("MonCourrierIA", "tri de nuit : ${pass.read} mails lus, $moved changés, ${pass.left} restants")
        if (pass.read > 0) save(context, pass.read, moved, pass.left)
        note(mails.size, pass, moved)
        PersonalNotes.write(context, until, stopped)
        readMails(until, stopped)
        val hasCardsLeft = pass.left == 0 && !pass.failed && MailCards.write(context, until, stopped)
        if (!hasCardsLeft) fillFolders(context, until, stopped)
        return (pass.left > 0 || MailInsight.left > 0 || hasCardsLeft || hasFilesLeft) && !pass.failed && MailAi.mayKeepSorting()
    }

    /** Once the mails are sorted, the AI reads them to say what each asks for (see [MailInsight]). Blocking. */
    private fun readMails(until: Long, stopped: () -> Boolean) {
        MailTodo.refreshNow()
        Thread.sleep(READ_START_MS)
        MailInsight.next()
        while (MailInsight.left > 0 && !stopped() && System.currentTimeMillis() < until && MailAi.mayKeepSorting()) {
            Thread.sleep(READ_CHECK_MS)
        }
        MailInsight.forgetOld()
    }

    /** Then it puts the mails in « Les dossiers de ta vie ». Blocking. */
    private fun fillFolders(context: Context, until: Long, stopped: () -> Boolean) {
        LifeFolders.refresh(context)
        Thread.sleep(READ_START_MS)
        while (LifeFolders.left > 0 && !stopped() && System.currentTimeMillis() < until && MailAi.mayKeepSorting()) {
            Thread.sleep(READ_CHECK_MS)
        }
    }

    /** Writes the pass in the register, also when there was nothing to read: the person sees that the AI looked. */
    private fun note(known: Int, pass: MailAi.Pass, moved: Int) {
        if (pass.read == 0 && pass.left == 0) {
            AiRegister.add(
                AiRegister.Kind.INFO,
                "Passage pendant la charge : rien de nouveau à lire",
                listOf("$known mails gardés sur le téléphone, déjà vus par l'IA"),
                quietMs = SAME_NIGHT_MS,
            )
            return
        }
        AiRegister.add(
            AiRegister.Kind.INFO,
            "Passage pendant la charge : ${pass.read} mails lus",
            listOf("$moved changés de place", "${pass.left} à lire la prochaine fois"),
        )
    }

    /** The slices of one night are added up. */
    private fun save(context: Context, read: Int, moved: Int, left: Int) {
        val now = System.currentTimeMillis()
        val last = report(context)?.takeIf { now - it.at < SAME_NIGHT_MS }
        prefs(context).edit()
            .putLong(KEY_AT, now)
            .putInt(KEY_READ, read + (last?.read ?: 0))
            .putInt(KEY_MOVED, moved + (last?.moved ?: 0))
            .putInt(KEY_LEFT, left)
            .apply()
    }
}

/** What the AI reads of this mail. */
internal fun MessageListItem.forAi() = MailAi.MailForAi(
    sender = displayAddress?.address.orEmpty(),
    name = displayName.toString(),
    subject = subject.orEmpty(),
    preview = previewText,
)

/** Created by Koin (see K9WorkerFactory). */
class NightSortWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result =
        if (NightSort.run(applicationContext) { isStopped }) Result.retry() else Result.success()
}
