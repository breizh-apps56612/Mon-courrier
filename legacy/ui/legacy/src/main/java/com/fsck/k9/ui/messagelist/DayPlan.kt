package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageHomeActivity
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon
import org.json.JSONArray
import org.json.JSONObject

/**
 * « Le jour J »: prepares by itself the appointments and trips of the next days (see [DayRules]). The words of the mail
 * are enough for the notification; the AI reads the mail ahead of time to add the place, what to bring and the advice
 * the words missed. No mail is changed.
 */
internal object DayPlan {
    private const val TAG = "MonCourrierJourJ"
    private const val PREFS = "mon_courrier_jour_j"
    private const val AI_DAYS = 7
    private const val SHOWN_DAYS = 2
    private const val PLANNED = 20

    private val main = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null

    @Volatile
    private var letters: List<StoryMail> = emptyList()

    @Volatile
    private var meetings: List<Pair<StoryMail, TodoFact>> = emptyList()

    @Volatile
    private var events: List<DayEvent> = emptyList()

    /** What happens today and tomorrow. For the screens. */
    var near: List<DayEvent> by mutableStateOf(emptyList())
        private set

    /** Called by « À faire » after each look at the mails, on its own thread. */
    fun update(context: Context, todo: List<MailTodo.Item>) {
        appContext = context.applicationContext
        if (prefs == null) prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val read = MailStories.letters
        val byRef = read.associateBy { it.ref }
        letters = read
        meetings = todo.filter { it.fact.kind == TodoKind.MEETING }.map { item ->
            val ref = item.mail.messageReference.toIdentityString()
            val letter = byRef[ref] ?: StoryMail(
                ref, item.mail.displayName.toString(), item.mail.subject.orEmpty(), item.mail.previewText,
                item.mail.messageDate, isPerson = false, hasFiles = item.mail.hasAttachments,
            )
            letter to item.fact
        }
        forgetOld()
        prepare()
        questions.go()
    }

    private fun forgetOld() {
        val p = prefs ?: return
        val known = letters.mapTo(HashSet()) { it.ref } + meetings.map { it.first.ref }
        if (known.isEmpty()) return
        val old = p.all.keys.filter { it !in known }
        if (old.isNotEmpty()) p.edit().apply { old.forEach { remove(it) } }.apply()
    }

    private fun prepare() {
        val context = appContext ?: return
        val now = System.currentTimeMillis()
        val readings = prefs?.all.orEmpty().mapNotNull { (ref, value) -> decode(value as? String)?.let { ref to it } }.toMap()
        val all = DayRules.events(letters, meetings, readings, now)
        events = all
        Heralds.plan(context, Heralds.Owner.DAY, all.take(PLANNED).map { heraldOf(it) })
        val limit = TodoRules.startOfDay(now) + SHOWN_DAYS * TodoRules.DAY_MS
        main.post { near = all.filter { it.at < limit } }
        Log.i(TAG, "${all.size} jours à préparer")
    }

    private fun heraldOf(event: DayEvent): Herald {
        val at = DayRules.ringAt(event)
        val lines = DayRules.details(event)
        return Herald(
            key = "jour|${event.key}",
            at = at,
            until = if (event.hasTime) event.at else TodoRules.startOfDay(event.at) + TodoRules.DAY_MS,
            title = "${DayRules.whenLabel(event, maxOf(at, System.currentTimeMillis()))} : ${event.title.cut(TITLE)}",
            lines = lines.ifEmpty { listOf(event.mail.subject.ifBlank { "Touche pour ouvrir le mail" }) },
            ref = event.mail.ref,
            place = event.place,
            hasFile = event.hasFile,
        )
    }

    private val questions = QuietQuestions {
        val p = prefs
        val limit = System.currentTimeMillis() + AI_DAYS * TodoRules.DAY_MS
        events.firstOrNull { it.at < limit && p != null && !p.contains(it.mail.ref) }?.mail?.let { mail ->
            QuietQuestions.Question(DayRules.PROMPT, DayRules.question(mail)) { reply, tookMs ->
                val reading = DayRules.parse(reply, mail)
                p?.edit()?.putString(mail.ref, encode(reading))?.apply()
                AiRegister.add(
                    AiRegister.Kind.READ,
                    "Jour J préparé : ${mail.sender}, « ${mail.subject.cut(TITLE)} »",
                    listOfNotNull(
                        reading.place.ifEmpty { null }?.let { "Lieu : $it" },
                        reading.bring.ifEmpty { null }?.let { "À prendre : ${it.joinToString(", ")}" },
                        reading.tip.ifEmpty { null }?.let { "Conseil : $it" },
                    ).ifEmpty { listOf("Ni lieu, ni papiers à prendre écrits dans ce mail.") },
                    ref = mail.ref,
                    tookMs = tookMs,
                )
                prepare()
            }
        }
    }

    private fun encode(reading: DayReading) = JSONObject().put("p", reading.place).put("b", JSONArray(reading.bring))
        .put("t", reading.tip).toString()

    private fun decode(value: String?): DayReading? = runCatching {
        val json = JSONObject(value ?: return null)
        val bring = json.getJSONArray("b")
        DayReading(json.getString("p"), (0 until bring.length()).map { bring.getString(it) }, json.getString("t"))
    }.getOrNull()

    private const val TITLE = 60
}

/** The map of the phone on this place. */
internal fun mapIntent(place: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(place)}"))

/** What happens today and tomorrow, at the top of « À faire ». */
@Composable
internal fun DayTiles() {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    DayPlan.near.filter { DayRules.isAhead(it, now) }.forEach { DayTile(context, it, now) }
}

@Composable
private fun DayTile(context: Context, event: DayEvent, now: Long) {
    val details = DayRules.details(event)
    AiTile(
        label = "Le jour J",
        sentence = "${DayRules.whenLabel(event, now)} : ${event.title}",
        tint = AiTint.DAY,
        actions = listOfNotNull(
            event.place.takeIf { it.isNotEmpty() }?.let { place ->
                AiAction("Y aller", "ouvrir le plan", lookIcon("compass"), AiTint.SAY) {
                    openOutside(context, mapIntent(place), "Aucune application de plan trouvée.")
                }
            },
            if (event.hasFile) {
                AiAction(if (event.kind == StoryStep.Kind.TRAVEL) "Billet" else "Fichier", "l'ouvrir", lookIcon("ticket"), AiTint.REPLY) {
                    context.startActivity(TodoActivity.fileIntent(context, event.mail.ref))
                }
            } else {
                AiAction("Agenda", "l'y noter", lookIcon("ticket"), AiTint.REPLY) {
                    addToCalendar(context, event.title, event.mail.sender, event.at, event.hasTime)
                }
            },
            AiAction("Mail", "le relire", LookIcons.Next, AiTint.QUIET) {
                MessageReference.parse(event.mail.ref)
                    ?.let { context.startActivity(MessageHomeActivity.actionDisplayMessageIntent(context, it)) }
            },
        ),
        warning = if (details.isEmpty()) {
            null
        } else {
            {
                Column(
                    Modifier.fillMaxWidth().background(AiTint.QUIET.pair.background).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) { details.forEach { LookText(it, AiTint.QUIET.pair.content, size = 16, lineHeight = 1.3f) } }
            }
        },
    )
}
