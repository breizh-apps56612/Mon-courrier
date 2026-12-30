package com.fsck.k9.ui.messagelist

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.compose.MessageActions
import com.fsck.k9.mail.Message
import com.fsck.k9.mailstore.MessageViewInfo
import com.fsck.k9.message.html.HtmlConverter
import net.thunderbird.feature.navigation.drawer.api.look.AiRole
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.ai
import net.thunderbird.feature.navigation.drawer.api.look.aiFlap
import net.thunderbird.feature.navigation.drawer.api.look.aiScenery
import net.thunderbird.feature.navigation.drawer.api.look.categoryShade
import net.thunderbird.feature.navigation.drawer.api.look.currentLookColors
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/** The blocks of what the AI says, in the colours of the look; [classic] is the colour of each in the classic look. */
internal enum class AiTint(private val role: AiRole, private val classic: Color) {
    SAY(AiRole.SAY, Color(0xFF0F766E)),
    WARN(AiRole.WARN, Color(0xFFBE185D)),
    REPLY(AiRole.REPLY, Color(0xFF6D28D9)),
    DAY(AiRole.DAY, Color(0xFF1D4ED8)),
    CLOCK(AiRole.CLOCK, Color(0xFFB45309)),
    QUIET(AiRole.QUIET, Color(0xFF374151)),
    ;

    val pair: LookPair
        @Composable get() = currentLookColors()?.ai(LookStore.look, role) ?: LookPair(classic, Color.White)
}

private val classicLine = Color(0xFF111827)

/** One coloured button under what the AI says. */
internal class AiAction(
    val label: String,
    val detail: String,
    val icon: ImageVector?,
    val tint: AiTint,
    val run: () -> Unit,
)

/** What the AI says on its own, in a coloured tile, with a warning and the useful actions right under it. */
@Composable
internal fun AiTile(
    label: String,
    sentence: String,
    actions: List<AiAction>,
    modifier: Modifier = Modifier,
    tint: AiTint = AiTint.SAY,
    inMenu: Boolean = false,
    warning: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val look = LookStore.look
    val colors = currentLookColors()
    // Le menu d'Un par un a déjà la couleur de la nuit : le bloc y serait invisible.
    val isOnNight = inMenu && look.hasNightMenu && colors != null
    val pair = if (isOnNight) LookPair(colors.nightLine, colors.onNight) else tint.pair
    // La mosaïque : chaque bloc est une tuile à part. Les autres : un seul bloc, dont les filets laissent voir le fond.
    val isApart = look == Look.MOSAIQUE
    val gap = if (isApart) 8.dp else 3.dp
    val block = if (isApart) Modifier.clip(lookShape(18.dp)) else Modifier
    val frame = when {
        isApart -> Modifier
        colors == null -> Modifier.clip(lookShape(18.dp)).background(classicLine)
        look.isSquare -> Modifier.background(colors.rule)
        look == Look.ORIGAMI -> Modifier.clip(CutCornerShape(topEnd = if (tint == AiTint.SAY) aiFlap else 16.dp))
        else -> Modifier.clip(lookShape(18.dp))
    }
    Column(modifier.fillMaxWidth().then(frame), verticalArrangement = Arrangement.spacedBy(gap)) {
        Column(
            block
                .fillMaxWidth()
                .background(pair.background)
                .let { if (colors != null && tint == AiTint.SAY) it.aiScenery(look, colors) else it }
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LookIcon(LookIcons.Spark, pair.content, 16.dp)
                LookText(
                    label,
                    pair.content,
                    // Le coin plié de L'origami garde sa place.
                    Modifier.padding(end = if (look == Look.ORIGAMI) aiFlap else 0.dp),
                    size = 13,
                    weight = FontWeight.SemiBold,
                )
            }
            if (sentence.isNotBlank()) {
                LookText(sentence, pair.content, Modifier.padding(end = if (look == Look.ORIGAMI) 20.dp else 0.dp), size = 19, weight = FontWeight.Medium, lineHeight = 1.3f)
            }
        }
        warning?.let { Box(block) { it() } }
        if (actions.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                actions.forEach { AiButton(it, Modifier.weight(1f).then(block)) }
            }
        }
        footer?.let { Box(block) { it() } }
    }
}

@Composable
private fun AiButton(action: AiAction, modifier: Modifier) {
    val pair = action.tint.pair
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(pair.background)
            .clickable(onClick = action.run)
            .heightIn(min = 88.dp)
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        action.icon?.let { LookIcon(it, pair.content, 22.dp) }
        Column(Modifier.padding(top = 8.dp)) {
            LookText(action.label, pair.content, size = 15, weight = FontWeight.Bold, maxLines = 1)
            LookText(action.detail, pair.content, size = 12, maxLines = 2)
        }
    }
}

/** Shows at the top of an open mail what the AI understood of it, as soon as the mail opens. */
internal object InsightView {
    /** The open mail, as the tile needs it. */
    private class Opened(
        val reference: MessageReference,
        val name: String,
        val address: String,
        val source: TodoSource,
        val isParcel: Boolean,
    ) {
        val key: String = reference.toIdentityString()
    }

