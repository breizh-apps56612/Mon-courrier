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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import org.koin.android.ext.android.inject

/**
 * The assistant: a conversation with the AI that runs on the phone. It sees a summary of the mailbox and can
 * propose actions (search, sort with a new filter, mark as read, archive, delete). Nothing is done before the
 * person confirms, and every action can be undone: deleted mails wait in the bin until the person empties it.
 */
class AssistantActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val messagingController: MessagingController by inject()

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

    // Ce que l'IA lit pendant l'attente, tel que c'est vraiment.
    private val readingLabel = mutableStateOf("")

    // Conversation en cours dans l'historique, et la fin d'une ancienne conversation reprise.
    private var historyId = System.currentTimeMillis()
    private var recap: String = ""

    // Recherche dans les pièces jointes : l'assistant a demandé quoi chercher, la prochaine phrase est la réponse.
    private var awaitingFileTerms = false

    // Les derniers mails montrés à l'IA, et le texte du mail dont on parle quand l'assistant est ouvert depuis un mail.
    private var memory = AssistantMailFacts.Memory()

    /** Downloads that failed for this question: without a connection, the app does not insist. */
    @Volatile
    private var failedFetches = 0
    private var aboutMail = ""

    // Ce que l'appli a répondu sans l'IA : dit à l'IA avec la question suivante, pour qu'elle garde le fil.
    @Volatile
    private var saidAlone = ""
    private var aboutItem: MessageListItem? = null

    @Volatile
    private var stopped = false
    private val attachments by lazy { AttachmentFiles(this) }
    private val attachmentSearch by lazy { AttachmentSearch(attachments) }

    // Utilisée seulement sur le fil de l'IA.
    private var conversation: Conversation? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Assistant"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(com.fsck.k9.ui.R.string.mon_courrier_navigation_back)
        MailRulesStore(this) // Prépare l'IA et la corbeille d'attente.
        ScamStore.init(this)
        MailAi.takeOver(this)

        // Passer en clair ou en sombre recrée l'écran : la discussion et ses cartes continuent.
        if (savedInstanceState != null) kept?.let(::goOnFrom)
        kept = null
        if (entries.isEmpty()) entries.add(greeting())
        warmUp()
        intent.getStringExtra(EXTRA_MAIL)?.let { if (savedInstanceState == null) talkAbout(it) }

        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                AssistantScreen(
                    entries = entries,
                    busy = busy.value,
                    streaming = streaming.value,
                    askedAt = askedAt.value,
                    readingLabel = readingLabel.value,
                    onSend = ::send,
                    onHistory = ::showHistory,
                    onNew = ::newChat,
                    onLive = {
                        leaveAi()
                        startActivity(android.content.Intent(this, AiLiveActivity::class.java))
                    },
                    onJournal = ::showJournal,
                    onNotes = ::showNotes,
                    onReminders = {
                        startActivity(android.content.Intent(this, TodoActivity::class.java))
                    },
                    onUnsubscribe = { UnsubscribeActivity.open(this) },
                    onVoice = ::listen,
                    onDaySummary = ::daySummary,
                    onConfirm = ::confirm,
                    onUndo = ::undo,
                    onCancel = { it.state = ActionState.CANCELLED },
                    onOpenMail = { openMail(this, it) },
                    onOpenFile = attachments::open,
                )
            }
        }
    }

    /**
     * The mails of the inbox. Only the classic list fills the snapshot: in the other themes it stayed empty, and the
     * AI was told that the mailbox had no mail.
     */
    private fun inbox(): List<MessageListItem> {
        val listed = InboxSnapshot.items.ifEmpty { loadedInbox }
            .ifEmpty { runCatching { LocalMails.load() }.getOrDefault(emptyList()).also { loadedInbox = it } }
        return listed.filter { !DeferredTrash.isHidden(it) }
    }

    @Volatile
    private var loadedInbox: List<MessageListItem> = emptyList()

    /** Loads the model and prepares the conversation while the person reads and types. */
    private fun warmUp() {
        val store = MailRulesStore(this)
        val rules = store.rules()
        val rulesText = store.text
        MailAi.runOnAiThread {
            if (conversation?.isAlive != true) runCatching { newConversation(inbox(), rules, rulesText) }
        }
    }

    /** Opens the conversation on one mail: the AI receives its whole text with the first question. */
    private fun talkAbout(reference: String) {
        busy.value = true
        askedAt.value = System.currentTimeMillis()
        readingLabel.value = "J'ouvre le mail"
        Thread {
            val mail = runCatching {
                LocalMails.loadEverywhere().firstOrNull { it.messageReference.toIdentityString() == reference }
            }.getOrNull()
            val text = mail?.let { runCatching { AssistantMailFacts.whole(it, wholeMailbox(emptyList())) }.getOrNull() }.orEmpty()
            main.post {
                if (stopped) return@post
                busy.value = false
                if (mail == null || text.isEmpty()) return@post
                memory.shown = listOf(mail)
                aboutItem = mail
                aboutMail = "La personne parle de ce mail (numéro 1), sauf si elle dit autre chose.\n$text"
                entries.clear()
                entries.add(
                    ChatEntry(
                        fromUser = false,
                        text = "On parle du mail de ${mail.displayName}, « ${mail.subject.orEmpty().cut(80)} ». " +
                            "Que veux-tu savoir ?",
                    ),
                )
            }
        }.start()
    }

    private fun greeting() = ChatEntry(
        fromUser = false,
        text = "Bonjour ! Je tourne sur ton téléphone, rien ne part sur Internet. Je peux chercher des " +
            "mails, fouiller les pièces jointes, te proposer des filtres, les marquer comme lus, les archiver ou les supprimer. " +
            "Je te demande toujours de confirmer, et tout peut être annulé : un mail supprimé reste dans " +
            "« À supprimer » tant que tu ne la vides pas toi-même.",
    )

    private fun historyLines() = entries.map { entry ->
        val actions = entry.actions.joinToString("") { "\n→ ${it.title} (${stateLabel(it.state)})" }
        AssistantHistory.Line(entry.fromUser, entry.text + actions)
    }

    private fun saveHistory() {
        val lines = historyLines()
        val id = historyId
        val context = applicationContext
        Thread { AssistantHistory.save(context, id, lines) }.start()
    }

    private fun stateLabel(state: ActionState) = when (state) {
        ActionState.PROPOSED -> "proposé"
        ActionState.SENDING -> "en cours"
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
        awaitingFileTerms = false
        memory = AssistantMailFacts.Memory()
        aboutMail = ""
        saidAlone = ""
        aboutItem = null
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
                    .setPositiveButton("Effacer") { _, _ ->
                        AssistantHistory.clear(this)
                        AnswerShelf.clear(this)
                    }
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
        memory = AssistantMailFacts.Memory()
        aboutMail = ""
        saidAlone = ""
        aboutItem = null
        resetConversation()
        entries.clear()
        saved.lines.forEach { entries.add(ChatEntry(fromUser = it.fromUser, text = it.text)) }
    }

    /** The summary of the day: the mails of the last 24 hours are given to the model with the question. */
    private fun daySummary() {
        val now = System.currentTimeMillis()
        val rules = MailRulesStore(this).rules()
        val visible = inbox()
        // Rien depuis 24 heures : on résume la semaine plutôt que de ne rien dire.
        val days = if (visible.any { now - it.messageDate < DAY_MS }) 1 else 7
        val period = if (days == 1) "24 heures" else "7 jours"
        val recent = visible.filter { now - it.messageDate < days * DAY_MS }.sortedByDescending { it.messageDate }
        val list = recent.take(30).joinToString("\n") { mail ->
            val sort = MailSorter.sort(mail, rules)
            val flag = if (mail.isRead) "" else "[non lu] "
            "- $flag${mail.displayName} : ${mail.subject.orEmpty().cut(80)} (${sort.category.label}/${sort.sub}) — " +
                mail.previewText.replace(Regex("\\s+"), " ").cut(80)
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

    /** Leaves the model to another writing (a draft): it holds one conversation at a time. The next question goes on. */
    internal fun freeAi() {
        recap = AssistantHistory.recap(historyLines())
        MailAi.runOnAiThread {
            runCatching { conversation?.close() }
            conversation = null
        }
    }

    /** What the app knows about the person. Everything can be erased, and put back. */
    internal fun showNotes() {
        val notes = PersonalNotes.all(this).asReversed()
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(this).setTitle("Ce que je sais de toi (${notes.size})")
        if (notes.isEmpty()) {
            dialog.setMessage(
                "Rien pour l'instant. Écris par exemple : « Retiens que maman, c'est Claire Martin ». Pendant la charge, l'IA relit " +
                    "aussi tes conversations pour retenir ce que tu dis de toi. Tout reste sur ton téléphone.",
            ).setPositiveButton("OK", null).show()
            return
        }
        dialog.setItems(notes.map { it.text + if (it.byHand) "" else "\nretenu d'une conversation" }.toTypedArray()) { _, which ->
            forgetNotes(listOf(notes[which]), "Oublier « ${notes[which].text} » ?")
        }
            .setPositiveButton("Fermer", null)
            .setNeutralButton("Tout oublier") { _, _ -> forgetNotes(notes, "Oublier tout ce que je sais de toi ?") }
            .show()
    }

    private fun forgetNotes(notes: List<Note>, question: String) {
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setMessage(question)
            .setPositiveButton("Oublier") { _, _ ->
                notes.forEach { PersonalNotes.remove(this, it) }
                com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                    .setMessage("C'est oublié.")
                    .setPositiveButton("OK", null)
                    .setNegativeButton("Remettre") { _, _ -> PersonalNotes.restore(this, notes) }
                    .show()
            }
            .setNegativeButton("Garder", null)
            .show()
    }

    /** « Retiens que… », « oublie que… », « que sais-tu de moi ? » : the app does it, the AI is not needed. */
    private fun answerAboutNotes(question: String): ChatEntry? {
        NoteRules.asked(question)?.let { fact ->
            val card = AssistantTools.remember(fact)
            card.undo = card.tool?.run?.invoke(this)
            card.state = ActionState.DONE
            return ChatEntry(fromUser = false, text = "Je m'en souviendrai.", actions = listOf(card))
        }
        val notes = PersonalNotes.all(this)
        if (NoteRules.asksKnown(question)) {
            val text = if (notes.isEmpty()) "Rien pour l'instant. Écris « Retiens que… » et je le garde." else "Voici ce que j'ai retenu :\n" + notes.joinToString("\n") { "- ${it.text}" }
            return ChatEntry(fromUser = false, text = text)
        }
        val note = NoteRules.unasked(question)?.let { NoteRules.closest(it, notes) } ?: return null
        PersonalNotes.remove(this, note)
        val card = ProposedAction(ActionKind.TOOL, "Oublié : ${note.text}", tool = AppTool("Oublier", "C'est oublié.") { null })
        card.undo = { PersonalNotes.restore(this, listOf(note)) }
        card.state = ActionState.DONE
        return ChatEntry(fromUser = false, text = "J'ai oublié ça.", actions = listOf(card))
    }

    /** The answer already found for this question, if no mail changed since. Blocking. */
    private fun keptAnswer(question: String, stamp: String, mailbox: AssistantMailFacts.Mailbox): ChatEntry? {
        val kept = AnswerShelf.get(this, question, stamp) ?: return null
        val byKey = mailbox.load().associateBy { it.messageReference.toIdentityString() }
        val mails = kept.mails.mapNotNull { byKey[it] }
        if (mails.size != kept.mails.size) return null
        mailbox.memory.shown = mails
        mailbox.memory.basis = mails
        mailbox.memory.asked = question
        mailbox.memory.learn("$question\n${kept.text}\n${kept.title}")
        val hour = java.text.SimpleDateFormat("H 'h' mm", java.util.Locale.FRENCH).format(java.util.Date(kept.at))
        return ChatEntry(
            fromUser = false,
            text = "${kept.text}\n\n(Réponse trouvée à $hour, tes mails n'ont pas changé depuis.)",
            actions = listOf(ProposedAction(ActionKind.SEARCH, kept.title, mails)),
            choices = listOf(AnswerShelf.redo(question)),
        )
    }

    internal fun showJournal() {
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

    // L'IA a été rendue au tri pendant que l'assistant était caché.
    private var aiLeft = false
    private val leaveAiLater = Runnable { leaveAi() }

    /**
     * Gives the AI back to the sorting. The conversation is closed after the answer being written, if any: the model
     * holds one conversation at a time. Without this, the sorting stayed paused as long as the assistant existed,
     * even hidden behind another screen.
     */
    private fun leaveAi() {
        main.removeCallbacks(leaveAiLater)
        if (aiLeft) return
        aiLeft = true
        MailAi.runOnAiThread {
            runCatching { conversation?.close() }
            conversation = null
        }
        MailAi.giveBack(this)
        MailAi.scheduleClose()
    }

    override fun onStart() {
        super.onStart()
        main.removeCallbacks(leaveAiLater)
        if (!aiLeft) return
        aiLeft = false
        MailAi.takeOver(this)
        // La conversation repart de ce qui est affiché.
        recap = AssistantHistory.recap(historyLines())
        warmUp()
    }

    override fun onStop() {
        // Un aller-retour rapide (ouvrir un mail trouvé) garde la conversation prête.
        if (!aiLeft) main.postDelayed(leaveAiLater, LEAVE_AI_MS)
        super.onStop()
    }

    override fun onPause() {
        saveHistory()
        super.onPause()
    }

    override fun onDestroy() {
        stopped = true
        if (isChangingConfigurations) kept = Kept(entries.toList(), historyId, memory, aboutItem, aboutMail)
        leaveAi()
        super.onDestroy()
    }

    private class Kept(
        val entries: List<ChatEntry>,
        val historyId: Long,
        val memory: AssistantMailFacts.Memory,
        val aboutItem: MessageListItem?,
        val aboutMail: String,
    )

    private fun goOnFrom(old: Kept) {
        entries.addAll(old.entries)
        historyId = old.historyId
        memory = old.memory
        aboutItem = old.aboutItem
        aboutMail = old.aboutMail
        recap = AssistantHistory.recap(historyLines())
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun send(text: String) = send(text, null)

    /** [forModel] replaces the question for the model while the person sees only [text]. */
    private fun send(text: String, forModel: String?) {
        val written = text.trim()
        val redone = AnswerShelf.redone(written)
        val question = redone ?: written
        if (question.isEmpty() || busy.value) return
        entries.add(ChatEntry(fromUser = true, text = question))
        if (question.startsWith("#autotest")) {
            runSelfTest(onlyFigures = "chiffres" in question)
            return
        }
        if (forModel == null && (question == InstantAnswers.FILTERS || question == InstantAnswers.CLEANUP)) {
            // Réponse immédiate, calculée sans l'IA.
            val mails = inbox()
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
        if (forModel == null && AssistantTools.asksUndo(question) && undoLast()) return
        if (forModel == null) {
            (answerAboutNotes(question) ?: AssistantAlone.screen(question))?.let {
                entries.add(it)
                saveHistory()
                return
            }
        }
        if (forModel == null) {
            val awaited = awaitingFileTerms && !FileTerms.asksOtherWork(question)
            awaitingFileTerms = false
            if (awaited || (FileTerms.isAboutFiles(question) && !FileTerms.asksContent(question))) {
                searchFiles(question)
                return
            }
            // « se désabonner » depuis un mail : la fonction de l'appli répond aussitôt. Le reste est compris par l'IA.
            discussedMail()?.takeIf { UnsubscribeProposals.isPlainRequest(question, it.displayName.toString()) }?.let {
                proposeLeaving(it)
                return
            }
        }
        busy.value = true
        streaming.value = null
        askedAt.value = System.currentTimeMillis()
        val mails = inbox()
        val discussed = discussedMail()
        readingLabel.value = if (discussed != null) {
            "Je lis le mail de ${discussed.displayName} et ta question"
        } else {
            "Je lis ta question et le résumé de ta boîte (${mails.size} mails)"
        }
        val rules = MailRulesStore(this).rules()
        val rulesText = MailRulesStore(this).text
        val mailbox = wholeMailbox(rules)
        failedFetches = 0
        // Une réponse gardée ne sert que pour une question qui se comprend seule, au début d'une conversation.
        val standsAlone = forModel == null && aboutMail.isEmpty() && entries.count { it.fromUser } == 1
        val help = if (forModel == null) AssistantAlone.help(question, saidAlone, PersonalNotes.all(this)) else ""
        val before = saidAlone.lines().last()
        saidAlone = ""
        val modelText = forModel ?: listOf(aboutMail, help + question).filter { it.isNotEmpty() }.joinToString("\n\n")
        val about = aboutMail
        aboutMail = ""
        val soFar = AssistantHistory.recap(historyLines().dropLast(1))
        val previous = entries.dropLast(1).lastOrNull { !it.fromUser }?.text.orEmpty()
        val earlier = entries.flatMap { entry -> entry.actions.map { it.query } }.filter { it.isNotBlank() }.toSet()
        // « Combien de non lus ? » n'attend pas que l'IA soit prête.
        Thread {
            val stamp = if (standsAlone) runCatching { AnswerShelf.stamp(this, mailbox.load()) }.getOrDefault("") else ""
            val alone = if (forModel != null || redone != null) {
                null
            } else {
                runCatching { AssistantAlone.answer(question, mailbox, AssistantHistory.all(this).filter { it.id != historyId }) ?: stamp.takeIf { it.isNotEmpty() }?.let { keptAnswer(question, it, mailbox) } }.getOrNull()
            }
            if (alone == null) {
                main.post {
                    askAi(AskedOnce(question, modelText, stamp, soFar, previous, earlier), mails, rules, rulesText, mailbox)
                }
                return@Thread
            }
            main.post {
                saidAlone = listOf(before, "« $question » : « ${alone.text.cut(400).replace("\n", " ")} »").filter { it.isNotEmpty() }.takeLast(2).joinToString("\n")
                aboutMail = about
                busy.value = false
                entries.add(alone)
                saveHistory()
            }
        }.start()
    }

    /** One question for the AI. [stamp] is the state of the mails when its answer can be kept, or empty. */
    private class AskedOnce(
        val question: String,
        val modelText: String,
        val stamp: String,
        val soFar: String,
        val previous: String,
        val earlier: Set<String>,
    )

    private fun askAi(asked: AskedOnce, mails: List<MessageListItem>, rules: List<MailRule>, rulesText: String, mailbox: AssistantMailFacts.Mailbox) {
        val question = asked.question
        val previous = asked.previous
        MailAi.runOnAiThread {
            val started = System.currentTimeMillis()
            fun ask(): ChatEntry {
                val current = conversation?.takeIf { it.isAlive } ?: newConversation(mails, rules, rulesText)
                val answer = AssistantBrain.answer(
                    current, question, asked.modelText, mails, rules, mailbox, previous,
                    onSaid = { said ->
                        main.post {
                            streaming.value = null
                            entries.add(ChatEntry(fromUser = false, text = said))
                        }
                    },
                ) { text -> main.post { streaming.value = text } }
                return widen(withoutStaleSearch(answer.entry, question, asked.earlier))
            }
            val reply = try {
                val isGoingOn = conversation != null
                runCatching { ask() }.getOrElse { problem ->
                    if (!isGoingOn || stopped) throw problem
                    // Discussion trop longue pour le modèle : elle continue avec un rappel de ce qui a été dit.
                    runCatching { conversation?.close() }
                    conversation = null
                    recap = asked.soFar
                    ask()
                }
            } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
                // Conversation trop longue ou modèle indisponible : on repart d'une conversation neuve.
                runCatching { conversation?.close() }
                conversation = null
                null
            }
            if (reply != null && asked.stamp.isNotEmpty()) AnswerShelf.put(this, question, asked.stamp, reply)
            AiRegister.add(
                if (reply != null) AiRegister.Kind.ASKED else AiRegister.Kind.ERROR,
                (if (reply != null) "Assistant : " else "Assistant, sans réponse : ") + "« ${question.cut(80)} »",
                tookMs = System.currentTimeMillis() - started,
            )
            main.post {
                val wide = reply?.actions?.firstOrNull { it.wide }
                val terms = wide?.let { FileTerms.of(it.query) }
                if (reply != null && terms != null) {
                    // Les mails d'abord, puis les pièces jointes, dans un second message.
                    entries.add(reply)
                    saveHistory()
                    searchFiles(terms, silentWhenNothing = wide?.mails?.isNotEmpty() == true)
                    return@post
                }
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
                    entries.add(reply)
                }
                saveHistory()
            }
        }
    }

    /** The mail the assistant was opened on, as long as the discussion has not moved to other mails. */
    private fun discussedMail() = aboutItem?.takeIf { memory.shown.singleOrNull() === it }

    private fun proposeLeaving(mail: MessageListItem) = inBackground(
        step = "Je regarde comment te désabonner…",
        failed = "Je n'ai pas réussi à lire les informations de désabonnement de ce mail",
    ) {
        val card = AssistantActions.leave(mail, inbox())
        ChatEntry(
            fromUser = false,
            text = if (card.leaving != null) {
                "Je peux m'en occuper. Rien ne part tant que tu n'as pas confirmé."
            } else {
                "Je ne peux pas te désabonner directement de cet expéditeur."
            },
            actions = listOf(card),
        )
    }

    /** Every mail kept on the phone, for the questions the summary given to the AI does not answer. */
    private fun wholeMailbox(rules: List<MailRule>): AssistantMailFacts.Mailbox {
        val all by lazy { LocalMails.loadEverywhere() }
        return AssistantMailFacts.Mailbox(
            load = { all },
            categoryOf = { MailSorter.sort(it, rules).category },
            holding = { words ->
                val wanted = words.map { Regex("(^|[^\\p{L}\\p{N}])" + AssistantFigures.pattern(it)) }
                LocalMails.scanEverywhere { text -> wanted.all { it.containsMatchIn(text) } }
            },
            texts = LocalMails::fullTexts,
            isSent = { it.folderId == it.account.sentFolderId },
            isSuspicious = ScamStore::isSuspicious,
            cardOf = { MailCards.get(applicationContext, it) },
            memory = memory,
            see = { AssistantTools.facts(applicationContext, it) },
            files = ::readFiles,
            holdingFiles = { words, onlyHead -> FileMemory.holding(applicationContext, all, words.map(::wordPattern), onlyHead).keys },
            notes = ::notesOf,
            fileHits = { mails, words -> fileHits(mails, words) },
            slips = { LocalMails.withFile(AssistantFigures::isSlipName) },
            filed = { drawer ->
                all.filter { MailCards.get(applicationContext, it)?.conclusion?.drawer == drawer }.map { it.messageReference.toIdentityString() }.toSet()
            },
            isPartial = LocalMails::isPartial,
            meaningOf = { NoteRules.meaningOf(it, PersonalNotes.all(applicationContext)) },
            recall = { asked -> AssistantBook.facts(asked, AssistantHistory.all(applicationContext).filter { it.id != historyId }) },
        )
    }

    private fun wordPattern(word: String) = Regex("(^|[^\\p{L}\\p{N}])" + AssistantFigures.pattern(word))

    /** What is remembered of the attachments of this mail. With [readNow], those nobody has read yet are read first. */
    private fun notesOf(mail: MessageListItem, readNow: Boolean): List<FileNote> {
        if (!readNow) return FileMemory.of(applicationContext, mail)
        return FileMemory.texts(
            applicationContext,
            mail,
            onRead = { file -> main.post { readingLabel.value = "Je lis « ${file.name.cut(40)} »" } },
        ) { reader, file ->
            val isTried = !stopped && file.size <= MAX_FETCHED_BYTES && failedFetches < MAX_FAILED_FETCHES
            isTried && reader.fetch(file).also { if (!it) failedFetches++ }
        }
    }

    /** The attachments of these mails that hold the words, with the passage. */
    private fun fileHits(mails: List<MessageListItem>, words: List<String>): List<FileHit> {
        val names = FileMemory.holding(applicationContext, mails, words.map(::wordPattern))
        return mails.flatMap { mail ->
            val wanted = names[mail.messageReference.toIdentityString()].orEmpty()
            attachments.read(mail, MailCategory.PEOPLE).filter { it.name in wanted }.map { file ->
                val note = FileMemory.find(applicationContext, file)
                FileHit(file, AssistantFigures.excerpt(note?.text.orEmpty(), words, EXCERPT), score = 0, complete = true)
            }
        }
    }

    /** What the attachments of this mail say. The small ones left on the server are downloaded. Blocking. */
    private fun readFiles(mail: MessageListItem): AssistantMailFacts.Files {
        fun list() = attachments.read(mail, MailCategory.PEOPLE).filter { FileText.isReadable(it.name, it.mime) }.take(MAX_FILES)
        var files = list()
        val toFetch = files.filter { !it.local && it.size <= MAX_FETCHED_BYTES }
        if (toFetch.isNotEmpty() && failedFetches < MAX_FAILED_FETCHES && !stopped) {
            main.post { readingLabel.value = "Je lis les pièces jointes de ${mail.displayName}" }
            toFetch.forEach { file -> if (!runCatching { attachments.fetch(file) }.getOrDefault(false)) failedFetches++ }
            files = list()
        }
        val texts = files.map { if (it.local) attachments.text(it) else null }
        return AssistantMailFacts.Files(texts.filterNotNull(), texts.count { it.isNullOrBlank() })
    }

    /** A question about the attachments: answered by the app itself, without waiting for the AI. */
    private fun searchFiles(question: String) {
        // « comment ça, tu peux pas fouiller en pièce jointe ? » : on reprend ce qui était cherché juste avant.
        val terms = FileTerms.of(question) ?: lastSearched(question)
        if (terms != null) {
            searchFiles(terms, silentWhenNothing = false)
            return
        }
        awaitingFileTerms = true
        inBackground {
            val files = attachmentSearch.list({ stopped }, ::showStep)
            val pdf = files.count { FileText.extension(it.name, it.mime) == "pdf" }
            val images = files.count { it.mime.startsWith("image/") }
            ChatEntry(
                fromUser = false,
                text = if (files.isEmpty()) {
                    "Il n'y a aucune pièce jointe dans les mails gardés sur le téléphone."
                } else {
                    "Oui, je sais fouiller les pièces jointes : il y en a ${files.size} ($pdf PDF, $images photos). " +
                        "Que faut-il chercher ? Un mot, un nom ou une date, par exemple « juin 2006 »."
                },
            )
        }
    }

    private fun searchFiles(terms: FileTerms, silentWhenNothing: Boolean) = inBackground {
        val report = attachmentSearch.run(terms, { stopped }, ::showStep)
        if (silentWhenNothing && report.hits.isEmpty()) {
            null
        } else {
            AttachmentSearch.answer(terms, report) { missing -> downloadAndSearch(terms, missing) }
        }
    }

    private fun downloadAndSearch(terms: FileTerms, missing: List<AttachmentFile>) {
        if (busy.value) return
        inBackground {
            val done = attachmentSearch.download(missing, { stopped }, ::showStep)
            val report = attachmentSearch.run(terms, { stopped }, ::showStep)
            val entry = AttachmentSearch.answer(terms, report) { left -> downloadAndSearch(terms, left) }
            if (done == missing.size) {
                entry
            } else {
                entry.copy(text = "Téléchargés : $done sur ${missing.size} (connexion ou fichier refusé).\n${entry.text}")
            }
        }
    }

    /** Runs a long work outside the screen, then shows its answer (none when it is null). */
    private fun inBackground(
        step: String = "Je fouille les pièces jointes…",
        failed: String = "Je n'ai pas réussi à fouiller les pièces jointes",
        work: () -> ChatEntry?,
    ) {
        if (!busy.value) askedAt.value = System.currentTimeMillis()
        busy.value = true
        readingLabel.value = "Je lis ta question"
        streaming.value = step
        Thread {
            val entry = runCatching(work).getOrElse {
                ChatEntry(fromUser = false, text = "$failed (${it.javaClass.simpleName}).")
            }
            main.post {
                busy.value = false
                streaming.value = null
                if (entry != null && !stopped) {
                    entries.add(entry)
                    saveHistory()
                }
            }
        }.start()
    }

    private fun showStep(step: String) {
        main.post { streaming.value = step }
    }

    /** What was looked for last in this conversation, by the assistant or in the words of the person. */
    private fun lastSearched(question: String): FileTerms? = entries.dropLast(1).asReversed().firstNotNullOfOrNull { entry ->
        if (entry.fromUser) {
            entry.text.takeIf { it != question && FileTerms.isSearch(it) }?.let { FileTerms.of(it) }
        } else {
            entry.actions.firstOrNull { it.kind == ActionKind.SEARCH && it.query.isNotBlank() }?.let { FileTerms.of(it.query) }
        }
    }

    /** The model sometimes writes its previous search again although the question has changed: it is left out. */
    private fun withoutStaleSearch(entry: ChatEntry, question: String, earlier: Set<String>): ChatEntry {
        val asked = FileTerms.fold(question)
        if (Regex("cherch|trouv|encore|refai|relance|fouill").containsMatchIn(asked)) return entry
        val kept = entry.actions.filterNot { action ->
            action.kind == ActionKind.SEARCH && action.query in earlier &&
                FileTerms.fold(action.query).split(' ').none { it.length > 2 && it in asked }
        }
        if (kept.size == entry.actions.size) return entry
        val text = if (kept.isEmpty() && entry.text.trim().endsWith(":")) "Dis-moi ce que tu veux chercher ou changer." else entry.text
        return entry.copy(text = text, actions = kept)
    }

    /** The model's search only sees the first lines of the mails: this one reads their whole text, and dates. */
    private fun widen(entry: ChatEntry): ChatEntry {
        if (entry.actions.none { it.wide }) return entry
        return entry.copy(
            actions = entry.actions.map { action ->
                val terms = if (action.wide) FileTerms.of(action.query) else null
                if (terms == null) return@map action
                val mails = runCatching {
                    val all = LocalMails.load()
                    val dates = all.associate { it.messageReference.toIdentityString() to it.messageDate }
                    val keys = LocalMails.scanFullTextWithKey { key, text ->
                        dates[key]?.let { terms.matchesMail(text, it) } == true
                    }
                    val known = action.mails.map { it.messageReference.toIdentityString() }.toSet()
                    action.mails + all.filter {
                        val key = it.messageReference.toIdentityString()
                        key in keys && key !in known
                    }
                }.getOrDefault(action.mails)
                ProposedAction(
                    ActionKind.SEARCH,
                    action.title.replace(Regex("^Trouvé : \\d+ mails?"), "Trouvé : ${mails.size} mail${if (mails.size > 1) "s" else ""}"),
                    mails,
                    query = action.query,
                    wide = true,
                )
            },
        )
    }

    /** Battery of tricky questions, checked automatically (used by the emulator bench). */
    private fun runSelfTest(onlyFigures: Boolean) {
        busy.value = true
        streaming.value = null
        askedAt.value = System.currentTimeMillis()
        val mails = inbox()
        readingLabel.value = "Autotest sur ${mails.size} mails"
        val store = MailRulesStore(this)
        val rules = store.rules()
        val rulesText = store.text
        val app = applicationContext
        val mailbox = wholeMailbox(rules)
        MailAi.runOnAiThread {
            val report = runCatching {
                AssistantSelfTest.run(app, mails, rules, rulesText, mailbox, onlyFigures) { step -> main.post { streaming.value = step } }
            }.getOrElse { "Autotest arrêté : ${it.javaClass.simpleName}" }
            main.post {
                busy.value = false
                streaming.value = null
                entries.add(ChatEntry(fromUser = false, text = report))
            }
        }
    }

    private fun newConversation(mails: List<MessageListItem>, rules: List<MailRule>, rulesText: String): Conversation {
        val created = MailAi.openAssistantConversation { withoutMails ->
            ConversationConfig(
                systemInstruction = contentsForModel(
                    AssistantPrompt.build(if (withoutMails) emptyList() else mails, rules, rulesText) +
                        if (recap.isBlank()) "" else "\n\nDébut de cette discussion, à reprendre :\n$recap",
                ),
                samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
            )
        }
        conversation = created
        return created
    }

    /** The person reads where the request goes, then agrees: only then does it leave the phone. */
    private fun askLeave(action: ProposedAction) {
        val list = action.leaving ?: return
        com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
            .setTitle("Se désabonner de ${list.name} ?")
            .setMessage(UnsubscribeProposals.warning(list))
            .setPositiveButton("Se désabonner") { _, _ -> leave(action, list) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun leave(action: ProposedAction, list: NeverReadList) {
        if (action.state != ActionState.PROPOSED) return
        (list.way as? UnsubscribeWay.Page)?.let { way ->
            // La carte reste proposée : seule la personne sait si elle est allée au bout sur le site.
            runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, way.page)) }.onFailure {
                android.widget.Toast.makeText(this, "Aucun navigateur pour ouvrir la page.", android.widget.Toast.LENGTH_LONG).show()
            }
            return
        }
        action.state = ActionState.SENDING
        val app = applicationContext
        Thread {
            val done = UnsubscribeProposals.leave(list)
            main.post {
                if (done) UnsubscribeProposals.markLeft(app, list)
                action.state = if (done) ActionState.DONE else ActionState.FAILED
                if (!stopped) saveHistory()
            }
        }.start()
    }

    private fun confirm(action: ProposedAction) {
        if (action.state != ActionState.PROPOSED) return
        if (action.kind == ActionKind.UNSUBSCRIBE) {
            askLeave(action)
            return
        }
        try {
            when (action.kind) {
                ActionKind.SEARCH, ActionKind.UNSUBSCRIBE -> Unit
                ActionKind.TOOL -> {
                    val tool = action.tool ?: return
                    action.undo = tool.run(this)
                    if (tool.staysOpen) return
                }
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

    /** « Annule » written in the discussion: undoes the last action done here. False when nothing was done. */
    private fun undoLast(): Boolean {
        val action = entries.flatMap { it.actions }.lastOrNull { it.kind != ActionKind.SEARCH && it.state == ActionState.DONE }
            ?: return false
        val canUndo = action.undo != null || action.tool?.takeBack != null
        val said = if (canUndo) "J'annule : ${action.title}." else "Je ne peux pas annuler cette action d'ici : ${action.title}."
        entries.add(ChatEntry(fromUser = false, text = said))
        if (canUndo) undo(action)
        saveHistory()
        return true
    }

    private fun undo(action: ProposedAction) {
        action.tool?.takeBack?.let {
            takeBack(action, it)
            return
        }
        val undo = action.undo ?: return
        try {
            undo()
            action.state = ActionState.UNDONE
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            action.state = ActionState.FAILED
        }
    }

    private fun takeBack(action: ProposedAction, work: () -> Boolean) {
        if (action.state != ActionState.DONE) return
        action.state = ActionState.SENDING
        val app = applicationContext
        Thread {
            val isBack = runCatching(work).getOrDefault(false)
            main.post {
                action.state = if (isBack) ActionState.UNDONE else ActionState.DONE
                if (!isBack) {
                    val text = "Le serveur n'a pas encore confirmé le déplacement. Réessaie dans un instant."
                    android.widget.Toast.makeText(app, text, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun setRead(mails: List<MessageListItem>, read: Boolean) {
        mails.groupBy { it.messageReference.accountId }.forEach { (accountId, list) ->
            messagingController.setFlag(accountId, list.map { it.messageId }, Flag.SEEN, read)
        }
    }

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000
        private const val LEAVE_AI_MS = 30_000L
        private const val EXTRA_MAIL = "mail"
        private const val EXCERPT = 220
        private const val MAX_FILES = 12
        private const val MAX_FETCHED_BYTES = 3_000_000L
        private const val MAX_FAILED_FETCHES = 2

        // Seulement le temps de recréer l'écran.
        private var kept: Kept? = null

        /** Opens the assistant to talk about one mail, given by its reference. */
        fun open(context: android.content.Context, reference: String) = context.startActivity(
            android.content.Intent(context, AssistantActivity::class.java).putExtra(EXTRA_MAIL, reference),
        )
    }
}

internal enum class ActionKind { SEARCH, RULE, MARK_READ, ARCHIVE, DELETE, UNSUBSCRIBE, TOOL }

internal enum class ActionState { PROPOSED, SENDING, DONE, UNDONE, CANCELLED, FAILED }

/** An action proposed by the assistant, shown as a card the person confirms. */
internal class ProposedAction(
    val kind: ActionKind,
    val title: String,
    val mails: List<MessageListItem> = emptyList(),
    val ruleLine: String? = null,
    /** Files found in the attachments, for a search. */
    val files: List<FileHit> = emptyList(),
    /** The words that were looked for, to use them again in the next question. */
    val query: String = "",
    /** The search can be extended to the whole text of the mails and to the attachments. */
    val wide: Boolean = false,
    /** Files left on the server, that [onDownload] brings and reads. */
    val missing: List<AttachmentFile> = emptyList(),
    val onDownload: (() -> Unit)? = null,
    /** The list to leave, for a request to unsubscribe. When it is not possible, [problem] says why. */
    val leaving: NeverReadList? = null,
    val problem: String = "",
    /** The function of the app to use, for [ActionKind.TOOL]. */
    val tool: AppTool? = null,
) {
    var state by mutableStateOf(if (kind == ActionKind.SEARCH) ActionState.DONE else ActionState.PROPOSED)
    var undo: (() -> Unit)? = null
}

internal data class ChatEntry(
    val fromUser: Boolean,
    val text: String,
    val actions: List<ProposedAction> = emptyList(),
    /** Answers the person can touch instead of writing. */
    val choices: List<String> = emptyList(),
)

@Composable
private fun AssistantScreen(
    entries: List<ChatEntry>,
    busy: Boolean,
    streaming: String?,
    askedAt: Long,
    readingLabel: String,
    onSend: (String) -> Unit,
    onHistory: () -> Unit,
    onNew: () -> Unit,
    onLive: () -> Unit,
    onJournal: () -> Unit,
    onNotes: () -> Unit,
    onReminders: () -> Unit,
    onUnsubscribe: () -> Unit,
    onVoice: () -> Unit,
    onDaySummary: () -> Unit,
    onConfirm: (ProposedAction) -> Unit,
    onUndo: (ProposedAction) -> Unit,
    onCancel: (ProposedAction) -> Unit,
    onOpenMail: (MessageListItem) -> Unit,
    onOpenFile: (AttachmentFile) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size, busy, streaming?.length?.div(80)) {
        val more = if (busy || entries.lastOrNull()?.choices.orEmpty().isNotEmpty()) 1 else 0
        if (entries.isNotEmpty()) listState.animateScrollToItem(entries.size - 1 + more)
    }
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pill("🕘 Historique", filled = false, onClick = onHistory)
                Pill("＋ Nouvelle", filled = false, onClick = onNew)
                Pill("👁 IA en direct", filled = false, onClick = onLive)
                Pill("📜 Journal", filled = false, onClick = onJournal)
                Pill("🧠 Ce que je sais", filled = false, onClick = onNotes)
                Pill("✅ À faire", filled = false, onClick = onReminders)
                Pill("📭 Désabonnement", filled = false, onClick = onUnsubscribe)
            }
            if (!MailAi.isModelReady) {
                val context = androidx.compose.ui.platform.LocalContext.current
                ToolCard(
                    "✨ L'IA n'est pas installée",
                    "Touche ici pour l'installer. Sans elle, l'assistant ne répond qu'aux questions simples.",
                    Modifier.padding(horizontal = 12.dp),
                ) { AiIntroActivity.openInstall(context) }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            ) {
                items(entries) { entry -> Bubble(entry, onConfirm, onUndo, onCancel, onOpenMail, onOpenFile) }
                // Les choix ne servent que pour la dernière réponse.
                val choices = entries.lastOrNull()?.choices.orEmpty()
                if (!busy && choices.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            choices.forEach { choice -> Pill(choice, filled = false) { onSend(choice) } }
                        }
                    }
                }
                if (busy) {
                    item { LiveReply(streaming, askedAt, readingLabel) }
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
                        "Cherche dans les pièces jointes",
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
    onOpenMail: (MessageListItem) -> Unit,
    onOpenFile: (AttachmentFile) -> Unit,
) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = if (entry.fromUser) Alignment.CenterEnd else Alignment.CenterStart) {
        Column(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .clip(lookShape(18.dp))
                .background(if (entry.fromUser) BoltTheme.colors.primaryContainer else BoltTheme.colors.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextBodyMedium(
                text = entry.text,
                color = if (entry.fromUser) BoltTheme.colors.onPrimaryContainer else BoltTheme.colors.onSurface,
            )
            entry.actions.forEach { action -> ActionCard(action, onConfirm, onUndo, onCancel, onOpenMail, onOpenFile) }
        }
    }
}

@Composable
private fun ActionCard(
    action: ProposedAction,
    onConfirm: (ProposedAction) -> Unit,
    onUndo: (ProposedAction) -> Unit,
    onCancel: (ProposedAction) -> Unit,
    onOpenMail: (MessageListItem) -> Unit,
    onOpenFile: (AttachmentFile) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lookShape(14.dp))
            .background(BoltTheme.colors.surface)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TextLabelLarge(text = action.title)
        // Pour un désabonnement, la carte parle de l'expéditeur, pas de ses mails.
        val listed = if (action.kind == ActionKind.UNSUBSCRIBE) emptyList() else action.mails
        listed.take(5).forEach { mail ->
            TextBodySmall(
                text = "• ${mail.displayName} : ${mail.subject.orEmpty().cut(60)}",
                color = BoltTheme.colors.onSurfaceVariant,
                modifier = if (action.kind == ActionKind.SEARCH) {
                    Modifier.fillMaxWidth().clickable { onOpenMail(mail) }.padding(vertical = 4.dp)
                } else {
                    Modifier
                },
            )
        }
        FoundFiles(action, onOpenMail, onOpenFile)
        action.tool?.details?.takeIf { it.isNotEmpty() }?.let {
            TextBodySmall(text = it, color = BoltTheme.colors.onSurfaceVariant)
        }
        if (listed.size > 5) {
            TextBodySmall(text = "… et ${listed.size - 5} autres", color = BoltTheme.colors.onSurfaceVariant)
        }
        val canAct = action.kind == ActionKind.RULE || action.tool != null || action.mails.isNotEmpty()
        when (action.state) {
            ActionState.PROPOSED -> if (action.problem.isNotEmpty()) {
                TextBodySmall(text = action.problem, color = BoltTheme.colors.onSurfaceVariant)
            } else if (canAct) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(action.tool?.confirm ?: confirmLabel(action.kind), filled = true) { onConfirm(action) }
                    Pill("Non merci", filled = false) { onCancel(action) }
                }
            } else {
                TextBodySmall(text = "Aucun mail ne correspond.", color = BoltTheme.colors.onSurfaceVariant)
            }
            ActionState.SENDING -> TextBodySmall(text = "Demande en cours…", color = BoltTheme.colors.onSurfaceVariant)
            ActionState.DONE -> if (action.kind != ActionKind.SEARCH) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextBodySmall(text = action.tool?.done ?: doneLabel(action.kind), color = BoltTheme.colors.primary)
                    if (action.undo != null || action.tool?.takeBack != null) Pill("Annuler", filled = false) { onUndo(action) }
                }
            }
            ActionState.UNDONE -> TextBodySmall(text = "Annulé.", color = BoltTheme.colors.onSurfaceVariant)
            ActionState.CANCELLED -> TextBodySmall(text = "Laissé de côté.", color = BoltTheme.colors.onSurfaceVariant)
            ActionState.FAILED -> TextBodySmall(text = "Ça n'a pas marché, réessaie.", color = BoltTheme.colors.error)
        }
    }
}

