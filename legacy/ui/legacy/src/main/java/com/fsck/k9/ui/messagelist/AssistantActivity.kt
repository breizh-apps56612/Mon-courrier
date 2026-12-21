package com.fsck.k9.ui.messagelist

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.SamplerConfig
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyMedium
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.atom.textfield.TextFieldOutlined
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.common.mail.Flag
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import org.json.JSONObject
import org.koin.android.ext.android.inject

/**
 * The assistant: a conversation with the AI that runs on the phone. It sees a summary of the mailbox and can
 * propose actions (search, sort with a new filter, mark as read, archive, delete). Nothing is done before the
 * person confirms, and every action can be undone: deleted mails wait in the bin until the person empties it.
 */
class AssistantActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val messagingController: MessagingController by inject()
    private val localStores: com.fsck.k9.mailstore.LocalStoreProvider by inject()

    // Commande vocale : la reconnaissance de la parole du téléphone (hors ligne si possible) écrit la question.
    private val voice = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) send(spoken)
    }
    private val main = Handler(Looper.getMainLooper())

    private val entries = mutableStateListOf<ChatEntry>()
    private val busy = mutableStateOf(false)

    // Réponse en train de s'écrire (null tant que l'IA lit), et l'heure où la question est partie.
    private val streaming = mutableStateOf<String?>(null)
    private val askedAt = mutableStateOf(0L)
    private val mailCount = mutableStateOf(0)

    // Conversation en cours dans l'historique, et la fin d'une ancienne conversation reprise.
    private var historyId = System.currentTimeMillis()
    private var recap: String = ""

    // Utilisée seulement sur le fil de l'IA.
    private var conversation: Conversation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Assistant"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(com.fsck.k9.ui.R.string.mon_courrier_navigation_back)
        MailRulesStore(this) // Prépare l'IA et la corbeille d'attente.
        MailAi.assistantActive = true

        if (entries.isEmpty()) entries.add(greeting())
        warmUp()

        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                AssistantScreen(
                    entries = entries,
                    busy = busy.value,
                    streaming = streaming.value,
                    askedAt = askedAt.value,
                    mailCount = mailCount.value,
                    onSend = ::send,
                    onHistory = ::showHistory,
                    onNew = ::newChat,
                    onLive = { startActivity(android.content.Intent(this, AiLiveActivity::class.java)) },
                    onJournal = ::showJournal,
                    onReminders = {
                        Reminders.show(this, InboxSnapshot.items.filter { !DeferredTrash.isHidden(it) })
                    },
                    onUnsubscribe = {
                        Unsubscribe.show(this, InboxSnapshot.items.filter { !DeferredTrash.isHidden(it) }, localStores)
                    },
                    onVoice = ::listen,
                    onDaySummary = ::daySummary,
                    onConfirm = ::confirm,
                    onUndo = ::undo,
                    onCancel = { it.state = ActionState.CANCELLED },
                )
            }
        }
    }

    /** Loads the model and prepares the conversation while the person reads and types. */
    private fun warmUp() {
        val mails = InboxSnapshot.items.filter { !DeferredTrash.isHidden(it) }
        val store = MailRulesStore(this)
        val rules = store.rules()
        val rulesText = store.text
        MailAi.runOnAiThread {
            if (conversation == null) runCatching { newConversation(mails, rules, rulesText) }
        }
    }

    private fun greeting() = ChatEntry(
        fromUser = false,
        text = "Bonjour ! Je tourne sur ton téléphone, rien ne part sur Internet. Je peux chercher des " +
            "mails, te proposer des filtres, les marquer comme lus, les archiver ou les supprimer. " +
<<<<<<< HEAD
            "Je te demande toujours de confirmer, et tout peut être annulé : un mail supprimé attend " +
            "${DeferredTrash.KEEP_DAYS} jours avant de partir vraiment.",
=======
            "Je te demande toujours de confirmer, et tout peut être annulé : un mail supprimé reste dans " +
            "« À supprimer » tant que tu ne la vides pas toi-même.",
>>>>>>> claude/project-thread-n1hyok
    )

    private fun saveHistory() {
        val lines = entries.map { entry ->
            val actions = entry.actions.joinToString("") { "\n→ ${it.title} (${stateLabel(it.state)})" }
            AssistantHistory.Line(entry.fromUser, entry.text + actions)
        }
        val id = historyId
        val context = applicationContext
        Thread { AssistantHistory.save(context, id, lines) }.start()
    }

    private fun stateLabel(state: ActionState) = when (state) {
        ActionState.PROPOSED -> "proposé"
        ActionState.DONE -> "fait"
        ActionState.UNDONE -> "annulé"
        ActionState.CANCELLED -> "laissé de côté"
        ActionState.FAILED -> "échec"
    }

    /** Starts a fresh conversation; the current one stays in the history. */
    private fun newChat() {
        if (busy.value) return
        saveHistory()
        historyId = System.currentTimeMillis()
        recap = ""
        resetConversation()
        entries.clear()
        entries.add(greeting())
    }

    private fun resetConversation() {
        MailAi.runOnAiThread {
            runCatching { conversation?.close() }
            conversation = null
        }
        warmUp()
    }

    private fun showHistory() {
        if (busy.value) return
        val saved = AssistantHistory.all(this)
        if (saved.isEmpty()) {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Historique")
                .setMessage("Aucune conversation pour l'instant. Elles sont gardées ici, sur ton téléphone.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val format = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.FRANCE)
        val labels = saved.map { "${it.title}\n${format.format(java.util.Date(it.updated))}" }.toTypedArray()
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Historique (${saved.size})")
            .setItems(labels) { _, which -> openSaved(saved[which]) }
            .setNegativeButton("Fermer", null)
            .setNeutralButton("Tout effacer") { _, _ ->
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setMessage("Effacer toutes les conversations de l'historique ?")
                    .setPositiveButton("Effacer") { _, _ -> AssistantHistory.clear(this) }
                    .setNegativeButton("Annuler", null)
                    .show()
            }
            .show()
    }

    /** Shows a past conversation. A new question goes on from it: the model gets the end of it as a reminder. */
    private fun openSaved(saved: AssistantHistory.Saved) {
        saveHistory()
        historyId = saved.id
        recap = AssistantHistory.recap(saved.lines)
        resetConversation()
        entries.clear()
        saved.lines.forEach { entries.add(ChatEntry(fromUser = it.fromUser, text = it.text)) }
    }

    /** The summary of the day: the mails of the last 24 hours are given to the model with the question. */
    private fun daySummary() {
        val now = System.currentTimeMillis()
        val rules = MailRulesStore(this).rules()
        val visible = InboxSnapshot.items.filter { !DeferredTrash.isHidden(it) }
        // Rien depuis 24 heures : on résume la semaine plutôt que de ne rien dire.
        val days = if (visible.any { now - it.messageDate < DAY_MS }) 1 else 7
        val period = if (days == 1) "24 heures" else "7 jours"
        val recent = visible.filter { now - it.messageDate < days * DAY_MS }.sortedByDescending { it.messageDate }
        val list = recent.take(30).joinToString("\n") { mail ->
            val sort = MailSorter.sort(mail, rules)
            val flag = if (mail.isRead) "" else "[non lu] "
            "- $flag${mail.displayName} : ${mail.subject.orEmpty().take(80)} (${sort.category.label}/${sort.sub}) — " +
                mail.previewText.replace(Regex("\\s+"), " ").take(80)
        }
        val question = if (recent.isEmpty()) {
            "Fais-moi le résumé du jour. Aucun mail n'est arrivé depuis 7 jours : dis-le simplement."
        } else {
            "Fais-moi le résumé du jour, en 5 lignes au plus : combien de mails depuis $period et par catégorie, " +
                "les importants (vraies personnes, banque, factures à payer, colis) et ce que je dois faire " +
                "aujourd'hui. Pas d'action à proposer.\nMails des derniers $period (${recent.size}) :\n$list"
        }
        send("☀️ Résumé du jour", question)
    }

    private fun listen() {
        if (busy.value) return
        val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(
                android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
            .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Parle à l'assistant")
        try {
            voice.launch(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(this, "Pas de reconnaissance vocale sur ce téléphone.", android.widget.Toast.LENGTH_LONG)
                .show()
        }
    }

    private fun showJournal() {
        val journal = ActionJournal.all(this)
        if (journal.isEmpty()) {
            com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("Journal des actions")
                .setMessage("Aucune action pour l'instant. Tout ce que l'IA ou le ménage font sera noté ici.")
                .setPositiveButton("OK", null)
                .show()
            return
        }
        val format = java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.FRANCE)
        val labels = journal.map { e ->
            val state = when {
                e.undone -> "annulé"
                e.canUndo -> "touche pour annuler"
                else -> "sans annulation"
            }
            "${e.title}\n${format.format(java.util.Date(e.at))} · $state"
        }.toTypedArray()
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Journal des actions")
            .setItems(labels) { _, which ->
                val entry = journal[which]
                if (!entry.canUndo) return@setItems
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setMessage("Annuler « ${entry.title} » ?")
                    .setPositiveButton("Annuler l'action") { _, _ ->
                        ActionJournal.undo(this, entry, messagingController) { ok ->
                            android.widget.Toast.makeText(
                                this,
                                if (ok) "Action annulée." else "Impossible d'annuler cette action.",
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }
                    .setNegativeButton("Garder", null)
                    .show()
            }
            .setPositiveButton("Fermer", null)
            .show()
    }

    override fun onPause() {
        saveHistory()
        super.onPause()
    }

    override fun onDestroy() {
        MailAi.runOnAiThread {
            runCatching { conversation?.close() }
            conversation = null
        }
        MailAi.assistantActive = false
        MailAi.scheduleClose()
        super.onDestroy()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun send(text: String) = send(text, null)

    /** [forModel] replaces the question for the model while the person sees only [text]. */
    private fun send(text: String, forModel: String?) {
        val question = text.trim()
        if (question.isEmpty() || busy.value) return
        entries.add(ChatEntry(fromUser = true, text = question))
        if (forModel == null && (question == InstantAnswers.FILTERS || question == InstantAnswers.CLEANUP)) {
            // Réponse immédiate, calculée sans l'IA.
            val mails = InboxSnapshot.items.filter { !DeferredTrash.isHidden(it) }
            val rules = MailRulesStore(this).rules()
            entries.add(
                if (question == InstantAnswers.FILTERS) {
                    InstantAnswers.filters(mails, rules)
                } else {
                    InstantAnswers.cleanup(mails, rules)
                },
            )
            saveHistory()
            return
        }
        busy.value = true
        streaming.value = null
        askedAt.value = System.currentTimeMillis()
        val mails = InboxSnapshot.items.filter { !DeferredTrash.isHidden(it) }
        mailCount.value = mails.size
        val rules = MailRulesStore(this).rules()
        val rulesText = MailRulesStore(this).text
        MailAi.runOnAiThread {
            val reply = try {
                val current = conversation ?: newConversation(mails, rules, rulesText)
                current.sendStreaming(forModel ?: question) { text -> main.post { streaming.value = text } }
            } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
                // Conversation trop longue ou modèle indisponible : on repart d'une conversation neuve.
                runCatching { conversation?.close() }
                conversation = null
                null
            }
            main.post {
                busy.value = false
                streaming.value = null
                if (reply == null) {
                    entries.add(
                        ChatEntry(
                            fromUser = false,
                            text = "Je n'ai pas réussi à répondre. J'ai repris une conversation neuve : repose ta " +
                                "question, si possible plus courte.",
                        ),
                    )
                } else {
                    entries.add(toEntry(reply, mails, rules))
                }
                saveHistory()
            }
        }
    }

    private fun newConversation(mails: List<MessageListItem>, rules: List<MailRule>, rulesText: String): Conversation {
        val engine = MailAi.engineForAssistant() ?: error("Le modèle n'est pas sur le téléphone")
        val created = engine.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(
                    AssistantPrompt.build(mails, rules, rulesText) +
                        if (recap.isBlank()) "" else "\n\nDébut de cette discussion, à reprendre :\n$recap",
                ),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            ),
        )
        conversation = created
        return created
    }

    private fun toEntry(reply: String, mails: List<MessageListItem>, rules: List<MailRule>): ChatEntry {
        val actions = mutableListOf<ProposedAction>()
        val text = StringBuilder()
        reply.lines().forEach { line ->
            val match = actionLine.find(line.replace("`", ""))
            val json = match?.groupValues?.get(1)?.let { runCatching { JSONObject(it) }.getOrNull() }
            if (json == null) {
                text.appendLine(line)
            } else {
                AssistantActions.fromJson(json, mails, rules)?.let { actions.add(it) }
            }
        }
        val shown = text.toString().replace(Regex("\n{3,}"), "\n\n").trim()
        return ChatEntry(fromUser = false, text = shown.ifBlank { "Voici ce que je propose :" }, actions = actions)
    }

    private fun confirm(action: ProposedAction) {
        if (action.state != ActionState.PROPOSED) return
        try {
            when (action.kind) {
                ActionKind.SEARCH -> Unit
                ActionKind.RULE -> {
                    val store = MailRulesStore(this)
                    val line = action.ruleLine ?: return
                    store.text = (listOf(line) + store.text.lines().filter { it.isNotBlank() }).joinToString("\n")
                    MailCategoryHub.notifyRulesChanged()
                    val id = ActionJournal.add(this, ActionJournal.Kind.RULE, "Filtre : $line", rule = line)
                    action.undo = {
                        ActionJournal.removeRule(this, line)
                        ActionJournal.markUndone(this, id)
                    }
                }
                ActionKind.MARK_READ -> {
                    setRead(action.mails, true)
                    val id = ActionJournal.add(
                        this,
                        ActionJournal.Kind.MARK_READ,
                        "${action.mails.size} mails marqués comme lus",
                        refs = action.mails.map { it.messageReference.toIdentityString() },
                    )
                    action.undo = {
                        setRead(action.mails, false)
                        ActionJournal.markUndone(this, id)
                    }
                }
                ActionKind.ARCHIVE -> {
                    messagingController.archiveMessages(action.mails.map { it.messageReference })
                    ActionJournal.add(this, ActionJournal.Kind.ARCHIVE, "${action.mails.size} mails archivés")
                    action.undo = null
                }
                ActionKind.DELETE -> {
                    val keys = DeferredTrash.add(action.mails)
                    val id = ActionJournal.add(
                        this,
                        ActionJournal.Kind.DELETE,
                        "${action.mails.size} mails mis à supprimer",
                        refs = keys,
                    )
                    action.undo = {
                        DeferredTrash.restore(keys)
                        ActionJournal.markUndone(this, id)
                    }
                }
            }
            action.state = ActionState.DONE
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            action.state = ActionState.FAILED
        }
    }

    private fun undo(action: ProposedAction) {
        val undo = action.undo ?: return
        try {
            undo()
            action.state = ActionState.UNDONE
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            action.state = ActionState.FAILED
        }
    }

    private fun setRead(mails: List<MessageListItem>, read: Boolean) {
        mails.groupBy { it.messageReference.accountId }.forEach { (accountId, list) ->
            messagingController.setFlag(accountId, list.map { it.databaseId }, Flag.SEEN, read)
        }
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        val actionLine = Regex("""ACTION\s*:?\s*(\{.*\})""")
    }
}

internal enum class ActionKind { SEARCH, RULE, MARK_READ, ARCHIVE, DELETE }

internal enum class ActionState { PROPOSED, DONE, UNDONE, CANCELLED, FAILED }

/** An action proposed by the assistant, shown as a card the person confirms. */
internal class ProposedAction(
    val kind: ActionKind,
    val title: String,
    val mails: List<MessageListItem> = emptyList(),
    val ruleLine: String? = null,
) {
    var state by mutableStateOf(if (kind == ActionKind.SEARCH) ActionState.DONE else ActionState.PROPOSED)
    var undo: (() -> Unit)? = null
}

internal data class ChatEntry(
    val fromUser: Boolean,
    val text: String,
    val actions: List<ProposedAction> = emptyList(),
)

@Composable
private fun AssistantScreen(
    entries: List<ChatEntry>,
    busy: Boolean,
    streaming: String?,
    askedAt: Long,
    mailCount: Int,
    onSend: (String) -> Unit,
    onHistory: () -> Unit,
    onNew: () -> Unit,
    onLive: () -> Unit,
    onJournal: () -> Unit,
    onReminders: () -> Unit,
    onUnsubscribe: () -> Unit,
    onVoice: () -> Unit,
    onDaySummary: () -> Unit,
    onConfirm: (ProposedAction) -> Unit,
    onUndo: (ProposedAction) -> Unit,
    onCancel: (ProposedAction) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size, busy, streaming?.length?.div(80)) {
        if (entries.isNotEmpty()) listState.animateScrollToItem(entries.size - 1 + if (busy) 1 else 0)
    }
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pill("🕘 Historique", filled = false, onClick = onHistory)
                Pill("＋ Nouvelle", filled = false, onClick = onNew)
                Pill("👁 IA en direct", filled = false, onClick = onLive)
                Pill("📜 Journal", filled = false, onClick = onJournal)
                Pill("⏰ Rappels", filled = false, onClick = onReminders)
                Pill("📭 Désabonnement", filled = false, onClick = onUnsubscribe)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            ) {
                items(entries) { entry -> Bubble(entry, onConfirm, onUndo, onCancel) }
                if (busy) {
                    item { LiveReply(streaming, askedAt, mailCount) }
                }
            }
            if (!busy) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Pill("☀️ Résumé du jour", filled = false, onClick = onDaySummary)
                    listOf(
                        InstantAnswers.FILTERS,
                        InstantAnswers.CLEANUP,
                        "D'autres idées de filtres ?",
                        "Résume mes mails non lus",
                    ).forEach { idea -> Pill(idea, filled = false) { onSend(idea) } }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextFieldOutlined(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    label = "Écris à l'assistant",
                )
                Pill("🎤", filled = false, onClick = onVoice)
                Pill("Envoyer", filled = !busy && input.isNotBlank()) {
                    if (!busy && input.isNotBlank()) {
                        onSend(input)
                        input = ""
                    }
                }
            }
        }
    }
}

