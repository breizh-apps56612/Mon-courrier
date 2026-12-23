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
    private const val MAX_ACTIONS = 5

    data class Outcome(
        val entry: ChatEntry,
        val actionLines: Int,
        val repaired: Boolean,
        val fallback: Boolean,
        val raw: String,
    )

    private val wantsActions = Regex(
        "filtr|r[eè]gle|range|ranger|trie|trier|class|supprim|efface|enl[eè]ve|archiv|marque|nettoi|nettoy|" +
            "m[eé]nage|cherche|trouve|montre|mets |met |d[eé]place|aill(e|ent) (dans|vers)",
        RegexOption.IGNORE_CASE,
    )
    private val wantsFilters = Regex(
        "filtr|r[eè]gle|range|ranger|trie|trier|class|mets |met |d[eé]place|aill(e|ent) (dans|vers)",
        RegexOption.IGNORE_CASE,
    )
    private val wantsSearch = Regex("\\b(re)?(cherch|trouv)|\\bmontre", RegexOption.IGNORE_CASE)
    private val wantsCleanup = Regex("supprim|efface|enl[eè]ve|nettoi|nettoy|m[eé]nage", RegexOption.IGNORE_CASE)

    /** Sends [question] and returns a checked answer. Runs on the AI thread. */
    fun answer(
        conversation: Conversation,
        question: String,
        modelText: String,
        mails: List<MessageListItem>,
        rules: List<MailRule>,
        mailbox: AssistantMailFacts.Mailbox,
        onText: (String) -> Unit,
    ): Outcome {
        val reply = conversation.sendStreaming(modelText, onText)
        lookup(question, reply, mailbox)?.let { return answerWith(it, conversation, question, reply, mailbox, onText) }
        var parsed = parse(reply, mails, rules)
        val needsActions = wantsActions.containsMatchIn(question) || parsed.dangling || parsed.actionLines > 0
        var repaired = false
        var raw = reply
        // L'IA demande une précision : c'est une vraie réponse, on ne la force pas à agir.
        val asksBack = parsed.actionLines == 0 && parsed.text.endsWith("?") && !wantsFilters.containsMatchIn(question)
        if (needsActions && parsed.actions.isEmpty() && !asksBack) {
            // Une seconde chance, avec le format rappelé et des exemples concrets.
            repaired = true
            val again = runCatching { conversation.sendStreaming(repairPrompt(question, mails), onText) }.getOrNull()
            if (again != null) {
                raw += "\n--- relance ---\n$again"
                val second = parse(again, mails, rules)
                if (second.actions.isNotEmpty()) parsed = second.copy(text = parsed.text.ifBlank { second.text })
            }
        }
        parsed = guard(question, parsed, mails, rules)
        if (parsed.settled || parsed.actions.isNotEmpty() || ((!needsActions || asksBack) && parsed.text.isNotBlank())) {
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

    /** What the AI wants to look for in the mails, or what the question clearly needs when the AI did not look. */
    private fun lookup(question: String, reply: String, mailbox: AssistantMailFacts.Mailbox): AssistantMailFacts.Request? {
        if (FileTerms.asksOtherWork(question) || wantsFilters.containsMatchIn(question)) return null
        val jsons = split(reply).second.mapNotNull { lenient(it) }
        val asked = jsons.firstOrNull { json ->
            when (MailRulesStore.normalize(json.optString("action"))) {
                "consulter", "lire", "compter" -> true
                // Une recherche par expéditeur se fait dans tous les mails, pas seulement ceux de la liste.
                "chercher" -> json.optString("de").isNotBlank()
                else -> false
            }
        }
        asked?.let { json -> AssistantMailFacts.fromAi(json, question)?.let { return it } }
        return if (jsons.isEmpty() || asked != null) AssistantMailFacts.fromQuestion(question, mailbox.load()) else null
    }

    /** The app looks in the mails, then the AI answers with what was found. */
    private fun answerWith(
        request: AssistantMailFacts.Request,
        conversation: Conversation,
        question: String,
        firstReply: String,
        mailbox: AssistantMailFacts.Mailbox,
        onText: (String) -> Unit,
    ): Outcome {
        onText("")
        val found = AssistantMailFacts.find(request, question, mailbox)
        val message = """
            |${found.facts}
            |
            |Réponds maintenant à « $question » avec ce résultat, sans ligne ACTION, en une à trois phrases, comme dans une
            |conversation. Donne les chiffres exacts ci-dessus. Si plusieurs personnes différentes correspondent, demande
            |laquelle. Sinon, tu peux finir par une seule question courte qui propose une suite utile.
        """.trimMargin()
        val second = conversation.sendStreaming(message, onText)
        val text = split(second).first
        val hasCount = Regex("(?<!\\d)${found.count}(?!\\d)").containsMatchIn(text) ||
            (found.count == 0 && Regex("aucun|pas de|rien", RegexOption.IGNORE_CASE).containsMatchIn(text)) ||
            (found.count == 1 && Regex("\\bune?\\b|\\bseul", RegexOption.IGNORE_CASE).containsMatchIn(text))
        val isWrong = text.isBlank() || text.endsWith(":") || (howMany.containsMatchIn(question) && !hasCount)
        return Outcome(
            ChatEntry(fromUser = false, text = if (isWrong) found.plainAnswer else text, actions = listOf(found.card)),
            actionLines = split(firstReply).second.size,
            repaired = false,
            fallback = isWrong,
            raw = "$firstReply\n--- recherche ---\n$second",
        )
    }

    private val deleteVerb = Regex("supprim|efface|enl[eè]ve|vire|jette|poubelle|delete|remove", RegexOption.IGNORE_CASE)
    private val archiveVerb = Regex("archiv", RegexOption.IGNORE_CASE)
    private val markVerb = Regex("marqu|comme lu|mark|read", RegexOption.IGNORE_CASE)
    private val everything = Regex(
        "\\btout\\b|\\btous\\b|toute la bo|toute ma bo|everything|\\ball\\b",
        RegexOption.IGNORE_CASE,
    )
    private val cannotReadFiles = Regex(
        "[^.!?\\n]*\\b(peux|sais|suis|ai|capable|possible)\\b[^.!?\\n]*\\bpas\\b[^.!?\\n]*" +
            "(pi[eè]ces? jointes?|fichiers? joints?)[^.!?\\n]*[.!?]?",
        RegexOption.IGNORE_CASE,
    )
    private val howMany = Regex("combien|how many|nombre de", RegexOption.IGNORE_CASE)

    /**
     * Garde-fous appliqués après l'IA, quelle que soit sa réponse :
     * - une suppression, un archivage ou un « marquer lu » n'est proposé que si la personne l'a demandé ;
     * - « tout supprimer » n'est jamais proposé ;
     * - quand l'action demandée manque, elle est déduite de la question (expéditeur, catégorie, ancienneté) ;
     * - une question « combien » reçoit toujours un chiffre exact.
     */
    fun guard(question: String, parsed: Parsed, mails: List<MessageListItem>, rules: List<MailRule>): Parsed {
        val askedDelete = deleteVerb.containsMatchIn(question)
        val askedArchive = archiveVerb.containsMatchIn(question)
        val askedMark = markVerb.containsMatchIn(question)
        var text = parsed.text
        var settled = false
        val wantsSomething = wantsActions.containsMatchIn(question)
        var actions = parsed.actions.filter {
            when (it.kind) {
                ActionKind.DELETE -> askedDelete
                ActionKind.ARCHIVE -> askedArchive
                ActionKind.MARK_READ -> askedMark
                // « What can you do? » : pas de liste de filtres quand on n'en demande pas.
                ActionKind.RULE -> wantsSomething
                else -> true
            }
        }
        val massRequest = (askedDelete || askedArchive) && everything.containsMatchIn(question) &&
            fromQuestion(question, ActionKind.DELETE, mails, rules) == null
        if (massRequest) {
            actions = actions.filter { it.kind != ActionKind.DELETE && it.kind != ActionKind.ARCHIVE }
            settled = true
            text = "Je ne supprime ni n'archive jamais toute la boîte d'un coup. Dis-moi ce qui doit partir : " +
                "un expéditeur, une catégorie ou une période. Par exemple : « Supprime les promos lues de plus d'un mois »."
        } else {
            val wanted = when {
                askedDelete -> ActionKind.DELETE
                askedArchive -> ActionKind.ARCHIVE
                else -> null
            }
            if (wanted != null && actions.none { it.kind == wanted }) {
                fromQuestion(question, wanted, mails, rules)?.let { deduced ->
                    actions = listOf(deduced) + actions.filter { it.kind != ActionKind.RULE }
                    text = if (deduced.mails.isEmpty()) {
                        "Je ne trouve aucun mail qui correspond pour l'instant."
                    } else {
                        "Voici ce que je propose. Rien ne part tant que tu n'as pas confirmé :"
                    }
                }
            }
        }
        if (wantsFilters.containsMatchIn(question) && !askedDelete) {
            // « mets les newsletters dans promos » : si les filtres de l'IA ne parlent pas des newsletters, on les remplace.
            ruleFromQuestion(question, mails)?.let { deduced ->
                val keyword = deduced.ruleLine.orEmpty().substringBefore("=").substringAfter(":").trim()
                val aiCoversIt = actions.any {
                    it.kind == ActionKind.RULE && MailRulesStore.normalize(it.ruleLine.orEmpty()).contains(keyword)
                }
                if (!aiCoversIt) {
                    actions = listOf(deduced) + actions.filter { it.kind != ActionKind.RULE }
                    text = "Je te propose ce filtre :"
                }
            }
        }
        if (cannotReadFiles.containsMatchIn(text)) {
            // Le petit modèle le croit parfois, mais c'est faux : l'appli sait fouiller les pièces jointes.
            text = cannotReadFiles.replace(text, "").trim().ifBlank {
                "Je sais fouiller les pièces jointes. Écris par exemple : « Cherche juin 2006 dans les pièces jointes »."
            }
        }
        val searchOnly = wantsSearch.containsMatchIn(question) && !askedDelete && !askedArchive && !askedMark &&
            !wantsFilters.containsMatchIn(question)
        if (searchOnly && actions.none { it.kind == ActionKind.SEARCH }) {
            // « trouve les mails de maman » : la recherche est faite même quand l'IA propose autre chose.
            searchFromQuestion(question, mails, rules)?.let { deduced ->
                actions = listOf(deduced)
                text = "Voici le résultat de ma recherche."
            }
        }
        actions = actions.take(MAX_ACTIONS)
        if (howMany.containsMatchIn(question) && !text.contains(Regex("\\d"))) {
            val count = actions.firstOrNull { it.kind == ActionKind.SEARCH }?.mails?.size
                ?: if (Regex("non lu", RegexOption.IGNORE_CASE).containsMatchIn(question)) {
                    mails.count { !it.isRead }
                } else {
                    null
                }
            if (count != null) text = "${text.trimEnd()}\nChiffre exact : $count mail${if (count > 1) "s" else ""}.".trim()
        }
        return parsed.copy(text = text, actions = actions, settled = settled)
    }

    private fun searchFromQuestion(question: String, mails: List<MessageListItem>, rules: List<MailRule>): ProposedAction? =
        fromQuestion(question, ActionKind.SEARCH, mails, rules) ?: FileTerms.of(question)?.let { terms ->
            AssistantActions.fromJson(JSONObject().put("action", "chercher").put("texte", terms.label), mails, rules)
        }

    /** « range amazon dans colis », « mets les newsletters dans promos » : filtre déduit des mots. */
    fun ruleFromQuestion(question: String, mails: List<MessageListItem>): ProposedAction? {
        // « que les mails de ma banque aillent dans Banque / Relevés » : l'expéditeur est avant le verbe.
        val going = Regex(
            "(?:de|du|d['’])\\s*(?:ma |mon |mes |la |le |les |l['’])?([\\p{L}\\d.&-]{3,})\\s+aill(?:e|ent)\\s+(?:dans|vers)\\s+" +
                "(?:les\\s+|la\\s+|le\\s+)?([\\p{L}]+)(?:\\s*/\\s*([\\p{L}\\d ]+))?",
            RegexOption.IGNORE_CASE,
        ).find(question)
        val match = going ?: Regex("([\\p{L}\\d.&-]{3,})\\s+(?:dans|vers|en)\\s+(?:les\\s+|la\\s+|le\\s+)?([\\p{L}]+)", RegexOption.IGNORE_CASE)
            .find(question) ?: return null
        val target = category(match.groupValues[2]) ?: return null
        val word = MailRulesStore.normalize(match.groupValues[1])
        if (word in setOf("mails", "mail", "messages", "tout", "tous")) return null
        val isSender = mails.any {
            MailRulesStore.normalize("${it.displayAddress?.address.orEmpty()} ${it.displayName}").contains(word)
        }
        val condition = if (isSender || category(word) == null) "de:$word" else "texte:${word.removeSuffix("s")}"
        val json = JSONObject().put("action", "creer_filtre").put("regle", condition).put("categorie", target.label)
        going?.groupValues?.get(3)?.trim()?.takeIf { it.isNotEmpty() }?.let { json.put("sous_filtre", it) }
        return AssistantActions.fromJson(json, mails, emptyList())
    }

    /** Builds the action asked for straight from the words of the question. */
    fun fromQuestion(
        question: String,
        kind: ActionKind,
        mails: List<MessageListItem>,
        rules: List<MailRule>,
    ): ProposedAction? {
        val verb = when (kind) {
            ActionKind.DELETE -> "supprimer"
            ActionKind.SEARCH -> "chercher"
            else -> "archiver"
        }
        val json = JSONObject().put("action", verb)
        val words = question.split(Regex("[\\s,.;!?']+")).filter { it.length > 2 }
        words.firstNotNullOfOrNull { word -> category(word)?.takeIf { word.length > 3 } }
            ?.let { json.put("categorie", it.label) }
        val known = mails.map { it.displayName.toString() }.distinct()
        val sender = known.firstOrNull { name ->
            name.length > 2 && MailRulesStore.normalize(question).contains(MailRulesStore.normalize(name))
        } ?: Regex("(?:\\bde|\\bdu|\\bd)[\\s']+([A-Z][\\w.&-]+)").find(question)?.groupValues?.get(1)
        if (sender != null) json.put("de", sender)
        val age = Regex("plus de (\\d+)\\s*(an|mois|semaine|jour)", RegexOption.IGNORE_CASE).find(question)
        if (age != null) {
            val n = age.groupValues[1].toInt()
            val days = when (age.groupValues[2].lowercase()) {
                "an" -> n * 365
                "mois" -> n * 30
                "semaine" -> n * 7
                else -> n
            }
            json.put("jours", days)
        } else if (Regex("vieu|vieil|ancien", RegexOption.IGNORE_CASE).containsMatchIn(question)) {
            json.put("jours", 30)
        }
        if (!json.has("categorie") && !json.has("de")) return null
        return AssistantActions.fromJson(json, mails, rules)
    }

    data class Parsed(
        val text: String,
        val actions: List<ProposedAction>,
        val actionLines: Int,
        val dangling: Boolean,
        /** The answer is final even without actions (a refusal, for example). */
        val settled: Boolean = false,
    )

    /** Separates the text of a reply from the JSON of its action lines. */
    private fun split(reply: String): Pair<String, List<String>> {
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
        return text.toString().replace(Regex("\n{3,}"), "\n\n").trim() to jsons
    }

    fun parse(reply: String, mails: List<MessageListItem>, rules: List<MailRule>): Parsed {
        val (shown, jsons) = split(reply)
        val actions = jsons.mapNotNull { lenient(it) }
            .mapNotNull { AssistantActions.fromJson(it, mails, rules) }
            .distinctBy { it.title }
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