/** The files found by a search: touch one to open it, or « Mail » for the mail that brought it. */
@Composable
private fun FoundFiles(
    action: ProposedAction,
    onOpenMail: (MessageListItem) -> Unit,
    onOpenFile: (AttachmentFile) -> Unit,
) {
    var all by remember { mutableStateOf(false) }
    val shown = if (all) action.files else action.files.take(8)
    shown.forEach { hit ->
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onOpenFile(hit.file) }.padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                ToolLabel(text = "📎 ${hit.file.name}", color = BoltTheme.colors.onSurface)
                TextBodySmall(
                    text = "${hit.file.mail.displayName} · ${fileDate.format(java.util.Date(hit.file.mail.messageDate))}",
                    color = BoltTheme.colors.onSurfaceVariant,
                )
                TextBodySmall(text = hit.reason, color = BoltTheme.colors.onSurfaceVariant)
            }
            Pill("Mail", filled = false) { onOpenMail(hit.file.mail) }
        }
    }
    if (shown.size < action.files.size) {
        Pill("Voir les ${action.files.size - shown.size} autres", filled = false) { all = true }
    }
    if (action.missing.isNotEmpty()) {
        val size = sizeLabel(action.missing.sumOf { it.size.coerceAtLeast(0) })
        Pill("⬇ Télécharger et fouiller les ${action.missing.size} restants" + if (size.isBlank()) "" else " ($size)", filled = true) {
            action.onDownload?.invoke()
        }
    }
}

