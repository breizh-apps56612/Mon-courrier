package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * « Le mot du jour » of the widget: what matters in the mail, in two or three sentences, with the three useful actions.
 *
 * The sentences are first written at once from what « À faire » found (answers awaited, bills, appointments) and
 * from the parcels. Then the AI of the phone rewrites them more naturally, in the background, under the same rules as
 * the sorting: never on the home screen nor while the phone is used. The result is kept, so the widget only reads it.
 * The AI may not add a number that is not in the facts: a date or an amount it would invent is refused.
 */
object MorningBrief {
    enum class Kind { REPLY, PAY, MEETING, PARCEL }

    /** One useful action: [reference] is the identity string of the mail it opens. */
    data class Action(val kind: Kind, val title: String, val detail: String, val reference: String)

    data class Brief(
        val text: String,
        val byAi: Boolean,
        val actions: List<Action>,
        val promos: Int,
        val unread: Int,
        val madeAt: Long,
    )

    private const val TAG = "MonCourrierMotDuJour"
    private const val PREFS = "mon_courrier_brief"
    private const val KEY = "brief"
    private const val AI_KEY = "ai:"
    private const val KEY_REFUSED = "refused"
    private const val PARCEL_DAYS = 4
    private const val MAX_FACTS = 6
    private const val MAX_ACTIONS = 3
    private const val MIN_TEXT = 20
    private const val MAX_TEXT = 360
    private const val RETRY_MS = 15 * 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<() -> Unit>()

    @Volatile
    private var pending: Pair<String, String>? = null

    @Volatile
    private var isAsking = false

    /** The widget listens here: called when the brief changed. */
    fun addListener(listener: () -> Unit) {
        synchronized(listeners) { listeners.add(listener) }
    }

    /** The brief last written, or null before the first one. */
    fun read(context: Context): Brief? = runCatching {
        val value = prefs(context).getString(KEY, null) ?: return null
        val json = JSONObject(value)
        val actions = json.optJSONArray("actions") ?: JSONArray()
        Brief(
            text = json.getString("text"),
            byAi = json.optBoolean("ai"),
            actions = (0 until actions.length()).map { i ->
                val a = actions.getJSONObject(i)
                Action(Kind.valueOf(a.getString("kind")), a.getString("title"), a.getString("detail"), a.getString("ref"))
            },
            promos = json.optInt("promos"),
            unread = json.optInt("unread"),
            madeAt = json.optLong("at"),
        )
    }.getOrNull()

