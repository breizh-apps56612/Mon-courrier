package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.MessageHomeActivity
import com.fsck.k9.activity.compose.MessageActions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.feature.navigation.drawer.api.look.LookIconButton
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/**
 * The AI in the menu, in every look: what it wrote, or where it stands. Its ideas are in « À faire ».
 */
@Composable
internal fun AiMenuTile() {
    val activity = LocalContext.current
    // Le menu couvre l'écran : il se ferme dès qu'une tuile ouvre autre chose.
    val context = remember(activity) {
        object : ContextWrapper(activity) {
            override fun startActivity(intent: Intent) {
                LookNav.closeMenu?.invoke()
                super.startActivity(intent)
            }
        }
    }
    StatusTile(context)
}

@Composable
private fun StatusTile(context: Context) {
    val read = MailInsight.readCount
    val left = MailInsight.left
    val waiting = MailTodo.state.items.size + MailPromises.open.size + MailStories.open.size + ContractGuard.open.size
    val mails = if (read == 1) "1 mail" else "$read mails"
    val found = when (waiting) {
        0 -> "ce que j'ai repéré"
        1 -> "1 chose repérée"
        else -> "$waiting choses repérées"
    }
    val sentence = when {
        !MailAi.isModelReady -> "L'IA n'est pas installée sur ce téléphone : je ne repère que les demandes écrites clairement."
        !MailAi.isActive -> "L'IA est coupée : je ne repère que les demandes écrites clairement."
        read == 0 -> "Je commence à lire tes mails. J'avance quand tu ne touches pas l'écran, et pendant la charge."
        waiting == 1 -> "J'ai lu $mails. Une seule chose t'attend."
        waiting > 1 -> "J'ai lu $mails. $waiting choses t'attendent."
        else -> "J'ai lu $mails. Rien ne t'attend, aucune promesse en retard."
    }
    val report = MailReport.text.takeIf { MailAi.isActive }
    val label = if (report != null) "Écrit par l'IA de ton téléphone" else "L'IA de ton téléphone"
    AiTile(
        label = if (MailAi.isActive && left > 0) "$label, encore $left mails à lire" else label,
        sentence = report ?: sentence,
        inMenu = true,
        actions = listOfNotNull(
            if (MailAi.isModelReady) {
                null
            } else {
                AiAction("Installer", "l'IA, gratuite", LookIcons.Spark, AiTint.REPLY) { AiIntroActivity.openInstall(context) }
            },
            AiAction("À faire", found, LookIcons.Check, AiTint.DAY) {
                context.startActivity(Intent(context, TodoActivity::class.java))
            },
            if (!MailAi.isModelReady) {
                null // Quatre boutons ne tiendraient pas : les dossiers restent dans « Mes outils ».
            } else {
                AiAction("Dossiers", "voiture, santé, école…", lookIcon("folder"), AiTint.REPLY) { LifeFoldersActivity.open(context) }
            },
            AiAction("Registre", "ce que l'IA a fait", LookIcons.Clock, AiTint.QUIET) {
                AiLiveActivity.open(context, AiTab.REGISTER)
            },
        ),
    )
}

/** What can be settled in the time the person has, at the top of « À faire ». */
@Composable
internal fun AiPlanTile() {
    val context = LocalContext.current
    currentPlan(MailPromises.open)?.let { PlanTile(context, it) }
}

/** The trips and the promises the AI noticed, in « À faire » under the tasks. */
@Composable
internal fun AiAllTiles(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val pledges = MailPromises.open
    val stories = MailStories.open
    if (pledges.isEmpty() && stories.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        stories.forEach { StoryTile(context, it) }
        pledges.forEach { PledgeTile(context, it) }
    }
}

/** The mails of one trip, in order; what is missing stands out. A touch opens the mail, the cross takes it out. */
@Composable
private fun StoryTile(context: Context, story: Story) {
    val first = story.steps.first()
    AiTile(
        label = "L'IA a relié ${story.steps.map { it.mail.ref }.distinct().size} mails",
        sentence = StoryRules.sentence(story),
        actions = listOf(
            if (story.missesReturn) {
                val at = StoryRules.morningAfter(System.currentTimeMillis())
                AiAction("Rappel", "chercher un billet", LookIcons.Clock, AiTint.WARN) {
                    MessageReference.parse(first.mail.ref)?.let {
                        MailTodo.remindMail(it, "⏰ Billet de retour à trouver", first.mail.subject, at)
                        Toast.makeText(context, "Rappel ${LaterPicker.label(at)}, par une notification.", Toast.LENGTH_LONG).show()
                    }
                }
            } else {
                AiAction("Agenda", "la première étape", lookIcon("ticket"), AiTint.DAY) {
                    addToCalendar(context, StoryRules.titleOf(first), first.mail.sender, first.at, first.hasTime)
                }
            },
            AiAction("Partager", "le programme", LookIcons.Send, AiTint.REPLY) {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, StoryRules.programme(story))
                context.startActivity(Intent.createChooser(send, "Partager le programme"))
            },
            AiAction("Masquer", "ce fil", LookIcons.Check, AiTint.QUIET) { MailStories.hide(story) },
        ),
        warning = {
            Column(Modifier.fillMaxWidth().background(AiTint.QUIET.pair.background)) {
                story.steps.forEach { step -> StoryRow(context, story, step) }
                if (story.missesReturn) {
                    LookText(
                        "Trajet retour : aucun billet trouvé",
                        AiTint.WARN.pair.content,
                        Modifier.fillMaxWidth().background(AiTint.WARN.pair.background).padding(horizontal = 16.dp, vertical = 12.dp),
                        size = 16,
                        weight = FontWeight.SemiBold,
                    )
                }
            }
        },
    )
}