private val fileDate = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.FRENCH)

private fun confirmLabel(kind: ActionKind) = when (kind) {
    ActionKind.RULE -> "Ajouter le filtre"
    ActionKind.MARK_READ -> "Marquer comme lus"
    ActionKind.ARCHIVE -> "Archiver"
    ActionKind.DELETE -> "Supprimer"
    ActionKind.SEARCH -> "OK"
    ActionKind.UNSUBSCRIBE -> "Se désabonner"
    ActionKind.TOOL -> "OK"
}

private fun doneLabel(kind: ActionKind) = when (kind) {
    ActionKind.RULE -> "Filtre ajouté."
    ActionKind.MARK_READ -> "Marqués comme lus."
    ActionKind.ARCHIVE -> "Archivés : ils sont dans le dossier Archives."
    ActionKind.DELETE -> "Mis dans « À supprimer » : rien n'est effacé tant que tu ne la vides pas."
    ActionKind.SEARCH -> ""
    ActionKind.UNSUBSCRIBE -> "Demande envoyée. Des mails peuvent encore arriver quelques jours."
    ActionKind.TOOL -> "C'est fait."
}

@Composable
private fun Pill(text: String, filled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(lookShape(999.dp))
            .background(if (filled) BoltTheme.colors.primary else BoltTheme.colors.surfaceContainerHighest)
            .lookPillBorder(filled)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        ToolLabel(text = text, color = if (filled) BoltTheme.colors.onPrimary else BoltTheme.colors.onSurface)
    }
}

