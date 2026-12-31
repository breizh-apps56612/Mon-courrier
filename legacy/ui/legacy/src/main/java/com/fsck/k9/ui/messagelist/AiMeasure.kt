package com.fsck.k9.ui.messagelist

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Measures the AI on this phone. Two sources:
 * - a test of about a minute, only when the person asks for it (loading, speed, memory, battery, temperature);
 * - the real loadings and answers, timed as they happen: a few numbers per answer, nothing runs in between.
 *
 * Only numbers are kept, never a word of a mail. They stay on the phone, outside every backup.
 */
internal object AiMeasure {
    /** One full test. A value that could not be measured is null. */
    data class Test(
        val at: Long,
        val backend: String,
        val strong: Boolean,
        val loadMs: Long,
        val firstMs: Long,
        val writeMs: Long,
        val chars: Int,
        val appBeforeMb: Int,
        val appAfterMb: Int,
        val freeBeforeMb: Int,
        val freeAfterMb: Int,
        val tempBefore: Double?,
        val tempAfter: Double?,
        val thermal: Int?,
        val plugged: Boolean,
        val saver: Boolean,
        val restMa: Int?,
        val workMa: Int?,
        val capacityMah: Int?,
        /** What the app held before the loading: its own data, its engines (AI, mails, screen), and the images. */
        val javaMb: Int? = null,
        val nativeMb: Int? = null,
        val graphicsMb: Int? = null,
    )

    /** A real loading ([firstMs] and [chars] are 0), or a real answer. */
    data class Use(
        val at: Long,
        val backend: String,
        val strong: Boolean,
        val loadMs: Long = 0,
        val firstMs: Long = 0,
        val writeMs: Long = 0,
        val chars: Int = 0,
    )

    data class History(val tests: List<Test> = emptyList(), val uses: List<Use> = emptyList())

    /** [step] is what the test is doing, null when no test runs. [message] says why the last one has no result. */
    data class Progress(val step: String? = null, val message: String = "")

    private class Stopped : Exception()

    private const val TAG = "MonCourrierIA"
    private const val FOLDER = "mon_courrier_mesures"
    private const val FILE = "mesures.jsonl"
    private const val MAX_TESTS = 20
    private const val MAX_LOADS = 100
    private const val MAX_ANSWERS = 300
    private const val SETTLE_MS = 4_000L
    private const val REST_MS = 10_000L
    private const val ANSWER_LIMIT_MS = 120_000L
    private const val SAMPLE_MS = 500L
    private const val GC_MS = 1_000L
    private const val CHECK_MS = 100L
    private const val MIN_CHARS = 40

    private const val INSTRUCTIONS = "Tu résumes des mails en français, avec des phrases complètes."

    // Un mail inventé, toujours le même : deux mesures se comparent, et aucun vrai mail n'est lu.
    private val QUESTION = """
        Bonjour à tous,
        La fête du quartier aura lieu le samedi 14 juin, de 11 h à 22 h, sur la place du marché. Nous attendons environ
        deux cents personnes. L'installation des tables commence à 8 h et il nous faut une dizaine de bénévoles pour
        monter les tentes, brancher la sonorisation et préparer le coin des enfants. Le repas partagé débute à 12 h 30 :
        chacun apporte un plat salé ou un dessert, l'association fournit le pain, les boissons et le café. L'après-midi,
        un tournoi de pétanque est prévu à 14 h 30, puis un concert à 18 h. En cas de pluie, tout se passe dans la salle
        municipale. Merci de répondre avant le 1er juin en indiquant le nombre de personnes, le plat apporté et l'heure
        à laquelle vous pouvez aider. Le rangement commence à 22 h, et toute aide sera la bienvenue.
        Le comité des fêtes

        Résume ce mail en dix phrases complètes, puis écris une réponse polie de dix phrases pour dire que tu viens aider.
    """.trimIndent()

    @Volatile
    private var appContext: Context? = null
    private val executor = Executors.newSingleThreadExecutor()
    private var isLoaded = false
    private val running = AtomicBoolean(false)

    @Volatile
    private var stopAsked = false

    private val mutableHistory = MutableStateFlow(History())
    private val mutableProgress = MutableStateFlow(Progress())

    /** Newest first. */
    val history: StateFlow<History> = mutableHistory
    val progress: StateFlow<Progress> = mutableProgress

    val isRunning: Boolean get() = running.get()

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    /** Reads the numbers kept, when the screen opens. */
    fun open() = executor.execute { safely { load() } }

    /** A real loading ended. */
    fun loaded(ms: Long) = keep(Use(System.currentTimeMillis(), MailAi.backendName, MailAi.isStrongUsed, loadMs = ms))

