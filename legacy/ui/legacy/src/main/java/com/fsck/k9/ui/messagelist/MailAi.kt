package com.fsck.k9.ui.messagelist

import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.util.concurrent.Executors
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub

/**
 * Sorting by an AI that runs on the phone (Gemma 4 E2B with LiteRT-LM). Nothing is sent on the Internet: the model
 * is downloaded once (about 2.5 GB, on Wi-Fi only), then the sender and the subject of each mail are read on the
 * phone. Each mail is sorted once and the answer is kept. The rules of the person still come first, and the
 * keywords are used for every mail the AI has not sorted yet.
 */
object MailAi {
    private const val PREFS = "mon_courrier_ai"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_ERROR = "last_error"
    private const val KEY_DOWNLOAD_ID = "download_id"
    private const val RESULT_PREFIX = "r:"
    private const val BATCH = 10
    private const val MAX_PER_PASS = 600
    private const val IDLE_CLOSE_MS = 60_000L
    private const val MAX_TOKENS = 8192
    private const val PREVIEW_CHARS = 300

    private const val MODEL_FILE = "gemma-4-E2B-it.litertlm"
    private const val MODEL_SIZE = 2_481_831_936L
    private const val MODEL_URL =
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/$MODEL_FILE"

    private var appContext: Context? = null
    private var engine: Engine? = null
    private var prefs: SharedPreferences? = null
    private val results = HashMap<String, MailSort>()
    private val pending = LinkedHashMap<String, MailForAi>()

    // Mails déjà proposés à l'IA pendant cette session, même sans réponse : on ne les redemande pas en boucle.
    private val tried = HashSet<String>()
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var running = false
    private var lastUse = 0L

