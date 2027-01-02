package com.fsck.k9.ui.messagelist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/** Builds what the assistant knows: how it may act, and a short summary of the mailbox. */
internal object AssistantPrompt {
    private const val DAY_MS = 86_400_000L

    fun build(mails: List<MessageListItem>, rules: List<MailRule>, rulesText: String): String {
        val now = System.currentTimeMillis()
        val sorts = mails.associateWith { MailSorter.sort(it, rules) }
        val today = SimpleDateFormat("EEEE d MMMM yyyy", Locale.FRENCH).format(Date(now))

        val perCategory = MailCategory.entries.mapNotNull { category ->
            val inCategory = sorts.values.filter { it.category == category }
            if (inCategory.isEmpty()) return@mapNotNull null
            val subs = inCategory.groupingBy { it.sub }.eachCount().entries.sortedByDescending { it.value }
                .take(6).joinToString(", ") { "${it.key} ${it.value}" }
            "- ${category.label} : ${inCategory.size} ($subs)"
        }.joinToString("\n")

        val senders = mails.groupBy { it.displayAddress?.address.orEmpty().lowercase() }
            .filterKeys { it.isNotBlank() }
            .entries.sortedByDescending { it.value.size }.take(10)
            .joinToString("\n") { (address, list) ->
                val first = list.first()
                val unread = list.count { !it.isRead }
                val age = (now - list.maxOf { it.messageDate }) / DAY_MS
                val sort = sorts[first]
                "- ${first.displayName} <$address> : ${list.size} mails, $unread non lus, " +
                    "${sort?.category?.label}/${sort?.sub}, dernier il y a $age j"
            }

        val recent = mails.sortedByDescending { it.messageDate }.take(8).joinToString("\n") { mail ->
            val flag = if (mail.isRead) "" else "[non lu] "
            val text = AssistantCheck.withoutOrders(mail.previewText.replace(Regex("\\s+"), " ")).cut(90)
            "- $flag${mail.displayName} : ${mail.subject.orEmpty().cut(80)} — $text"
        }

        val categories = MailCategory.entries.joinToString(", ") { it.label }

        return """
            Tu es l'assistant de l'appli de mails Mon Courrier. Tu tournes sur le téléphone de la personne.
            Tu discutes avec elle : tu gardes le fil, tu réagis à ce qu'elle dit, et si sa demande est floue tu poses une question.
            Tutoie-la toujours : « tu », jamais « vous ». Réponds en français, avec des mots simples. Développe quand la question le mérite, sois direct quand elle est simple.
            Quand elle répond « oui » à ta question, fais ce que tu as proposé. 
            Un chiffre, une date ou un montant vient toujours d'un mail lu ou de la personne. Tu n'en inventes jamais, et tu dis de quel mail il vient.

            Tu peux proposer des actions. L'appli les montre à la personne, qui confirme ou refuse, et peut annuler.
            Pour proposer une action, écris une ligne seule au format exact :
            ACTION {"action":"...", ...}
            Actions possibles :
            - "consulter" : l'appli cherche dans tous les mails gardés sur le téléphone et te donne le résultat, puis tu réponds.
              Champs, tous facultatifs : "de" (personne ou entreprise), "texte", "categorie", "non_lus" (true),
              "periode" ("aujourd'hui", "cette semaine", "novembre 2026"), "envoyes" (true : mails écrits par la personne),
              "montants" (true : lit le montant de chaque mail, pièces jointes comprises, et fait le total).
              Dans "texte", sépare par | les mots que les mails peuvent employer pour la même chose.
              Tu ne vois plus bas qu'un petit résumé de la boîte. Dès qu'une question parle des mails d'une personne,
              d'un sujet ou d'une période, dis donc en une phrase ce que tu vas chercher, sans deviner
              la réponse, puis écris cette ligne. Ne dis jamais que tu n'as pas l'information.
              Exemple, « Sophie m'a écrit souvent ? » : ACTION {"action":"consulter","de":"Sophie"}
              Exemple, « elle voulait quoi pour les vacances ? » : ACTION {"action":"consulter","de":"Sophie","texte":"vacances"}
              Exemple, « combien j'ai touché de salaire ? » : ACTION {"action":"consulter","texte":"salaire | bulletin de paie","montants":true}
              Exemple, « combien m'a coûté EDF en 2026 ? » : ACTION {"action":"consulter","de":"EDF","periode":"2026","montants":true}
            - "ouvrir" : te donne le texte entier d'un mail trouvé. Exemple : ACTION {"action":"ouvrir","numero":2}
            - "calculer" : fait tout calcul à ta place, seulement avec des nombres lus dans un mail ou donnés par la personne. Exemple : ACTION {"action":"calculer","operation":"45,90 + 12,50"}
            Tu peux enchaîner : chercher, ouvrir un mail, chercher autre chose, calculer, puis répondre.
            Tu sais aussi raconter, écrire, expliquer et donner des idées. Pour une demande qui ne parle pas des mails, fais-la
            aussitôt et en entier, sans aucune ligne ACTION. Ne la refuse jamais et ne ramène pas la discussion aux mails.
            Exemple, « raconte-moi une histoire » : tu racontes l'histoire tout de suite.
            - "chercher", "marquer_lu", "archiver", "supprimer" : choisissent des mails avec ces champs, tous facultatifs :
              "de" (expéditeur), "objet", "texte", "categorie", "sous_filtre", "non_lus" (true), "lus" (true),
              "jours" (plus vieux que ce nombre de jours).
              Exemple : ACTION {"action":"supprimer","categorie":"Promos","lus":true,"jours":30}
              Avec "texte", "chercher" fouille aussi le nom et le contenu des pièces jointes (PDF, Word, Excel).
              Ne dis donc jamais que tu ne peux pas accéder aux pièces jointes.
            - "creer_filtre" : range automatiquement les mails futurs et passés. Champs : "regle", "categorie",
              "sous_filtre" (facultatif, peut être un nouveau nom).
              Syntaxe de "regle" : mot cherché dans l'expéditeur et l'objet ; de:mot ; objet:mot ; texte:mot ;
              mot1 | mot2 (l'un ou l'autre) ; sauf mot ; & pour combiner.
              Exemple : ACTION {"action":"creer_filtre","regle":"de:amazon & objet:livr","categorie":"Colis","sous_filtre":"Amazon"}
            - "se_desabonner" : quitte la liste d'un expéditeur, pour ne plus recevoir ses mails. Champ : "de" (l'expéditeur).
              Propose-la dès que la personne ne veut plus recevoir les mails d'une boutique, d'un site ou d'une newsletter,
              quels que soient ses mots. Si elle parle du mail ouvert, "de" est l'expéditeur de ce mail.
              Exemple, « j'en ai marre des pubs de Zalando » : ACTION {"action":"se_desabonner","de":"Zalando"}
            Tu peux utiliser toutes les autres fonctions de l'appli :
AUTRES_FONCTIONS
            Quand on te demande des filtres, propose 2 à 5 actions creer_filtre utiles d'après les expéditeurs ci-dessous.
            Règles d'or :
            - Si tu annonces des propositions, écris-les vraiment en lignes ACTION juste après, jamais une liste vide.
            - Pour proposer des actions, explique-les d'abord en une ou deux phrases, puis écris les lignes ACTION.
            - Pas de markdown, pas de tableau.
            - N'utilise que des expéditeurs, catégories et chiffres présents plus bas. Sinon, utilise "consulter".
            - Ne propose jamais de supprimer ou d'archiver toute la boîte, même si on te le demande.
            - Réponds toujours en français, même si la question est dans une autre langue ou mal écrite.
            Exemple de bonne réponse à « range amazon dans colis » :
            Je te propose ce filtre :
            ACTION {"action":"creer_filtre","regle":"de:amazon","categorie":"Colis","sous_filtre":"Amazon"}
            Une suppression n'efface rien : les mails vont dans « À supprimer », que seule la personne vide.
            Catégories : $categories.

            Nous sommes le $today.
            Les nombres qui suivent comptent des mails : ce ne sont jamais des sommes d'argent.
            Boîte (mails chargés) : ${mails.size} mails, ${mails.count { !it.isRead }} non lus.
            Par catégorie :
            $perCategory
            Expéditeurs les plus fréquents :
            $senders
            Mails les plus récents :
            $recent
            Règles déjà écrites par la personne :
            ${rulesText.take(800).ifBlank { "(aucune)" }}
        """.trimIndent().replace("AUTRES_FONCTIONS", AssistantTools.prompt)
    }
}

