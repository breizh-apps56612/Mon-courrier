package com.fsck.k9.ui.messagelist

import com.google.ai.edge.litertlm.Conversation
import org.json.JSONObject

/**
 * Turns what the small AI writes into a useful answer, and checks it before it is shown:
 * - the action lines are read even when the model breaks the format a little (JSON over several lines, code
 *   fences, single quotes, trailing commas, a category written another way);
 * - when an answer should contain actions but none is usable, the model is asked once to write them again;
 * - when it still fails, an answer computed without the AI is given, so the person never gets an empty list.
 */
internal object AssistantBrain {
    data class Outcome(
        val entry: ChatEntry,
        val actionLines: Int,
        val repaired: Boolean,
        val fallback: Boolean,
        val raw: String,
    )

    private val wantsActions = Regex(
        "filtr|r[eè]gle|range|ranger|trie|trier|class|supprim|efface|enl[eè]ve|archiv|marque|nettoi|nettoy|" +
            "m[eé]nage|cherche|trouve|montre|mets |met |d[eé]place",
        RegexOption.IGNORE_CASE,
    )
    private val wantsFilters = Regex("filtr|r[eè]gle|range|ranger|trie|trier|class|mets |met |d[eé]place", RegexOption.IGNORE_CASE)
    private val wantsCleanup = Regex("supprim|efface|enl[eè]ve|nettoi|nettoy|m[eé]nage", RegexOption.IGNORE_CASE)

    /** Sends [question] and returns a checked answer. Runs on the AI thread. */
    fun answer(
        conversation: Conversation,
        question: String,
        modelText: String,
        mails: List<MessageListItem>,
        rules: List<MailRule>,
        onText: (String) -> Unit,
    ): Outcome {
        val reply = conversation.sendStreaming(modelText, onText)
        var parsed = parse(reply, mails, rules)
        val needsActions = wantsActions.containsMatchIn(question) || parsed.dangling || parsed.actionLines > 0
        var repaired = false
        var raw = reply
        if (needsActions && parsed.actions.isEmpty()) {
            // Une seconde chance, avec le format rappelé et des exemples concrets.
            repaired = true
            val again = runCatching { conversation.sendStreaming(repairPrompt(question, mails), onText) }.getOrNull()
            if (again != null) {
                raw += "\n--- relance ---\n$again"
                val second = parse(again, mails, rules)
                if (second.actions.isNotEmpty()) parsed = second.copy(text = parsed.text.ifBlank { second.text })
            }
        }
        if (parsed.actions.isNotEmpty() || (!needsActions && parsed.text.isNotBlank())) {
            return Outcome(entryOf(parsed), parsed.actionLines, repaired, fallback = false, raw = raw)
        }
        // Toujours rien d'utilisable : réponse calculée sans l'IA, ou invitation claire à reformuler.
        val fallback = when {
            wantsFilters.containsMatchIn(question) -> InstantAnswers.filters(mails, rules, minMails = 2)
            wantsCleanup.containsMatchIn(question) -> InstantAnswers.cleanup(mails, rules)
            else -> null
        }
        val entry = fallback?.let {
            it.copy(text = "L'IA n'a pas su proposer d'action précise. " + it.text)
        } ?: ChatEntry(
            fromUser = false,
            text = parsed.text.takeIf { it.isNotBlank() && !parsed.dangling }
                ?: "Je n'ai pas trouvé de réponse utile. Essaie par exemple : « Range les mails d'Amazon dans " +
                "Colis », « Marque les promos comme lues » ou « Trouve les mails de Maman ».",
        )
        return Outcome(entry, parsed.actionLines, repaired, fallback = fallback != null, raw = raw)
    }

    data class Parsed(val text: String, val actions: List<ProposedAction>, val actionLines: Int, val dangling: Boolean)