    /** A real answer ended: [firstMs] before its first word, then [writeMs] to write [chars] characters. */
    fun answered(firstMs: Long, writeMs: Long, chars: Int) {
        if (isRunning || chars < MIN_CHARS || writeMs <= 0) return
        keep(Use(System.currentTimeMillis(), MailAi.backendName, MailAi.isStrongUsed, 0, firstMs, writeMs, chars))
    }

    /** Starts the test. It stops when the person leaves the screen, or needs the AI for something else. */
    fun start() {
        val context = appContext ?: return
        if (!MailAi.isActive) {
            mutableProgress.value = Progress(message = "L'IA n'est pas activée : installe-la dans Menu > L'IA.")
            return
        }
        if (MailAi.assistantActive) {
            mutableProgress.value = Progress(message = "L'IA répond encore à une demande. Réessaie dans une minute.")
            return
        }
        if (!running.compareAndSet(false, true)) return
        stopAsked = false
        step("Préparation…")
        MailAi.takeOver(this)
        MailAi.runOnAiThread {
            val started = System.currentTimeMillis()
            val outcome = runCatching { measure(context) }
            running.set(false)
            stopAsked = false
            MailAi.giveBack(this)
            MailAi.scheduleClose()
            outcome.onSuccess { test ->
                keep(test)
                AiRegister.add(
                    AiRegister.Kind.INFO,
                    "Mesure de l'IA terminée",
                    AiMeasureText.lines(test),
                    tookMs = System.currentTimeMillis() - started,
                )
                mutableProgress.value = Progress()
            }.onFailure {
                val why = if (it is Stopped) "Mesure arrêtée avant la fin : rien n'est gardé." else "La mesure a échoué : ${it.message}"
                if (it !is Stopped) AiRegister.add(AiRegister.Kind.ERROR, why)
                mutableProgress.value = Progress(message = why)
            }
        }
    }

    fun stop() {
        if (!isRunning) return
        stopAsked = true
        MailAi.stopMeasure()
    }

    /** True when the answer of the test was cut on purpose: that says nothing against the graphics chip. */
    val wasStopped: Boolean get() = isRunning && stopAsked

    private fun step(text: String) {
        mutableProgress.value = Progress(step = text)
    }