@Composable
private fun StoryRow(context: Context, story: Story, step: StoryStep) {
    Row(
        Modifier.fillMaxWidth().clickable {
            MessageReference.parse(step.mail.ref)
                ?.let { context.startActivity(MessageHomeActivity.actionDisplayMessageIntent(context, it)) }
        }.padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            LookText(StoryRules.titleOf(step), AiTint.QUIET.pair.content, size = 16, weight = FontWeight.SemiBold, maxLines = 2)
            LookText(InsightRules.dateLabel(step.at, step.hasTime), AiTint.QUIET.pair.content, size = 13)
        }
        LookIconButton(LookIcons.Close, "Sortir ce mail du fil", AiTint.QUIET.pair.content, 20.dp) { MailStories.takeOut(story, step) }
    }
}

/** What each task of the plan does when it is opened, settled or put off. */
private class PlanStep(val task: QuickTask, val open: (Context) -> Unit, val close: () -> Unit)

/** « Passer » : ces tâches ne reviennent qu'au prochain lancement de l'appli. */
private var skipped by mutableStateOf(emptySet<String>())

@Composable
private fun currentPlan(pledges: List<Pledge>): Pair<QuickPlan, List<PlanStep>>? {
    val items = MailTodo.state.items
    val wasSkipped = skipped
    return remember(items, pledges, wasSkipped) {
        val now = System.currentTimeMillis()
        val steps = (items.mapNotNull(::stepOf) + pledges.map(::stepOf)).filter { it.task.key !in wasSkipped }
        TimeRules.plan(steps.map { it.task }, TimeRules.minutesAt(now), now)
            ?.let { plan -> plan to plan.tasks.map { task -> steps.first { it.task.key == task.key } } }
    }
}

private fun stepOf(item: MailTodo.Item): PlanStep? {
    val name = item.mail.displayName.toString().cut(MAX_NAME)
    val fact = item.fact
    // Un rendez-vous ne se règle pas maintenant, et un rappel posé dit déjà quand s'en occuper.
    val (title, minutes) = when {
        item.reminder != null || fact.kind == TodoKind.MEETING -> return null
        fact.kind == TodoKind.PAY -> listOf("Payer", fact.amount, "à $name").filter { it.isNotBlank() }.joinToString(" ") to 3
        else -> "Répondre à $name" to TimeRules.replyMinutes(fact.what)
    }
    return PlanStep(
        QuickTask(item.key, title, minutes, fact.due),
        open = { openMail(it, item.mail) },
        close = { MailTodo.setDone(item, isDone = true) },
    )
}

private fun stepOf(pledge: Pledge): PlanStep {
    val name = pledge.letter.name.cut(MAX_NAME)
    val isPromise = pledge.kind == Pledge.Kind.PROMISE
    return PlanStep(
        QuickTask(pledge.key, if (isPromise) "Tenir ta promesse à $name" else "Relancer $name", if (isPromise) 5 else 1, null),
        open = { if (isPromise) write(it, pledge.letter, "") else remind(it, pledge) },
        close = { MailPromises.close(pledge) },
    )
}

@Composable
private fun PlanTile(context: Context, found: Pair<QuickPlan, List<PlanStep>>) {
    val (plan, steps) = found
    val first = steps.first()
    AiTile(
        label = "Si tu as ${plan.minutes} minutes",
        sentence = if (plan.isAll) {
            "De quoi tout régler : ${plan.tasks.size} choses, et il ne restera rien en attente."
        } else {
            "Tu peux régler ${plan.tasks.size} choses tout de suite."
        },
        actions = listOf(
            AiAction("J'y vais", "par la première", LookIcons.Next, AiTint.REPLY) { first.open(context) },
            AiAction("C'est réglé", "passer à la suite", LookIcons.Check, AiTint.DAY, first.close),
            AiAction("Passer", "pas celle-là", LookIcons.Clock, AiTint.QUIET) { skipped = skipped + first.task.key },
        ),
        warning = {
            Column(Modifier.fillMaxWidth().background(AiTint.QUIET.pair.background)) {
                steps.take(MAX_ROWS).forEach { step ->
                    Row(
                        Modifier.fillMaxWidth().clickable { step.open(context) }.heightIn(min = 48.dp)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LookText(step.task.title, AiTint.QUIET.pair.content, Modifier.weight(1f), size = 16, weight = FontWeight.SemiBold, maxLines = 2)
                        LookText("environ ${step.task.minutes} min", AiTint.QUIET.pair.content, size = 13)
                    }
                }
            }
        },
    )
}

