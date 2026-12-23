package com.fsck.k9.ui.messagelist

import android.content.Context
import android.util.Log
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.mailstore.MessageViewInfo
import com.fsck.k9.message.html.HtmlConverter
import com.google.android.material.bottomsheet.BottomSheetDialog
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/**
 * « Attends, avant d'envoyer »: when the person taps « Envoyer » and a file or an answer was forgotten, a tile says
 * so before the mail leaves. The person always keeps the last word (see [SendRules]).
 */
internal object SendCheck {
    private const val TAG = "MonCourrierEnvoi"

    /**
     * True when something is forgotten: the tile is shown and the mail waits. [onSend] sends it as it is, [onJoin]
     * opens the choice of a file and [onWrite] goes back to the text.
     */
    @JvmStatic
    @Suppress("LongParameterList")
    fun stops(
        context: Context,
        typed: String,
        subject: String,
        hasFiles: Boolean,
        answered: MessageViewInfo?,
        onJoin: Runnable,
        onWrite: Runnable,
        onSend: Runnable,
    ): Boolean {
        // Une vérification qui échoue ne doit jamais empêcher d'envoyer.
        val forgotten = runCatching {
            SendRules.check(typed, subject, hasFiles, answered?.text?.let { HtmlConverter.htmlToText(it) })
        }.onFailure { Log.w(TAG, "vérification impossible : ${it.javaClass.simpleName}") }.getOrDefault(emptyList())
        if (forgotten.isEmpty()) return false
        Log.i(TAG, "envoi retenu : ${forgotten.joinToString { it.kind.name }}")
        show(context, forgotten, onJoin, onWrite, onSend)
        return true
    }

    private fun show(context: Context, forgotten: List<Forgotten>, onJoin: Runnable, onWrite: Runnable, onSend: Runnable) {
        val dialog = BottomSheetDialog(context)
        fun action(run: Runnable): () -> Unit = {
            dialog.dismiss()
            run.run()
        }
        val actions = forgotten.map {
            when (it.kind) {
                Forgotten.Kind.ATTACHMENT ->
                    AiAction("Joindre", "choisir le fichier", lookIcon("attachment"), AiTint.reply, action(onJoin))
                Forgotten.Kind.QUESTION ->
                    AiAction("Compléter", "ajouter la réponse", LookIcons.Reply, AiTint.day, action(onWrite))
            }
        } + AiAction("Envoyer", "comme ça", LookIcons.Send, AiTint.quiet, action(onSend))
        val sentence = forgotten.joinToString("\n\n") { "${it.sentence}\n« ${it.proof} »" }
        dialog.setContentView(
            ComposeView(context).apply {
                setContent {
                    AiTile("Attends, avant d'envoyer", sentence, actions, Modifier.padding(16.dp), AiTint.warn)
                }
            },
        )
        dialog.show()
    }
}