    private fun rest(ms: Long) {
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) {
            if (stopAsked) throw Stopped()
            Thread.sleep(CHECK_MS)
        }
    }

    /** The test itself, on the thread of the AI. */
    private fun measure(context: Context): Test {
        if (stopAsked) throw Stopped()
        MailAi.unloadForMeasure()
        val battery = context.getSystemService(BatteryManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val pluggedBefore = isPlugged(context)
        step("1 sur 3 : le téléphone au repos, sans l'IA…")
        rest(SETTLE_MS)
        val tempBefore = temperature(context)
        val restSampler = Sampler(battery).also { it.start() }
        val restMa = try {
            rest(REST_MS)
            restSampler.average()
        } finally {
            restSampler.end()
        }
        // Ce qui ne sert plus est rendu d'abord : ce qui reste est vraiment gardé par l'appli.
        Runtime.getRuntime().gc()
        rest(GC_MS)
        val before = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
        val freeBefore = freeMb(context)

        val workSampler = Sampler(battery).also { it.start() }
        try {
            step("2 sur 3 : chargement du modèle…")
            val loadStarted = SystemClock.elapsedRealtime()
            check(MailAi.engineForAssistant() != null) { "le modèle n'est pas sur le téléphone" }
            val loadMs = SystemClock.elapsedRealtime() - loadStarted
            if (stopAsked) throw Stopped()

            step("3 sur 3 : l'IA lit et écrit un texte d'essai…")
            val asked = SystemClock.elapsedRealtime()
            var firstAt = 0L
            var lastAt = 0L
            var chars = 0
            var isLate = false
            var isCut = false
            val failure = runCatching {
                MailAi.askForMeasure(INSTRUCTIONS, QUESTION) { text ->
                    val now = SystemClock.elapsedRealtime()
                    if (firstAt == 0L) firstAt = now
                    if (text.length > chars) {
                        chars = text.length
                        lastAt = now
                    }
                    // Sur un processeur lent, deux minutes suffisent pour connaître la vitesse.
                    if (now - asked > ANSWER_LIMIT_MS) isLate = true
                    if (!isCut && (isLate || stopAsked)) {
                        isCut = true
                        executor.execute { MailAi.stopMeasure() }
                    }
                }
            }.exceptionOrNull()
            if (stopAsked) throw Stopped()
            if (failure != null && !isLate) throw failure
            check(chars >= MIN_CHARS && lastAt > firstAt) { "l'IA n'a presque rien écrit" }
            val workMa = workSampler.average()
            val plugged = pluggedBefore || isPlugged(context)
            return Test(
                at = System.currentTimeMillis(),
                backend = MailAi.backendName,
                strong = MailAi.isStrongUsed,
                loadMs = loadMs,
                firstMs = firstAt - asked,
                writeMs = lastAt - firstAt,
                chars = chars,
                appBeforeMb = before.totalPss / 1024,
                appAfterMb = appMb(),
                freeBeforeMb = freeBefore,
                freeAfterMb = freeMb(context),
                tempBefore = tempBefore,
                tempAfter = temperature(context),
                thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power?.currentThermalStatus else null,
                plugged = plugged,
                saver = power?.isPowerSaveMode == true,
                restMa = restMa.takeUnless { plugged },
                workMa = workMa.takeUnless { plugged },
                capacityMah = capacityMah(battery),
                javaMb = before.statMb("summary.java-heap"),
                nativeMb = before.statMb("summary.native-heap"),
                graphicsMb = before.statMb("summary.graphics"),
            )
        } finally {
            workSampler.end()
        }
    }

    /** Reads the current of the battery twice a second, during the test only. */
    private class Sampler(private val battery: BatteryManager?) : Thread("moncourrier-mesure") {
        @Volatile
        private var isOver = false
        private val values = ArrayList<Int>()

        override fun run() {
            while (!isOver) {
                val microAmps = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: return
                // Zéro et le plus petit nombre possible : le téléphone ne donne pas cette valeur.
                if (microAmps != 0 && microAmps != Int.MIN_VALUE) synchronized(values) { values.add(abs(microAmps)) }
                sleep(SAMPLE_MS)
            }
        }

        /** In milliamps, or null when the phone does not say. */
        fun average(): Int? = synchronized(values) {
            if (values.isEmpty()) null else (values.average() / 1_000).toInt()
        }

        fun end() {
            isOver = true
        }
    }

    private fun batteryState(context: Context): Intent? = ContextCompat.registerReceiver(
        context,
        null,
        IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        ContextCompat.RECEIVER_NOT_EXPORTED,
    )

    private fun isPlugged(context: Context): Boolean =
        (batteryState(context)?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0

    /** Of the battery, in degrees. */
    private fun temperature(context: Context): Double? =
        batteryState(context)?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it > 0 }?.let { it / 10.0 }

    /** What the battery holds when full, from what is left and its percentage. */
    private fun capacityMah(battery: BatteryManager?): Int? {
        val left = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: return null
        val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (left <= 0 || percent !in 1..100) return null
        return (left / 1_000.0 * 100 / percent).toInt()
    }

    private fun appMb(): Int = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024

    private fun Debug.MemoryInfo.statMb(name: String): Int? = getMemoryStat(name)?.toIntOrNull()?.let { it / 1024 }

    private fun freeMb(context: Context): Int {
        val info = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(info)
        return (info.availMem / (1024 * 1024)).toInt()
    }

    // Les mesures ne doivent jamais arrêter l'IA : une écriture ratée est seulement signalée.
    private fun safely(task: () -> Unit) {
        runCatching(task).onFailure { Log.w(TAG, "mesures : ${it.javaClass.simpleName}") }
    }

    private fun file(context: Context) = File(File(context.noBackupFilesDir, FOLDER).apply { mkdirs() }, FILE)

    /** The loadings are few and the answers many: each has its own limit. [uses] and the result are newest first. */
    private fun latest(uses: List<Use>): List<Use> {
        var loads = 0
        var answers = 0
        return uses.filter { if (it.loadMs > 0) ++loads <= MAX_LOADS else ++answers <= MAX_ANSWERS }
    }

    private fun load() {
        val context = appContext ?: return
        if (isLoaded) return
        isLoaded = true
        val file = file(context)
        if (!file.exists()) return
        val lines = file.readLines()
        val tests = lines.mapNotNull(AiMeasureText::decodeTest).takeLast(MAX_TESTS)
        val uses = lines.mapNotNull(AiMeasureText::decodeUse).asReversed().let(::latest).asReversed()
        if (tests.size + uses.size < lines.size) {
            file.writeText((tests.map(AiMeasureText::encode) + uses.map(AiMeasureText::encode)).joinToString("") { it + "\n" })
        }
        mutableHistory.value = History(tests.reversed(), uses.reversed())
    }

    private fun keep(test: Test) = write(AiMeasureText.encode(test)) {
        it.copy(tests = (listOf(test) + it.tests).take(MAX_TESTS))
    }

    private fun keep(use: Use) = write(AiMeasureText.encode(use)) {
        it.copy(uses = latest(listOf(use) + it.uses))
    }

    private fun write(line: String, change: (History) -> History) {
        val context = appContext ?: return
        executor.execute {
            safely {
                load()
                file(context).appendText(line + "\n")
                mutableHistory.value = change(mutableHistory.value)
            }
        }
    }
}

