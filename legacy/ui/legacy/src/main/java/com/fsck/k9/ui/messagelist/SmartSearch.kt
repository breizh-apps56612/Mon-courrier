package com.fsck.k9.ui.messagelist

import android.os.Bundle
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.atom.textfield.TextFieldOutlined
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/**
 * Search in everyday words: « la facture Free de novembre », « mails de Paul avec une pièce jointe »,
 * « colis non lus de la semaine dernière ». The sentence is cut into a period, flags, a category, a sender and
 * words; everything runs on the phone.
 */
object SmartSearch {
    private const val DAY_MS = 86_400_000L

    data class Query(
        val words: List<String> = emptyList(),
        val from: String? = null,
        val start: Long? = null,
        val end: Long? = null,
        val unread: Boolean = false,
        val starred: Boolean = false,
        val attachments: Boolean = false,
        val category: MailCategory? = null,
        val periodLabel: String? = null,
        val monthWord: String? = null,
    ) {
        /** What was understood, shown under the search field. */
        fun explain(): String = buildList {
            category?.let { add("catégorie ${it.label}") }
            from?.let { add("de « $it » en priorité") }
            periodLabel?.let { add(it) }
            if (unread) add("non lus")
            if (starred) add("suivis")
            if (attachments) add("avec pièce jointe")
            if (words.size > 1) add("expression « " + words.joinToString(" ") + " »")
            if (words.size == 1) add("mot « " + words.first() + " »")
        }.joinToString(" · ")
    }

    private val months = listOf(
        "janvier", "fevrier", "mars", "avril", "mai", "juin",
        "juillet", "aout", "septembre", "octobre", "novembre", "decembre",
    )

    private val stopWords = setOf(
        "le", "la", "les", "l", "un", "une", "des", "du", "de", "d", "a", "au", "aux", "en", "et", "ou", "pour", "par",
        "sur", "dans", "avec", "sans", "mon", "ma", "mes", "ton", "ta", "tes", "son", "sa", "ses", "notre", "nos",
        "votre", "vos", "leur", "leurs", "ce", "cet", "cette", "ces", "qui", "que", "quoi", "est", "sont", "j", "je",
        "me", "moi", "tu", "il", "elle", "on", "nous", "vous", "ils", "elles", "mail", "mails", "message", "messages",
        "courriel", "courriels", "email", "emails", "trouve", "trouver", "cherche", "chercher", "retrouve", "retrouver",
        "montre", "montrer", "affiche", "voir", "recu", "recus", "recue", "recues", "envoye", "envoyes", "ai", "as",
        "eu", "y", "il", "dernier", "derniere", "derniers", "dernieres", "quand", "tout", "tous", "toutes",
    )

    private val categoryWords = mapOf(
        MailCategory.BANK to listOf("factures", "facture", "banque", "banques", "impots", "impot", "paiement", "paiements"),
        MailCategory.PARCELS to listOf("colis", "livraison", "livraisons", "commande", "commandes"),
        MailCategory.SERVICES to listOf("services", "comptes"),
        MailCategory.PROMO to listOf("promos", "promo", "promotions", "promotion", "pub", "pubs", "publicite", "newsletter", "newsletters"),
        MailCategory.SOCIAL to listOf("reseaux", "facebook", "instagram", "linkedin"),
        MailCategory.PEOPLE to listOf("personnes", "personnel", "personnels", "perso"),
    )

