package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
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
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.activity.compose.MessageActions
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import org.json.JSONObject

/**
 * « Le gardien des contrats »: watches by itself the mails that announce the end of a free trial, a renewal or a price
 * rise (see [ContractRules]), warns in time and prepares the letter. The AI reads each of these mails when the phone is
 * quiet, also those the words did not recognise. Nothing is sent: the person reads the letter and sends it.
 */
internal object ContractGuard {
    private const val TAG = "MonCourrierContrats"
    private const val PREFS = "mon_courrier_contrats"
    private const val READ = "lu_"
    private const val DONE = "fait_"
    private const val KEEP_DAYS = 500
    private const val WAIT_AI_MS = 12 * 3_600_000L
    private const val URGENT_DAYS = 3
    private const val SUBJECT = 80

    private class Candidate(val mail: StoryMail, val source: TodoSource, val rule: ContractFact?)

    private val main = Handler(Looper.getMainLooper())
    private var prefs: SharedPreferences? = null
    private var appContext: Context? = null

    @Volatile
    private var candidates: List<Candidate> = emptyList()

    /** The announcements the person has not settled, the nearest first. For the screens. */
    var open: List<Contract> by mutableStateOf(emptyList())
        private set

    /** Called by « À faire » after each look at the mails, on its own thread. */
    fun update(context: Context) {
        appContext = context.applicationContext
        val p = prefs ?: context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).also { prefs = it }
        val now = System.currentTimeMillis()
        val letters = MailStories.letters.map { it to false } + MailStories.contractAds.map { it to true }
        candidates = letters.mapNotNull { (mail, isAd) ->
            val source = ContractRules.sourceOf(mail, isAd)
            val rule = ContractRules.find(source)
            if (rule == null && !ContractRules.mayMatter(source)) null else Candidate(mail, source, rule)
        }
        val known = candidates.mapTo(HashSet()) { READ + it.mail.ref }
        val old = p.all.filter { (key, value) ->
            (key.startsWith(READ) && known.isNotEmpty() && key !in known) ||
                (key.startsWith(DONE) && now - ((value as? Long) ?: 0L) > KEEP_DAYS * TodoRules.DAY_MS)
        }.keys
        if (old.isNotEmpty()) p.edit().apply { old.forEach { remove(it) } }.apply()
        publish()
        questions.go()
    }

    @Synchronized
    private fun publish() {
        val context = appContext ?: return
        val p = prefs ?: return
        val now = System.currentTimeMillis()
        val found = candidates.mapNotNull { candidate ->
            val answer = p.getString(READ + candidate.mail.ref, null)
            val fact = if (answer == null) candidate.rule else decode(answer)
            fact?.let { Contract(candidate.mail, it) to (answer != null) }
        }.filter { (contract, _) -> ContractRules.isCurrent(contract, now) && !p.contains(DONE + contract.key) }
            // Le mail le plus récent d'une même annonce fait foi.
            .sortedByDescending { it.first.mail.sent }.distinctBy { it.first.key }
        val heralds = found.map { (contract, isRead) ->
            // L'IA écarte les fausses alertes : une annonce qu'elle n'a pas encore lue attend, sauf si le temps presse.
            val isUrgent = (contract.fact.at ?: Long.MAX_VALUE) - now < URGENT_DAYS * TodoRules.DAY_MS
            val wait = if (isRead || isUrgent || !MailAi.isActive) 0L else WAIT_AI_MS
            heraldOf(contract, now, ContractRules.ringAt(contract, now + wait))
        }
        Heralds.plan(context, Heralds.Owner.CONTRACT, heralds)
        val shown = found.map { it.first }.sortedBy { it.fact.at ?: 0L }
        main.post { open = shown }
        Log.i(TAG, "${candidates.size} mails de contrats, ${shown.size} annonces")
    }

    private fun heraldOf(contract: Contract, now: Long, at: Long) = Herald(
        key = "contrat|${contract.key}",
        at = at,
        until = (contract.fact.at ?: (now + TodoRules.DAY_MS)) + TodoRules.DAY_MS,
        title = ContractRules.sentence(contract),
        lines = ContractRules.details(contract, at).ifEmpty { listOf(contract.mail.subject.cut(SUBJECT)) },
        ref = contract.mail.ref,
        contract = true,
    )

    /** « Je garde » and « C'est fait »: not shown again. */
    fun settle(contract: Contract) {
        prefs?.edit()?.putLong(DONE + contract.key, System.currentTimeMillis())?.apply()
        main.post { open = open.filter { it.key != contract.key } }
        MailTodo.refreshSoon()
    }

    /** The AI writes the letter, the person reads it in the usual writing screen. */
    fun write(context: Context, contract: Contract) {
        val mail = contract.mail
        val reference = MessageReference.parse(mail.ref) ?: return
        if (MailAi.isModelReady) {
            QuickReplyDialog.write(
                context, reference, mail.sender, "", mail.subject, TodoRules.ownText(mail.text),
                ContractRules.letterIdea(contract), title = "résilier ${mail.sender.cut(NAME)}",
            )
        } else {
            context.startActivity(
                MessageActions.getActionReplyIntent(context, reference)
                    .putExtra(MessageCompose.EXTRA_AI_DRAFT, ContractRules.simpleLetter(contract)),
            )
        }
    }

    private val questions = QuietQuestions {
        val p = prefs
        candidates.firstOrNull { p != null && !p.contains(READ + it.mail.ref) }?.let { candidate ->
            QuietQuestions.Question(ContractRules.PROMPT, ContractRules.question(candidate.source, candidate.mail.sender)) { reply, tookMs ->
                val fact = ContractRules.merge(reply, candidate.source, candidate.rule)
                p?.edit()?.putString(READ + candidate.mail.ref, encode(fact))?.apply()
                val contract = fact?.let { Contract(candidate.mail, it) }
                AiRegister.add(
                    if (contract == null) AiRegister.Kind.READ else AiRegister.Kind.PROPOSED,
                    "Contrat vérifié : ${candidate.mail.sender}, « ${candidate.mail.subject.cut(SUBJECT)} »",
                    contract?.let { listOf(ContractRules.sentence(it)) + ContractRules.details(it, System.currentTimeMillis()) }
                        ?: listOf("Rien à surveiller dans ce mail."),
                    ref = candidate.mail.ref,
                    tookMs = tookMs,
                )
                publish()
            }
        }
    }

    private fun encode(fact: ContractFact?): String = JSONObject().apply {
        if (fact == null) return@apply
        put("k", fact.kind.name).put("at", fact.at ?: 0L).put("n", fact.noticeDays).put("old", fact.oldPrice).put("new", fact.newPrice)
    }.toString()

    private fun decode(value: String): ContractFact? = runCatching {
        val json = JSONObject(value)
        if (!json.has("k")) return null
        ContractFact(
            ContractKind.valueOf(json.getString("k")), json.getLong("at").takeIf { it != 0L }, json.getInt("n"),
            json.getString("old"), json.getString("new"),
        )
    }.getOrNull()

    private const val NAME = 30
}