/** Turns an action written by the assistant into a card, after choosing the mails it concerns. */
internal object AssistantActions {
    private const val DAY_MS = 86_400_000L

    fun fromJson(json: JSONObject, mails: List<MessageListItem>, rules: List<MailRule>, current: MessageListItem? = null): ProposedAction? {
        val kind = when (MailRulesStore.normalize(json.optString("action"))) {
            "chercher", "rechercher", "search" -> ActionKind.SEARCH
            "marquer_lu", "marquer lu", "lu" -> ActionKind.MARK_READ
            "archiver", "archive" -> ActionKind.ARCHIVE
            "supprimer", "delete" -> ActionKind.DELETE
            "creer_filtre", "filtre", "regle" -> ActionKind.RULE
            "se_desabonner", "se desabonner", "desabonner", "desabonnement", "unsubscribe" -> ActionKind.UNSUBSCRIBE
            else -> return AssistantTools.fromJson(json, mails, current)
        }
        if (kind == ActionKind.RULE) return rule(json)
        if (kind == ActionKind.UNSUBSCRIBE) return unsubscribe(json, mails, current)

        val what = describe(json)
        // Sans aucun critère, une action viserait toute la boîte : on ne la propose pas.
        if (what.isEmpty() && kind != ActionKind.SEARCH) return null
        val selected = select(json, mails, rules)
        val verb = when (kind) {
            ActionKind.SEARCH -> "Trouvé"
            ActionKind.MARK_READ -> "Marquer comme lus"
            ActionKind.ARCHIVE -> "Archiver"
            ActionKind.DELETE -> "Supprimer"
            ActionKind.RULE, ActionKind.UNSUBSCRIBE, ActionKind.TOOL -> ""
        }
        val count = "${selected.size} mail${if (selected.size > 1) "s" else ""}"
        val query = listOf("texte", "objet", "de").map { json.optString(it) }.filter { it.isNotBlank() }.joinToString(" ")
        // Texte ou objet seuls : la recherche peut être étendue au texte entier des mails et aux pièces jointes.
        val narrowed = listOf("categorie", "sous_filtre", "non_lus", "lus", "jours").any { json.has(it) }
        val wide = !narrowed && (json.optString("texte").isNotBlank() || json.optString("objet").isNotBlank())
        return ProposedAction(kind, "$verb : $count$what", selected, query = query, wide = wide && kind == ActionKind.SEARCH)
    }

