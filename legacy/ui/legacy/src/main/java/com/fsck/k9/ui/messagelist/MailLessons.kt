package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * One correction of the person: the mail of [sender] about [subject] was sorted in [from], the person moved it to
 * [toCategory] / [toSub] ([toSub] is empty when the app chooses the sub-filter). [version] grows with each correction.
 */
internal data class Lesson(
    val sender: String,
    val name: String,
    val subject: String,
    val from: MailSort,
    val toCategory: MailCategory,
    val toSub: String,
    val version: Int,
) {
    val subjectKey: String = MailRulesStore.normalize(subject)
    val words: Set<String> = LessonBook.words(subjectKey)

    /** True for a mail of the same sender that the sorting put in the same wrong place as the corrected one. */
    fun sameMistake(raw: MailSort): Boolean =
        raw.category == from.category && (toCategory != from.category || raw.sub == from.sub)
}

/** The corrections, ready to be looked up. Never changed: a new correction makes a new book. */
internal class LessonBook(val lessons: List<Lesson>) {
    private val bySender = lessons.groupBy { it.sender }

    /** The correction made on this very mail, or null. It wins over everything, even over the rules. */
    fun exact(sender: String, subject: String): Lesson? {
        val own = bySender[address(sender)] ?: return null
        val key = MailRulesStore.normalize(subject)
        return own.firstOrNull { it.subjectKey == key }
    }

    /**
     * The correction to follow for a mail sorted in [raw], or null. Without a correction of this very mail, the ones
     * of the same sender count when the sorting made the same mistake: moving one parcel of a shop does not move its
     * invoices. When the corrections disagree, the one with the closest subject wins, then the latest.
     */
    fun find(sender: String, subject: String, raw: MailSort): Lesson? {
        val own = bySender[address(sender)] ?: return null
        exact(sender, subject)?.let { return it }
        if (raw.source == MailSort.Source.RULE) return null
        val mine = words(MailRulesStore.normalize(subject))
        return own.filter { it.sameMistake(raw) }
            .maxWithOrNull(compareBy({ lesson -> lesson.words.count { it in mine } }, { it.version }))
    }

    /** The corrections shown to the AI for these senders: those of the same companies first, then the latest. */
    fun examples(senders: List<String>, max: Int): List<Lesson> {
        val domains = senders.map { domain(address(it)) }.toSet()
        return lessons.sortedWith(compareByDescending<Lesson> { domain(it.sender) in domains }.thenByDescending { it.version })
            .take(max)
    }

    /** True when a mail the AI put in [category] was read before a correction of that category. */
    fun outdated(category: MailCategory, readAt: Int): Boolean =
        lessons.any { it.version > readAt && it.from.category == category }

    fun with(lesson: Lesson): LessonBook = LessonBook(
        (listOf(lesson) + lessons.filterNot { it.sender == lesson.sender && it.subjectKey == lesson.subjectKey }).take(MAX),
    )

    companion object {
        private const val MAX = 300
        private val separators = Regex("[^a-z]+")

        fun address(sender: String): String = sender.trim().lowercase()

        private fun domain(address: String): String = address.substringAfter('@', "")

        fun words(normalized: String): Set<String> = normalized.split(separators).filter { it.length >= 3 }.toSet()
    }
}

/**
 * What the sorting learned from the corrections of the person. A correction counts at once for the mails of the same
 * sender, and is shown to the AI as an example for the mails that look like it. Kept on the phone only.
 */
internal object MailLessons {
    const val PREFS = "mon_courrier_lecons"
    private const val KEY_LESSONS = "lessons"
    private const val KEY_VERSION = "version"

    private var prefs: SharedPreferences? = null

    @Volatile
    var book = LessonBook(emptyList())
        private set

    /** Number of the latest correction. */
    @Volatile
    var version = 0
        private set

    @Synchronized
    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        version = p.getInt(KEY_VERSION, 0)
        book = LessonBook(read(p.getString(KEY_LESSONS, "[]").orEmpty()))
        prefs = p
    }

    /** Follows the corrections: [raw] is where the rules, the AI or the keywords put this mail. */
    fun apply(sender: String, name: String, subject: String, raw: MailSort): MailSort {
        val lesson = book.find(sender, subject, raw) ?: return raw
        val sub = lesson.toSub.ifBlank { MailSorter.subFor(lesson.toCategory, sender, name, subject) }
        val detail = if (lesson.toCategory == raw.category && raw.detail.isNotBlank()) {
            raw.detail
        } else {
            MailSorter.detailFor(lesson.toCategory, sender, name, subject)
        }
        return MailSort(lesson.toCategory, sub, MailSort.Source.LEARNED, detail)
    }

    @Synchronized
    fun learn(sender: String, name: String, subject: String, from: MailSort, category: MailCategory, sub: String) {
        version++
        store(book.with(Lesson(LessonBook.address(sender), name, subject, from, category, sub, version)))
    }

    @Synchronized
    fun forget(lesson: Lesson) = store(LessonBook(book.lessons - lesson))

    /** A new rule replaces the older corrections of the mails it sorts. */
    @Synchronized
    fun forgetSortedBy(rule: MailRule) {
        val kept = book.lessons.filterNot {
            rule.matches(MailRulesStore.normalize("${it.sender} ${it.name}"), it.subjectKey, "")
        }
        if (kept.size != book.lessons.size) store(LessonBook(kept))
    }

    private fun store(newBook: LessonBook) {
        book = newBook
        val array = JSONArray()
        newBook.lessons.forEach {
            array.put(
                JSONObject()
                    .put("sender", it.sender)
                    .put("name", it.name)
                    .put("subject", it.subject)
                    .put("fromCategory", it.from.category.name)
                    .put("fromSub", it.from.sub)
                    .put("toCategory", it.toCategory.name)
                    .put("toSub", it.toSub)
                    .put("version", it.version),
            )
        }
        prefs?.edit()?.putString(KEY_LESSONS, array.toString())?.putInt(KEY_VERSION, version)?.apply()
        MailAi.lessonsChanged()
    }

    private fun read(text: String): List<Lesson> = runCatching {
        val array = JSONArray(text)
        (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                Lesson(
                    sender = o.getString("sender"),
                    name = o.optString("name"),
                    subject = o.optString("subject"),
                    from = MailSort(MailCategory.valueOf(o.getString("fromCategory")), o.optString("fromSub")),
                    toCategory = MailCategory.valueOf(o.getString("toCategory")),
                    toSub = o.optString("toSub"),
                    version = o.getInt("version"),
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    private const val MAX_EXAMPLES = 12

    /** The corrections written for the AI, or an empty text. */
    fun forPrompt(senders: List<String>): String {
        val examples = book.examples(senders, MAX_EXAMPLES)
        if (examples.isEmpty()) return ""
        return "La personne a corrigé ces rangements. Range de la même façon les mails du même genre :\n" +
            examples.joinToString("\n") {
                val sub = it.toSub.ifBlank { MailSorter.subFor(it.toCategory, it.sender, it.name, it.subject) }
                "- De : ${oneLine(it.name, 40)} <${oneLine(it.sender, 80)}> | Objet : ${oneLine(it.subject, 100)} " +
                    "=> ${it.toCategory.name}|$sub"
            }
    }

    private fun oneLine(value: String, max: Int) = value.replace(Regex("\\s+"), " ").trim().take(max)
}
