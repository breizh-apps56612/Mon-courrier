package com.fsck.k9.ui.messagelist

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.ai.edge.litertlm.Backend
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

    private const val KEY_WANT_DOWNLOAD = "want_download"
    private const val KEY_GPU_TRYING = "gpu_trying"
    private const val KEY_GPU_BROKEN = "gpu_broken"
    private const val KEY_GPU_BROKEN_INSTALL = "gpu_broken_install"
    private const val KEY_GPU_CUT = "gpu_cut"
    private const val MAX_GPU_CUTS = 2

    private const val KEY_STRONG = "strong_model"
    private const val KEY_STRONG_DOWNLOAD = "strong_download"
    private const val KEY_STRONG_TRYING = "strong_trying"
    private const val KEY_STRONG_AT = "strong_trying_at"
    private const val KEY_STRONG_CUT = "strong_cut"

    private var appContext: Context? = null
    private var engine: Engine? = null
    private var prefs: SharedPreferences? = null
    private val results = HashMap<String, MailSort>()

    // Pour chaque réponse, le numéro de la dernière correction que l'IA connaissait (0 : aucune). Avec [results].
    private val readAt = HashMap<String, Int>()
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
                if (key.startsWith(RESULT_PREFIX) && value is String) {
                    decode(value)?.let { results[key] = it }
                    value.split('|').getOrNull(3)?.toIntOrNull()?.let { readAt[key] = it }
                }
            }
            prefs = p
            AiRegister.init(context)
            AiMeasure.init(context)
            watchScreen(context.applicationContext)
        }
    }

    private const val QUIET_MS = 5_000L
    private const val RETRY_MS = 5_000L
    private const val WAKE_LOCK_MS = 180_000L

    @Volatile
    private var lastTouch = 0L

    // Les écrans « IA en direct » ouverts. Un ensemble : un écran qui se ferme n'efface pas celui qui vient de s'ouvrir.
    private val watchers = HashSet<Any>()

    /** True while the "AI live" screen is open: the person wants to see the AI work. */
    private val watched: Boolean get() = synchronized(watchers) { watchers.isNotEmpty() }

    /** The "AI live" screen opens: the sorting starts again at once. */
    fun watch(screen: Any) {
        synchronized(watchers) { watchers.add(screen) }
        startSorting()
    }

    fun unwatch(screen: Any) {
        synchronized(watchers) { watchers.remove(screen) }
        onUserActive()
    }

    // The batch being sorted was stopped to leave the phone to the person: its mails stay to be sorted.
    @Volatile
    private var yielded = false

    // What the model wrote so far for the batch being sorted: its finished lines are kept when the batch is stopped.
    @Volatile
    private var written = ""

    // Number of the latest correction when the batch started. Used only on the thread of the AI.
    private var batchLessons = 0

    // Answers of a stopped batch the list does not show yet: showing them at once would slow the scrolling down.
    // Used only on the thread of the AI.
    private var unshown = false

    /**
     * The model takes the graphics chip, the one that draws the screen: sorting while the person scrolls the list or
     * the home screen makes everything stutter. So the AI sorts when the screen is off, when the "AI live" screen is
     * open, or when the app is shown and nobody has touched it for a few seconds.
     */
    private fun maySort(): Boolean {
        val context = appContext ?: return true
        if (watched) return true
        if (context.getSystemService(PowerManager::class.java)?.isInteractive == false) return true
        val process = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(process)
        val shown = process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        return shown && SystemClock.elapsedRealtime() - lastTouch >= QUIET_MS
    }

    /** Called at each touch in the mail screens, and when they open. */
    fun onUserActive() {
        lastTouch = SystemClock.elapsedRealtime()
        yieldIfNeeded()
    }

    /** Stops the batch being sorted when the person needs the phone. It is sorted again later. */
    fun yieldIfNeeded() {
        if (sortConversation == null || yielded || maySort()) return
        yielded = true
        stopConversation()
    }

    private val retry = Runnable { startSorting() }

    private fun startSorting() {
        synchronized(pending) {
            if (pending.isEmpty() || running || !isActive || assistantActive) return
            running = true
        }
        executor.execute { work() }
    }

    private fun retryLater() {
        main.removeCallbacks(retry)
        main.postDelayed(retry, RETRY_MS)
    }

    private fun watchScreen(context: Context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == Intent.ACTION_SCREEN_OFF) startSorting() else yieldIfNeeded()
            }
        }
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        runCatching {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    /** Keeps the processor awake for one batch, so that sorting goes on when the screen is off. */
    private fun <T> keepingAwake(task: () -> T): T {
        val lock = appContext?.getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "moncourrier:tri")
        runCatching { lock?.acquire(WAKE_LOCK_MS) }
        try {
            return task()
        } finally {
            runCatching { if (lock?.isHeld == true) lock.release() }
        }
    }

    private fun modelFile(model: AiModel): File? = appContext?.getExternalFilesDir(null)?.let { File(it, model.file) }

    /** The model being downloaded, or to download. */
    internal val downloadModel: AiModel
        get() = if (prefs?.getBoolean(KEY_STRONG_DOWNLOAD, false) == true) AiModel.STRONG else AiModel.LIGHT

    /** The model that works. The strong one only when the person chose it and it is complete. */
    private val activeModel: AiModel
        get() = when {
            prefs?.getBoolean(KEY_STRONG, false) == true && isReady(AiModel.STRONG) -> AiModel.STRONG
            else -> AiModel.LIGHT
        }

    internal val isStrongUsed: Boolean get() = activeModel == AiModel.STRONG

    internal val isStrongDownloading: Boolean get() = ModelDownload.running && downloadModel == AiModel.STRONG

    // Le téléchargement écrit dans un fichier à part, renommé une fois complet : un modèle à moitié écrit
    // n'est jamais chargé.
    private fun partFile(model: AiModel): File? =
        appContext?.getExternalFilesDir(null)?.let { File(it, "${model.file}.part") }

    // Les modèles trouvés complets : le fichier n'est regardé qu'une fois.
    private val complete = java.util.concurrent.ConcurrentHashMap<AiModel, Boolean>()

    /** True when this model is fully downloaded on the phone. */
    internal fun isReady(model: AiModel): Boolean = complete[model] == true ||
        (modelFile(model)?.let { it.exists() && it.length() == model.size } == true).also { if (it) complete[model] = true }

    /** True when the AI can work: the usual model is on the phone. */
    val isModelReady: Boolean get() = isReady(AiModel.LIGHT)

    /** Changes the model that works. The one in memory is closed, unless a screen is waiting for its answer. */
    internal fun useStrong(strong: Boolean) {
        prefs?.edit()?.putBoolean(KEY_STRONG, strong)?.putString(KEY_LAST_ERROR, "")?.apply()
        AiRegister.add(AiRegister.Kind.INFO, if (strong) "IA plus forte choisie" else "Retour à l'IA habituelle")
        executor.execute { if (!assistantActive) closeEngine() }
        bump()
    }

    /** Stops the download of the strong model, or removes it from the phone. */
    internal fun deleteStrong() {
        if (isStrongDownloading) ModelDownload.stopRequested = true
        prefs?.edit()?.putBoolean(KEY_STRONG, false)?.putBoolean(KEY_STRONG_DOWNLOAD, false)
            ?.putBoolean(KEY_WANT_DOWNLOAD, false)?.apply()
        complete.remove(AiModel.STRONG)
        executor.execute {
            closeEngine()
            modelFile(AiModel.STRONG)?.delete()
            partFile(AiModel.STRONG)?.delete()
        }
        bump()
    }

    /** Progress of the download from 0 to 99, or null when no download is running. */
    fun downloadProgress(): Int? = if (ModelDownload.running) ModelDownload.percent() else null

    /** True while the download waits for a Wi-Fi network. */
    val isWaitingWifi: Boolean get() = ModelDownload.running && ModelDownload.waitingWifi

    /** Part of the model already on the phone when the download is paused, from 0 to 99, or null. */
    fun pausedProgress(): Int? {
        if (ModelDownload.running || isModelReady) return null
        if (prefs?.getBoolean(KEY_WANT_DOWNLOAD, false) != true) return null
        ModelDownload.refreshBytes(AiModel.LIGHT, partFile(AiModel.LIGHT))
        return ModelDownload.percent()
    }

    /** Starts or resumes the download of the model, on Wi-Fi only, with the progress shown in the notifications. */
    fun startDownload() = startDownload(AiModel.LIGHT)

    internal fun startDownload(model: AiModel) {
        val context = appContext ?: return
        if (isReady(model) || ModelDownload.running) return
        ModelDownload.refreshBytes(model, partFile(model))
        prefs?.edit()?.putBoolean(KEY_WANT_DOWNLOAD, true)?.putBoolean(KEY_STRONG_DOWNLOAD, model == AiModel.STRONG)
            ?.putString(KEY_LAST_ERROR, "")?.commit()
        ModelDownloadService.start(context)
        bump()
    }

    /** Called when the app opens: a download that was cut (app closed, phone restarted) goes on where it stopped. */
    fun resumeDownloadIfWanted() {
        val model = downloadModel
        if (prefs?.getBoolean(KEY_WANT_DOWNLOAD, false) == true && !isReady(model) && !ModelDownload.running) {
            startDownload(model)
        }
    }

    internal fun downloadDone(model: AiModel) {
        prefs?.edit()?.putBoolean(KEY_WANT_DOWNLOAD, false)?.putBoolean(KEY_STRONG_DOWNLOAD, false)
            ?.putString(KEY_LAST_ERROR, "")?.apply()
        complete[model] = true
        if (model == AiModel.STRONG) useStrong(true)
        Log.i("MonCourrierIA", "modèle téléchargé")
        bump() // La liste se remet à jour : pastille Assistant, et le tri par l'IA démarre.
    }

    /** The download stopped but will go on where it stopped at the next opening of the app. */
    internal fun downloadPaused(message: String) {
        setError(message)
        bump()
    }

    internal fun downloadFailed(message: String) {
        setError(message)
        bump()
    }

    /**
     * The versions before build-27 used the download manager of Android, which writes the whole size in advance:
     * its file cannot be resumed byte by byte, so it is stopped and removed.
     */
    internal fun forgetSystemDownload(context: Context, part: File) {
        val id = prefs?.getLong(KEY_DOWNLOAD_ID, -1L) ?: -1L
        if (id < 0) return
        runCatching { context.getSystemService(DownloadManager::class.java)?.remove(id) }
        part.delete()
        prefs?.edit()?.remove(KEY_DOWNLOAD_ID)?.apply()
    }

    /** Removes every model from the phone to free the space. */
    fun deleteModel() {
        enabled = false
        ModelDownload.stopRequested = true
        prefs?.edit()?.putBoolean(KEY_WANT_DOWNLOAD, false)?.putBoolean(KEY_STRONG_DOWNLOAD, false)
            ?.putBoolean(KEY_STRONG, false)?.apply()
        executor.execute { closeEngine() }
        AiModel.entries.forEach {
            modelFile(it)?.delete()
            partFile(it)?.delete()
        }
        complete.clear()
    }

    var enabled: Boolean
        get() = prefs?.getBoolean(KEY_ENABLED, false) == true
        set(value) {
            if (value != enabled) AiRegister.add(AiRegister.Kind.INFO, if (value) "IA activée" else "IA désactivée")
            prefs?.edit()?.putBoolean(KEY_ENABLED, value)?.apply()
            bump()
        }

    val isActive: Boolean get() = enabled && isModelReady

    val lastError: String get() = prefs?.getString(KEY_LAST_ERROR, "").orEmpty()

    val sortedCount: Int get() = synchronized(results) { results.size }

    /** How many mails the AI put in each category and sub-filter, for the "AI live" screen. */
    fun sortedBySub(): Map<MailCategory, Map<String, Int>> = synchronized(results) {
        results.values.groupBy { it.category }.mapValues { (_, sorts) -> sorts.groupingBy { it.sub }.eachCount() }
    }

    val waitingCount: Int get() = synchronized(pending) { pending.size }

    /** Forgets every answer of the AI: the mails will be sent again. */
    fun clear() {
        synchronized(results) {
            results.clear()
            readAt.clear()
        }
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

    // Ceux qui ont besoin de l'IA tout de suite : l'assistant à l'écran, un résumé, une réponse en cours d'écriture.
    private val askers = HashSet<Any>()

    /** True while someone waits for an answer of the AI: the sorting waits so the answer comes quickly. */
    val assistantActive: Boolean get() = synchronized(askers) { askers.isNotEmpty() }

    /** [asker] needs the AI now: the batch being sorted is stopped at once. Always followed by [giveBack]. */
    fun takeOver(asker: Any) {
        synchronized(askers) { askers.add(asker) }
        if (asker !== AiMeasure) AiMeasure.stop() // Une vraie demande passe avant une mesure.
        stopConversation()
    }

    /** [asker] no longer needs the AI: the sorting goes on when nobody else does. */
    fun giveBack(asker: Any) {
        synchronized(askers) { askers.remove(asker) }
        startSorting()
    }

    @Volatile
    private var sortConversation: com.google.ai.edge.litertlm.Conversation? = null

    // La bibliothèque du modèle plante toute l'appli si une conversation est arrêtée par un fil pendant qu'un autre la
    // ferme : l'arrêt et l'abandon de la conversation passent par ce verrou, toujours avant la fermeture.
    private val conversationLock = Any()

    private fun stopConversation() = synchronized(conversationLock) {
        runCatching { sortConversation?.cancelProcess() }
        Unit
    }

    // La conversation d'essai de [AiMeasure], sous le même verrou.
    private var measureConversation: com.google.ai.edge.litertlm.Conversation? = null

    /** Stops the answer of the test of [AiMeasure]. */
    internal fun stopMeasure() = synchronized(conversationLock) {
        runCatching { measureConversation?.cancelProcess() }
        Unit
    }

    /** Frees the model, so that its loading can be timed. Call it only from [runOnAiThread]. */
    internal fun unloadForMeasure() = closeEngine()

    /** Asks one question for the test of [AiMeasure]. Call it only from [runOnAiThread]. */
    internal fun askForMeasure(instructions: String, question: String, onText: (String) -> Unit): String {
        val model = loadEngine() ?: error("le modèle n'est pas sur le téléphone")
        return model.createConversation(
            ConversationConfig(
                systemInstruction = contentsForModel(instructions),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            ),
        ).use { conversation ->
            synchronized(conversationLock) { measureConversation = conversation }
            try {
                conversation.sendStreaming(question, onText)
            } finally {
                synchronized(conversationLock) { measureConversation = null }
            }
        }
    }

    private fun forgetConversation() = synchronized(conversationLock) { sortConversation = null }

    // La conversation de l'assistant. Le modèle n'en tient qu'une : un second écran d'assistant ferme celle du premier.
    // Utilisée seulement sur le fil de l'IA.
    private var assistantConversation: com.google.ai.edge.litertlm.Conversation? = null

    private fun closeAssistantConversation() {
        assistantConversation?.let { old -> if (old.isAlive) runCatching { old.close() } }
        assistantConversation = null
    }

    /**
     * Opens the conversation of the assistant, after closing the one of another screen. Call it from [runOnAiThread].
     * If the app stopped during an earlier opening: first without the mails (the config receives true), then on the
     * processor, then not at all, so that the screen always opens.
     */
    internal fun openAssistantConversation(config: (Boolean) -> ConversationConfig): com.google.ai.edge.litertlm.Conversation {
        closeAssistantConversation()
        val p = prefs
        // Le compte des arrêts pendant l'ouverture repart de zéro à chaque nouvelle version de l'appli.
        val install = installTime()
        val crashes = if (p?.getLong(KEY_OPENING_INSTALL, 0L) == install) p.getInt(KEY_OPENING_CRASHES, 0) else 0
        check(crashes < 3) { "L'IA a arrêté l'appli plusieurs fois, l'Assistant l'a mise de côté. Regarde le Registre" }
        // Noté avant, effacé après : si le moteur arrête l'appli ici, la prochaine ouverture sera plus prudente.
        p?.edit()?.putLong(KEY_OPENING_INSTALL, install)?.putInt(KEY_OPENING_CRASHES, crashes + 1)?.commit()
        try {
            // Un arrêt pendant l'essai du modèle fort est jugé par loadStrong, qui en connaît la raison.
            if (crashes >= 1 && isStrongUsed && p?.getBoolean(KEY_STRONG_TRYING, false) != true) {
                // D'abord revenir au modèle habituel, avant de mettre en cause la puce graphique.
                closeEngine()
                p?.edit()?.putBoolean(KEY_STRONG, false)?.commit()
                setError("L'IA plus forte est mise de côté : elle a arrêté l'appli à l'ouverture de l'Assistant.")
            }
            if (crashes >= 2 && backendName != "CPU") {
                closeEngine()
                setGpuAside("l'appli s'est arrêtée plusieurs fois à l'ouverture de l'Assistant")
            }
            val model = loadEngine() ?: error("Le modèle n'est pas sur le téléphone")
            return model.createConversation(config(crashes >= 1)).also { assistantConversation = it }
        } finally {
            p?.edit()?.putInt(KEY_OPENING_CRASHES, crashes)?.commit()
        }
    }

    private const val KEY_OPENING_CRASHES = "assistant_ouverture_arrets"
    private const val KEY_OPENING_INSTALL = "assistant_ouverture_version"

    /** Runs [task] on the thread of the AI, where the model may be used. */
    fun runOnAiThread(task: () -> Unit) {
        executor.execute(task)
    }

    /**
     * Asks the model one question in the background, under the same rules as the sorting: never while the person uses
     * the phone or waits for the assistant. Returns null when it had to stop: ask again later. Call it only from
     * [runOnAiThread].
     */
    internal fun askInBackground(instructions: String, question: String): String? {
        if (!isActive || assistantActive || !maySort()) return null
        yielded = false
        try {
            val reply = keepingAwake {
                loadEngine()?.createConversation(
                    ConversationConfig(
                        systemInstruction = contentsForModel(instructions),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    ),
                )?.use { conversation ->
                    sortConversation = conversation
                    try {
                        // The person may have come back while the model was loading.
                        if (assistantActive || !maySort()) null else conversation.sendStreaming(question) { }
                    } finally {
                        forgetConversation()
                    }
                }
            }
            return reply.takeUnless { yielded || assistantActive }
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            if (yielded || assistantActive) return null
            throw e
        } finally {
            AiLive.idle(paused = waitingCount > 0)
            scheduleClose()
        }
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
                // Un mail rangé avant les sous-sous-filtres repasse une fois pour recevoir son troisième niveau.
                // S'il n'a rien trouvé à y mettre, il n'est pas relu à chaque ouverture de l'appli.
                val known = synchronized(results) { results[k]?.let { it.detail.isNotBlank() || k in readAt } == true }
                if (!known && k !in tried && !pending.containsKey(k)) pending[k] = mail
            }
            if (pending.isEmpty() || running) return
            running = true
        }
        executor.execute { work() }
    }

    /** What [sortWhileCharging] did: the mails it read, the ones left, and whether the AI had to stop on an error. */
    data class Pass(val read: Int, val left: Int, val failed: Boolean)

    // Grows each time the AI stops on an error.
    @Volatile
    private var failures = 0

    // Mails déjà relus par le tri de nuit pour une correction, même sans réponse : ils ne reviennent pas en boucle.
    private val reread = HashSet<String>()

    /** Why the AI does not work in the background right now, in words for the person, or null when it may. */
    fun pauseReason(): String? = when {
        !isModelReady -> "l'IA n'est pas installée"
        !enabled -> "l'IA est désactivée"
        assistantActive -> "elle répond d'abord à ta demande"
        !maySort() -> "tu utilises le téléphone"
        !mayKeepSorting() -> "le téléphone chauffe"
        else -> null
    }

    private fun notePause() {
        val reason = if (assistantActive) "elle répond d'abord à ta demande" else "tu utilises le téléphone"
        AiRegister.add(AiRegister.Kind.PAUSED, "Tri en pause : $reason", quietMs = PAUSE_QUIET_MS)
    }

    private const val PAUSE_QUIET_MS = 30 * 60_000L

    /** Writes in the register the mails of a batch, each with the place the AI gave it. */
    private fun noteSorted(batch: List<Pair<String, MailForAi>>, answers: List<MailSort?>, tookMs: Long) {
        val lines = batch.mapIndexedNotNull { index, (_, mail) ->
            val sort = answers.getOrNull(index) ?: return@mapIndexedNotNull null
            val place = listOf(sort.category.label, sort.sub, sort.detail).filter { it.isNotBlank() }.joinToString(" › ")
            "${mail.name.ifBlank { mail.sender }.cut(40)} : ${mail.subject.cut(80)}\n→ $place"
        }
        if (lines.isEmpty()) return
        AiRegister.add(
            AiRegister.Kind.READ,
            AiRegisterView.sortedTitle(lines.size),
            lines,
            tookMs = tookMs,
            sorted = lines.size,
        )
    }

    /** True when nobody uses the phone (see [maySort]) and it is not getting hot. */
    fun mayKeepSorting(): Boolean {
        if (!maySort()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
        val status = appContext?.getSystemService(PowerManager::class.java)?.currentThermalStatus ?: return true
        return status < PowerManager.THERMAL_STATUS_MODERATE
    }

    /**
     * Sorts the mails without an answer, then reads again the ones a later correction may change. Stops at [until],
     * when [stopped] says so, or when the person takes the phone. Blocking: never on the thread of the screen or of
     * the AI.
     */
    fun sortWhileCharging(mails: List<MailForAi>, until: Long, stopped: () -> Boolean): Pass {
        if (!isActive) return Pass(0, 0, failed = false)
        val lessonsVersion = MailLessons.version
        val book = MailLessons.book
        val byKey = LinkedHashMap<String, MailForAi>()
        mails.forEach { byKey.putIfAbsent(key(it.sender, it.name, it.subject), it) }
        val alreadyTried = synchronized(pending) { tried.toSet() }
        val (new, old) = synchronized(results) {
            byKey.keys.filter { it !in results && it !in alreadyTried } to byKey.keys.filter { k ->
                val sort = results[k]
                sort != null && "$k@$lessonsVersion" !in reread && book.outdated(sort.category, readAt[k] ?: 0)
            }
        }
        val queue = ArrayDeque(new + old)
        val total = queue.size
        val mine = HashSet<String>()
        val failuresBefore = failures
        while (failures == failuresBefore && !stopped() && System.currentTimeMillis() < until && isActive && mayKeepSorting()) {
            val waiting = synchronized(pending) {
                while (pending.size < NIGHT_SLICE && queue.isNotEmpty()) {
                    val k = queue.removeFirst()
                    pending[k] = byKey.getValue(k)
                    mine.add(k)
                }
                pending.isNotEmpty()
            }
            if (!waiting) break
            startSorting()
            Thread.sleep(NIGHT_CHECK_MS)
        }
        // Ce qui reste attend la prochaine nuit, sans occuper le téléphone dans la journée.
        val notRead = synchronized(pending) {
            mine.filter { it in pending }.onEach { pending.remove(it) }.toSet()
        }
        old.filter { it in mine && it !in notRead }.forEach { reread.add("$it@$lessonsVersion") }
        val left = queue.size + notRead.size
        return Pass(total - left, left, failed = failures != failuresBefore)
    }

    private const val NIGHT_SLICE = 40
    private const val NIGHT_CHECK_MS = 500L

    /** The corrections of the person changed: every mail is sorted again with them, without asking the AI. */
    internal fun lessonsChanged() = bump()

    private fun work() {
        try {
            while (true) {
                val batch = synchronized(pending) {
                    if (pending.isEmpty() || !isActive || assistantActive) {
                        running = false
                        AiLive.idle(paused = assistantActive && pending.isNotEmpty())
                        if (!assistantActive) scheduleClose()
                        return
                    }
                    if (!maySort()) {
                        running = false
                        AiLive.idle(paused = true)
                        notePause()
                        scheduleClose()
                        retryLater()
                        return
                    }
                    yielded = false
                    pending.entries.take(BATCH).map { it.key to it.value }
                }
                if (unshown) {
                    unshown = false
                    bump()
                }
                written = ""
                batchLessons = MailLessons.version
                val started = System.currentTimeMillis()
                AiLive.batchStarted(batch.map { it.second })
                val answers = try {
                    keepingAwake { ask(batch.map { it.second }) }.also {
                        // Stopped without an error: the answer is cut short, so it is not kept.
                        if (yielded) error("tri interrompu")
                    }
                } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
                    if (!assistantActive && !yielded) throw e
                    // Interrompu : les réponses déjà écrites sont gardées, les autres mails restent à trier. Sans
                    // cela, un lot coupé à chaque toucher recommencerait toujours du début.
                    keepWritten(batch, System.currentTimeMillis() - started)
                    notePause()
                    synchronized(pending) { running = false }
                    AiLive.idle(paused = true)
                    if (!assistantActive) {
                        scheduleClose()
                        retryLater()
                    }
                    return
                }
                answers?.let { AiLive.batchDone(it) }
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
                    failures++
                    synchronized(pending) {
                        pending.clear()
                        running = false
                    }
                    AiLive.idle(paused = false)
                    return
                }
                save(batch, answers)
                noteSorted(batch, answers, System.currentTimeMillis() - started)
                bump()
            }
        } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
            failures++
            setError("L'IA s'est arrêtée : ${e.message}")
            AiLive.idle(paused = false)
            closeEngine()
            synchronized(pending) {
                pending.clear()
                running = false
            }
        }
    }

    private fun save(batch: List<Pair<String, MailForAi>>, answers: List<MailSort?>) {
        val editor = prefs?.edit()
        synchronized(results) {
            batch.forEachIndexed { index, (k, _) ->
                val sort = answers.getOrNull(index) ?: return@forEachIndexed
                results[k] = sort
                readAt[k] = batchLessons
                editor?.putString(k, "${encode(sort)}|$batchLessons")
            }
        }
        editor?.putString(KEY_LAST_ERROR, "")?.apply()
    }

    /** Keeps the finished lines of a batch that was stopped. The last line may be cut short: it is left out. */
    private fun keepWritten(batch: List<Pair<String, MailForAi>>, tookMs: Long) {
        val answers = parse(written.substringBeforeLast('\n', ""), batch.size)
        val count = answers.count { it != null }
        if (count == 0) return
        AiLive.batchDone(answers)
        save(batch, answers)
        noteSorted(batch, answers, tookMs)
        val nothingLeft = synchronized(pending) {
            batch.forEachIndexed { index, (k, _) ->
                if (answers[index] != null) {
                    pending.remove(k)
                    tried.add(k)
                }
            }
            pending.isEmpty()
        }
        Log.i("MonCourrierIA", "lot interrompu : $count réponses gardées sur ${batch.size}")
        if (nothingLeft) bump() else unshown = true
    }

    private fun bump() {
        version++
        main.post { MailCategoryHub.notifyRulesChanged() }
    }

    private fun setError(message: String) {
        if (message.isNotBlank()) AiRegister.add(AiRegister.Kind.ERROR, message, quietMs = PAUSE_QUIET_MS)
        prefs?.edit()?.putString(KEY_LAST_ERROR, message)?.apply()
    }

    private fun encode(sort: MailSort) = "${sort.category.name}|${sort.sub}|${sort.detail}"

    private fun decode(value: String): MailSort? {
        val parts = value.split('|')
        val category = MailCategory.entries.firstOrNull { it.name == parts[0] } ?: return null
        val detail = parts.getOrNull(2).orEmpty()
        if (detail.isNotBlank()) rememberDetail(detail)
        return MailSort(category, parts.getOrNull(1) ?: MailSorter.OTHERS, MailSort.Source.AI, detail)
    }

    /** True when the AI sorted this mail before it gave a third level: it will be read again. */
    fun needsDetail(sender: String, name: String, subject: String): Boolean {
        if (!enabled) return false
        val k = key(sender, name, subject)
        return synchronized(results) { results[k]?.detail?.isBlank() == true && k !in readAt }
    }

    // Les noms du troisième niveau déjà donnés par l'IA : « amazon.fr » et « Amazon » deviennent la même pastille.
    private val detailNames = LinkedHashMap<String, String>()

    private fun detailKey(value: String): String = MailRulesStore.normalize(value)
        .replace(Regex("\\.(fr|com|net|org|eu|io)\\b"), "")
        .replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun rememberDetail(value: String): String = synchronized(detailNames) {
        val k = detailKey(value)
        if (k.isBlank()) return value
        detailNames.getOrPut(k) { value }
    }

    private fun knownDetails(): List<String> = synchronized(detailNames) { detailNames.values.toList().takeLast(60) }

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

    // Toujours appelé sur le fil de l'IA : tant qu'il est chargé, l'appli occupe environ 2,5 Go de plus
    // (Pixel 8a, IA habituelle, puce graphique).
    private fun closeEngine() {
        closeAssistantConversation() // Jamais après le modèle : la bibliothèque planterait.
        runCatching { engine?.close() }
        engine = null
        gpuWorks() // Fermé normalement : la puce graphique n'a pas arrêté l'appli.
    }

    private fun loadEngine(): Engine? {
        engine?.let { return it }
        try {
            return openEngine()
        } finally {
            AiLive.loadingOver(paused = assistantActive && waitingCount > 0)
        }
    }

    private fun openEngine(): Engine? {
        val loadStarted = System.currentTimeMillis()
        if (activeModel == AiModel.STRONG) {
            AiLive.loading()
            loadStrong()?.let {
                AiLive.loaded(System.currentTimeMillis() - loadStarted)
                AiMeasure.loaded(System.currentTimeMillis() - loadStarted)
                engine = it
                return it
            }
        }
        val file = modelFile(AiModel.LIGHT)?.takeIf { isModelReady } ?: return null
        AiLive.loading()
        val created = createEngine(file)
        AiLive.loaded(System.currentTimeMillis() - loadStarted)
        AiMeasure.loaded(System.currentTimeMillis() - loadStarted)
        engine = created
        return created
    }

    /**
     * Loads the strong model on the graphics chip, the only place where it is fast enough and fits in memory. Returns
     * null, and goes back to the usual model, when it does not start or stopped the app the last time. The trial is
     * written down before the start and erased at the first words of the model. An app closed or updated during the
     * trial proves nothing: it is tried again, [MAX_GPU_CUTS] times at most.
     */
    private fun loadStrong(): Engine? {
        val p = prefs ?: return null
        val file = modelFile(AiModel.STRONG) ?: return null
        if (p.getBoolean(KEY_STRONG_TRYING, false)) {
            val stop = appContext?.let { AppStops.last(it, since = p.getLong(KEY_STRONG_AT, 0L)) }
            val cuts = p.getInt(KEY_STRONG_CUT, 0) + 1
            if (stop?.closed != true || cuts > MAX_GPU_CUTS) {
                setStrongAside(
                    "l'appli s'est arrêtée pendant son essai (${stop?.why ?: "Android n'a pas gardé la raison"})",
                    listOfNotNull(stop?.takeIf { it.usedMb > 0 }?.let { "Mémoire utilisée à l'arrêt : ${it.usedMb} Mo" }),
                )
                return null
            }
            p.edit().putInt(KEY_STRONG_CUT, cuts).commit()
        }
        // Noté avant, effacé aux premiers mots : si le moteur arrête l'appli, le prochain départ se fait sans ce modèle.
        p.edit().putBoolean(KEY_STRONG_TRYING, true).putLong(KEY_STRONG_AT, System.currentTimeMillis()).commit()
        val loaded = runCatching { Engine(engineConfig(file, Backend.GPU())).also { it.initialize() } }
        loaded.onSuccess {
            strongOnTrial = true
            backendName = "GPU"
            Log.i("MonCourrierIA", "modèle fort chargé sur la puce graphique")
            return it
        }
        Log.w("MonCourrierIA", "modèle fort indisponible : ${loaded.exceptionOrNull()?.javaClass?.simpleName}")
        setStrongAside("elle n'a pas pu démarrer")
        return null
    }

    // Le modèle fort est chargé, mais n'a encore rien écrit.
    @Volatile
    private var strongOnTrial = false

    private fun setStrongAside(reason: String, lines: List<String> = emptyList()) {
        strongOnTrial = false
        prefs?.edit()?.putBoolean(KEY_STRONG, false)?.putBoolean(KEY_STRONG_TRYING, false)?.remove(KEY_STRONG_CUT)?.commit()
        prefs?.edit()?.putString(KEY_LAST_ERROR, "L'IA plus forte est mise de côté : $reason. L'IA habituelle a repris sa place.")?.apply()
        AiRegister.add(AiRegister.Kind.ERROR, "IA plus forte mise de côté : $reason", lines)
    }

    /** Which part of the phone runs the AI: "GPU" (graphics chip, much faster) or "CPU". */
    @Volatile
    var backendName: String = ""
        private set

    /** True when the graphics chip failed with this version of the app: the processor is used. */
    internal val isGpuAside: Boolean
        get() = prefs?.let {
            it.getBoolean(KEY_GPU_BROKEN, false) && it.getLong(KEY_GPU_BROKEN_INSTALL, 0L) == installTime()
        } == true

    /** Changes each time the app is installed or updated. */
    private fun installTime(): Long = appContext?.let {
        runCatching { it.packageManager.getPackageInfo(it.packageName, 0).lastUpdateTime }.getOrNull()
    } ?: 0L

    // Le modèle est sur la puce graphique, mais n'a encore rien écrit : si l'appli s'arrête, c'est peut-être sa faute.
    @Volatile
    private var gpuOnTrial = false

    /** The graphics chip wrote something, or the model was closed normally: the trial is over. */
    internal fun gpuWorks() {
        if (strongOnTrial) {
            strongOnTrial = false
            prefs?.edit()?.putBoolean(KEY_STRONG_TRYING, false)?.remove(KEY_STRONG_CUT)?.apply()
        }
        if (!gpuOnTrial) return
        gpuOnTrial = false
        prefs?.edit()?.putBoolean(KEY_GPU_TRYING, false)?.remove(KEY_GPU_CUT)?.apply()
    }

    /**
     * The model stopped on an error before its first words on the graphics chip: the next loading uses the processor.
     * A sorting stopped on purpose is not an error. Called on the thread of the AI.
     */
    internal fun gpuFailed() {
        if (!gpuOnTrial && !strongOnTrial) return
        if (AiMeasure.wasStopped || (sortConversation != null && (yielded || assistantActive))) return
        if (strongOnTrial) setStrongAside("elle n'a rien pu écrire") else setGpuAside("elle n'a rien pu écrire")
        executor.execute { closeEngine() } // Après la fermeture de la conversation en cours.
    }

    /** The processor is used until the next update of the app. Written at once: the app may stop right after. */
    private fun setGpuAside(reason: String) {
        gpuOnTrial = false
        prefs?.edit()?.putBoolean(KEY_GPU_TRYING, false)?.remove(KEY_GPU_CUT)
            ?.putBoolean(KEY_GPU_BROKEN, true)?.putLong(KEY_GPU_BROKEN_INSTALL, installTime())?.commit()
        AiRegister.add(
            AiRegister.Kind.ERROR,
            "Puce graphique mise de côté jusqu'à la prochaine mise à jour : $reason",
            listOf("L'IA habituelle travaille sur le processeur, plus lent"),
        )
    }

    /** True when the app was last closed by the person or by Android for a reason that is not the AI. */
    private fun closedNormally(): Boolean =
        appContext?.let { AppStops.last(it) }?.let { it.closed || (it.lowMemory && it.background) } == true

    /**
     * Whether the graphics chip may be tried. It is set aside when it failed since the last update of the app, or when
     * the app stopped during its trial. An app closed normally during the trial proves nothing: it is tried again,
     * [MAX_GPU_CUTS] times at most, in case the person closed it because it was stuck.
     */
    private fun mayTryGpu(): Boolean {
        val p = prefs ?: return true
        if (p.getBoolean(KEY_GPU_BROKEN, false) && p.getLong(KEY_GPU_BROKEN_INSTALL, 0L) == installTime()) return false
        if (!p.getBoolean(KEY_GPU_TRYING, false)) return true
        val cuts = p.getInt(KEY_GPU_CUT, 0) + 1
        if (closedNormally() && cuts <= MAX_GPU_CUTS) {
            p.edit().putInt(KEY_GPU_CUT, cuts).commit()
            return true
        }
        setGpuAside("l'appli s'est arrêtée pendant son essai")
        return false
    }

    /**
     * Tries the graphics chip first, then the processor. The trial is written down before the start and erased at the
     * first words of the model: a crash inside the driver stops the app once, then the processor is used until the
     * next update.
     */
    private fun createEngine(file: File): Engine {
        if (mayTryGpu()) {
            prefs?.edit()?.putBoolean(KEY_GPU_TRYING, true)?.commit()
            val gpu = runCatching {
                Engine(engineConfig(file, Backend.GPU())).also { it.initialize() }
            }
            gpu.onSuccess {
                gpuOnTrial = true
                prefs?.edit()?.putBoolean(KEY_GPU_BROKEN, false)?.apply()
                backendName = "GPU"
                Log.i("MonCourrierIA", "modèle chargé sur la puce graphique")
                return it
            }
            Log.i("MonCourrierIA", "puce graphique indisponible : ${gpu.exceptionOrNull()?.javaClass?.simpleName}")
            setGpuAside("elle n'a pas pu démarrer")
        }
        val cpu = Engine(engineConfig(file, Backend.CPU()))
        cpu.initialize()
        backendName = "CPU"
        Log.i("MonCourrierIA", "modèle chargé sur le processeur")
        return cpu
    }

    private fun engineConfig(file: File, backend: Backend) = EngineConfig(
        modelPath = file.path,
        backend = backend,
        maxNumTokens = MAX_TOKENS,
        cacheDir = appContext?.cacheDir?.path,
    )

    private fun prompt(): String {
        val ownSubs = runCatching { MailRulesStore.parse(rulesText).mapNotNull { r -> r.sub?.let { r.category to it } } }
            .getOrDefault(emptyList())
        val lines = MailCategory.entries.joinToString("\n") { category ->
            val subs = (ownSubs.filter { it.first == category }.map { it.second } + MailSorter.builtInSubs(category))
                .distinct()
            "- ${category.name} (${category.label}) : ${subs.joinToString(", ")}"
        }
        val known = knownDetails()
        val knownLine = if (known.isEmpty()) "" else "Noms déjà utilisés pour le détail (réutilise-les à l'identique) : " +
            known.joinToString(", ") + "\n"
        return """
            Tu ranges les mails d'une boîte personnelle française. Pour chaque mail, tu reçois l'expéditeur, l'objet et
            le début du texte.
            Choisis une catégorie et un sous-filtre parmi cette liste :
            $lines
            PEOPLE est pour les vraies personnes qui écrivent (famille, amis, collègues, artisans). On les reconnaît à
            leur façon d'écrire : un message adressé à une seule personne, souvent signé d'un prénom ou d'un nom. Une
            marque, un magasin, une association qui demande des dons ou « L'équipe … » n'est jamais PEOPLE, même si le
            mail commence par le prénom du destinataire. PROMO regroupe la publicité, les newsletters, les appels aux
            dons et les enquêtes. SERVICES est pour ce qu'une entreprise ou une administration écrit à propos d'un
            compte, d'un contrat, d'un voyage, d'un rendez-vous ou d'un code de sécurité, sans rien vendre. PARCELS
            est seulement pour un colis ou une commande à recevoir : jamais un billet de train ni une offre d'emploi.
            Un achat numérique (Google Play, Netflix) n'est jamais PARCELS.
            « Indice », quand il est donné, dit qui écrit : fie-toi à lui pour choisir ou écarter PEOPLE.
            Le sous-filtre est TOUJOURS un nom de la liste, écrit à l'identique, en français. N'invente jamais de
            sous-filtre et n'écris jamais le nom d'une catégorie à sa place. Si rien ne convient, écris « Autres ».
            Le nom précis (enseigne, organisme, personne) va dans le détail, pas dans le sous-filtre.
            Ajoute un détail, le niveau le plus précis :
            - pour une entreprise ou un organisme, son vrai nom, même si le mail vient d'une adresse « noreply » ou
              d'un prestataire (par exemple « EDF », « Amazon », « Impots.gouv », « Crédit Mutuel ») ;
            - pour une personne, son prénom ou son lien s'il est clair (« Maman », « Amélie ») ;
            - pour SOCIAL, le genre de notification : Messages, Invitations, Réactions, Emplois, Événements ou Autres.
            Le détail fait un à trois mots.
            Réponds uniquement avec une ligne par mail, dans l'ordre, au format exact :
            numéro|CATÉGORIE|sous-filtre|détail
            Exemples :
            1|BANK|Factures|EDF
            2|PARCELS|En route|Colissimo
            3|SOCIAL|LinkedIn|Invitations
            4|PEOPLE|Nouveaux messages|Maman
            5|SERVICES|Voyages|SNCF
        """.trimIndent().let { if (knownLine.isEmpty()) it else it + "\n" + knownLine.trim() }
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
            val text = mail.preview.replace(Regex("\\s+"), " ").trim().cut(PREVIEW_CHARS)
            "${index + 1}. De : ${mail.name.cut(60)} <${mail.sender.cut(80)}> | Objet : ${mail.subject.cut(150)}" +
                " | Texte : $text" + hintFor(mail)
        }.joinToString("\n")
        val instructions = listOf(prompt(), MailLessons.forPrompt(mails.map { it.sender })).filter { it.isNotBlank() }
            .joinToString("\n")
        // Une conversation neuve par lot : le modèle ne garde rien d'un lot à l'autre.
        val reply = model.createConversation(
            ConversationConfig(
                systemInstruction = contentsForModel(instructions),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            ),
        ).use { conversation ->
            sortConversation = conversation
            try {
                if (assistantActive) error("assistant ouvert")
                if (!maySort()) {
                    // The person came back while the model was loading.
                    yielded = true
                    error("tri interrompu")
                }
                conversation.sendStreaming(list) { text ->
                    written = text
                    AiLive.streamed(text, ::parse)
                }
            } finally {
                forgetConversation()
            }
        }
        return parse(reply, mails.size)
    }

    private fun hintFor(mail: MailForAi): String {
        val hint = PersonSigns.hint(MailSorter.writer(mail.sender, mail.name, mail.subject, mail.preview))
        return if (hint.isEmpty()) "" else " | Indice : $hint"
    }

    private val answerLine = Regex("""^\s*(\d+)\s*[|.:)-]\s*([A-Za-z]+)\s*\|\s*(.*)$""")

    internal fun parse(reply: String, count: Int): List<MailSort?> {
        val answers = arrayOfNulls<MailSort>(count)
        reply.lines().forEach { line ->
            val match = answerLine.find(line.replace("*", "").trim()) ?: return@forEach
            val n = match.groupValues[1].toIntOrNull()?.minus(1) ?: return@forEach
            if (n !in 0 until count) return@forEach
            val category = MailCategory.entries.firstOrNull { it.name.equals(match.groupValues[2], ignoreCase = true) }
                ?: return@forEach
            val parts = match.groupValues[3].split('|')
            fun clean(value: String) = value.replace("=", " ").replace("/", " ").trim()
                .trim('«', '»', '"', '.', ' ')
                .take(30)
                .replaceFirstChar { it.uppercase() }
            val sub = clean(parts[0]).ifBlank { MailSorter.OTHERS }
            val detail = parts.getOrNull(1)?.let { clean(it) }.orEmpty().let { if (it.isBlank()) it else rememberDetail(it) }
            answers[n] = MailSort(category, sub, MailSort.Source.AI, detail)
        }
        return answers.toList()
    }
}