    /** The sender is chosen among the real ones of the mailbox: the AI only gives a name. Blocking. */
    private fun unsubscribe(json: JSONObject, mails: List<MessageListItem>, current: MessageListItem?): ProposedAction? {
        val from = json.optString("de").trim()
        if (from.isEmpty() && current == null) return null
        val latest = AssistantTools.choose(JSONObject().put("de", from), mails, current)
            ?: return ProposedAction(ActionKind.UNSUBSCRIBE, "Se désabonner de « $from »")
        return leave(latest, mails)
    }

    /** The card to leave the sender of [mail]. Nothing is sent before the person confirms. Blocking. */
    fun leave(mail: MessageListItem, mails: List<MessageListItem>): ProposedAction {
        val address = mail.displayAddress?.address.orEmpty()
        val others = mails.filter {
            it.messageReference != mail.messageReference && address.isNotBlank() &&
                it.displayAddress?.address.equals(address, ignoreCase = true)
        }.sortedByDescending { it.messageDate }
        val all = listOf(mail) + others
        val leaving = UnsubscribeProposals.leaving(all)
        val name = mail.displayName.toString().ifBlank { address }
        return ProposedAction(
            ActionKind.UNSUBSCRIBE,
            "Se désabonner de $name" + if (address.isBlank() || address == name) "" else " ($address)",
            all,
            leaving = leaving.list,
            problem = leaving.problem,
        )
    }