    /** The widget is drawn: makes sure « À faire » looks at the mails, which writes the brief again. */
    fun prepare(context: Context) {
        MailTodo.init(context)
        MailTodo.refreshSoon()
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private class Fact(val kind: Kind, val mail: MessageListItem, val line: String, val sentence: String, val action: Action)

    /** Called by « À faire » after each look at the inbox, on its own thread. */
    internal fun update(context: Context, todo: List<MailTodo.Item>, inbox: List<Pair<MessageListItem, MailCategory>>) {
        val now = System.currentTimeMillis()
        val facts = mutableListOf<Fact>()
        todo.forEach { item -> factOf(item)?.let { facts += it } }
        inbox.filter { (mail, category) ->
            category == MailCategory.PARCELS && !mail.isRead && now - mail.messageDate < PARCEL_DAYS * TodoRules.DAY_MS
        }.take(2).forEach { (mail, _) -> facts += parcelOf(mail) }
        val unread = inbox.count { !it.first.isRead }
        val promos = inbox.count { (mail, category) -> !mail.isRead && category == MailCategory.PROMO }
        val people = inbox.count { (mail, category) -> !mail.isRead && category == MailCategory.PEOPLE }

        val chosen = pick(facts)
        val actions = chosen.distinctBy { it.action.reference }.take(MAX_ACTIONS).map { it.action }
        val template = templateOf(chosen, unread, promos, people)
        // Seuls les faits comptent : un nouveau mail sans rien à faire ne fait pas réécrire le texte par l'IA.
        val factLines = chosen.joinToString("\n") { "- ${it.line}" } +
            if (promos > 0) "\n- Le reste du courrier non lu, ce sont des publicités rangées à part" else ""
        val signature = Integer.toHexString(factLines.hashCode())
        val p = prefs(context)
        val aiText = p.getString(AI_KEY + signature, null)
        val brief = Brief(aiText ?: template, aiText != null, actions, promos, unread, now)
        save(context, brief)
        // Un texte refusé reviendrait identique : il n'est pas redemandé tant que les faits ne changent pas.
        val isRefused = p.getString(KEY_REFUSED, null) == signature
        if (aiText == null && !isRefused && chosen.isNotEmpty() && MailAi.isActive) {
            pending = signature to factLines
            askAiSoon(context, 0L)
        }
    }

    /** One fact of each kind first, the most pressing first, then the others. */
    private fun pick(facts: List<Fact>): List<Fact> {
        val first = Kind.entries.mapNotNull { kind -> facts.firstOrNull { it.kind == kind } }
        return (first + facts).distinct().take(MAX_FACTS)
    }

    private fun nameOf(mail: MessageListItem): String =
        mail.displayName.toString().trim().ifEmpty { mail.displayAddress?.address.orEmpty() }.cut(40)

    private fun shortSubject(mail: MessageListItem): String = mail.subject.orEmpty().trim().cut(60)

    private fun day(time: Long): String = SimpleDateFormat("d MMM", Locale.FRENCH).format(Date(time))

    private fun hour(time: Long): String = SimpleDateFormat("H'h'mm", Locale.FRENCH).format(Date(time))

    private fun factOf(item: MailTodo.Item): Fact? {
        val mail = item.mail
        val name = nameOf(mail)
        val fact = item.fact
        val ref = mail.messageReference.toIdentityString()
        val due = fact.due?.let(::day)
        return when (fact.kind) {
            TodoKind.REPLY -> Fact(
                Kind.REPLY,
                mail,
                "$name attend une réponse (objet : « ${shortSubject(mail)} »)",
                "$name attend **ta réponse**.",
                Action(Kind.REPLY, "Répondre", "à $name", ref),
            )

            TodoKind.PAY -> {
                val amount = fact.amount.trim()
                val words = buildString {
                    append(name)
                    append(" : ")
                    append(if (amount.isNotEmpty()) "**$amount** à payer" else "facture à payer")
                    if (due != null) append(" avant le **$due**")
                }
                Fact(
                    Kind.PAY,
                    mail,
                    words.replace("**", ""),
                    "$words.",
                    Action(Kind.PAY, "Payer", listOf(name, amount).filter { it.isNotEmpty() }.joinToString(" · "), ref),
                )
            }

            TodoKind.MEETING -> {
                val time = fact.due?.let { if (fact.hasTime) "le ${day(it)} à ${hour(it)}" else "le ${day(it)}" }
                val what = fact.what.trim().ifEmpty { shortSubject(mail) }
                val words = "Rendez-vous${time?.let { " $it" }.orEmpty()} : $what ($name)"
                Fact(
                    Kind.MEETING,
                    mail,
                    words,
                    "Rendez-vous${time?.let { " **$it**" }.orEmpty()} avec $name.",
                    Action(Kind.MEETING, "Rendez-vous", time?.removePrefix("le ") ?: name, ref),
                )
            }
        }
    }

    private fun parcelOf(mail: MessageListItem): Fact {
        val name = nameOf(mail)
        return Fact(
            Kind.PARCEL,
            mail,
            "Colis annoncé par $name (objet : « ${shortSubject(mail)} »)",
            "Un **colis** est annoncé par $name.",
            Action(Kind.PARCEL, "Suivre", "le colis $name", mail.messageReference.toIdentityString()),
        )
    }

    private fun templateOf(facts: List<Fact>, unread: Int, promos: Int, people: Int): String {
        if (facts.isEmpty()) {
            return when {
                unread == 0 -> "Tout est lu. Rien ne t'attend dans ton courrier."
                people == 0 -> "Rien d'urgent : $unread non lus, et aucun d'une vraie personne."
                else -> "Rien d'urgent : $unread non lus, dont $people de vraies personnes."
            }
        }
        val sentences = facts.distinctBy { it.kind }.take(3).map { it.sentence }.toMutableList()
        if (promos > 0) sentences += if (promos == 1) "Le reste, c'est une pub." else "Le reste, c'est de la pub."
        return sentences.joinToString(" ")
    }

    private fun save(context: Context, brief: Brief) {
        val old = read(context)
        if (old != null && old.copy(madeAt = 0L) == brief.copy(madeAt = 0L)) return
        val json = JSONObject()
            .put("text", brief.text)
            .put("ai", brief.byAi)
            .put("promos", brief.promos)
            .put("unread", brief.unread)
            .put("at", brief.madeAt)
            .put(
                "actions",
                JSONArray().apply {
                    brief.actions.forEach { a ->
                        put(
                            JSONObject().put("kind", a.kind.name).put("title", a.title).put("detail", a.detail)
                                .put("ref", a.reference),
                        )
                    }
                },
            )
        prefs(context).edit().putString(KEY, json.toString()).apply()
        main.post { synchronized(listeners) { listeners.toList() }.forEach { runCatching { it() } } }
    }

    private fun askAiSoon(context: Context, delay: Long) {
        val app = context.applicationContext
        main.postDelayed({ askAi(app) }, delay)
    }

    private fun askAi(context: Context) {
        if (isAsking) return
        val (signature, facts) = pending ?: return
        isAsking = true
        MailAi.runOnAiThread {
            val started = System.currentTimeMillis()
            val reply = try {
                MailAi.askInBackground(INSTRUCTIONS, facts)
            } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
                Log.w(TAG, "mot du jour : ${e.javaClass.simpleName}")
                null
            } finally {
                isAsking = false
            }
            if (pending?.first != signature) return@runOnAiThread
            val text = reply?.let { clean(it, facts) }
            if (reply == null) {
                // L'IA était occupée ou le téléphone servait : on réessaie plus tard.
                askAiSoon(context, RETRY_MS)
                return@runOnAiThread
            }
            pending = null
            if (text == null) {
                prefs(context).edit().putString(KEY_REFUSED, signature).apply()
                Log.i(TAG, "réponse de l'IA refusée, le texte simple reste")
                AiRegister.add(
                    AiRegister.Kind.INFO,
                    "Mot du jour de l'IA écarté",
                    listOf("Son texte était mal formé ou contenait un chiffre absent de tes mails. Le texte simple reste."),
                    tookMs = System.currentTimeMillis() - started,
                )
                return@runOnAiThread
            }
            AiRegister.add(
                AiRegister.Kind.PROPOSED,
                "Mot du jour écrit pour le widget",
                listOf(text.replace("**", "")) + facts.lines().map { it.removePrefix("- ") },
                tookMs = System.currentTimeMillis() - started,
            )
            val p = prefs(context)
            p.edit().apply {
                p.all.keys.filter { it.startsWith(AI_KEY) }.forEach { remove(it) }
                putString(AI_KEY + signature, text)
            }.apply()
            read(context)?.let { save(context, it.copy(text = text, byAi = true, madeAt = System.currentTimeMillis())) }
        }
    }

