package com.fsck.k9.ui.messagelist

import android.content.Context
import android.util.Log
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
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
    private const val BATCH = 4
    private const val MAX_FACTS = 5
    private const val ANSWER_MIN = 4L

    private val lock = Any()
    private var cards: LinkedHashMap<String, MailCard>? = null

    private val isWriting = AtomicBoolean()

    /** True while a pass is reading the mails, here or while the phone charges. */
    val isBusy: Boolean get() = isWriting.get()

    // Un fichier manquant a déjà été cherché une fois depuis l'ouverture de l'appli : pas de boucle.
    private val lookedAgain = mutableSetOf<String>()

    /** A mail with the drawer it is in. */
    class Filed(val mail: MessageListItem, val conclusion: Conclusion, val sentence: String)

    /** What is in the drawers, the newest first, and how many mails are still to be read. */
    class Drawers(val filed: List<Filed>, val left: Int)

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
        // La charge et l'écran des tiroirs peuvent le demander en même temps : un seul passage à la fois.
        if (!isWriting.compareAndSet(false, true)) return false
        return try {
            writeAll(context, until, stopped)
        } finally {
            isWriting.set(false)
        }
    }

    private fun writeAll(context: Context, until: Long, stopped: () -> Boolean): Boolean {
        val mails = LocalMails.loadEverywhere()
        if (mails.isEmpty()) return false
        val known = loaded(context)
        forgetGone(context, mails)
        addNumbers(context, mails)
        val rules = MailRulesStore(context).rules()
        // Les documents d'abord, les pubs à la fin : les tiroirs servent dès les premières minutes.
        val queue = ArrayDeque(
            mails.filter { mail -> synchronized(lock) { isToRead(keyOf(mail), known) } && !ScamStore.isSuspicious(mail) }.sortedBy { mail ->
                when {
                    mail.hasAttachments -> 0
                    MailSorter.sort(mail, rules).category == MailCategory.PROMO -> 2
                    else -> 1
                }
            },
        )
        while (queue.isNotEmpty()) {
            if (stopped() || System.currentTimeMillis() >= until || !MailAi.isActive || !MailAi.mayKeepSorting()) break
            val batch = List(minOf(BATCH, queue.size)) { queue.removeFirst() }
            if (!writeBatch(context, batch, rules)) {
                Log.i(TAG, "fiches : interrompues, reste ${queue.size + batch.size}")
                return false
            }
        }
        Log.i(TAG, "fiches : ${synchronized(lock) { known.size }} écrites, reste ${queue.size}")
        return queue.isNotEmpty()
    }

    private fun isToRead(key: String, known: Map<String, MailCard>): Boolean {
        val conclusion = known[key]?.conclusion ?: return true
        return conclusion.missing > 0 && !conclusion.byHand && lookedAgain.add(key)
    }

    /** False when the AI was stopped or failed: these mails are asked again the next time. */
    private fun writeBatch(context: Context, batch: List<MessageListItem>, rules: List<MailRule>): Boolean {
        val texts = LocalMails.fullTexts(batch.map { it.messageReference.toIdentityString() }.toSet())
        fun textOf(mail: MessageListItem) = texts[mail.messageReference.toIdentityString()] ?: mail.previewText
        val notes = batch.associateWith { mail -> runCatching { FileMemory.texts(context, mail) }.getOrDefault(emptyList()) }
        val started = System.currentTimeMillis()
        val question = DrawerRules.question(
            batch.map { DrawerRules.describe(it.displayName.toString(), it.subject.orEmpty(), textOf(it), DrawerRules.written(notes.getValue(it))) },
        )
        val said = DrawerRules.parse(ask(question) ?: return false, batch.size)
        val written = batch.mapIndexed { index, mail ->
            val text = "${mail.subject.orEmpty()}\n${textOf(mail)}"
            val sentence = said[index]?.sentence.orEmpty().ifEmpty { MailInsight.sentence(mail.messageReference.toIdentityString()) ?: get(context, mail)?.sentence.orEmpty() }
            // Les sommes et les dates sont lues par le code : le petit modèle se trompe parfois en les recopiant.
            keyOf(mail) to MailCard(
                sentence, MailFacts.amounts(text).take(MAX_FACTS), MailFacts.dates(text).take(MAX_FACTS), MailFacts.numbers(text).take(MAX_FACTS),
                conclude(mail, said[index], textOf(mail), notes.getValue(mail), rules),
            )
        }
        val kept = synchronized(lock) {
            // Ce que la personne a rangé pendant ce temps reste comme elle l'a voulu.
            written.filter { (key, _) -> cards?.get(key)?.conclusion?.byHand != true }.also { cards?.putAll(it) }
        }
        file(context).appendText(kept.joinToString("") { (key, card) -> encode(key, card) + "\n" })
        AiRegister.add(
            AiRegister.Kind.READ,
            if (batch.size == 1) "1 mail lu et rangé dans un tiroir" else "${batch.size} mails lus et rangés dans les tiroirs",
            batch.zip(written) { mail, (_, card) ->
                "${mail.displayName.toString().cut(40)} : ${card.sentence.ifEmpty { "l'IA n'a pas su résumer ce mail" }} (${card.conclusion?.drawer?.label})"
            },
            tookMs = System.currentTimeMillis() - started,
        )
        return true
    }

    /** What is kept of a mail: [said] is the answer of the AI, null when it has not read it. */
    private fun conclude(mail: MessageListItem, said: DrawerRules.Said?, text: String, notes: List<FileNote>, rules: List<MailRule>): Conclusion {
        // Un bulletin que la personne envoie à sa banque n'est pas un salaire de plus.
        if (mail.folderId == mail.account.sentFolderId) return Conclusion(Drawer.OTHER, mail.displayName.toString())
        return DrawerRules.settle(
            said, mail.displayName.toString(), mail.subject.orEmpty(), text, DrawerRules.written(notes), DrawerRules.missing(notes),
            isAd = MailSorter.sort(mail, rules).category == MailCategory.PROMO, isScam = ScamStore.isSuspicious(mail),
        )
    }

    /**
     * Everything that is in the drawers. A pay slip already read by the app is there at once, even before the AI has read
     * the mail that brought it. Blocking.
     */
    fun drawers(context: Context): Drawers {
        val rules = MailRulesStore(context).rules()
        var left = 0
        val filed = LocalMails.loadEverywhere().filter { !ScamStore.isSuspicious(it) }.mapNotNull { mail ->
            val card = get(context, mail)
            if (card?.conclusion == null) left++
            conclusionOf(context, mail, rules)?.let { Filed(mail, it, card?.sentence.orEmpty()) }
        }
        return Drawers(filed, left)
    }

    /** What is kept of this mail, or of its pay slip alone when the AI has not read the mail yet. Blocking. */
    fun conclusionOf(context: Context, mail: MessageListItem, rules: List<MailRule>): Conclusion? = get(context, mail)?.conclusion
        ?: FileMemory.of(context, mail).takeIf { it.isNotEmpty() }
            ?.let { conclude(mail, null, mail.previewText, it, rules) }?.takeIf { it.drawer == Drawer.SALARY && it.sure }

    /** Every mail and every file is read again. What the person corrected stays as they said. Blocking. */
    fun restart(context: Context) {
        val all = loaded(context)
        synchronized(lock) {
            all.entries.forEach { if (it.value.conclusion?.byHand != true) it.setValue(it.value.copy(conclusion = null)) }
            lookedAgain.clear()
            file(context).writeText(all.entries.joinToString("") { (key, card) -> encode(key, card) + "\n" })
        }
        FileMemory.clear(context)
    }

    /** The person puts this mail elsewhere, or says what is right: the AI never changes it again. Blocking. */
    fun place(context: Context, mail: MessageListItem, conclusion: Conclusion) {
        val all = loaded(context)
        val key = keyOf(mail)
        synchronized(lock) {
            val card = (all[key] ?: MailCard("")).copy(conclusion = conclusion.copy(byHand = true, sure = true))
            all[key] = card
            file(context).appendText(encode(key, card) + "\n")
        }
    }

    private fun ask(question: String): String? {
        var reply: String? = null
        val done = CountDownLatch(1)
        MailAi.runOnAiThread {
            try {
                reply = runCatching { MailAi.askInBackground(DrawerRules.PROMPT, question) }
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
        .put("m", JSONArray(card.amounts)).put("d", JSONArray(card.dates)).put("n", card.numbers?.let { JSONArray(it) })
        .put("c", card.conclusion?.let { encodeOne(it) }).toString()

    private fun encodeOne(one: Conclusion) = JSONObject().put("t", one.drawer.code).put("w", one.who).put("a", one.amount?.toPlainString()).put("q", one.quote)
        .put("m", one.month).put("p", one.proof).put("s", one.sure).put("h", one.byHand).put("x", one.missing)

    private fun conclusion(json: JSONObject): Conclusion? {
        val drawer = Drawer.entries.firstOrNull { it.code == json.getString("t") } ?: return null
        return Conclusion(
            drawer, json.getString("w"), json.optString("a").toBigDecimalOrNull(), json.getString("q"), json.getString("m"), json.getString("p"),
            json.getBoolean("s"), json.getBoolean("h"), json.getInt("x"),
        )
    }

    private fun decode(line: String): Pair<String, MailCard> {
        val json = JSONObject(line)
        fun list(name: String) = json.getJSONArray(name).let { array -> List(array.length()) { array.getString(it) } }
        return json.getString("k") to MailCard(json.getString("s"), list("m"), list("d"), if (json.has("n")) list("n") else null, json.optJSONObject("c")?.let { conclusion(it) })
    }
}
