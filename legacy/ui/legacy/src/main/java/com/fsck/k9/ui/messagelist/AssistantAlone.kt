package com.fsck.k9.ui.messagelist

/** What the app answers without the AI, and what it tells the AI before a question. Used by the screen and by the exam. */
internal object AssistantAlone {
    /** « Ouvre mes pièces jointes » : a screen of the app, before anything is looked for. */
    fun screen(question: String): ChatEntry? =
        (AssistantRouter.of(question, { null }, AssistantTools::openScreen) as? AssistantRouter.Way.Screen)
            ?.let { ChatEntry(fromUser = false, text = "Voici l'écran :", actions = listOf(it.card)) }

    /** Null when the AI must answer. [past] are the other conversations. Blocking. */
    fun answer(question: String, mailbox: AssistantMailFacts.Mailbox, past: List<AssistantHistory.Saved>): ChatEntry? {
        if (AssistantBook.asksPast(question)) {
            return AssistantBook.told(question, past)?.let { ChatEntry(fromUser = false, text = it) }
        }
        // « Et sans le mois d'octobre ? » : le mois est clair, l'appli refait le total. Le petit modèle écartait parfois le mauvais mois.
        if (mailbox.memory.amountsList.isNotEmpty() && AssistantFigures.goesOn(question) && !AssistantFigures.asksAmounts(question)) {
            AssistantMailFacts.sumAsked(question, mailbox)?.let { found ->
                mailbox.memory.learn(found.facts)
                return ChatEntry(fromUser = false, text = found.plainAnswer, actions = listOf(found.card))
            }
        }
        val way = AssistantRouter.of(question, { AssistantMailFacts.fromQuestion(it, mailbox.load()) }, AssistantTools::openScreen) ?: return null
        return when (way) {
            is AssistantRouter.Way.Say -> ChatEntry(fromUser = false, text = way.text)
            is AssistantRouter.Way.Screen -> ChatEntry(fromUser = false, text = "Voici l'écran :", actions = listOf(way.card))
            is AssistantRouter.Way.Count -> AssistantMailFacts.find(way.request, question, mailbox).let { found ->
                // Aucun mail de ce nom : l'IA sait mieux expliquer, ou demander qui c'est.
                if (found.count == 0 && way.request.from.isNotEmpty()) return null
                mailbox.memory.learn(found.facts)
                mailbox.memory.asked = question
                ChatEntry(fromUser = false, text = found.plainAnswer, actions = listOf(found.card), choices = found.people.map { "Les mails de $it" })
            }
        }
    }

    /** What the app knows that helps the AI with this question: the real dates, and what the person said of themselves. */
    fun help(question: String, saidAlone: String, notes: List<Note>): String = listOf(
        "Avant cette question, l'appli a déjà répondu :\n" to saidAlone,
        "Dates calculées par l'appli, à recopier :\n" to AssistantDates.told(question, System.currentTimeMillis()),
        "Ce que tu sais de la personne, à utiliser seulement si c'est utile :\n" to
            if (AssistantBook.asksPast(question)) "" else NoteRules.told(question, notes),
    ).filter { it.second.isNotEmpty() }.joinToString("") { "${it.first}${it.second}\n\n" }
}