    fun bind(view: ComposeView, reference: MessageReference, message: Message, info: MessageViewInfo) {
        val context = view.context
        MailRulesStore(context) // Prépare le tri et l'IA.
        MailInsight.init(context)
        val sender = message.from?.firstOrNull()
        val name = sender?.personal ?: sender?.address.orEmpty()
        val address = sender?.address.orEmpty()
        val subject = info.subject ?: message.subject.orEmpty()
        val text = info.text?.let { HtmlConverter.htmlToText(it) }.orEmpty()
        val category = LookHome.find(reference)?.sort?.category
            ?: MailSorter.sort(address, name, subject, MailRulesStore(context).rules(), text.cut(PREVIEW)).category
        val source = MailTodo.sourceOf(category, address, subject, text, message.sentDate?.time ?: System.currentTimeMillis())
        val mail = Opened(reference, name, address, source, category == MailCategory.PARCELS)
        MailInsight.open(mail.key, name, source)
        view.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        view.setContent {
            // Un mail suspect n'a droit à aucune proposition : seulement l'alerte.
            if (!ScamStore.isSuspicious(address, name, subject, text.cut(PREVIEW))) Tile(context, mail)
        }
    }

    @Composable
    private fun Tile(context: Context, mail: Opened) {
        var isHidden by remember(mail) { mutableStateOf(false) }
        if (isHidden) return
        val reading = MailInsight.get(mail.key)
        val facts = MailTodo.factsOf(mail.key) ?: remember(mail) { TodoRules.find(mail.source) }
        val insight = remember(mail, facts, reading) {
            InsightRules.build(mail.source, facts, mail.isParcel, System.currentTimeMillis(), reading)
        }
        val status = MailInsight.status(mail.key)
        val isEmpty = insight.sentence.isBlank() && insight.moves.isEmpty() && insight.risk == null
        val talk: (@Composable () -> Unit)? = if (MailAi.isActive || LifeFolders.themeOf(mail.key) != null) ({ Footer(context, mail) }) else null
        if (mail.source.isAd) {
            QuietTile("L'IA a rangé ce mail avec les publicités et réseaux. Rien ne t'attend ici.", talk)
            return
        }
        val label = when (status) {
            MailInsight.Status.READ -> if (isEmpty) return QuietTile("L'IA a lu ce mail. Il ne te demande rien.", talk) else "L'IA a lu ce mail"
            MailInsight.Status.NO_AI -> if (isEmpty) return QuietTile("Rien à faire repéré dans ce mail. L'IA n'est pas active pour le lire en entier.", talk) else "Repéré dans ce mail"
            MailInsight.Status.READING -> "L'IA lit ce mail…"
            MailInsight.Status.WAITING -> "L'IA n'a pas encore lu ce mail, elle s'y met"
            MailInsight.Status.FAILED -> if (isEmpty) return QuietTile("L'IA n'a pas pu lire ce mail.", talk) else "Repéré dans ce mail, l'IA n'a pas pu le lire"
        }
        AiTile(
            label = label,
            sentence = insight.sentence,
            actions = insight.moves.map { move ->
                AiAction(move.label, move.detail, iconOf(move), tintOf(move)) { run(context, mail, move) { isHidden = true } }
            },
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            warning = when {
                insight.risk != null -> ({ Consequence(insight.risk) })
                insight.nothing -> ({ NoConsequence() })
                else -> null
            },
            footer = talk,
        )
    }

    @Composable
    private fun Consequence(risk: Risk) {
        Column(
            Modifier.fillMaxWidth().background(AiTint.WARN.pair.background).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            LookText("Si tu ne fais rien", AiTint.WARN.pair.content, size = 13, weight = FontWeight.SemiBold)
            if (risk.text.isNotBlank()) LookText(risk.text, AiTint.WARN.pair.content, size = 17, weight = FontWeight.Bold, lineHeight = 1.3f)
            LookText("Écrit dans le mail : « ${risk.proof} »", AiTint.WARN.pair.content, size = 14, lineHeight = 1.35f)
        }
    }

