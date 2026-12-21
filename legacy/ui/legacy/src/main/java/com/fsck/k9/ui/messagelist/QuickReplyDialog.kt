package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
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

    fun show(context: Context, reference: MessageReference, sender: String, subject: String, body: String) {
        MailRulesStore(context) // Prépare l'IA.
        if (!MailAi.isModelReady) {
            Toast.makeText(context, "Télécharge d'abord l'IA depuis la pastille « ✨ IA ».", Toast.LENGTH_LONG).show()
            return
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Que veux-tu répondre ?")
            .setItems(ideas.toTypedArray()) { _, which ->
                if (which == ideas.lastIndex) {
                    askIdea(context) { idea -> write(context, reference, sender, subject, body, idea) }
                } else {
                    write(context, reference, sender, subject, body, ideas[which])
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

    private fun write(
        context: Context,
        reference: MessageReference,
        sender: String,
        subject: String,
        body: String,
        idea: String,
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
            .setTitle("Brouillon : $idea")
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
        MailAi.assistantActive = true // Le tri attend : le brouillon passe avant.
        MailAi.runOnAiThread {
            val reply = runCatching {
                val engine = MailAi.engineForAssistant() ?: error("modèle absent")
                engine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(PROMPT),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    ),
                ).use { conversation ->
                    conversation.sendStreaming(
                        "Ce que je veux répondre : $idea\n\nLe mail reçu :\nDe : $sender\nObjet : $subject\n\n$text",
                    ) { partial -> main.post { if (open) view.text = partial.trim() + " ▌" } }
                }
            }
            MailAi.assistantActive = false
            MailAi.scheduleClose()
            main.post {
                if (!open) return@post
                reply.onSuccess {
                    draft = it.trim()
                    view.text = draft
                    openButton.isEnabled = true
                }.onFailure { view.text = "Je n'ai pas réussi à écrire le brouillon." }
            }
        }
    }

    private val PROMPT = """
        Tu écris en français le brouillon d'une réponse à un mail, pour la personne qui l'a reçu.
        Suis son idée. Garde le ton du mail reçu (tutoiement ou vouvoiement), sois bref et naturel.
        Écris seulement le texte de la réponse, avec la formule de politesse, sans objet ni signature,
        sans markdown. N'invente aucun fait, aucune date, aucun chiffre qui ne soit ni dans le mail ni dans l'idée.
    """.trimIndent()
}