/** The numbers of [AiMeasure] in words, and in the file. */
internal object AiMeasureText {
    private const val HOUR_MS = 3_600_000.0

    fun chip(backend: String): String = when (backend) {
        "GPU" -> "la puce graphique"
        "CPU" -> "le processeur"
        else -> "une puce inconnue"
    }

    private fun model(strong: Boolean) = if (strong) "IA plus forte" else "IA habituelle"

    /** « 0,8 s », « 12 s ». */
    fun seconds(ms: Long): String = if (ms < 10_000) "%.1f s".format(Locale.FRENCH, ms / 1000.0) else "${(ms + 500) / 1000} s"

    private fun gigas(mb: Int): String = if (mb < 1000) "$mb Mo" else "%.1f Go".format(Locale.FRENCH, mb / 1024.0)

    private fun decimal(value: Double): String = "%.1f".format(Locale.FRENCH, value)

    fun charsPerSecond(chars: Int, ms: Long): Int = if (ms <= 0) 0 else (chars * 1000L / ms).toInt()

    /** What the AI adds to the current of the phone at rest, in milliamps. */
    fun extraMa(test: AiMeasure.Test): Int? {
        val rest = test.restMa ?: return null
        val work = test.workMa ?: return null
        return (work - rest).coerceAtLeast(0)
    }

    /** Percentage of the battery the AI would use by working for [ms], or null when it was not measured. */
    fun percentFor(test: AiMeasure.Test, ms: Long): Double? {
        val extra = extraMa(test) ?: return null
        val capacity = test.capacityMah?.takeIf { it > 0 } ?: return null
        return extra * (ms / HOUR_MS) * 100 / capacity
    }

    fun loading(test: AiMeasure.Test) = "${seconds(test.loadMs)} pour mettre le modèle en mémoire (${model(test.strong)})."

    fun speed(test: AiMeasure.Test) = "Premier mot après ${seconds(test.firstMs)}, puis " +
        "${charsPerSecond(test.chars, test.writeMs)} caractères par seconde."

    fun memory(test: AiMeasure.Test) = "L'appli passe de ${gigas(test.appBeforeMb)} à ${gigas(test.appAfterMb)}. " +
        "Mémoire libre du téléphone : ${gigas(test.freeBeforeMb)} avant, ${gigas(test.freeAfterMb)} après." + held(test)

    /** What the app held before the loading, by kind. */
    private fun held(test: AiMeasure.Test): String {
        val java = test.javaMb ?: return ""
        val native = test.nativeMb ?: return ""
        val graphics = test.graphicsMb ?: return ""
        val rest = (test.appBeforeMb - java - native - graphics).coerceAtLeast(0)
        return " Avant le chargement : ${gigas(java)} de données, ${gigas(native)} de moteurs, ${gigas(graphics)} " +
            "d'images, ${gigas(rest)} pour le reste."
    }

    fun battery(test: AiMeasure.Test): String {
        if (test.plugged) return "Pas mesurée : le téléphone était branché."
        val extra = extraMa(test) ?: return "Pas mesurée : le téléphone ne donne pas cette valeur."
        val hour = percentFor(test, HOUR_MS.toLong())
        return "${test.restMa} mA au repos, ${test.workMa} mA quand l'IA travaille, soit $extra mA de plus." +
            if (hour == null) "" else " Une heure de travail sans pause : environ ${decimal(hour)} % de batterie (estimation)."
    }

    fun temperature(test: AiMeasure.Test): String {
        val before = test.tempBefore
        val after = test.tempAfter
        val battery = if (before == null || after == null) {
            "Température de la batterie inconnue."
        } else {
            "Batterie : ${decimal(before)} °C avant, ${decimal(after)} °C après."
        }
        val state = when (test.thermal) {
            null -> ""
            0 -> " Android ne signale aucune chauffe."
            1 -> " Android signale une chauffe légère."
            2 -> " Android signale une chauffe modérée : le téléphone peut ralentir."
            else -> " Android signale une forte chauffe : le téléphone ralentit."
        }
        return battery + state
    }

