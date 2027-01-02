package com.fsck.k9.ui.messagelist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/**
 * What the person said decides, not what the small model made of it: « rappelle-moi… lundi à 9 h » is a reminder at that
 * moment, even when the AI wrote an answer to send, or another day. No Android code here, so it can be tested.
 */
internal object AssistantSaid {
    private val reminder = Regex("\\b(rappelle[- ]moi|me rappeler|rappels?)\\b")

    // « Rappelle-moi ce que Paul voulait » : une question, pas un rappel.
    private val asksAgain = Regex("\\b(rappelle[- ]moi|me rappeler) (ce|quand|qui|ou|comment|quel|quels|quelle|quelles|combien|pourquoi)\\b")
    private val aboutMail = Regex("\\b(mails?|courriels?|e-mails?|messages? (a|au|aux|pour)|envoi\\w*|envoy\\w*|repon\\w*|transf\\w*)\\b|@")
    private val writes = Regex("\\b(ecri\\w*|redige\\w*|prepare\\w*|repon\\w*|envoi\\w*|envoy\\w*)\\b")
    private val reminding = setOf("rappeler", "rappel", "plus_tard")
    private const val MIN_TEXT = 20

    /** The moment of the reminder asked for, null when it is not one or when the moment is not clear. [event] : see [AssistantDates.at]. */
    fun reminderAt(question: String, now: Long, event: Long?): Long? {
        val plain = TodoRules.plain(question)
        if (!reminder.containsMatchIn(plain) || asksAgain.containsMatchIn(plain)) return null
        return AssistantDates.at(question, now, event)
    }

    /**
     * The text and the action lines of the AI, made to agree with the [question]. [isTalkingOfMail] tells whether the mail is
     * already known from the conversation.
     */
    fun correct(said: String, orders: List<JSONObject>, question: String, at: Long?, isTalkingOfMail: Boolean): Pair<String, List<JSONObject>> {
        val plain = TodoRules.plain(question)
        if (at != null) {
            val named = orders.firstOrNull { it.optString("action") in reminding }
                ?: orders.firstOrNull { it.optString("de").isNotBlank() || it.optString("objet").isNotBlank() || isTalkingOfMail }
                ?: return said to orders
            val card = JSONObject().put("action", "rappeler").put("quand", SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.FRANCE).format(Date(at)))
            listOf("de", "objet").forEach { key -> named.optString(key).takeIf { it.isNotBlank() }?.let { card.put(key, it) } }
            // Un mail à écrire en plus du rappel reste seulement s'il a été demandé.
            return said to orders.filter { it !== named && (writes.containsMatchIn(plain) || it.optString("action") !in setOf("ecrire", "repondre")) } + card
        }
        // « Écris-moi un petit mot pour… » : un texte à lire, pas un mail à envoyer.
        val texts = orders.filter { it.optString("action") == "ecrire" && '@' !in it.optString("a") && !aboutMail.containsMatchIn(plain) }
        val written = texts.map { it.optString("texte").trim() }.filter { it.isNotEmpty() && it !in said }
        if (texts.isEmpty() || (written.isEmpty() && said.length < MIN_TEXT)) return said to orders
        return (listOf(said) + written).filter { it.isNotBlank() }.joinToString("\n\n") to orders - texts.toSet()
    }
}