/** The contracts to watch, in « À faire ». */
@Composable
internal fun ContractTiles() {
    val context = LocalContext.current
    ContractGuard.open.forEach { ContractTile(context, it) }
}

@Composable
private fun ContractTile(context: Context, contract: Contract) {
    val contact = ContractRules.contactIn(contract.mail.text)
    val lines = ContractRules.details(contract, System.currentTimeMillis()) + listOf(
        if (contact.isEmpty()) {
            "✉️ Vérifie à qui part la lettre : certaines entreprises ne lisent pas les réponses à leurs mails."
        } else {
            "✉️ Adresse écrite dans le mail : $contact"
        },
    )
    AiTile(
        label = "Le gardien des contrats · ${contract.fact.kind.label}",
        sentence = ContractRules.sentence(contract),
        tint = AiTint.CLOCK,
        actions = listOf(
            AiAction("Résilier", "la lettre est prête à relire", LookIcons.Reply, AiTint.REPLY) { ContractGuard.write(context, contract) },
            AiAction("Mail", "le relire", LookIcons.Next, AiTint.QUIET) {
                MessageReference.parse(contract.mail.ref)
                    ?.let { context.startActivity(MessageHomeActivity.actionDisplayMessageIntent(context, it)) }
            },
            AiAction("Je garde", "ne plus en parler", LookIcons.Check, AiTint.DAY) { ContractGuard.settle(contract) },
        ),
        warning = {
            Column(
                Modifier.fillMaxWidth().background(AiTint.QUIET.pair.background).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { lines.forEach { LookText(it, AiTint.QUIET.pair.content, size = 16, lineHeight = 1.3f) } }
        },
    )
}