    /** Grows each time the AI sorted new mails, so the cached sorting is computed again. */
    @Volatile
    var version: Int = 0
        private set

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            appContext = context.applicationContext
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            p.all.forEach { (key, value) ->
                if (key.startsWith(RESULT_PREFIX) && value is String) decode(value)?.let { results[key] = it }
            }
            prefs = p
        }
    }

    private fun modelFile(): File? = appContext?.getExternalFilesDir(null)?.let { File(it, MODEL_FILE) }

    // Le téléchargement écrit dans un fichier à part, renommé une fois complet : un modèle à moitié écrit
    // n'est jamais chargé.
    private fun partFile(): File? = appContext?.getExternalFilesDir(null)?.let { File(it, "$MODEL_FILE.part") }

    @Volatile
    private var modelReady: Boolean? = null

    /** True when the model is fully downloaded on the phone. The answer is kept: the file is checked once. */
    val isModelReady: Boolean
        get() = modelReady ?: (
            downloadProgress() == null && modelFile()?.let { it.exists() && it.length() == MODEL_SIZE } == true
            ).also {
            if (it) {
                modelReady = true
                bump() // La liste se remet à jour : pastille Assistant, et le tri par l'IA démarre.
            }
        }

    /** Progress of the download from 0 to 100, or null when no download is running. */
    fun downloadProgress(): Int? {
        val context = appContext ?: return null
        val id = prefs?.getLong(KEY_DOWNLOAD_ID, -1L) ?: -1L
        if (id < 0) return null
        val manager = context.getSystemService(DownloadManager::class.java) ?: return null
        manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            if (status == DownloadManager.STATUS_SUCCESSFUL || status == DownloadManager.STATUS_FAILED) {
                prefs?.edit()?.remove(KEY_DOWNLOAD_ID)?.apply()
                if (status == DownloadManager.STATUS_FAILED) setError("Le téléchargement du modèle a échoué.")
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    val part = partFile()
                    val target = modelFile()
                    if (part != null && target != null && part.length() == MODEL_SIZE && part.renameTo(target)) {
                        if (!isModelReady) setError("Le modèle téléchargé est incomplet.")
                    } else {
                        part?.delete()
                        setError("Le modèle téléchargé est incomplet : relance le téléchargement.")
                    }
                }
                return null
            }
            val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            return ((done * 100) / MODEL_SIZE).toInt().coerceIn(0, 99)
        }
        return null
    }

    /** Starts the download of the model, on Wi-Fi only, with the progress shown in the notifications. */
    fun startDownload() {
        val context = appContext ?: return
        if (isModelReady || downloadProgress() != null) return
        modelFile()?.delete()
        partFile()?.delete()
        val request = DownloadManager.Request(Uri.parse(MODEL_URL))
            .setTitle("Mon Courrier : IA de tri")
            .setDescription("Modèle Gemma, environ 2,5 Go")
            .setAllowedOverMetered(false)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, null, "$MODEL_FILE.part")
        val manager = context.getSystemService(DownloadManager::class.java) ?: return
        val id = manager.enqueue(request)
        prefs?.edit()?.putLong(KEY_DOWNLOAD_ID, id)?.putString(KEY_LAST_ERROR, "")?.apply()
    }

    /** Removes the model from the phone to free 2.5 GB. */
    fun deleteModel() {
        enabled = false
        executor.execute { closeEngine() }
        modelFile()?.delete()
        modelReady = false
    }

    var enabled: Boolean
        get() = prefs?.getBoolean(KEY_ENABLED, false) == true
        set(value) {
            prefs?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
            bump()
        }

    val isActive: Boolean get() = enabled && isModelReady

    val lastError: String get() = prefs?.getString(KEY_LAST_ERROR, "").orEmpty()

    val sortedCount: Int get() = synchronized(results) { results.size }

    val waitingCount: Int get() = synchronized(pending) { pending.size }

    /** Forgets every answer of the AI: the mails will be sent again. */
    fun clear() {
        synchronized(results) { results.clear() }
        synchronized(pending) { tried.clear() }
        prefs?.edit()?.apply {
            prefs?.all?.keys?.filter { it.startsWith(RESULT_PREFIX) }?.forEach { remove(it) }
        }?.apply()
        bump()
    }

    private fun key(sender: String, name: String, subject: String): String =
        RESULT_PREFIX + Integer.toHexString("$sender\u0000$name\u0000$subject".hashCode()) +
            Integer.toHexString("$subject\u0000$sender".hashCode())

    /** The sorting of the AI for this mail, or null if it has not sorted it (or is turned off). */
    fun lookup(sender: String, name: String, subject: String): MailSort? {
        if (!enabled) return null
        return synchronized(results) { results[key(sender, name, subject)] }
    }

    /** What the AI reads of a mail: the sender, the subject and the start of the text. */
    data class MailForAi(val sender: String, val name: String, val subject: String, val preview: String)

    /** True while the assistant screen is open: the sorting waits so the assistant answers quickly. */
    @Volatile
    var assistantActive: Boolean = false
        set(value) {
            field = value
            if (!value) synchronized(pending) {
                if (pending.isNotEmpty() && !running && isActive) {
                    running = true
                    executor.execute { work() }
                }
            }
        }

    /** Runs [task] on the thread of the AI, where the model may be used. */
    fun runOnAiThread(task: () -> Unit) {
        executor.execute(task)
    }

    /** The loaded model, for the assistant. Call it only from [runOnAiThread]. */
    fun engineForAssistant(): Engine? = loadEngine()

    /** Asks the AI to sort these mails in the background, newest first. */
    fun enqueue(mails: List<MailForAi>) {
        if (!isActive) return
        synchronized(pending) {
            for (mail in mails) {
                if (pending.size >= MAX_PER_PASS) break
                val k = key(mail.sender, mail.name, mail.subject)
                val known = synchronized(results) { results.containsKey(k) }
                if (!known && k !in tried && !pending.containsKey(k)) pending[k] = mail
            }
            if (pending.isEmpty() || running) return
            running = true
        }
        executor.execute { work() }
    }

    private fun work() {
        try {
            while (true) {
                val batch = synchronized(pending) {
                    if (pending.isEmpty() || !isActive || assistantActive) {
                        running = false
                        if (!assistantActive) scheduleClose()
                        return
                    }
                    pending.entries.take(BATCH).map { it.key to it.value }
                }
                val started = System.currentTimeMillis()
                val answers = ask(batch.map { it.second })
                // Journal sans données personnelles : seulement des nombres.
                android.util.Log.i(
                    "MonCourrierIA",
                    "lot de ${batch.size} mails : ${answers?.count { it != null } ?: -1} réponses en " +
                        "${(System.currentTimeMillis() - started) / 1000} s",
                )
                synchronized(pending) {
                    batch.forEach {
                        pending.remove(it.first)
                        tried.add(it.first)
                    }
                }
                if (answers == null) {
                    synchronized(pending) {
                        pending.clear()
                        running = false
                    }
                    return
                }
                val editor = prefs?.edit()
                synchronized(results) {
                    batch.forEachIndexed { index, (k, _) ->
                        val sort = answers.getOrNull(index) ?: return@forEachIndexed
                        results[k] = sort
                        editor?.putString(k, encode(sort))
                    }
                }
                editor?.putString(KEY_LAST_ERROR, "")?.apply()
                bump()
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            setError("L'IA s'est arrêtée : ${e.message}")
            closeEngine()
            synchronized(pending) {
                pending.clear()
                running = false
            }
        }
    }

    private fun bump() {
        version++
        main.post { MailCategoryHub.notifyRulesChanged() }
    }

    private fun setError(message: String) {
        prefs?.edit()?.putString(KEY_LAST_ERROR, message)?.apply()
    }

    private fun encode(sort: MailSort) = "${sort.category.name}|${sort.sub}"

    private fun decode(value: String): MailSort? {
        val category = MailCategory.entries.firstOrNull { it.name == value.substringBefore('|') } ?: return null
        return MailSort(category, value.substringAfter('|', MailSorter.OTHERS), MailSort.Source.AI)
    }

    /** Called when the assistant screen closes: the model is freed after a minute without use. */
    fun scheduleClose() {
        lastUse = System.currentTimeMillis()
        main.postDelayed({
            executor.execute {
                val idle = synchronized(pending) { !running } && !assistantActive &&
                    System.currentTimeMillis() - lastUse >= IDLE_CLOSE_MS
                if (idle) closeEngine()
            }
        }, IDLE_CLOSE_MS)
    }

    // Toujours appelé sur le fil de l'IA : le modèle occupe environ 1 Go de mémoire tant qu'il est chargé.
    private fun closeEngine() {
        runCatching { engine?.close() }
        engine = null
    }

    private fun loadEngine(): Engine? {
        engine?.let { return it }
        val file = modelFile()?.takeIf { isModelReady } ?: return null
        val created = Engine(
            EngineConfig(
                modelPath = file.path,
                backend = Backend.CPU(),
                maxNumTokens = MAX_TOKENS,
                cacheDir = appContext?.cacheDir?.path,
            ),
        )
        created.initialize()
        engine = created
        return created
    }

    private fun prompt(): String {
        val ownSubs = runCatching { MailRulesStore.parse(rulesText).mapNotNull { r -> r.sub?.let { r.category to it } } }
            .getOrDefault(emptyList())
        val lines = MailCategory.entries.joinToString("\n") { category ->
            val subs = (ownSubs.filter { it.first == category }.map { it.second } + MailSorter.builtInSubs(category))
                .distinct()
            "- ${category.name} (${category.label}) : ${subs.joinToString(", ")}"
        }
        return """
            Tu ranges les mails d'une boîte personnelle française. Pour chaque mail, tu reçois l'expéditeur, l'objet et
            le début du texte.
            Choisis une catégorie et un sous-filtre parmi cette liste :
            $lines
            PEOPLE est pour les vraies personnes qui écrivent (famille, amis, collègues, artisans), pas les envois
            automatiques. PROMO regroupe la publicité, les newsletters et les notifications automatiques.
            Garde de préférence un sous-filtre de la liste. N'en invente un nouveau (deux ou trois mots, par exemple le
            nom d'une enseigne) que si aucun ne convient vraiment. Utilise « Autres » en dernier recours.
            Réponds uniquement avec une ligne par mail, dans l'ordre, au format exact :
            numéro|CATÉGORIE|sous-filtre
            Exemple : 1|BANK|Factures
        """.trimIndent()
    }

    /** Set by the rules store so the AI knows the sub-filters created by the person. */
    @Volatile
    var rulesText: String = ""

    /** Returns one sorting per mail (null for a mail the AI skipped), or null when the model could not run. */
    private fun ask(mails: List<MailForAi>): List<MailSort?>? {
        val model = loadEngine() ?: run {
            setError("Le modèle n'est pas sur le téléphone.")
            return null
        }
        val list = mails.mapIndexed { index, mail ->
            val text = mail.preview.replace(Regex("\\s+"), " ").trim().take(PREVIEW_CHARS)
            "${index + 1}. De : ${mail.name.take(60)} <${mail.sender.take(80)}> | Objet : ${mail.subject.take(150)}" +
                " | Texte : $text"
        }.joinToString("\n")
        // Une conversation neuve par lot : le modèle ne garde rien d'un lot à l'autre.
        val reply = model.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(prompt()),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            ),
        ).use { conversation -> conversation.sendMessage(list).toString() }
        return parse(reply, mails.size)
    }

    private val answerLine = Regex("""^\s*(\d+)\s*[|.:)-]\s*([A-Za-z]+)\s*\|\s*(.*)$""")

    private fun parse(reply: String, count: Int): List<MailSort?> {
        val answers = arrayOfNulls<MailSort>(count)
        reply.lines().forEach { line ->
            val match = answerLine.find(line.replace("*", "").trim()) ?: return@forEach
            val n = match.groupValues[1].toIntOrNull()?.minus(1) ?: return@forEach
            if (n !in 0 until count) return@forEach
            val category = MailCategory.entries.firstOrNull { it.name.equals(match.groupValues[2], ignoreCase = true) }
                ?: return@forEach
            val sub = match.groupValues[3].replace("|", " ").replace("=", " ").replace("/", " ").trim()
                .trim('«', '»', '"', '.', ' ')
                .take(30).ifBlank { MailSorter.OTHERS }
                .replaceFirstChar { it.uppercase() }
            answers[n] = MailSort(category, sub, MailSort.Source.AI)
        }
        return answers.toList()
    }
}
