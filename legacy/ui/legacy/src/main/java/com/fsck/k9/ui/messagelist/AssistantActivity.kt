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
 * person confirms, and every action can be undone: deleted mails wait [DeferredTrash.KEEP_DAYS] days.
 */
class AssistantActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val messagingController: MessagingController by inject()
    private val main = Handler(Looper.getMainLooper())

    private val entries = mutableStateListOf<ChatEntry>()
    private val busy = mutableStateOf(false)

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

        if (entries.isEmpty()) {
            entries.add(
                ChatEntry(
                    fromUser = false,
                    text = "Bonjour ! Je tourne sur ton téléphone, rien ne part sur Internet. Je peux chercher des " +
                        "mails, te proposer des filtres, les marquer comme lus, les archiver ou les supprimer. " +
                        "Je te demande toujours de confirmer, et tout peut être annulé : un mail supprimé attend " +
                        "${DeferredTrash.KEEP_DAYS} jours avant de partir vraiment.",
                ),
            )
        }

        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                AssistantScreen(
                    entries = entries,
                    busy = busy.value,
                    onSend = ::send,
                    onConfirm = ::confirm,
                    onUndo = ::undo,
                    onCancel = { it.state = ActionState.CANCELLED },
                )
            }
        }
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

    private fun send(text: String) {
        val question = text.trim()
        if (question.isEmpty() || busy.value) return
        entries.add(ChatEntry(fromUser = true, text = question))
        busy.value = true
        val mails = InboxSnapshot.items.filter { !DeferredTrash.isHidden(it) }
        val rules = MailRulesStore(this).rules()
        val rulesText = MailRulesStore(this).text
        MailAi.runOnAiThread {
            val reply = try {
                val current = conversation ?: newConversation(mails, rules, rulesText)
                current.sendMessage(question).toString()
            } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
                // Conversation trop longue ou modèle indisponible : on repart d'une conversation neuve.
                runCatching { conversation?.close() }
                conversation = null
                null
            }
            main.post {
                busy.value = false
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
            }
        }
    }

    private fun newConversation(mails: List<MessageListItem>, rules: List<MailRule>, rulesText: String): Conversation {
        val engine = MailAi.engineForAssistant() ?: error("Le modèle n'est pas sur le téléphone")
        val created = engine.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(AssistantPrompt.build(mails, rules, rulesText)),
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
                    action.undo = {
                        val s = MailRulesStore(this)
                        var removed = false
                        s.text = s.text.lines().filter { l ->
                            if (!removed && l.trim() == line.trim()) {
                                removed = true
                                false
                            } else {
                                true
                            }
                        }.joinToString("\n")
                        MailCategoryHub.notifyRulesChanged()
                    }
                }
                ActionKind.MARK_READ -> {
                    setRead(action.mails, true)
                    action.undo = { setRead(action.mails, false) }
                }
                ActionKind.ARCHIVE -> {
                    messagingController.archiveMessages(action.mails.map { it.messageReference })
                    action.undo = null
                }
                ActionKind.DELETE -> {
                    val keys = DeferredTrash.add(action.mails)
                    action.undo = { DeferredTrash.restore(keys) }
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
    onSend: (String) -> Unit,
    onConfirm: (ProposedAction) -> Unit,
    onUndo: (ProposedAction) -> Unit,
    onCancel: (ProposedAction) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(entries.size, busy) {
        if (entries.isNotEmpty()) listState.animateScrollToItem(entries.size - 1 + if (busy) 1 else 0)
    }
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(modifier = Modifier.fillMaxSize().imePadding()) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            ) {
                items(entries) { entry -> Bubble(entry, onConfirm, onUndo, onCancel) }
                if (busy) {
                    item {
                        TextBodySmall(
                            text = "L'assistant réfléchit… (la première réponse peut prendre une vingtaine de secondes)",
                            color = BoltTheme.colors.onSurfaceVariant,
                        )
                    }
                }
            }
            if (entries.size <= 1 && !busy) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "Propose-moi des filtres",
                        "Quels mails puis-je supprimer ?",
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
    ActionKind.DELETE -> "Supprimés dans ${DeferredTrash.KEEP_DAYS} jours, restaurables d'ici là."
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
