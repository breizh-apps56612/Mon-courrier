package com.fsck.k9.ui.messagelist

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The book of the past conversations: the AI forgets everything when a conversation ends, so the app finds what was said
 * and gives it back. The pages are the conversations kept by [AssistantHistory]. No Android code here, so it can be tested.
 */
internal object AssistantBook {
    private const val MAX_PAGES = 2
    private const val MAX_LATEST = 2
    private const val MAX_SAID = 300
    private const val MAX_ANSWERED = 500

    /** What the person said and what was answered. [title] is the name of the conversation and its summary. */
    data class Page(val at: Long, val title: String, val said: String, val answered: String)

    private val past = Regex(
        "\\btu (m'|me |nous )?(as|avais) (deja )?(dit|repondu|trouve|propose|conseille|explique|calcule|ecrit|raconte)\\b|" +
            "\\b(on|nous) (en )?(a|avait|avons|avions) (deja )?(parle|dit|vu|discute|decide|calcule)\\b|" +
            "\\bje (t'|te )?(l')?(ai|avais) (deja )?(dit|demande|parle|explique|raconte)\\b|" +
            "\\b(tu te|te) (souviens|souvenir|rappelles)\\b|\\brappelle.toi\\b|" +
            "\\b(derniere|autre|ancienne|precedente) (conversation|discussion)\\b|\\bnotre (conversation|discussion)\\b",
    )

    /** « Tu m'avais dit quoi pour la chaudière ? » : the answer is in a past conversation, not in the mails. */
    fun asksPast(question: String) = past.containsMatchIn(TodoRules.plain(question))

    private val saying = setOf(
        "dit", "repondu", "parle", "parler", "deja", "souviens", "souvenir", "rappelle", "rappelles", "conversation", "discussion", "autre", "fois",
        "precedente", "ancienne", "discute", "decide", "demande", "demander", "propose", "conseille", "avais", "avait", "avions", "sujet",
        "explique", "raconte", "sur", "vu", "calcule", "disait", "disais", "question", "reponse",
    )

    fun words(question: String) = AssistantFigures.topicWords(question).filter { it !in saying }

    fun pages(saved: List<AssistantHistory.Saved>): List<Page> = saved.flatMap { book ->
        val pages = mutableListOf<Page>()
        var said = ""
        val answers = StringBuilder()
        fun close() {
            if (said.isNotBlank()) pages += Page(book.updated, "${book.title} ${book.summary}", said, answers.toString().trim())
            answers.clear()
        }
        book.lines.forEach { line ->
            if (line.fromUser) {
                close()
                said = line.text
            } else if (said.isNotEmpty()) {
                answers.appendLine(line.text)
            }
        }
        close()
        pages
    }

    /** The pages that speak of this, the closest first. With no word to look for, the latest ones. */
    fun find(asked: String, saved: List<AssistantHistory.Saved>): List<Page> {
        val pages = pages(saved)
        val words = words(asked)
        if (words.isEmpty()) return pages.sortedByDescending { it.at }.take(MAX_LATEST)
        val scored = pages.map { page ->
            val tokens = TodoRules.plain("${page.title} ${page.said} ${page.answered}").split(notWord)
            val own = TodoRules.plain(page.said).split(notWord)
            fun count(list: List<String>) = words.count { word -> list.any { token -> AssistantLexicon.same(word).any { AssistantFigures.startsLike(token, it) } } }
            page to count(tokens) * 2 + count(own)
        }.filter { it.second > 0 }
        val most = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored.filter { it.second * 2 > most }.sortedWith(compareByDescending<Pair<Page, Int>> { it.second }.thenByDescending { it.first.at })
            .map { it.first }.take(MAX_PAGES)
    }

    /** Given to the AI, which answers with it. */
    fun facts(asked: String, saved: List<AssistantHistory.Saved>): String {
        val found = find(asked, saved)
        if (found.isEmpty()) return "L'appli a relu les ${saved.size} conversations gardées : rien là-dessus. Dis-le franchement, sans rien inventer."
        val day = SimpleDateFormat("d MMMM yyyy", Locale.FRENCH)
        return "Retrouvé par l'appli dans les conversations passées (les mails ont pu changer depuis) :\n" + found.joinToString("\n") { page ->
            "- Le ${day.format(Date(page.at))}, la personne : « ${page.said.cut(MAX_SAID)} ». Ta réponse : « ${page.answered.cut(MAX_ANSWERED)} »"
        }
    }

    /** The same for the person, word for word: the AI mixes what was said with something else. Null when nothing was found. */
    fun told(asked: String, saved: List<AssistantHistory.Saved>): String? {
        val day = SimpleDateFormat("d MMMM", Locale.FRENCH)
        return find(asked, saved).takeIf { it.isNotEmpty() }?.joinToString("\n\n") { page ->
            "Le ${day.format(Date(page.at))}, tu m'as écrit : « ${page.said.cut(MAX_SAID)} »" +
                if (page.answered.isBlank()) "" else "\nJe t'ai répondu :\n${page.answered.cut(MAX_ANSWERED)}"
        }
    }

    private val notWord = Regex("[^\\p{L}\\p{N}]+")
}
