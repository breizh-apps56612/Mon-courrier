package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import org.json.JSONObject

/**
 * « Les dossiers de ta vie »: gathers by itself the mails of one part of life (car, health, school, home…), sent mails
 * included. The words choose first (see [FolderRules]), then the AI looks at each mail and has the last word, then it
 * tells where the folder stands. No mail is moved: a folder is only a view, and the person can take a mail out.
 */
internal object LifeFolders {
    data class Folder(val theme: LifeTheme, val mails: List<MessageListItem>, val story: String, val removed: Int)

    private const val TAG = "MonCourrierDossiers"
    private const val PREFS = "mon_courrier_dossiers"
    private const val READ = "ia_"
    private const val OUT = "sorti_"
    private const val STORY = "recit_"
    private const val NONE = "RIEN"
    private const val BATCH = 5
    private const val AI_DAYS = 400
    private const val QUIET_MS = 10 * 60_000L
    private const val MIN_STORY = 2
    private const val MAX_SCORED_TEXT = 8_000

    private val main = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "dossiers").apply { priority = Thread.MIN_PRIORITY } }
    private var appContext: Context? = null
    private var prefs: SharedPreferences? = null

    private class Known(val key: String, val mail: MessageListItem, val rule: LifeTheme?)

    // Utilisés seulement sur le fil [executor].
    private val scored = HashMap<String, LifeTheme?>()
    private var scannedAt = 0L

    @Volatile
    private var all: List<Known> = emptyList()

    /** The folders that hold something, the fullest first; null before the first look. For the screens. */
    var folders: List<Folder>? by mutableStateOf(null)
        private set

    private var themes: Map<String, LifeTheme> by mutableStateOf(emptyMap())

    /** The folder of this mail, or null. Can be called while drawing. */
    fun themeOf(reference: String): LifeTheme? = themes[reference]

    /** Number of mails the AI has yet to put in a folder. */
    val left: Int get() = if (MailAi.isActive) all.count { mayAsk(it) } else 0

    /** Looks at the mails again, at most every few minutes unless [now] is true. Returns at once. */
    fun refresh(context: Context, now: Boolean = false) {
        appContext = context.applicationContext
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        executor.execute {
            if (!now && System.currentTimeMillis() - scannedAt < QUIET_MS) return@execute
            runCatching { scan() }.onFailure { Log.w(TAG, "dossiers : ${it.javaClass.simpleName}") }
        }
    }

    private fun scan() {
        val context = appContext ?: return
        val rules = MailRulesStore(context).rules()
        val mails = LocalMails.loadEverywhere().filter { mail ->
            val category = MailSorter.sort(mail, rules).category
            category != MailCategory.PROMO && category != MailCategory.SOCIAL && !ScamStore.isSuspicious(mail)
        }.map { MailCards.keyOf(it) to it }
        val unknown = mails.filter { it.first !in scored }.associateBy { it.second.messageReference.toIdentityString() }
        fun score(key: String, mail: MessageListItem, text: String) {
            scored[key] = FolderRules.themeOf("${mail.displayName} ${mail.displayAddress?.address.orEmpty()}", mail.subject.orEmpty(), text)
        }
        if (unknown.isNotEmpty()) {
            LocalMails.scanEverywhereWithKey { reference, text ->
                unknown[reference]?.let { (key, mail) -> score(key, mail, text.cut(MAX_SCORED_TEXT)) }
                false
            }
            // Le texte n'est pas encore téléchargé : l'objet et l'aperçu suffisent pour l'instant.
            unknown.values.filter { it.first !in scored }.forEach { (key, mail) -> score(key, mail, mail.previewText) }
        }
        val present = mails.mapTo(HashSet()) { it.first }
        scored.keys.retainAll(present)
        all = mails.map { (key, mail) -> Known(key, mail, scored[key]) }
        scannedAt = System.currentTimeMillis()
        forgetGone(present)
        publish()
        questions.go()
    }

    private fun forgetGone(present: Set<String>) {
        val p = prefs ?: return
        if (present.isEmpty()) return
        val gone = p.all.keys.filter { key ->
            (key.startsWith(READ) && key.removePrefix(READ) !in present) || (key.startsWith(OUT) && key.removePrefix(OUT).substringAfter('_') !in present)
        }
        if (gone.isNotEmpty()) p.edit().apply { gone.forEach { remove(it) } }.apply()
    }

    private fun themeOf(known: Known): LifeTheme? {
        val answer = prefs?.getString(READ + known.key, null) ?: return known.rule
        return LifeTheme.entries.firstOrNull { it.code == answer }
    }

    private fun outKey(theme: LifeTheme, key: String) = "$OUT${theme.name}_$key"

    @Synchronized
    private fun publish() {
        val p = prefs ?: return
        val removed = p.all.keys.filter { it.startsWith(OUT) }
        val found = all.mapNotNull { known -> themeOf(known)?.let { it to known } }
            .filter { (theme, known) -> !p.contains(outKey(theme, known.key)) }
            .groupBy({ it.first }, { it.second.mail })
        val list = LifeTheme.entries.mapNotNull { theme ->
            val out = removed.count { it.startsWith("$OUT${theme.name}_") }
            val mails = found[theme].orEmpty()
            if (mails.isEmpty() && out == 0) null else Folder(theme, mails, storyOf(theme)?.first.orEmpty(), out)
        }.sortedByDescending { it.mails.size }
        val byReference = found.flatMap { (theme, mails) -> mails.map { it.messageReference.toIdentityString() to theme } }.toMap()
        Log.i(TAG, "${all.size} mails, ${byReference.size} dans ${list.size} dossiers")
        main.post {
            folders = list
            themes = byReference
        }
    }

    /** The person takes a mail out of a folder: it does not come back. */
    fun takeOut(theme: LifeTheme, mail: MessageListItem) {
        prefs?.edit()?.putBoolean(outKey(theme, MailCards.keyOf(mail)), true)?.apply()
        executor.execute { publish() }
    }

    fun putBack(theme: LifeTheme) {
        val p = prefs ?: return
        p.edit().apply { p.all.keys.filter { it.startsWith("$OUT${theme.name}_") }.forEach { remove(it) } }.apply()
        executor.execute { publish() }
    }

    // --- L'IA

    private fun isAsked(known: Known) = prefs?.contains(READ + known.key) == true

    private fun mayAsk(known: Known) = !isAsked(known) &&
        (known.rule != null || System.currentTimeMillis() - known.mail.messageDate < AI_DAYS * TodoRules.DAY_MS)

    private fun gistOf(mail: MessageListItem): String = MailInsight.sentence(mail.messageReference.toIdentityString())
        ?: appContext?.let { MailCards.get(it, mail)?.sentence }.orEmpty()

    // D'abord les mails que les mots ont rangés, puis le récit des dossiers, puis tous les autres mails.
    private val questions = QuietQuestions {
        val sure = all.filter { it.rule != null && !isAsked(it) }.take(BATCH)
        val others = if (sure.isEmpty()) all.filter { mayAsk(it) }.take(BATCH) else emptyList()
        when {
            sure.isNotEmpty() -> sort(sure)
            else -> tell(isDone = others.isEmpty()) ?: others.takeIf { it.isNotEmpty() }?.let(::sort)
        }
    }

    private fun sort(batch: List<Known>): QuietQuestions.Question {
        val text = FolderRules.question(
            batch.map { FolderRules.describe(it.mail.displayName.toString(), it.mail.subject.orEmpty(), gistOf(it.mail), it.mail.previewText) },
        )
        return QuietQuestions.Question(FolderRules.PROMPT, text) { reply, tookMs ->
            val answers = FolderRules.parse(reply, batch.size)
            val lines = mutableListOf<String>()
            prefs?.edit()?.apply {
                batch.forEachIndexed { index, known ->
                    // Un mail oublié par l'IA garde le dossier choisi par les mots.
                    val theme = if (index in answers) answers[index] else known.rule
                    putString(READ + known.key, theme?.code ?: NONE)
                    if (theme != null) lines += "${known.mail.displayName.toString().cut(40)} : ${known.mail.subject.orEmpty().cut(80)}\n→ ${theme.label}"
                }
            }?.apply()
            AiRegister.add(
                AiRegister.Kind.READ,
                "Dossiers de ta vie : ${batch.size} mails regardés, ${lines.size} rangés",
                lines.ifEmpty { listOf("Aucun ne va dans un dossier.") },
                tookMs = tookMs,
            )
            publish()
        }
    }

    /** The story of a folder and the signature of the mails it was written from. */
    private fun storyOf(theme: LifeTheme): Pair<String, Int>? = runCatching {
        val json = JSONObject(prefs?.getString(STORY + theme.name, null) ?: return null)
        json.getString("t") to json.getInt("s")
    }.getOrNull()

    /** Asks for the story of the first folder that has none, or, once all is sorted, of one that changed. */
    private fun tell(isDone: Boolean): QuietQuestions.Question? {
        val p = prefs ?: return null
        val day = SimpleDateFormat("d MMMM yyyy", Locale.FRENCH)
        for (theme in LifeTheme.entries) {
            val mails = all.filter { themeOf(it) == theme && !p.contains(outKey(theme, it.key)) }
            if (mails.size < MIN_STORY) continue
            val signature = mails.map { it.key }.hashCode()
            val old = storyOf(theme)
            if (old != null && (old.second == signature || !isDone)) continue
            val facts = FolderRules.facts(
                theme,
                mails.map { known ->
                    Triple(
                        day.format(Date(known.mail.messageDate)),
                        known.mail.displayName.toString().cut(40),
                        "${known.mail.subject.orEmpty()}. ${gistOf(known.mail).ifBlank { known.mail.previewText }}",
                    )
                },
            )
            return QuietQuestions.Question(FolderRules.STORY, "Aujourd'hui : ${day.format(Date())}\n$facts") { reply, tookMs ->
                // Un chiffre absent des mails : le récit est refusé, le dossier reste sans phrase.
                val text = MorningBrief.clean(reply, facts)?.replace("**", "").orEmpty()
                p.edit().putString(STORY + theme.name, JSONObject().put("t", text).put("s", signature).toString()).apply()
                AiRegister.add(
                    if (text.isEmpty()) AiRegister.Kind.INFO else AiRegister.Kind.PROPOSED,
                    if (text.isEmpty()) "Récit du dossier ${theme.label} écarté" else "Dossier ${theme.label} raconté",
                    listOf(text.ifEmpty { "Il était mal formé ou contenait un chiffre absent de tes mails." }),
                    tookMs = tookMs,
                )
                publish()
            }
        }
        return null
    }
}
