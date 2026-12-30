package com.fsck.k9.ui.messagelist

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * The days ahead, for the widget of Le cadran: the bills, the appointments, the answers awaited and the parcels that
 * have a date. Kept, so that the widget shows them at once even when the app was stopped.
 */
object WidgetDays {
    /** [reference] is the identity string of the mail it opens. */
    data class Event(
        val at: Long,
        val hasTime: Boolean,
        val category: MailCategory,
        val word: String,
        val who: String,
        val reference: String,
    ) {
        /** 0 today, 1 tomorrow. What is late is still to do today. */
        fun day(now: Long): Int = daysFrom(now, at).let { if (category == MailCategory.PARCELS) it else it.coerceAtLeast(0) }

        /** « Demain, 12 h 30 ». */
        fun whenLabel(now: Long): String {
            val shown = if (day(now) == 0) now else at
            return dayWord(now, shown) + if (hasTime) ", ${hourWord(at)}" else ""
        }
    }

    private const val PREFS = "mon_courrier_jours"
    private const val KEY = "jours"
    private const val MAX = 30
    private const val WHO_CHARS = 40

    private val listeners = mutableListOf<() -> Unit>()

    /** The widget listens here: called when the days changed. */
    fun addListener(listener: () -> Unit) {
        synchronized(listeners) { listeners.add(listener) }
    }

    fun read(context: Context): List<Event> = runCatching {
        val stored = prefs(context).getString(KEY, null) ?: return emptyList()
        val array = JSONArray(stored)
        List(array.length()) { index ->
            val json = array.getJSONObject(index)
            Event(
                at = json.getLong("at"),
                hasTime = json.getBoolean("time"),
                category = MailCategory.valueOf(json.getString("category")),
                word = json.getString("word"),
                who = json.getString("who"),
                reference = json.getString("ref"),
            )
        }
    }.getOrDefault(emptyList())

    /** Called with « À faire » and the parcels expected, each time they are read again. */
    internal fun update(context: Context, open: List<MailTodo.Item>, parcels: List<Pair<MessageListItem, Long>>) {
        val dated = open.mapNotNull { item ->
            item.fact.due?.let { eventOf(item.mail, it, item.fact.hasTime, item.fact) }
        }
        val known = dated.mapTo(HashSet()) { it.reference }
        val events = (dated + parcels.map { (mail, at) -> eventOf(mail, at, false, null) }.filter { it.reference !in known })
            .sortedBy { it.at }
            .take(MAX)
        if (events == read(context)) return
        val array = JSONArray()
        events.forEach {
            array.put(
                JSONObject().put("at", it.at).put("time", it.hasTime).put("category", it.category.name)
                    .put("word", it.word).put("who", it.who).put("ref", it.reference),
            )
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
        synchronized(listeners) { listeners.toList() }.forEach { runCatching { it() } }
    }

    private fun eventOf(mail: MessageListItem, at: Long, hasTime: Boolean, fact: TodoFact?) = Event(
        at = at,
        hasTime = hasTime,
        category = dayCategory(fact),
        word = dayEventWord(fact),
        who = mail.displayName.toString().trim().ifEmpty { mail.displayAddress?.address.orEmpty() }.cut(WHO_CHARS),
        reference = mail.messageReference.toIdentityString(),
    )

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** The colour of something that falls on a day of the ring. [fact] is `null` for a parcel. */
internal fun dayCategory(fact: TodoFact?): MailCategory = when (fact?.kind) {
    null -> MailCategory.PARCELS
    TodoKind.PAY -> MailCategory.BANK
    TodoKind.MEETING -> MailCategory.SERVICES
    TodoKind.REPLY -> MailCategory.PEOPLE
}

internal fun dayEventWord(fact: TodoFact?): String = when (fact?.kind) {
    null -> "Ton colis"
    TodoKind.PAY -> fact?.amount.orEmpty().ifBlank { "À payer" }
    TodoKind.MEETING -> "Rendez-vous"
    TodoKind.REPLY -> "Réponse"
}
