package com.fsck.k9.ui.messagelist

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.compose.MessageActions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/** What the AI noticed by itself, shown on the first screen without being asked. Nothing is drawn when all is well. */
@Composable
internal fun AiHomeTiles(modifier: Modifier = Modifier, max: Int = MAX_TILES) {
    val pledges = MailPromises.open
    if (pledges.isEmpty()) return
    val context = LocalContext.current
    // Une promesse d'abord, puis une réponse qui manque : pas deux fois la même chose.
    val shown = (pledges.distinctBy { it.kind } + pledges).distinct().take(max)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        shown.forEach { PledgeTile(context, it) }
    }
}

@Composable
private fun PledgeTile(context: Context, pledge: Pledge) {
    val letter = pledge.letter
    val name = letter.name.take(MAX_NAME)
    val now = System.currentTimeMillis()
    if (pledge.kind == Pledge.Kind.PROMISE) {
        AiTile(
            label = "Tu l'avais promis à $name",
            sentence = "« ${pledge.quote} »\nC'était ${dayOf(letter.date)}.",
            actions = listOf(
                AiAction("Écrire", "tenir parole", LookIcons.Reply, AiTint.reply) { write(context, letter, "") },
                AiAction("Prévenir", "mot d'excuse prêt", lookIcon("notifications"), AiTint.day) {
                    write(context, letter, excuse(letter))
                },
                AiAction("C'est fait", "ne plus en parler", LookIcons.Check, AiTint.quiet) { MailPromises.close(pledge) },
            ),
        )
    } else {
        AiTile(
            label = "On te doit une réponse",
            sentence = "$name ne t'a pas répondu depuis ${PromiseRules.days(letter.date, now)} jours : « ${pledge.quote} »",
            actions = listOf(
                AiAction("Relancer", "message prêt", LookIcons.Reply, AiTint.reply) { write(context, letter, reminder(letter)) },
                AiAction("Attendre", "encore une semaine", LookIcons.Clock, AiTint.clock) { MailPromises.wait(pledge) },
                AiAction("Oublier", "ne plus en parler", LookIcons.Check, AiTint.quiet) { MailPromises.close(pledge) },
            ),
            tint = AiTint.day,
        )
    }
}

private fun dayOf(date: Long) = SimpleDateFormat("'le' EEEE d MMMM", Locale.FRENCH).format(Date(date))

private fun excuse(letter: SentLetter) = if (PromiseRules.isFormal(letter.text)) {
    "Bonjour,\n\nJe n'ai pas oublié ce que je vous avais promis, j'ai simplement pris du retard. " +
        "Je m'en occupe au plus vite.\n\nBonne journée"
} else {
    "Coucou,\n\nJe n'ai pas oublié ce que je t'avais promis, j'ai juste pris du retard. Je m'en occupe au plus vite.\n\nÀ bientôt"
}

private fun reminder(letter: SentLetter) = if (PromiseRules.isFormal(letter.text)) {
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

private const val MAX_TILES = 2
private const val MAX_NAME = 30
