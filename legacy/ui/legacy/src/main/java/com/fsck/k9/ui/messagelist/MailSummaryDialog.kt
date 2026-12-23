package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.ScrollView
import android.widget.TextView
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Sums up one mail with the AI on the phone. The dates, amounts and tracking numbers found in the text are shown
 * at once (found without the AI), then the summary is written word by word.
 */
object MailSummaryDialog {
    private const val MAX_CHARS = 6_000

    fun show(context: Context, sender: String, subject: String, body: String) {
        MailRulesStore(context) // Prépare l'IA.
        if (!MailAi.isModelReady) {
            AiIntroActivity.openInstall(context)
            return
        }
        val text = body.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim().take(MAX_CHARS)
        val found = MailFacts.find("$subject\n$text")
        val view = TextView(context).apply {
            setPadding(64, 24, 64, 24)
            textSize = 15f
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(context).apply { addView(view) }
        val header = buildString {
            if (found.isNotEmpty()) {
                appendLine("Repéré dans le mail :")
                found.forEach { appendLine("• $it") }
                appendLine()
            }
        }
        view.text = header + "● L'IA lit le mail…"
        val main = Handler(Looper.getMainLooper())
        var open = true
        val started = System.currentTimeMillis()
        MaterialAlertDialogBuilder(context)
            .setTitle("Résumé par l'IA")
            .setView(scroll)
            .setPositiveButton("Fermer", null)
            .setOnDismissListener { open = false }
            .show()
        val asker = Any()
        MailAi.takeOver(asker) // Le tri attend : le résumé passe avant.
        MailAi.runOnAiThread {
            val reply = runCatching {
                val engine = MailAi.engineForAssistant() ?: error("modèle absent")
                engine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(PROMPT),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    ),
                ).use { conversation ->
                    conversation.sendStreaming("De : $sender\nObjet : $subject\n\n$text") { partial ->
                        main.post { if (open) view.text = header + partial.trim() + " ▌" }
                    }
                }
            }
            MailAi.giveBack(asker)
            AiRegister.add(
                if (reply.isSuccess) AiRegister.Kind.ASKED else AiRegister.Kind.ERROR,
                (if (reply.isSuccess) "Résumé écrit : " else "Résumé raté : ") + "$sender, « ${subject.take(80)} »",
                tookMs = System.currentTimeMillis() - started,
            )
            MailAi.scheduleClose()
            val seconds = (System.currentTimeMillis() - started) / 1000
            main.post {
                if (!open) return@post
                view.text = reply.fold(
                    onSuccess = { header + it.trim() + "\n\n(écrit sur ton téléphone en $seconds s)" },
                    onFailure = { header + "Je n'ai pas réussi à résumer ce mail." },
                )
            }
        }
    }

    private val PROMPT = """
        Tu résumes un mail en français, pour une personne qui veut aller vite.
        Écris d'abord le résumé en trois phrases au plus.
        Puis, seulement si le mail en contient, ajoute ces lignes :
        À faire : ce que la personne doit faire, avec la date limite.
        Dates : les dates importantes.
        Montants : les sommes d'argent.
        Pas de titre, pas de markdown.
    """.trimIndent()
}

/** Dates, amounts and tracking numbers found in a text, without the AI. */
internal object MailFacts {
    private val amount = Regex("""(\d{1,3}(?:[  .]\d{3})*(?:,\d{2})?|\d+(?:[.,]\d{2})?)\s?(€|EUR|euros?)""", RegexOption.IGNORE_CASE)
    private val date = Regex(
        """\b(\d{1,2}[/.]\d{1,2}[/.]\d{2,4}|\d{1,2}(?:er)? (?:janvier|février|mars|avril|mai|juin|juillet|août|""" +
            """septembre|octobre|novembre|décembre)(?: \d{4})?)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val tracking = Regex(
        """\b(\d[A-Z]\d{11}|[A-Z]{2}\d{9}[A-Z]{2}|1Z[0-9A-Z]{16}|\d{12,14})\b""",
    )

    /** The sums of money written in [text], as they are written. */
    fun amounts(text: String): List<String> =
        amount.findAll(text).map { it.value.replace(Regex("\\s+"), " ") }.distinct().toList()

    /** The dates written in [text], as they are written. */
    fun dates(text: String): List<String> = date.findAll(text).map { it.value }.distinct().toList()

    fun find(text: String): List<String> {
        val result = mutableListOf<String>()
        amount.findAll(text).map { it.value.replace(Regex("\\s+"), " ") }.distinct().take(5).toList()
            .takeIf { it.isNotEmpty() }?.let { result.add("Montants : ${it.joinToString(", ")}") }
        date.findAll(text).map { it.value }.distinct().take(5).toList()
            .takeIf { it.isNotEmpty() }?.let { result.add("Dates : ${it.joinToString(", ")}") }
        tracking.findAll(text).map { it.value }.distinct().take(3).toList()
            .takeIf { it.isNotEmpty() }?.let { result.add("Numéro de suivi : ${it.joinToString(", ")}") }
        return result
    }
}