    fun parse(reply: String, mails: List<MessageListItem>, rules: List<MailRule>): Parsed {
        val cleaned = reply.replace("```json", "").replace("```", "").replace("**", "")
        val text = StringBuilder()
        val jsons = mutableListOf<String>()
        var i = 0
        val lines = cleaned.lines()
        while (i < lines.size) {
            val line = lines[i]
            val at = line.indexOf("ACTION")
            if (at < 0) {
                text.appendLine(line)
                i++
                continue
            }
            // Le JSON peut continuer sur les lignes suivantes : on lit jusqu'à l'accolade qui ferme.
            val buffer = StringBuilder(line.substring(at + "ACTION".length))
            var depth = buffer.count { it == '{' } - buffer.count { it == '}' }
            while (depth > 0 && i + 1 < lines.size) {
                i++
                buffer.append(' ').append(lines[i])
                depth = buffer.count { it == '{' } - buffer.count { it == '}' }
            }
            val start = buffer.indexOf("{")
            val end = buffer.lastIndexOf("}")
            if (start >= 0 && end > start) jsons.add(buffer.substring(start, end + 1))
            i++
        }
        val actions = jsons.mapNotNull { lenient(it) }
            .mapNotNull { AssistantActions.fromJson(it, mails, rules) }
            .distinctBy { it.title }
        val shown = text.toString().replace(Regex("\n{3,}"), "\n\n").trim()
        val dangling = shown.endsWith(":") && actions.isEmpty()
        val finalText = if (dangling) shown.lines().dropLast(1).joinToString("\n").trim() else shown
        return Parsed(finalText, actions, jsons.size, dangling)
    }

    private fun entryOf(parsed: Parsed) = ChatEntry(
        fromUser = false,
        text = parsed.text.ifBlank { "Voici ce que je propose :" },
        actions = parsed.actions,
    )

    /** Reads a JSON object written a little wrong by the model. */
    fun lenient(value: String): JSONObject? {
        runCatching { return JSONObject(value) }
        val fixed = value
            .replace('“', '"').replace('”', '"').replace('«', '"').replace('»', '"')
            .replace(Regex("""'([^']*)'\s*:"""), "\"$1\":")
            .replace(Regex(""":\s*'([^']*)'"""), ":\"$1\"")
            .replace(Regex(""",\s*}"""), "}")
        return runCatching { JSONObject(fixed) }.getOrNull()
    }

    /** A category written another way by the model ("Promotions", "Banque", "Famille"…). */
    fun category(name: String): MailCategory? {
        MailRulesStore.categoryFromName(name)?.let { return it }
        val n = MailRulesStore.normalize(name)
        return when {
            n.isBlank() -> null
            listOf("promo", "pub", "newsletter", "marketing", "offre", "solde").any { it in n } -> MailCategory.PROMO
            listOf("banque", "factur", "finance", "paiement", "impot", "compte").any { it in n } -> MailCategory.BANK
            listOf("reseau", "social", "facebook", "linkedin", "instagram", "notif").any { it in n } -> MailCategory.SOCIAL
            listOf("colis", "livraison", "commande", "achat", "envoi").any { it in n } -> MailCategory.PARCELS
            listOf("personne", "famille", "ami", "perso", "conversation", "contact").any { it in n } -> MailCategory.PEOPLE
            else -> null
        }
    }

    private fun repairPrompt(question: String, mails: List<MessageListItem>): String {
        val senders = mails.groupBy { it.displayName.toString() }.entries.sortedByDescending { it.value.size }
            .take(6).joinToString(", ") { it.key }
        val categories = MailCategory.entries.joinToString(", ") { it.label }
        return """
            Ta réponse ne contient aucune action utilisable pour : « $question ».
            Réécris seulement les actions, une par ligne, sans autre texte, au format exact :
            ACTION {"action":"creer_filtre","regle":"de:amazon","categorie":"Colis","sous_filtre":"Amazon"}
            ACTION {"action":"marquer_lu","categorie":"Promos","non_lus":true}
            ACTION {"action":"supprimer","categorie":"Promos","lus":true,"jours":30}
            ACTION {"action":"chercher","de":"maman"}
            "categorie" doit être une de : $categories.
            Utilise de vrais expéditeurs de la boîte, par exemple : $senders.
        """.trimIndent()
    }
}
