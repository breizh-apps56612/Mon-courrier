package com.fsck.k9.ui.messagelist

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.controller.MessagingController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.text.TextLabelLarge
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import org.koin.java.KoinJavaComponent.getKoin

private const val STATUS_REFRESH_MS = 2_000L

/** What can be shown alone in the register. */
private enum class RegisterFilter(val label: String, val kinds: Set<AiRegister.Kind>) {
    ALL("Tout", AiRegister.Kind.entries.toSet()),
    READ("Lu et compris", setOf(AiRegister.Kind.READ)),
    PROPOSED("Proposé", setOf(AiRegister.Kind.PROPOSED)),
    ASKED("À ta demande", setOf(AiRegister.Kind.ASKED)),
    ACTIONS("Actions", emptySet()),
    WORKING("Fonctionnement", setOf(AiRegister.Kind.PAUSED, AiRegister.Kind.ERROR, AiRegister.Kind.INFO)),
}

/** A line of the screen: from the register of the AI, or an action on the mails that can be undone. */
private sealed interface RegisterLine {
    val at: Long

    data class Work(val row: AiRegisterView.Row) : RegisterLine {
        override val at get() = row.entry.at
    }

    data class Action(val entry: ActionJournal.Entry) : RegisterLine {
        override val at get() = entry.at
    }
}

/** The register: what the AI read, understood, proposed and did, day by day, and why it stopped. */
@Composable
internal fun AiRegisterScreen() {
    val context = LocalContext.current
    val entries by AiRegister.entries.collectAsState()
    var filter by rememberSaveable { mutableStateOf(RegisterFilter.ALL) }
    var openedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var journalVersion by remember { mutableIntStateOf(0) }
    var actions by remember { mutableStateOf(emptyList<ActionJournal.Entry>()) }
    LaunchedEffect(journalVersion, entries) {
        actions = withContext(Dispatchers.IO) { ActionJournal.all(context) }
    }
    val lines = remember(entries, actions, filter) { linesOf(entries, actions, filter) }
    val today = remember(entries) { AiRegisterView.total(entries, startOfDay(System.currentTimeMillis())) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { ToolCard("Aujourd'hui", todayText(today)) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RegisterFilter.entries.forEach { ToolPill(it.label, filled = it == filter) { filter = it } }
            }
        }
        if (lines.isEmpty()) item { Quiet(emptyText(filter)) }
        lines.groupBy { startOfDay(it.at) }.forEach { (day, ofDay) ->
            item { ToolHeading(dayLabel(day)) }
            ofDay.forEach { line ->
                when (line) {
                    is RegisterLine.Work -> {
                        // Les lots d'une même séance s'ajoutent en haut : le plus ancien ne bouge pas.
                        val isOpen = openedAt == line.row.from
                        item { WorkRow(line.row, isOpen) { openedAt = if (isOpen) null else line.row.from } }
                        if (isOpen) details(context, line.row.entry)
                    }
                    is RegisterLine.Action -> item { ActionRow(line.entry) { undo(context, line.entry) { journalVersion++ } } }
                }
            }
        }
        item {
            Quiet(
                "Ce registre reste sur ton téléphone, 30 jours au plus. Il n'entre dans aucune sauvegarde. " +
                    "Les actions sont celles de l'IA et celles que tu fais avec le ménage.",
            )
        }
        if (entries.isNotEmpty()) item { ToolPill("Effacer le registre") { confirmClear(context) } }
    }
}

private fun LazyListScope.details(context: Context, entry: AiRegister.Entry) {
    if (entry.because.isNotBlank()) item { Quiet("La phrase du mail : « ${entry.because} »", inset = true) }
    items(entry.lines) { Quiet(it, inset = true) }
    if (entry.ref.isNotBlank()) item { ToolPill("Ouvrir le mail") { openReference(context, entry.ref) } }
}