    fun parse(text: String, now: Long = System.currentTimeMillis()): Query {
        var t = " " + MailRulesStore.normalize(text).replace(Regex("[^a-z0-9@.\\-]+"), " ") + " "
        var query = Query()
        fun take(pattern: String): Boolean {
            val regex = Regex(" ($pattern) ")
            if (!regex.containsMatchIn(t)) return false
            t = regex.replace(t, " ")
            return true
        }
        if (take("non lus?|non lues?|pas lus?|pas lues?|jamais ouverts?|jamais lus?")) query = query.copy(unread = true)
        if (take("suivis?|etoiles?|etoile|favoris?|importants?")) query = query.copy(starred = true)
        if (take("pieces? jointes?|pj|attachements?|pdf|fichiers?|documents?")) query = query.copy(attachments = true)

        val cal = Calendar.getInstance().apply { timeInMillis = now }
        fun startOfDay(c: Calendar) = (c.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val today = startOfDay(cal).timeInMillis
        when {
            take("aujourd hui|aujourdhui|ce jour") -> query = query.copy(start = today, periodLabel = "aujourd'hui")
            take("hier") -> query = query.copy(start = today - DAY_MS, end = today, periodLabel = "hier")
            take("semaine derniere|la semaine passee") -> {
                val monday = startOfDay(cal).apply { set(Calendar.DAY_OF_WEEK, Calendar.MONDAY) }.timeInMillis
                query = query.copy(start = monday - 7 * DAY_MS, end = monday, periodLabel = "la semaine dernière")
            }
            take("cette semaine") -> {
                val monday = startOfDay(cal).apply { set(Calendar.DAY_OF_WEEK, Calendar.MONDAY) }.timeInMillis
                query = query.copy(start = monday, periodLabel = "cette semaine")
            }
            take("mois dernier|mois passe") -> {
                val first = startOfDay(cal).apply { set(Calendar.DAY_OF_MONTH, 1) }
                val end = first.timeInMillis
                first.add(Calendar.MONTH, -1)
                query = query.copy(start = first.timeInMillis, end = end, periodLabel = "le mois dernier")
            }
            take("ce mois ci|ce mois") -> {
                val first = startOfDay(cal).apply { set(Calendar.DAY_OF_MONTH, 1) }
                query = query.copy(start = first.timeInMillis, periodLabel = "ce mois-ci")
            }
            take("annee derniere") -> {
                val year = cal.get(Calendar.YEAR) - 1
                query = query.copy(start = yearStart(year), end = yearStart(year + 1), periodLabel = "en $year")
            }
            take("cette annee") -> {
                val year = cal.get(Calendar.YEAR)
                query = query.copy(start = yearStart(year), periodLabel = "en $year")
            }
        }
        Regex(" (\\d+) derniers? (jours?|semaines?|mois) ").find(t)?.let { m ->
            val n = m.groupValues[1].toLong()
            val days = when {
                m.groupValues[2].startsWith("jour") -> n
                m.groupValues[2].startsWith("semaine") -> n * 7
                else -> n * 30
            }
            t = t.replace(m.value, " ")
            query = query.copy(start = now - days * DAY_MS, periodLabel = "les ${m.groupValues[1]} derniers ${m.groupValues[2]}")
        }
        val yearMatch = Regex(" (20\\d\\d) ").find(t)
        val year = yearMatch?.groupValues?.get(1)?.toInt()
        if (yearMatch != null) t = t.replace(yearMatch.value, " ")
        val monthIndex = months.indexOfFirst { Regex(" $it ").containsMatchIn(t) }
        if (monthIndex >= 0) {
            t = t.replace(Regex(" ${months[monthIndex]} "), " ")
            // Sans année : le dernier mois de ce nom (novembre en décembre = celui de cette année).
            val y = year ?: (if (monthIndex > cal.get(Calendar.MONTH)) cal.get(Calendar.YEAR) - 1 else cal.get(Calendar.YEAR))
            val start = Calendar.getInstance().apply { clear(); set(y, monthIndex, 1) }
            val end = (start.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
            query = query.copy(
                start = start.timeInMillis,
                end = end.timeInMillis,
                periodLabel = "en ${months[monthIndex]} $y",
                monthWord = months[monthIndex],
            )
        } else if (year != null) {
            query = query.copy(start = yearStart(year), end = yearStart(year + 1), periodLabel = "en $year")
        }

        Regex(" (?:de|d|from|par|expediteur) ([a-z0-9@.\\-]{2,}) ").find(t)?.let { m ->
            val who = m.groupValues[1]
            if (who !in stopWords && categoryWords.values.none { who in it }) {
                // Indice seulement : « cadeaux de noël » n'est pas un expéditeur. Le mot reste cherché partout.
                query = query.copy(from = who)
            }
        }

        val words = t.split(' ').filter { it.length >= 2 && it !in stopWords }
        val category = categoryWords.entries.firstOrNull { (_, list) -> words.any { it in list } }?.key
        return query.copy(category = category, words = words.distinct())
    }

    /**
     * What the search screen looks for. A lone everyday word (« retrouve », « dernier ») is left out of a sentence, but
     * typed on its own it is the word to find.
     */
    fun parseTyped(text: String): Query {
        val query = parse(text)
        val word = tokens(text).singleOrNull()?.takeIf { it.length >= 2 }
        return if (query == Query() && word != null) Query(words = listOf(word)) else query
    }

    private fun yearStart(year: Int) = Calendar.getInstance().apply { clear(); set(year, 0, 1) }.timeInMillis

    data class Hit(val item: MessageListItem, val score: Int, val exact: Boolean = false)

    /** Mails whose whole text (kept on the phone) holds the expression, or all the words. */
    data class BodyHits(val phrase: Set<String> = emptySet(), val allWords: Set<String> = emptySet())

    /** Result of a search: [partial] is true when no mail holds every word and the closest ones are shown. */
    data class Result(val hits: List<Hit>, val partial: Boolean)

    private val tokenSplit = Regex("[^\\p{L}\\p{N}]+")

    private fun tokens(text: String): List<String> = MailRulesStore.normalize(text).split(tokenSplit).filter { it.isNotEmpty() }

    /** Words the search must find: the category words are left out when the category already says it. */
    private fun contentWords(query: Query): List<String> =
        query.words.filter { word -> query.category == null || categoryWords[query.category]?.contains(word) != true }

    private fun stemOf(word: String) = if (word.length > 4) word.trimEnd('s', 'x') else word

    /** Searches the whole text of the mails kept on the phone, accents ignored. Blocking. */
    @Suppress("UNUSED_PARAMETER")
    fun searchBodies(text: String, query: Query): BodyHits {
        val words = contentWords(query)
        if (words.isEmpty()) return BodyHits()
        val stems = words.map { Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(stemOf(it))) }
        val phrase = if (words.size > 1) {
            Regex("(^|[^\\p{L}\\p{N}])" + words.joinToString("[^\\p{L}\\p{N}]+") { Regex.escape(it) } + "($|[^\\p{L}\\p{N}])")
        } else {
            null
        }
        val phraseBodies = mutableSetOf<String>()
        val all = LocalMails.scanFullText { body ->
            val hasAll = stems.all { it.containsMatchIn(body) }
            hasAll
        }
        if (phrase != null && all.isNotEmpty()) {
            phraseBodies += LocalMails.scanFullText { body -> phrase.containsMatchIn(body) }
        }
        // Un mail se trouve aussi par ce que dit sa pièce jointe.
        val context: android.content.Context = org.koin.java.KoinJavaComponent.getKoin().get()
        val inFiles = FileMemory.holding(context, LocalMails.load(), stems).keys
        return BodyHits(phraseBodies.intersect(all), all + inFiles)
    }

    fun run(query: Query, mails: List<MessageListItem>, rules: List<MailRule>, bodies: BodyHits = BodyHits()): Result {
        val words = contentWords(query)
        val phrase = if (words.size > 1) " " + words.joinToString(" ") + " " else null
        val full = mutableListOf<Hit>()
        val near = mutableListOf<Hit>()
        for (mail in mails) {
            if (query.unread && mail.isRead) continue
            if (query.starred && !mail.isStarred) continue
            if (query.attachments && !mail.hasAttachments) continue
            val whoText = "${mail.displayName} ${mail.displayAddress?.address.orEmpty()}"
            val who = MailRulesStore.normalize(whoText)
            val subjectTokens = tokens(mail.subject.orEmpty())
            val previewTokens = tokens(mail.previewText)
            val whoTokens = tokens(whoText)
            val subjectLine = " " + subjectTokens.joinToString(" ") + " "
            val previewLine = " " + previewTokens.joinToString(" ") + " "
            val inPeriod = (query.start == null || mail.messageDate >= query.start) &&
                (query.end == null || mail.messageDate < query.end)
            // « La facture de novembre » arrive souvent début décembre : le nom du mois dans le mail suffit aussi.
            val monthNamed = query.monthWord != null &&
                (query.monthWord in subjectTokens || query.monthWord in previewTokens)
            if (!inPeriod && !monthNamed) continue
            val category = MailSorter.sort(mail, rules).category
            if (words.isEmpty()) {
                if (query.category != null && category != query.category) continue
                full += Hit(mail, if (category == query.category) 3 else 0)
                continue
            }
            val key = mail.messageReference.toIdentityString()
            var score = 0
            var found = 0
            for (word in words) {
                // Début de mot seulement : « père » ne trouve plus « repéré ».
                val stem = stemOf(word)
                fun List<String>.has() = any { it.startsWith(stem) }
                when {
                    subjectTokens.has() || whoTokens.has() -> { score += 4; found++ }
                    previewTokens.has() -> { score += 2; found++ }
                    key in bodies.allWords -> { score += 1; found++ }
                }
            }
            var exact = false
            if (phrase != null) {
                when {
                    subjectLine.contains(phrase) -> { score += 20; exact = true }
                    previewLine.contains(phrase) || key in bodies.phrase -> { score += 12; exact = true }
                }
            }
            if (query.category != null && category == query.category) score += 3
            if (query.from != null && who.contains(query.from)) score += 6
            val hasAll = found == words.size || key in bodies.allWords
            when {
                hasAll -> full += Hit(mail, score, exact)
                found > 0 -> near += Hit(mail, score - (words.size - found) * 3)
            }
        }
        val order = compareByDescending<Hit> { it.score }.thenByDescending { it.item.messageDate }
        // Quand l'expression entière (« père noël ») se trouve quelque part, seuls ces mails comptent.
        val exactOnes = full.filter { it.exact }
        if (exactOnes.isNotEmpty()) return Result(exactOnes.sortedWith(order), partial = false)
        return if (full.isNotEmpty() || words.isEmpty()) Result(full.sortedWith(order), partial = false)
        else Result(near.sortedWith(order), partial = true)
    }
}

/** The search screen. */
class SmartSearchActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val mails = mutableStateOf<List<MessageListItem>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Rechercher"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        val rules = MailRulesStore(this).rules()
        Thread { LocalMails.load().let { list -> runOnUiThread { mails.value = list } } }.start()
        val start = intent.getStringExtra(EXTRA_QUERY).orEmpty()
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                SearchScreen(mails.value, rules, start, onEverywhere = ::searchEverywhere) { openMail(this, it) }
            }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    /** Recherche classique dans tous les dossiers de tous les comptes (expéditeur, destinataire, objet, texte). */
    private fun searchEverywhere(text: String) {
        startActivity(
            android.content.Intent(this, com.fsck.k9.activity.MessageSearchActivity::class.java).apply {
                action = android.content.Intent.ACTION_SEARCH
                putExtra(android.app.SearchManager.QUERY, text.trim())
            },
        )
    }

    companion object {
        const val EXTRA_QUERY = "query"
    }
}