@Composable
private fun PledgeTile(context: Context, pledge: Pledge) {
    val letter = pledge.letter
    val name = letter.name.cut(MAX_NAME)
    val now = System.currentTimeMillis()
    if (pledge.kind == Pledge.Kind.PROMISE) {
        AiTile(
            label = "Tu l'avais promis à $name",
            sentence = "« ${pledge.quote} »\nC'était ${dayOf(letter.date)}.",
            actions = listOf(
                AiAction("Écrire", "tenir parole", LookIcons.Reply, AiTint.REPLY) { write(context, letter, "") },
                AiAction("Prévenir", "l'IA écrit, tu relis", lookIcon("notifications"), AiTint.DAY) { excuse(context, pledge) },
                AiAction("C'est fait", "ne plus en parler", LookIcons.Check, AiTint.QUIET) { MailPromises.close(pledge) },
            ),
        )
    } else {
        AiTile(
            label = "On te doit une réponse",
            sentence = "$name ne t'a pas répondu depuis ${PromiseRules.days(letter.date, now)} jours : « ${pledge.quote} »",
            actions = listOf(
                AiAction("Relancer", "l'IA écrit, tu relis", LookIcons.Reply, AiTint.REPLY) { remind(context, pledge) },
                AiAction("Attendre", "encore une semaine", LookIcons.Clock, AiTint.CLOCK) { MailPromises.wait(pledge) },
                AiAction("Oublier", "ne plus en parler", LookIcons.Check, AiTint.QUIET) { MailPromises.close(pledge) },
            ),
            tint = AiTint.DAY,
        )
    }
}

private fun dayOf(date: Long) = SimpleDateFormat("'le' EEEE d MMMM", Locale.FRENCH).format(Date(date))

private fun excuse(context: Context, pledge: Pledge) = draft(
    context,
    pledge.letter,
    title = "prévenir ${pledge.letter.name.cut(MAX_NAME)}",
    idea = "Je n'ai pas encore tenu ce que j'avais promis : « ${pledge.quote} ». M'excuser simplement du retard et dire " +
        "que je m'en occupe.",
    simple = simpleExcuse(pledge.letter),
)

private fun remind(context: Context, pledge: Pledge) = draft(
    context,
    pledge.letter,
    title = "relancer ${pledge.letter.name.cut(MAX_NAME)}",
    idea = "Je n'ai pas eu de réponse à mon mail où j'écrivais : « ${pledge.quote} ». Relancer gentiment, sans reproche, " +
        "en rappelant ma demande.",
    simple = simpleReminder(pledge.letter),
)

/** The AI writes about this very mail; without it, the [simple] text opens. */
private fun draft(context: Context, letter: SentLetter, title: String, idea: String, simple: String) {
    val reference = MessageReference.parse(letter.ref) ?: return
    if (!MailAi.isModelReady) return write(context, letter, simple)
    QuickReplyDialog.write(
        context, reference, letter.name, letter.to.first(), letter.subject, TodoRules.ownText(letter.text), idea, title,
        isOwnMail = true,
    )
}

private fun simpleExcuse(letter: SentLetter) = if (PromiseRules.isFormal(letter.text)) {
    "Bonjour,\n\nJe n'ai pas oublié ce que je vous avais promis, j'ai simplement pris du retard. " +
        "Je m'en occupe au plus vite.\n\nBonne journée"
} else {
    "Coucou,\n\nJe n'ai pas oublié ce que je t'avais promis, j'ai juste pris du retard. Je m'en occupe au plus vite.\n\nÀ bientôt"
}

private fun simpleReminder(letter: SentLetter) = if (PromiseRules.isFormal(letter.text)) {
    "Bonjour,\n\nJe me permets de revenir vers vous au sujet de mon message ci-dessous, resté sans réponse. " +
        "Avez-vous pu le regarder ?\n\nMerci d'avance et bonne journée"
} else {
    "Coucou,\n\nJe reviens vers toi pour mon message ci-dessous. Tu as pu y jeter un œil ?\n\nMerci, à bientôt"
}

/** Opens a mail to the same person, under the first one. A sent mail is answered to those who received it. */
private fun write(context: Context, letter: SentLetter, draft: String) {
    val reference = MessageReference.parse(letter.ref) ?: return
    val intent = MessageActions.getActionReplyIntent(context, reference)
    if (draft.isNotEmpty()) intent.putExtra(MessageCompose.EXTRA_AI_DRAFT, draft)
    context.startActivity(intent)
}

private const val MAX_ROWS = 3
private const val MAX_NAME = 30