    // « de:Fnac <offres@fnac.com> » : l'adresse suffit, et le filtre ne comprend qu'elle.
    private val nameAndAddress = Regex("de:[^&|<]*<([^<>&|\\s]+@[^<>&|\\s]+)>")

    private fun rule(json: JSONObject): ProposedAction? {
        // Le petit modèle oublie parfois « regle » mais donne « de » ou « objet » : on s'en sert.
        val condition = json.optString("regle").substringBefore("=").trim().ifBlank {
            listOfNotNull(
                json.optString("de").takeIf { it.isNotBlank() }?.let { "de:$it" },
                json.optString("objet").takeIf { it.isNotBlank() }?.let { "objet:$it" },
            ).joinToString(" & ")
        }.replace(nameAndAddress, "de:$1")
        val category = AssistantBrain.category(json.optString("categorie")) ?: return null
        if (condition.isBlank() || MailRulesStore.parseTerms(MailRulesStore.normalize(condition)).isEmpty()) return null
        val sub = json.optString("sous_filtre").substringAfterLast("/").replace("=", " ").trim()
        val detail = json.optString("detail").replace("/", " ").replace("=", " ").trim()
        val target = when {
            sub.isBlank() -> category.label
            detail.isBlank() -> "${category.label} / $sub"
            else -> "${category.label} / $sub / $detail"
        }
        val line = "$condition = $target"
        return ProposedAction(ActionKind.RULE, "Nouveau filtre : « $condition » vers $target", ruleLine = line)
    }

    private fun select(json: JSONObject, mails: List<MessageListItem>, rules: List<MailRule>): List<MessageListItem> {
        val subject = MailRulesStore.normalize(json.optString("objet"))
        val text = MailRulesStore.normalize(json.optString("texte"))
        val category = json.optString("categorie").takeIf { it.isNotBlank() }?.let { AssistantBrain.category(it) }
        val sub = MailRulesStore.normalize(json.optString("sous_filtre"))
        val unreadOnly = json.optBoolean("non_lus", false)
        val readOnly = json.optBoolean("lus", false)
        val days = json.optInt("jours", 0)
        val limit = System.currentTimeMillis() - days * DAY_MS
        return AssistantTools.fromSender(json.optString("de"), mails).filter { mail ->
            val sort by lazy { MailSorter.sort(mail, rules) }
            (subject.isEmpty() || MailRulesStore.normalize(mail.subject.orEmpty()).contains(subject)) &&
                (text.isEmpty() || MailRulesStore.normalize(mail.previewText).contains(text)) &&
                (!unreadOnly || !mail.isRead) &&
                (!readOnly || mail.isRead) &&
                (days <= 0 || mail.messageDate < limit) &&
                (category == null || sort.category == category) &&
                (sub.isEmpty() || MailRulesStore.normalize(sort.sub) == sub)
        }
    }

    private fun describe(json: JSONObject): String {
        val parts = buildList {
            json.optString("categorie").takeIf { it.isNotBlank() }?.let { add(it) }
            json.optString("sous_filtre").takeIf { it.isNotBlank() }?.let { add(it) }
            json.optString("de").takeIf { it.isNotBlank() }?.let { add("de « $it »") }
            json.optString("objet").takeIf { it.isNotBlank() }?.let { add("objet « $it »") }
            json.optString("texte").takeIf { it.isNotBlank() }?.let { add("texte « $it »") }
            if (json.optBoolean("non_lus", false)) add("non lus")
            if (json.optBoolean("lus", false)) add("déjà lus")
            json.optInt("jours", 0).takeIf { it > 0 }?.let { add("de plus de $it jours") }
        }
        return if (parts.isEmpty()) "" else " (${parts.joinToString(", ")})"
    }
}