@Composable
private fun Bubble(
    entry: ChatEntry,
    onConfirm: (ProposedAction) -> Unit,
    onUndo: (ProposedAction) -> Unit,
    onCancel: (ProposedAction) -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (entry.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (entry.fromUser) BoltTheme.colors.primaryContainer else BoltTheme.colors.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextBodyMedium(
                text = entry.text,
                color = if (entry.fromUser) BoltTheme.colors.onPrimaryContainer else BoltTheme.colors.onSurface,
            )
            entry.actions.forEach { action -> ActionCard(action, onConfirm, onUndo, onCancel) }
        }
    }
}

@Composable
private fun ActionCard(
    action: ProposedAction,
    onConfirm: (ProposedAction) -> Unit,
    onUndo: (ProposedAction) -> Unit,
    onCancel: (ProposedAction) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(BoltTheme.colors.surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TextLabelLarge(text = action.title)
        action.mails.take(5).forEach { mail ->
            TextBodySmall(
                text = "• ${mail.displayName} : ${mail.subject.orEmpty().take(60)}",
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
        if (action.mails.size > 5) {
            TextBodySmall(text = "… et ${action.mails.size - 5} autres", color = BoltTheme.colors.onSurfaceVariant)
        }
        val canAct = action.kind == ActionKind.RULE || action.mails.isNotEmpty()
        when (action.state) {
            ActionState.PROPOSED -> if (canAct) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(confirmLabel(action.kind), filled = true) { onConfirm(action) }
                    Pill("Non merci", filled = false) { onCancel(action) }
                }
            } else {
                TextBodySmall(text = "Aucun mail ne correspond.", color = BoltTheme.colors.onSurfaceVariant)
            }
            ActionState.DONE -> if (action.kind != ActionKind.SEARCH) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextBodySmall(text = doneLabel(action.kind), color = BoltTheme.colors.primary)
                    if (action.undo != null) Pill("Annuler", filled = false) { onUndo(action) }
                }
            }
            ActionState.UNDONE -> TextBodySmall(text = "Annulé.", color = BoltTheme.colors.onSurfaceVariant)
            ActionState.CANCELLED -> TextBodySmall(text = "Laissé de côté.", color = BoltTheme.colors.onSurfaceVariant)
            ActionState.FAILED -> TextBodySmall(text = "Ça n'a pas marché, réessaie.", color = BoltTheme.colors.error)
        }
    }
}