    /** One quiet line when there is nothing to do: the person still sees that the mail was looked at. */
    @Composable
    private fun QuietTile(text: String, footer: (@Composable () -> Unit)?) = AiTile(
        text, "", emptyList(), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), AiTint.QUIET, footer = footer,
    )

    @Composable
    private fun Footer(context: Context, mail: Opened) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            LifeFolders.themeOf(mail.key)?.let { theme ->
                FooterRow("Dans ton dossier ${theme.label}") { LifeFoldersActivity.open(context, theme) }
            }
            // Le mail est ouvert dans l'assistant : la personne demande ce qu'elle veut à son sujet.
            if (MailAi.isActive) FooterRow("En parler avec l'Assistant") { AssistantActivity.open(context, mail.key) }
        }
    }

    @Composable
    private fun FooterRow(label: String, onClick: () -> Unit) {
        val colors = currentLookColors()
        // L'origami : le bas de la feuille, à l'ombre.
        val pair = if (LookStore.look == Look.ORIGAMI && colors != null) {
            LookPair(colors.categoryShade("PARCELS"), Color.White)
        } else {
            AiTint.QUIET.pair
        }
        Row(
            Modifier.fillMaxWidth().background(pair.background).clickable(onClick = onClick)
                .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LookIcon(LookIcons.Spark, pair.content, 20.dp)
            LookText(label, pair.content, Modifier.weight(1f), size = 16, weight = FontWeight.SemiBold)
            LookIcon(LookIcons.Next, pair.content, 20.dp)
        }
    }

    @Composable
    private fun NoConsequence() {
        LookText(
            "Si tu ne fais rien : le mail n'annonce aucune conséquence.",
            AiTint.QUIET.pair.content,
            Modifier.fillMaxWidth().background(AiTint.QUIET.pair.background).padding(horizontal = 16.dp, vertical = 10.dp),
            size = 14,
        )
    }

    private fun iconOf(move: Move): ImageVector? = when (move.kind) {
        MoveKind.REPLY, MoveKind.ASK_REPLY -> LookIcons.Reply
        MoveKind.CALENDAR -> lookIcon("ticket")
        MoveKind.REMIND -> LookIcons.Clock
        MoveKind.COPY -> lookIcon("content_copy")
        MoveKind.MAP -> lookIcon("compass")
        MoveKind.DONE -> LookIcons.Check
    }

    private fun tintOf(move: Move) = when (move.kind) {
        MoveKind.REPLY -> if (move.label == "Dire non" || move.label == "Décaler") AiTint.QUIET else AiTint.REPLY
        MoveKind.ASK_REPLY, MoveKind.COPY -> AiTint.REPLY
        MoveKind.CALENDAR, MoveKind.MAP -> AiTint.DAY
        MoveKind.REMIND -> AiTint.CLOCK
        MoveKind.DONE -> AiTint.QUIET
    }

    private fun run(context: Context, mail: Opened, move: Move, onDone: () -> Unit) {
        val source = mail.source
        when (move.kind) {
            MoveKind.REPLY -> if (MailAi.isModelReady) {
                QuickReplyDialog.write(
                    context, mail.reference, mail.name, mail.address, source.subject, source.text, move.value,
                )
            } else {
                reply(context, mail.reference)
            }
            MoveKind.ASK_REPLY -> if (MailAi.isModelReady) {
                QuickReplyDialog.show(context, mail.reference, mail.name, mail.address, source.subject, source.text)
            } else {
                reply(context, mail.reference)
            }
            MoveKind.CALENDAR -> addToCalendar(context, source.subject, mail.name, move.at ?: return, move.hasTime)
            MoveKind.REMIND -> {
                val at = move.at ?: return
                MailTodo.remindMail(mail.reference, "⏰ ${mail.name.cut(NAME)}", source.subject, at)
                toast(context, "Rappel ${LaterPicker.label(at)}, par une notification.")
            }
            MoveKind.COPY -> {
                context.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("Mon Courrier", move.value))
                toast(context, "Copié : ${move.value}")
            }
            MoveKind.MAP -> openOutside(context, mapIntent(move.value), "Aucune application de plan trouvée.")
            MoveKind.DONE -> {
                MailTodo.setDone(mail.key, TodoKind.valueOf(move.value))
                toast(context, "C'est noté, retiré de « À faire ».")
                onDone()
            }
        }
    }

    private fun reply(context: Context, reference: MessageReference) =
        context.startActivity(MessageActions.getActionReplyIntent(context, reference))

    private const val PREVIEW = 300
    private const val NAME = 40
}

/** Opens the calendar of the phone with the event filled in: the person saves it there. */
internal fun addToCalendar(context: Context, title: String, who: String, due: Long, hasTime: Boolean) {
    // Une journée entière s'écrit à minuit, heure universelle : sinon l'agenda la pose la veille.
    val start = if (hasTime) due else due + java.util.TimeZone.getDefault().getOffset(due)
    val end = start + if (hasTime) HOUR_MS else TodoRules.DAY_MS
    val intent = Intent(Intent.ACTION_INSERT)
        .setData(android.provider.CalendarContract.Events.CONTENT_URI)
        .putExtra(android.provider.CalendarContract.Events.TITLE, title.cut(TITLE_CHARS))
        .putExtra(android.provider.CalendarContract.Events.DESCRIPTION, "Mail de $who")
        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, end)
        .putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, !hasTime)
    openOutside(context, intent, "Aucune application d'agenda trouvée.")
}

/** Opens another application, or says that there is none. */
internal fun openOutside(context: Context, intent: Intent, missing: String) {
    try {
        context.startActivity(intent)
    } catch (@Suppress("SwallowedException") e: ActivityNotFoundException) {
        toast(context, missing)
    }
}

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

private const val HOUR_MS = 3_600_000L
private const val TITLE_CHARS = 100
