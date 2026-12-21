package com.fsck.k9.ui.messagelist

import org.json.JSONObject

/**
 * Answers computed at once from the mailbox, without the AI, for the most common questions. They take a fraction
 * of a second instead of a minute; the AI can still be asked for more ideas.
 */
internal object InstantAnswers {
    const val FILTERS = "Propose-moi des filtres"
    const val CLEANUP = "Quels mails puis-je supprimer ?"

    private val webmail = setOf(
        "gmail.com", "googlemail.com", "outlook.com", "outlook.fr", "hotmail.com", "hotmail.fr", "live.com", "live.fr",
        "yahoo.com", "yahoo.fr", "laposte.net", "orange.fr", "wanadoo.fr", "free.fr", "sfr.fr", "neuf.fr",
        "icloud.com", "me.com", "proton.me", "protonmail.com", "gmx.com", "gmx.fr", "bbox.fr",
    )

    /** Filters for the senders who write often and are not covered by a rule yet. */
    fun filters(mails: List<MessageListItem>, rules: List<MailRule>): ChatEntry {
        val bySender = mails.groupBy { senderKey(it) }.filterKeys { it.isNotBlank() }
        val actions = bySender.entries
            .filter { (_, list) -> list.size >= 3 && list.none { MailSorter.sort(it, rules).source == MailSort.Source.RULE } }
            .sortedByDescending { it.value.size }
            .take(5)
            .mapNotNull { (key, list) ->
                val sorts = list.map { MailSorter.sort(it, rules) }
                val category = sorts.groupingBy { it.category }.eachCount().maxByOrNull { it.value }!!.key
                val sub = sorts.filter { it.category == category && it.sub != MailSorter.OTHERS }
                    .groupingBy { it.sub }.eachCount().maxByOrNull { it.value }?.key
                    ?: list.first().displayName.toString().take(25)
                AssistantActions.fromJson(
                    JSONObject()
                        .put("action", "creer_filtre")
                        .put("regle", "de:$key")
                        .put("categorie", category.label)
                        .put("sous_filtre", sub),
                    mails,
                    rules,
                )?.let { action -> action to list.size }
            }
        if (actions.isEmpty()) {
            return ChatEntry(
                fromUser = false,
                text = "Tes expéditeurs fréquents sont déjà tous rangés par une règle. Écris-moi ce que tu veux " +
                    "trier et je te propose un filtre.",
            )
        }
        val lines = actions.joinToString("\n") { (action, count) -> "• ${action.title.substringAfter(": ")} ($count mails)" }
        return ChatEntry(
            fromUser = false,
            text = "Voici des filtres pour tes expéditeurs les plus fréquents (calculés tout de suite, sans l'IA) :\n" +
                "$lines\nTouche « Ajouter le filtre » pour ceux qui te plaisent.",
            actions = actions.map { it.first },
        )
    }

    /** Mails that are safe to clean: old promos and notifications already read. */
    fun cleanup(mails: List<MessageListItem>, rules: List<MailRule>): ChatEntry {
        val ideas = listOf(
            JSONObject().put("action", "supprimer").put("categorie", "Promos").put("lus", true).put("jours", 30),
            JSONObject().put("action", "supprimer").put("categorie", "Réseaux sociaux").put("lus", true).put("jours", 30),
            JSONObject().put("action", "supprimer").put("categorie", "Colis").put("lus", true).put("jours", 90),
            JSONObject().put("action", "marquer_lu").put("categorie", "Promos").put("non_lus", true).put("jours", 7),
        )
        val actions = ideas.mapNotNull { AssistantActions.fromJson(it, mails, rules) }.filter { it.mails.isNotEmpty() }
        return ChatEntry(
            fromUser = false,
            text = if (actions.isEmpty()) {
                "Rien d'évident à supprimer : pas de vieilles promos ni de vieilles notifications déjà lues."
            } else {
<<<<<<< HEAD
                "Voici ce qu'on peut enlever sans risque (calculé tout de suite, sans l'IA). Les mails supprimés " +
                    "attendent ${DeferredTrash.KEEP_DAYS} jours, restaurables :"
=======
                "Voici ce qu'on peut enlever sans risque (calculé tout de suite, sans l'IA). Les mails vont dans " +
                    "« À supprimer », restaurables, et rien n'est effacé tant que tu ne la vides pas :"
>>>>>>> claude/project-thread-n1hyok
            },
            actions = actions,
        )
    }

    private fun senderKey(item: MessageListItem): String {
        val address = item.displayAddress?.address.orEmpty().lowercase()
        val domain = address.substringAfter('@', "")
        if (domain.isBlank() || domain in webmail) return address
        // On garde le nom principal du domaine : « newsletter.amazon.fr » devient « amazon.fr ».
        return domain.split('.').takeLast(2).joinToString(".")
    }
}