@Composable
private fun WorkRow(row: AiRegisterView.Row, isOpen: Boolean, onTouch: () -> Unit) {
    val entry = row.entry
    val hasMore = entry.lines.isNotEmpty() || entry.because.isNotBlank() || entry.ref.isNotBlank()
    val icon = when (entry.kind) {
        AiRegister.Kind.READ -> "👀"
        AiRegister.Kind.PROPOSED -> "✨"
        AiRegister.Kind.ASKED -> "✍️"
        AiRegister.Kind.PAUSED -> "⏸"
        AiRegister.Kind.ERROR -> "⚠️"
        AiRegister.Kind.INFO -> "📜"
    }
    val end = hour(entry.at)
    val start = hour(row.from)
    val facts = listOfNotNull(
        if (start == end) end else "de $start à $end",
        entry.moment.label.takeIf { entry.kind == AiRegister.Kind.READ || entry.kind == AiRegister.Kind.PROPOSED },
        "${AiRegisterView.duration(entry.tookMs)} de travail".takeIf { entry.tookMs >= 1_000 },
        (if (isOpen) "touche pour refermer" else "touche pour voir").takeIf { hasMore },
    )
    RegisterRow(icon, entry.title, facts.joinToString(" · "), onTouch.takeIf { hasMore })
}

@Composable
private fun ActionRow(entry: ActionJournal.Entry, onUndo: () -> Unit) {
    val state = when {
        entry.undone -> "annulé"
        entry.canUndo -> "touche pour annuler"
        else -> null
    }
    RegisterRow("✓", entry.title, listOfNotNull(hour(entry.at), state).joinToString(" · "), onUndo.takeIf { entry.canUndo })
}