private val examples = listOf(
    "la facture de novembre",
    "colis de la semaine dernière",
    "pdf de 2026",
    "non lus de hier",
    "mails de paul avec pièce jointe",
)

@Composable
private fun SearchScreen(
    mails: List<MessageListItem>?,
    rules: List<MailRule>,
    start: String,
    onEverywhere: (String) -> Unit,
    onOpen: (MessageListItem) -> Unit,
) {
    var text by remember { mutableStateOf(start) }
    val query = remember(text) { SmartSearch.parseTyped(text) }
    var bodies by remember { mutableStateOf(SmartSearch.BodyHits()) }
    LaunchedEffect(text) {
        bodies = SmartSearch.BodyHits()
        if (text.isBlank()) return@LaunchedEffect
        delay(350) // attend que la personne ait fini d'écrire
        bodies = withContext(Dispatchers.IO) { runCatching { SmartSearch.searchBodies(text, query) }.getOrDefault(SmartSearch.BodyHits()) }
    }
    var result by remember { mutableStateOf(SmartSearch.Result(emptyList(), false)) }
    var searching by remember { mutableStateOf(false) }
    // « text » compte aussi : une phrase sans rien de précis donne la même requête que la case vide, et restait sans résultat.
    LaunchedEffect(text, query, mails, bodies) {
        if (mails == null || text.isBlank()) {
            result = SmartSearch.Result(emptyList(), false)
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(150) // le calcul part quand la personne fait une pause, hors de l'écran
        result = withContext(Dispatchers.Default) {
            runCatching { SmartSearch.run(query, mails, rules, bodies) }.getOrDefault(SmartSearch.Result(emptyList(), false))
        }
        searching = false
    }
    val listState = rememberLazyListState()
    // Sans ça, la liste reste calée sur le premier mail de la recherche précédente et cache les meilleurs résultats.
    LaunchedEffect(result) { listState.scrollToItem(0) }
    val hits = result.hits.take(200)
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextFieldOutlined(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                label = "Écris ce que tu cherches, avec tes mots",
            )
            when {
                mails == null -> TextBodySmall(text = "Lecture des mails du téléphone…", color = BoltTheme.colors.onSurfaceVariant)
                text.isBlank() -> {
                    TextBodySmall(
                        text = "Par exemple (touche pour essayer). Je cherche dans les ${mails.size} mails gardés " +
                            "sur le téléphone (boîte de réception et archives), sans Internet.",
                        color = BoltTheme.colors.onSurfaceVariant,
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        examples.forEach { example -> ToolPill(example) { text = example } }
                    }
                }
                searching && hits.isEmpty() -> TextBodySmall(text = "Je cherche…", color = BoltTheme.colors.onSurfaceVariant)
                else -> TextBodySmall(
                    text = "J'ai compris : ${query.explain().ifBlank { "rien de précis" }}\n" + when {
                        result.partial && hits.isNotEmpty() ->
                            "Aucun mail ne contient tous ces mots. Voici les plus proches (${hits.size}) :"
                        result.partial || hits.isEmpty() -> "Aucun résultat."
                        else -> "${hits.size} résultat(s), les plus pertinents en premier"
                    },
                    color = BoltTheme.colors.onSurfaceVariant,
                )
            }
            if (mails != null && text.isNotBlank() && !searching && (hits.isEmpty() || result.partial)) {
                ToolPill("🔎 Chercher « ${text.trim()} » dans tous les dossiers") { onEverywhere(text) }
            }
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(hits, key = { it.item.messageReference.toIdentityString() }) { hit ->
                    MailRow(hit.item) { onOpen(hit.item) }
                }
            }
        }
    }
}