/** The answer while it is being written, with the step the assistant is at. */
@Composable
private fun LiveReply(streaming: String?, askedAt: Long, readingLabel: String) {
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
            .clip(lookShape(18.dp))
            .background(BoltTheme.colors.surfaceContainerHigh)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val reading = streaming.isNullOrEmpty()
        TextBodySmall(
            text = (if (reading) "● " else "✓ ") + readingLabel,
            color = if (reading) BoltTheme.colors.primary else BoltTheme.colors.onSurfaceVariant,
        )
        TextBodySmall(
            text = (if (reading) "○ " else "● ") + "J'écris ma réponse" + " · $seconds s",
            color = if (reading) BoltTheme.colors.onSurfaceVariant else BoltTheme.colors.primary,
        )
        if (!reading) {
            val shown = streaming.orEmpty().lines().joinToString("\n") { line ->
                when {
                    !line.contains("ACTION") -> line
                    line.contains("consulter") -> "🔎 Je cherche dans tes mails…"
                    line.contains("ouvrir") -> "📖 Je lis le mail en entier…"
                    line.contains("\"voir\"") -> "🔎 Je regarde dans l'appli…"
                    line.contains("calculer") -> "🧮 Je calcule…"
                    else -> "⚙ Je prépare une action à te proposer…"
                }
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
