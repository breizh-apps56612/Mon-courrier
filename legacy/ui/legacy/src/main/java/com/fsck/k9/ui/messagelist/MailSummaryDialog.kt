package com.fsck.k9.ui.messagelist

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ScrollView
import android.widget.TextView
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Sums up a mail, or its whole conversation when it has several mails, with the AI on the phone. The dates, amounts and tracking numbers found in the text are shown
 * at once (found without the AI), then the summary is written word by word.
 */
object MailSummaryDialog {
    private const val MAX_CHARS = 6_000

    /** [conversation] gives the mails of the conversation; it is called away from the screen. */
    internal fun show(
        context: Context,
        sender: String,
        subject: String,
        body: String,
        conversation: () -> List<ConversationMail> = { emptyList() },
    ) {
        MailRulesStore(context) // Prépare l'IA.
        if (!MailAi.isModelReady) {
            AiIntroActivity.openInstall(context)
            return
        }
        val text = body.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim().take(MAX_CHARS)
        val view = TextView(context).apply {
            setPadding(64, 24, 64, 24)
            textSize = 15f
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(context).apply { addView(view) }
        var header = header(text = "$subject\n$text")
        view.text = header + "● L'IA lit le mail…"
        val main = Handler(Looper.getMainLooper())
        var open = true
        val started = System.currentTimeMillis()
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Résumé par l'IA")
            .setView(scroll)
            .setPositiveButton("Fermer", null)
            .setNeutralButton("Ce mail seulement") { _, _ -> show(context, sender, subject, body) }
            .setOnDismissListener { open = false }
            .show()
        val onlyThis = dialog.getButton(android.content.DialogInterface.BUTTON_NEUTRAL)
        onlyThis.visibility = View.GONE
        val asker = Any()
        MailAi.takeOver(asker) // Le tri attend : le résumé passe avant.
        MailAi.runOnAiThread {
            val mails = runCatching(conversation).getOrDefault(emptyList())
            val day = SimpleDateFormat("d MMMM yyyy", Locale.FRANCE)
            val digest = if (mails.size > 1) ConversationDigest.of(mails, { day.format(Date(it)) }) else null
            if (digest != null) {
                header = header(digest)
                main.post {
                    if (!open) return@post
                    dialog.setTitle("Résumé de la conversation")
                    onlyThis.visibility = View.VISIBLE
                    view.text = header + "● L'IA lit la conversation…"
                }
            }
            val reply = runCatching {
                val engine = MailAi.engineForAssistant() ?: error("modèle absent")
                engine.createConversation(
                    ConversationConfig(
                        systemInstruction = contentsForModel(if (digest == null) PROMPT else CONVERSATION),
                        samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
                    ),
                ).use { talk ->
                    talk.sendStreaming(
                        if (digest == null) "De : $sender\nObjet : $subject\n\n$text" else "Objet : $subject\n\n${digest.text}",
                    ) { partial ->
                        main.post { if (open) view.text = header + partial.trim() + " ▌" }
                    }
                }
            }
            MailAi.giveBack(asker)
            AiRegister.add(
                if (reply.isSuccess) AiRegister.Kind.ASKED else AiRegister.Kind.ERROR,
                (if (reply.isSuccess) "Résumé écrit : " else "Résumé raté : ") + "$sender, « ${subject.cut(80)} »",
                tookMs = System.currentTimeMillis() - started,
            )
            MailAi.scheduleClose()
            val seconds = (System.currentTimeMillis() - started) / 1000
            main.post {
                if (!open) return@post
                view.text = reply.fold(
                    onSuccess = { header + it.trim() + "\n\n(écrit sur ton téléphone en $seconds s)" },
                    onFailure = { header + "Je n'ai pas réussi à faire ce résumé." },
                )
            }
        }
    }

    private fun header(text: String): String {
        val found = MailFacts.find(text)
        if (found.isEmpty()) return ""
        return "Repéré dans le mail :\n" + found.joinToString("") { "• $it\n" } + "\n"
    }

    private fun header(digest: Digest): String {
        if (digest.read == digest.total) return "${digest.total} mails lus.\n\n"
        return "Conversation longue : le premier mail et les derniers sont lus, soit ${digest.read} sur ${digest.total}.\n\n"
    }

    private val CONVERSATION = """
        Tu résumes en français une conversation par mail, du plus ancien au plus récent, pour une personne pressée.
        Écris d'abord en trois phrases au plus où en est la conversation aujourd'hui.
        Puis, une ligne par personne : ce qu'elle a dit ou demandé d'important.
        Puis, seulement si c'est le cas, ajoute ces lignes :
        Décidé : ce qui est d'accord.
        En attente : la question ou l'action qui reste, et de qui on l'attend.
        N'invente rien. Pas de titre, pas de markdown.
    """.trimIndent()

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
        amount.findAll(text).filter { !isCapital(text, it.range.first) }.map { it.value.replace(Regex("\\s+"), " ") }.distinct().toList()

    /** « SA au capital de 51 000 000 € », at the foot of the mails of companies: nothing for the person. */
    private fun isCapital(text: String, at: Int) = capital.containsMatchIn(text.substring((at - 30).coerceAtLeast(0), at))

    private val capital = Regex("""\bcapital[^\d]{0,20}$""", RegexOption.IGNORE_CASE)

    /** The dates written in [text], as they are written. */
    fun dates(text: String): List<String> = date.findAll(text).map { it.value }.distinct().toList()

    private val reference = Regex(
        """\b(?:n°|no|num[eé]ro|r[eé]f(?:[eé]rence)?\.?|commande|dossier|contrat|client|facture|suivi|police)\s*(?:de (?:commande|dossier|contrat|client|suivi|facture) )?""" +
            """(?:n°|:|#|est le)?\s*((?=[A-Z0-9/-]*\d)[A-Z0-9][A-Z0-9/-]{4,24})(?![\p{L}\d,])""",
        RegexOption.IGNORE_CASE,
    )

    /** The parcel, file, customer and order numbers written in [text]. */
    fun numbers(text: String): List<String> =
        (tracking.findAll(text).map { it.value } + reference.findAll(text).map { it.groupValues[1] }.filter { !date.matches(it) }).distinct().toList()

    fun find(text: String): List<String> {
        val result = mutableListOf<String>()
        amounts(text).take(5)
            .takeIf { it.isNotEmpty() }?.let { result.add("Montants : ${it.joinToString(", ")}") }
        date.findAll(text).map { it.value }.distinct().take(5).toList()
            .takeIf { it.isNotEmpty() }?.let { result.add("Dates : ${it.joinToString(", ")}") }
        tracking.findAll(text).map { it.value }.distinct().take(3).toList()
            .takeIf { it.isNotEmpty() }?.let { result.add("Numéro de suivi : ${it.joinToString(", ")}") }
        return result
    }
}