@Composable
private fun RegisterRow(icon: String, title: String, text: String, onTouch: (() -> Unit)?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(lookShape(14.dp))
            .background(BoltTheme.colors.surfaceContainerLow)
            .let { if (onTouch != null) it.clickable(onClick = onTouch) else it }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ToolEmoji(icon)
        Column(Modifier.weight(1f)) {
            TextLabelLarge(text = title, color = BoltTheme.colors.onSurface)
            TextBodySmall(text = text, color = BoltTheme.colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun Quiet(text: String, inset: Boolean = false) = TextBodySmall(
    text = text,
    color = BoltTheme.colors.onSurfaceVariant,
    modifier = if (inset) Modifier.padding(start = 24.dp) else Modifier,
)

private fun linesOf(
    entries: List<AiRegister.Entry>,
    actions: List<ActionJournal.Entry>,
    filter: RegisterFilter,
): List<RegisterLine> {
    val work = AiRegisterView.rows(entries.filter { it.kind in filter.kinds }, ::startOfDay).map { RegisterLine.Work(it) }
    val done = if (filter == RegisterFilter.ALL || filter == RegisterFilter.ACTIONS) {
        actions.map { RegisterLine.Action(it) }
    } else {
        emptyList()
    }
    return (work + done).sortedByDescending { it.at }
}

private fun todayText(total: AiRegisterView.Total): String {
    if (total.tookMs == 0L) return "L'IA n'a encore rien lu aujourd'hui."
    val charging = if (total.chargingMs > 0) ", dont ${AiRegisterView.duration(total.chargingMs)} pendant la charge" else ""
    return "${total.mails} mails triés, ${total.proposals} propositions.\n" +
        "${AiRegisterView.duration(total.tookMs)} de travail$charging."
}

private fun emptyText(filter: RegisterFilter): String = when {
    !MailAi.isActive -> "L'IA n'est pas activée : elle ne lit rien. Installe-la dans Menu > L'IA."
    filter == RegisterFilter.ALL -> "Rien pour l'instant. Le registre commence avec cette version de l'appli."
    else -> "Rien de ce genre pour l'instant."
}

private fun undo(context: Context, entry: ActionJournal.Entry, onDone: () -> Unit) {
    MaterialAlertDialogBuilder(context)
        .setMessage("Annuler « ${entry.title} » ?")
        .setPositiveButton("Annuler l'action") { _, _ ->
            ActionJournal.undo(context, entry, getKoin().get<MessagingController>()) { ok ->
                val text = if (ok) "Action annulée." else "Impossible d'annuler cette action."
                Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
                onDone()
            }
        }
        .setNegativeButton("Garder", null)
        .show()
}

private fun confirmClear(context: Context) {
    MaterialAlertDialogBuilder(context)
        .setTitle("Effacer le registre ?")
        .setMessage(
            "L'histoire de ce que l'IA a lu et proposé disparaît. Le tri, les propositions et les actions à annuler " +
                "ne changent pas.",
        )
        .setPositiveButton("Effacer") { _, _ -> AiRegister.clear() }
        .setNegativeButton("Garder", null)
        .show()
}

private fun openReference(context: Context, ref: String) {
    val reference = MessageReference.parse(ref) ?: return
    context.startActivity(MessageHomeActivity.actionDisplayMessageIntent(context, reference))
}

internal fun startOfDay(time: Long): Long = Calendar.getInstance().apply {
    timeInMillis = time
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun hour(time: Long): String = SimpleDateFormat("H:mm", Locale.FRENCH).format(Date(time))

private fun dayLabel(day: Long): String {
    val today = startOfDay(System.currentTimeMillis())
    return when (day) {
        today -> "Aujourd'hui"
        startOfDay(today - 1) -> "Hier"
        else -> SimpleDateFormat("EEEE d MMMM", Locale.FRENCH).format(Date(day)).replaceFirstChar { it.uppercase() }
    }
}

/** How the AI works: its state right now, when it works, when it stops, what it reads. */
@Composable
internal fun AiHowScreen() {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(STATUS_REFRESH_MS)
            version++
        }
    }
    val status = remember(version) { statusText() }
    val night = remember(version) { NightSort.isEnabled(context) }
    val nightReport = remember(version) { nightText(context, night) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ToolCard("En ce moment", status)
        ToolHeading("Quand elle travaille")
        ToolCard("🌙 Pendant la charge, écran éteint", "Le gros du travail, de jour comme de nuit. $nightReport")
        ToolPill(if (night) "🌙 Tri de nuit activé" else "🌙 Tri de nuit désactivé", filled = night) {
            NightSort.setEnabled(context, !night)
            version++
        }
        ToolCard("💤 Écran éteint, sans charge", "Elle avance un peu : les mails qui attendaient déjà leur tour et ceux du jour.")
        ToolCard(
            "👀 Quand l'appli est ouverte",
            "Elle avance dès que tu ne touches plus l'écran depuis 5 secondes, par petits lots de mails.",
        )
        ToolHeading("Quand elle s'arrête")
        ToolCard(
            "⏸ Dès que tu te sers du téléphone",
            "Elle utilise la même puce que l'écran : elle s'arrête pour ne pas le faire saccader, puis reprend plus tard.",
        )
        ToolCard("✍️ Quand tu lui demandes quelque chose", "Ta demande passe avant le tri : résumé, réponse ou question.")
        ToolCard("⚠️ Si le téléphone chauffe", "Le travail pendant la charge s'arrête et attend le passage suivant.")
        ToolHeading("Ce qu'elle lit")
        ToolCard("🏷 Pour trier", "L'expéditeur, l'objet et les 300 premiers caractères de chaque mail.")
        ToolCard(
            "✨ Pour comprendre et proposer",
            "Un extrait du texte de chaque mail récent, sauf les publicités et les réseaux sociaux.",
        )
        ToolCard(
            "🗓 Pour te préparer",
            "Les mails de rendez-vous, de voyage et de contrats, pour te prévenir le bon jour, et tous tes mails sauf les " +
                "publicités pour remplir les dossiers de ta vie.",
        )
        ToolCard(
            "🔒 Tout reste sur ton téléphone",
            "Seul « Qui est-ce ? » cherche sur Internet, si tu le touches, avec le seul nom de domaine de l'expéditeur.",
        )
        ToolCard("Elle peut se tromper", "Un mail mal rangé ? Dans le mail, menu ⋮ > « Ranger ce mail ailleurs ».")
    }
}

private fun statusText(): String {
    val reason = MailAi.pauseReason()
    val waiting = MailAi.waitingCount
    val state = when {
        AiLive.state.value.phase in setOf(AiLive.Phase.LOADING, AiLive.Phase.READING, AiLive.Phase.WRITING) ->
            "Elle travaille."
        reason != null -> "En pause : $reason."
        waiting > 0 -> "Prête à reprendre."
        else -> "Rien à lire : elle attend de nouveaux mails."
    }
    val chip = when (MailAi.backendName) {
        "GPU" -> " Elle tourne sur la puce graphique."
        "CPU" -> " Elle tourne sur le processeur, plus lent."
        else -> ""
    }
    return "$state\n${MailAi.sortedCount} mails déjà triés, $waiting en attente.$chip"
}
