package com.fsck.k9.ui.messagelist

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

/**
 * The cards the AI writes about the mails while the phone charges, so the assistant finds a mail by what it is about
 * and not only by its words. A mail the AI has already read for the home screen (see [MailInsight]) is not read again.
 *
 * They hold what the mails say, so they stay on the phone, in a folder that no backup copies.
 */
internal object MailCards {
    private const val TAG = "MonCourrierIA"
    private const val FILE = "mon_courrier_fiches.jsonl"
    private const val BATCH = 5
    private const val MAX_FACTS = 5
    private const val ANSWER_MIN = 4L

    private val lock = Any()
    private var cards: LinkedHashMap<String, MailCard>? = null

    private fun file(context: Context) = File(context.noBackupFilesDir, FILE)

    /** Does not change when the mail goes to another folder. */
    fun keyOf(mail: MessageListItem): String {
        val text = "${mail.displayAddress?.address.orEmpty().lowercase()}\u0000${mail.messageDate}\u0000${mail.subject.orEmpty()}"
        return Integer.toHexString(text.hashCode()) + Integer.toHexString(text.reversed().hashCode())
    }

    private fun loaded(context: Context): LinkedHashMap<String, MailCard> = synchronized(lock) {
        cards ?: LinkedHashMap<String, MailCard>().also { all ->
            // Une ligne abîmée (téléphone éteint pendant l'écriture) est laissée de côté.
            runCatching {
                file(context).takeIf { it.exists() }?.forEachLine { line -> runCatching { decode(line) }.getOrNull()?.let { all += it } }
            }
            cards = all
        }
    }

    /** The card of this mail, or null when the AI has not written it. Blocking the first time. */
    fun get(context: Context, mail: MessageListItem): MailCard? = loaded(context).let { all -> synchronized(lock) { all[keyOf(mail)] } }

    /** Writes cards until [until]. Returns true when some are left to write and the AI can go on. Blocking. */
    fun write(context: Context, until: Long, stopped: () -> Boolean): Boolean {
        val mails = LocalMails.loadEverywhere()
        if (mails.isEmpty()) return false
        val known = loaded(context)
        forgetGone(context, mails)
        addNumbers(context, mails)
        val queue = ArrayDeque(
            mails.filter { mail -> synchronized(lock) { keyOf(mail) !in known } && !ScamStore.isSuspicious(mail) },
        )
        while (queue.isNotEmpty()) {
            if (stopped() || System.currentTimeMillis() >= until || !MailAi.isActive || !MailAi.mayKeepSorting()) break
            val batch = List(minOf(BATCH, queue.size)) { queue.removeFirst() }
            if (!writeBatch(context, batch)) {
                Log.i(TAG, "fiches : interrompues, reste ${queue.size + batch.size}")
                return false
            }
        }
        Log.i(TAG, "fiches : ${synchronized(lock) { known.size }} écrites, reste ${queue.size}")
        return queue.isNotEmpty()
    }

    /** False when the AI was stopped or failed: these mails are asked again the next time. */
    private fun writeBatch(context: Context, batch: List<MessageListItem>): Boolean {
        val texts = LocalMails.fullTexts(batch.map { it.messageReference.toIdentityString() }.toSet())
        fun textOf(mail: MessageListItem) = texts[mail.messageReference.toIdentityString()] ?: mail.previewText
        val sentences = batch.associateWith { MailInsight.sentence(it.messageReference.toIdentityString()).orEmpty() }.toMutableMap()
        val unread = batch.filter { sentences[it].isNullOrEmpty() }
        val started = System.currentTimeMillis()
        if (unread.isNotEmpty()) {
            val question = CardRules.question(unread.map { Triple(it.displayName.toString(), it.subject.orEmpty(), textOf(it)) })
            val reply = ask(question) ?: return false
            CardRules.parse(reply, unread.size).forEachIndexed { index, sentence -> sentences[unread[index]] = sentence }
        }
        val written = batch.map { mail ->
            val text = "${mail.subject.orEmpty()}\n${textOf(mail)}"
            // Les sommes et les dates sont lues par le code : le petit modèle se trompe parfois en les recopiant.
            keyOf(mail) to MailCard(sentences[mail].orEmpty(), MailFacts.amounts(text).take(MAX_FACTS), MailFacts.dates(text).take(MAX_FACTS), MailFacts.numbers(text).take(MAX_FACTS))
        }
        synchronized(lock) { cards?.putAll(written) }
        file(context).appendText(written.joinToString("") { (key, card) -> encode(key, card) + "\n" })
        AiRegister.add(
            AiRegister.Kind.READ,
            if (batch.size == 1) "1 fiche écrite" else "${batch.size} fiches écrites",
            batch.map { "${it.displayName.toString().cut(40)} : ${sentences[it].orEmpty().ifEmpty { "l'IA n'a pas su résumer ce mail" }}" },
            tookMs = System.currentTimeMillis() - started,
        )
        return true
    }

    private fun ask(question: String): String? {
        var reply: String? = null
        val done = CountDownLatch(1)
        MailAi.runOnAiThread {
            try {
                reply = runCatching { MailAi.askInBackground(CardRules.PROMPT, question) }
                    .onFailure { AiRegister.add(AiRegister.Kind.ERROR, "Fiches arrêtées : ${it.javaClass.simpleName}") }
                    .getOrNull()
            } finally {
                done.countDown()
            }
        }
        return if (done.await(ANSWER_MIN, TimeUnit.MINUTES)) reply else null
    }

    /** The card of a mail deleted for good is deleted too. */
    private fun forgetGone(context: Context, mails: List<MessageListItem>) {
        val present = mails.mapTo(HashSet()) { keyOf(it) }
        synchronized(lock) {
            val all = cards ?: return
            if (!all.keys.retainAll(present)) return
            file(context).writeText(all.entries.joinToString("") { (key, card) -> encode(key, card) + "\n" })
        }
    }

    /** The cards written before the numbers were kept get them now: the code reads them, the AI is not needed. */
    private fun addNumbers(context: Context, mails: List<MessageListItem>) {
        val old = mails.filter { mail -> synchronized(lock) { cards?.get(keyOf(mail))?.numbers == null && cards?.containsKey(keyOf(mail)) == true } }
        if (old.isEmpty()) return
        val texts = LocalMails.fullTexts(old.map { it.messageReference.toIdentityString() }.toSet())
        synchronized(lock) {
            val all = cards ?: return
            old.forEach { mail ->
                val text = "${mail.subject.orEmpty()}\n${texts[mail.messageReference.toIdentityString()] ?: mail.previewText}"
                all.computeIfPresent(keyOf(mail)) { _, card -> card.copy(numbers = MailFacts.numbers(text).take(MAX_FACTS)) }
            }
            file(context).writeText(all.entries.joinToString("") { (key, card) -> encode(key, card) + "\n" })
        }
    }

    private fun encode(key: String, card: MailCard) = JSONObject().put("k", key).put("s", card.sentence)
        .put("m", JSONArray(card.amounts)).put("d", JSONArray(card.dates)).put("n", card.numbers?.let { JSONArray(it) }).toString()

    private fun decode(line: String): Pair<String, MailCard> {
        val json = JSONObject(line)
        fun list(name: String) = json.getJSONArray(name).let { array -> List(array.length()) { array.getString(it) } }
        return json.getString("k") to MailCard(json.getString("s"), list("m"), list("d"), if (json.has("n")) list("n") else null)
    }
}
