package com.fsck.k9.ui.messagelist

/** What the AI spent its time on, counted from the register: only numbers, never the name of a mail. */
internal object AiWork {
    /** [times] answers for this work, [again] of them about a mail already read for the same work. */
    data class Part(val label: String, val times: Int, val tookMs: Long, val again: Int)

    private const val SORT = "Tri des mails"
    private const val CARDS = "Fiches pour l'Assistant"
    private const val OTHER = "Autres"

    // Le début des titres écrits dans le registre par chaque fonction.
    private val titles = listOf(
        "Mail lu :" to "Lecture des mails récents",
        "Dossiers de ta vie" to "Dossiers de ta vie",
        "Dossier " to "Récits des dossiers",
        "Récit du dossier" to "Récits des dossiers",
        "« À faire »" to "Choses à faire",
        "Contrat vérifié" to "Contrats",
        "Jour J préparé" to "Jour J",
        "Mail envoyé relu" to "Promesses dans tes mails envoyés",
        "Mail relié" to "Voyages",
        "Mail laissé hors" to "Voyages",
        "Bilan" to "Bilan du menu",
        "Mot du jour" to "Mot du jour",
        "Mesure" to "Mesures",
        "Conversation rangée" to "Tes conversations",
    )

    private fun labelOf(entry: AiRegister.Entry): String = when {
        entry.sorted > 0 -> SORT
        entry.kind == AiRegister.Kind.ASKED -> "À ta demande"
        "écrite" in entry.title && "fiche" in entry.title -> CARDS
        else -> titles.firstOrNull { entry.title.startsWith(it.first) }?.second ?: OTHER
    }

    /** What was read by this answer, when the register says it. */
    private fun mailsOf(entry: AiRegister.Entry, label: String): List<String> = when {
        label == SORT -> entry.lines.map { it.substringBefore('\n') }
        entry.ref.isNotBlank() && entry.kind != AiRegister.Kind.ASKED -> listOf(entry.ref + entry.lines.takeIf { label == "Voyages" }.orEmpty())
        else -> emptyList()
    }

    /** The work written since [since], the longest first. */
    fun of(entries: List<AiRegister.Entry>, since: Long): List<Part> = entries
        .filter { it.at >= since && it.tookMs > 0 }
        .groupBy(::labelOf)
        .map { (label, all) ->
            val mails = all.flatMap { mailsOf(it, label) }
            Part(label, all.size, all.sumOf { it.tookMs }, mails.size - mails.distinct().size)
        }
        .sortedByDescending { it.tookMs }

    fun lines(parts: List<Part>): List<String> = parts.map { part ->
        val again = if (part.again > 0) ", dont ${part.again} sur un mail déjà lu pour la même chose" else ""
        "${part.label} : ${part.times} fois, ${AiRegisterView.duration(part.tookMs)}$again."
    }
}