    /** The text of the AI, or null when it is too short, too long, or holds a number that is not in the facts. */
    internal fun clean(reply: String, facts: String): String? {
        val text = reply.trim().trim('"', '«', '»', ' ').replace(Regex("\\s+"), " ")
        val plain = text.replace("**", "")
        if (plain.length !in MIN_TEXT..MAX_TEXT) return null
        if (text.contains('\n') || text.startsWith("-") || text.startsWith("* ")) return null
        val numbers = Regex("\\d+").findAll(text).map { it.value }.toList()
        val known = Regex("\\d+").findAll(facts).map { it.value }.toSet()
        if (numbers.any { it !in known }) return null
        // Un gras mal fermé : on garde le texte sans gras.
        return if (text.split("**").size % 2 == 0) plain else text
    }

    private const val INSTRUCTIONS =
        "Tu écris le « mot du jour » d'une application de courrier, en français, en tutoyant la personne. " +
            "À partir de la liste de faits, écris 2 ou 3 phrases courtes, naturelles et chaleureuses, " +
            "300 caractères au plus. Commence par le plus important. Cite seulement les faits de la liste : " +
            "n'invente aucun nom, aucune date, aucun montant, aucun chiffre. Pas de liste, pas de titre, " +
            "pas d'emoji, pas de guillemets autour du texte. Mets entre ** les 2 à 4 mots les plus importants " +
            "(un jour, une échéance, un montant), par exemple : ton colis arrive **demain**. " +
            "Réponds seulement par le texte."
}