private fun confirmLabel(kind: ActionKind) = when (kind) {
    ActionKind.RULE -> "Ajouter le filtre"
    ActionKind.MARK_READ -> "Marquer comme lus"
    ActionKind.ARCHIVE -> "Archiver"
    ActionKind.DELETE -> "Supprimer"
    ActionKind.SEARCH -> "OK"
}

private fun doneLabel(kind: ActionKind) = when (kind) {
    ActionKind.RULE -> "Filtre ajouté."
    ActionKind.MARK_READ -> "Marqués comme lus."
    ActionKind.ARCHIVE -> "Archivés : ils sont dans le dossier Archives."
    ActionKind.DELETE -> "Mis dans « À supprimer » : rien n'est effacé tant que tu ne la vides pas."
    ActionKind.SEARCH -> ""
}

@Composable
private fun Pill(text: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (filled) BoltTheme.colors.primary else BoltTheme.colors.surfaceContainerHighest)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        TextLabelLarge(text = text, color = if (filled) BoltTheme.colors.onPrimary else BoltTheme.colors.onSurface)
    }
}

/** The answer while it is being written, with the step the assistant is at. */
@Composable
private fun LiveReply(streaming: String?, askedAt: Long, mailCount: Int) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(500)
        }
    }
    val seconds = ((now - askedAt) / 1000).coerceAtLeast(0)
    Column(
        modifier = Modifier
            .widthIn(max = 340.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(BoltTheme.colors.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val reading = streaming.isNullOrEmpty()
        TextBodySmall(
            text = (if (reading) "● " else "✓ ") + "Je relis ta boîte ($mailCount mails) et ta question",
            color = if (reading) BoltTheme.colors.primary else BoltTheme.colors.onSurfaceVariant,
        )
        TextBodySmall(
            text = (if (reading) "○ " else "● ") + "J'écris ma réponse" + " · $seconds s",
            color = if (reading) BoltTheme.colors.onSurfaceVariant else BoltTheme.colors.primary,
        )
        if (!reading) {
            val shown = streaming.orEmpty().lines().joinToString("\n") { line ->
                if (line.contains("ACTION")) "⚙ Je prépare une action à te proposer…" else line
            }.trim()
            TextBodyMedium(text = "$shown▌", color = BoltTheme.colors.onSurface)
        } else if (seconds > 3) {
            TextBodySmall(
                text = "La première réponse peut prendre une vingtaine de secondes.",
                color = BoltTheme.colors.onSurfaceVariant,
            )
        }
    }
}