    fun lines(test: AiMeasure.Test): List<String> = listOfNotNull(
        "Chargement : ${loading(test)}",
        "Vitesse : ${speed(test)}",
        "Puce : ${chip(test.backend)}",
        "Mémoire : ${memory(test)}",
        "Batterie : ${battery(test)}",
        "Température : ${temperature(test)}",
        "Économiseur de batterie activé : l'IA peut être plus lente.".takeIf { test.saver },
    )

    private fun median(values: List<Long>): Long = values.sorted()[values.size / 2]

    /** The real use, one line per model and chip. Empty when nothing was timed yet. */
    fun usual(uses: List<AiMeasure.Use>): List<String> =
        uses.filter { it.backend.isNotEmpty() }.groupBy { it.strong to it.backend }.map { (group, of) ->
            val loads = of.filter { it.loadMs > 0 }
            val answers = of.filter { it.chars > 0 }
            val parts = listOfNotNull(
                loads.takeIf { it.isNotEmpty() }?.let { "chargement ${seconds(median(it.map { use -> use.loadMs }))} (${it.size} fois)" },
                answers.takeIf { it.isNotEmpty() }?.let {
                    val rate = median(it.map { use -> charsPerSecond(use.chars, use.writeMs).toLong() })
                    "premier mot après ${seconds(median(it.map { use -> use.firstMs }))}, $rate caractères par seconde (${it.size} réponses)"
                },
            )
            "${model(group.first)}, sur ${chip(group.second)} : ${parts.joinToString(" ; ")}."
        }

    fun encode(test: AiMeasure.Test): String = JSONObject()
        .put("type", "test").put("at", test.at).put("backend", test.backend).put("strong", test.strong)
        .put("load", test.loadMs).put("first", test.firstMs).put("write", test.writeMs).put("chars", test.chars)
        .put("appBefore", test.appBeforeMb).put("appAfter", test.appAfterMb)
        .put("freeBefore", test.freeBeforeMb).put("freeAfter", test.freeAfterMb)
        .put("plugged", test.plugged).put("saver", test.saver)
        .putOpt("tempBefore", test.tempBefore).putOpt("tempAfter", test.tempAfter).putOpt("thermal", test.thermal)
        .putOpt("rest", test.restMa).putOpt("work", test.workMa).putOpt("capacity", test.capacityMah)
        .putOpt("java", test.javaMb).putOpt("native", test.nativeMb).putOpt("graphics", test.graphicsMb)
        .toString()

    fun encode(use: AiMeasure.Use): String = JSONObject()
        .put("type", "use").put("at", use.at).put("backend", use.backend).put("strong", use.strong)
        .put("load", use.loadMs).put("first", use.firstMs).put("write", use.writeMs).put("chars", use.chars)
        .toString()

    private fun JSONObject.intOrNull(name: String): Int? = if (has(name)) getInt(name) else null

    private fun JSONObject.doubleOrNull(name: String): Double? = if (has(name)) getDouble(name) else null

    fun decodeTest(line: String): AiMeasure.Test? = runCatching {
        val json = JSONObject(line)
        if (json.getString("type") != "test") return null
        AiMeasure.Test(
            at = json.getLong("at"),
            backend = json.getString("backend"),
            strong = json.getBoolean("strong"),
            loadMs = json.getLong("load"),
            firstMs = json.getLong("first"),
            writeMs = json.getLong("write"),
            chars = json.getInt("chars"),
            appBeforeMb = json.getInt("appBefore"),
            appAfterMb = json.getInt("appAfter"),
            freeBeforeMb = json.getInt("freeBefore"),
            freeAfterMb = json.getInt("freeAfter"),
            tempBefore = json.doubleOrNull("tempBefore"),
            tempAfter = json.doubleOrNull("tempAfter"),
            thermal = json.intOrNull("thermal"),
            plugged = json.getBoolean("plugged"),
            saver = json.getBoolean("saver"),
            restMa = json.intOrNull("rest"),
            workMa = json.intOrNull("work"),
            capacityMah = json.intOrNull("capacity"),
            javaMb = json.intOrNull("java"),
            nativeMb = json.intOrNull("native"),
            graphicsMb = json.intOrNull("graphics"),
        )
    }.getOrNull()

    fun decodeUse(line: String): AiMeasure.Use? = runCatching {
        val json = JSONObject(line)
        if (json.getString("type") != "use") return null
        AiMeasure.Use(
            at = json.getLong("at"),
            backend = json.getString("backend"),
            strong = json.getBoolean("strong"),
            loadMs = json.getLong("load"),
            firstMs = json.getLong("first"),
            writeMs = json.getLong("write"),
            chars = json.getInt("chars"),
        )
    }.getOrNull()
}
