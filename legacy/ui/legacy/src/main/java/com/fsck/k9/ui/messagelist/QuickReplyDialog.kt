package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.activity.MessageCompose
import com.fsck.k9.activity.compose.MessageActions
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * The AI writes a draft of the answer to a mail, on the phone. Nothing is sent: the draft opens in the usual reply
 * screen, where the person reads it, changes it and sends it.
 */
object QuickReplyDialog {
    private const val MAX_CHARS = 4_000

    private val ideas = listOf(
        "Dire oui, accepter",
        "Refuser poliment",
        "Remercier",
        "Demander plus d'informations",
        "Proposer un autre moment",
        "Autre idée…",
    )

    fun show(
        context: Context,
        reference: MessageReference,
        sender: String,
        senderAddress: String,
        subject: String,
        body: String,
    ) {
        MailRulesStore(context) // Prépare l'IA.
        if (!MailAi.isModelReady) {
            AiIntroActivity.openInstall(context)
            return
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Que veux-tu répondre ?")
            .setItems(ideas.toTypedArray()) { _, which ->
                if (which == ideas.lastIndex) {
                    askIdea(context) { idea -> write(context, reference, sender, senderAddress, subject, body, idea) }
                } else {
                    write(context, reference, sender, senderAddress, subject, body, ideas[which])
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun askIdea(context: Context, onIdea: (String) -> Unit) {
        val field = EditText(context).apply {
            hint = "Par exemple : d'accord pour jeudi, mais plutôt à 18 h"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val box = FrameLayout(context).apply {
            setPadding(64, 16, 64, 0)
            addView(field)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Ton idée en quelques mots")
            .setView(box)
            .setPositiveButton("Écrire") { _, _ -> field.text.toString().trim().takeIf { it.isNotEmpty() }?.let(onIdea) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    /**
     * Writes the draft of an answer that says [idea]. The model must be ready. With [isOwnMail], [body] is a mail the
     * person sent to [sender], and the draft follows it up.
     */
    fun write(
        context: Context,
        reference: MessageReference,
        sender: String,
        senderAddress: String,
        subject: String,
        body: String,
        idea: String,
        title: String = idea,
        isOwnMail: Boolean = false,
    ) {
        val text = body.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim().take(MAX_CHARS)
        val view = TextView(context).apply {
            setPadding(64, 24, 64, 24)
            textSize = 15f
            setTextIsSelectable(true)
            this.text = "● L'IA lit le mail et prépare un brouillon…"
        }
        val main = Handler(Looper.getMainLooper())
        var open = true
        var draft: String? = null
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Brouillon : $title")
            .setView(ScrollView(context).apply { addView(view) })
            .setPositiveButton("Ouvrir dans la réponse", null)
            .setNegativeButton("Fermer", null)
            .setOnDismissListener { open = false }
            .show()
        val openButton = dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
        openButton.isEnabled = false
        openButton.setOnClickListener {
            val ready = draft ?: return@setOnClickListener
            context.startActivity(
                MessageActions.getActionReplyIntent(context, reference).putExtra(MessageCompose.EXTRA_AI_DRAFT, ready),
            )
            dialog.dismiss()
        }
        var note = ""
        val asker = Any()
        MailAi.takeOver(asker) // Le tri attend : le brouillon passe avant.
        MailAi.runOnAiThread {
            val started = System.currentTimeMillis()
            // Relu à chaque brouillon : le style suit les derniers mails envoyés.
            val style = if (WritingStyle.isEnabled(context)) {
                runCatching { WritingStyle.load(reference.accountId) }.getOrNull()
            } else {
                null
            }
            note = styleNote(style, senderAddress, sender)
            val reply = runCatching {
                val engine = MailAi.engineForAssistant() ?: error("modèle absent")
                engine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(instructions(style, senderAddress, text, isOwnMail)),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    ),
                ).use { conversation ->
                    conversation.sendStreaming(
                        if (isOwnMail) {
                            "Ce que je veux écrire : $idea\n\nLe mail que j'ai envoyé :\nÀ : $sender\nObjet : $subject\n\n$text"
                        } else {
                            "Ce que je veux répondre : $idea\n\nLe mail reçu :\nDe : $sender\nObjet : $subject\n\n$text"
                        },
                    ) { partial -> main.post { if (open) view.text = note + partial.trim() + " ▌" } }
                }
            }
            MailAi.giveBack(asker)
            AiRegister.add(
                if (reply.isSuccess) AiRegister.Kind.ASKED else AiRegister.Kind.ERROR,
                (if (reply.isSuccess) "Brouillon écrit : " else "Brouillon raté : ") + "$sender, « ${subject.take(80)} »",
                tookMs = System.currentTimeMillis() - started,
            )
            MailAi.scheduleClose()
            main.post {
                if (!open) return@post
                reply.onSuccess {
                    draft = it.trim()
                    val unknown = StyleProfile.unknownNumbers(it, "$subject\n$text\n$idea")
                    val warning = if (unknown.isEmpty()) {
                        ""
                    } else {
                        "\n\n⚠ À vérifier, absent du mail reçu : ${unknown.joinToString(", ")}"
                    }
                    view.text = note + draft + warning
                    openButton.isEnabled = true
                }.onFailure { view.text = "Je n'ai pas réussi à écrire le brouillon." }
            }
        }
    }

    /** Says above the draft where the style comes from. */
    private fun styleNote(style: StyleProfile?, address: String, sender: String): String {
        if (style == null) return ""
        if (style.isEmpty) return "✍️ Style neutre : aucun mail écrit par toi sur ce téléphone pour l'instant.\n\n"
        val same = style.sentTo(address).size
        val toSender = if (same > 0) ", dont $same à $sender" else ""
        return "✍️ Dans ton style, d'après ${style.mails.size} mail(s) envoyé(s)$toSender.\n\n"
    }

    private fun instructions(style: StyleProfile?, address: String, received: String, isOwnMail: Boolean): String {
        val prompt = if (isOwnMail) FOLLOW_UP else PROMPT
        return if (style == null || style.isEmpty) "$prompt\n$NEUTRAL" else "$prompt\n${style.prompt(address, received)}"
    }

    private val PROMPT = """
        Tu écris en français le brouillon d'une réponse à un mail, pour la personne qui l'a reçu.
        Suis son idée. Garde le tutoiement ou le vouvoiement du mail reçu, sois bref et naturel.
        Écris seulement le texte de la réponse, sans objet ni markdown.
        N'invente aucun fait, aucune date, aucun chiffre qui ne soit ni dans le mail ni dans l'idée.
    """.trimIndent()

    private val FOLLOW_UP = """
        Tu écris en français le brouillon d'un nouveau message, pour une personne qui revient sur un mail qu'elle a
        elle-même envoyé. Tu écris à sa place, à la même personne, en disant « je ».
        Suis son idée et parle du vrai sujet du mail. Garde le tutoiement ou le vouvoiement du mail, sois bref et naturel.
        Écris seulement le texte du message, sans objet ni markdown.
        N'invente aucun fait, aucune excuse précise, aucune date, aucun chiffre.
    """.trimIndent()

    private const val NEUTRAL = "Garde le ton du mail reçu. Mets la formule de politesse, sans signature."
}
