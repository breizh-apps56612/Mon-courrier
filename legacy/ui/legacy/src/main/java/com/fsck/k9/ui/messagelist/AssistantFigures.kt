package com.fsck.k9.ui.messagelist

import java.math.BigDecimal

/**
 * The figures of the assistant. The model understands the question, but it must never give a figure that comes from
 * nowhere: « la somme de tous les salaires reçus » added the numbers of mails of each sender (31 déc. 2026). Here the
 * app reads the right amount of each mail, adds them, and finds the figures that no mail and no person gave.
 * No Android code here, so it can be tested.
 */
internal object AssistantFigures {
    /** An amount read in a mail. [sure] is false when several amounts were possible and nothing says which one. */
    data class Sum(val value: BigDecimal, val quote: String, val score: Int, val sure: Boolean = true, val around: String = "")

    private const val NUMBER = "(?<![\\d.,])(\\d{1,3}(?:[ .]\\d{3})+(?!\\d)|\\d+)(?:[.,](\\d{1,2})(?!\\d))?"
    private const val PLAIN_SCORE = 10
    private const val LABEL_REACH = 45
    private const val WIDE_BEFORE = 110
    private const val WIDE_AFTER = 50

    /** Above this, it is the capital of a company or a number, not money of a person. */
    private val tooMuch = BigDecimal(1_000_000)
    private val writtenDate = Regex("\\b\\d{1,2}[/-]\\d{1,2}([/-]\\d{2,4})?\\b|\\b\\d{1,2}\\.\\d{1,2}\\.\\d{2,4}\\b|\\b\\d{1,2}(er)? (janvier|fevrier|mars|avril|mai|juin|juillet|aout|septembre|octobre|novembre|decembre)( \\d{4})?\\b")
    private const val QUOTE_BEFORE = 45
    private const val BIG = 10_000
    private const val MIN_WORD = 3

    private val number = Regex(NUMBER)
    private val money = Regex("$NUMBER ?(?:€|eur\\b|euros?\\b)")
    private val cents = Regex("(?<![\\d.,])(\\d{1,3}(?:[ .]\\d{3})+|\\d+)[.,](\\d{2})(?![\\d%])")

    /** What stands before the amount that counts, the best first. */
    private val labels = listOf(
        "net (paye|verse|percu)" to 100,
        "net a payer(?! avant)( au salarie)?" to 95,
        "salaire net(?! imposable)|remuneration nette(?! imposable)|paie nette" to 90,
        "total ttc|montant ttc|total a (payer|regler)|(montant|somme|solde|reste) (total )?a (payer|regler)" to 85,
        "(montant|somme|total)( total)? (du|due|preleve|prelevee|verse|versee|rembourse|remboursee|paye|payee|regle|reglee)\\b" to 80,
        "montant total|total de (la|votre|ta) (commande|facture)|total commande|total general" to 80,
        "net a payer avant" to 60,
        "total|montant" to 55,
        "virement|versement|verse|prelevement|preleve|rembourse(ment)?|paiement|paye|au prix de|salaire|loyer|facture" to 50,
    ).map { (words, score) -> Regex("\\b($words)") to score }

    private const val GROSS_SCORE = 100
    private val grossBefore = Regex("\\bbrute?s?\\b[^\\d]{0,25}$")
    private val grossAfter = Regex("^\\W*(euros? |eur )?(par mois |mensuels? |annuels? |en )?bruts?\\b(?![^\\d]{0,12}\\d)")
    private val notThisOne = Regex("\\b(imposables?|cumule?s?|hors taxes?|ht|remises?|economi\\w*|reduction|jusqu.a|a partir de|minimum|plafond|net social|tva|capital)\\b[^\\d]{0,25}$")
    private val notThisOneAfter = Regex("^[^\\d.;]{0,12}\\b(ht|hors taxes?|de (remise|reduction)|d.economies?|offerts?|de capital)\\b")

    /** The amount of this mail: the one after « net payé », « total TTC »… Null when the text gives none. */
    fun best(text: String, gross: Boolean = false): Sum? {
        val clean = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC).replace(Regex("[\\s\\u00a0\\u202f]"), " ")
        val plain = TodoRules.plain(clean)
        val found = (money.findAll(plain) + cents.findAll(plain)).distinctBy { it.range.first }.mapNotNull { match ->
            // « Net versé le 30 novembre : 1 800 € » : la date ne coupe pas le montant de son mot.
            val undated = plain.substring((match.range.first - WIDE_BEFORE).coerceAtLeast(0), match.range.first).replace(writtenDate, "").takeLast(LABEL_REACH)
            val near = undated.substring(undated.indexOfLast { it.isDigit() } + 1)
            val value = value(match)?.takeIf { it < tooMuch } ?: return@mapNotNull null
            val after = plain.drop(match.range.last + 1).take(LABEL_REACH).removePrefix(" ").removePrefix("€")
            val isGross = grossBefore.containsMatchIn(near) || grossAfter.containsMatchIn(after)
            val label = if (gross && isGross) GROSS_SCORE else labels.filter { (words, _) -> words.containsMatchIn(near) }.maxOfOrNull { it.second } ?: 0
            val hasSign = money.matchesAt(plain, match.range.first)
            // Dans une fiche de paie, les montants n'ont pas de signe € : seuls ceux qui suivent un mot clair comptent.
            if (value.signum() == 0 || (!hasSign && label == 0)) return@mapNotNull null
            if (if (gross) !isGross else isGross || notThisOne.containsMatchIn(near) || notThisOneAfter.containsMatchIn(after)) return@mapNotNull null
            val end = (money.matchAt(plain, match.range.first) ?: match).range.last + 1
            val from = (match.range.first - QUOTE_BEFORE).coerceAtLeast(0)
            val quote = clean.substring(from.coerceAtMost(clean.length), end.coerceAtMost(clean.length))
            Sum(value, (if (from > 0) quote.substringAfter(' ') else quote).trim(), maxOf(label, PLAIN_SCORE),
                around = plain.substring((match.range.first - WIDE_BEFORE).coerceAtLeast(0), (match.range.last + 1 + WIDE_AFTER).coerceAtMost(plain.length)))
        }.toList()
        val top = found.maxOfOrNull { it.score } ?: return null
        val candidates = found.filter { it.score == top }
        // Plusieurs montants et rien pour choisir : le plus grand est le plus souvent le total, mais on le dit.
        val chosen = if (top <= PLAIN_SCORE) candidates.maxBy { it.value } else candidates.first()
        return chosen.copy(sure = top > PLAIN_SCORE || candidates.distinctBy { it.value.stripTrailingZeros() }.size == 1)
    }

    private fun value(match: MatchResult): BigDecimal? {
        val whole = match.groupValues[1].filter { it.isDigit() }
        val decimals = match.groupValues.getOrNull(2).orEmpty()
        return (if (decimals.isEmpty()) whole else "$whole.$decimals").toBigDecimalOrNull()?.stripTrailingZeros()
    }

    /** « 1 842,10 € » */
    fun write(value: BigDecimal): String {
        val text = ExactMath.write(value)
        val whole = text.substringBefore(',')
        val grouped = whole.removePrefix("-").reversed().chunked(3).joinToString(" ").reversed()
        return (if (whole.startsWith("-")) "-" else "") + grouped + (if (',' in text) "," + text.substringAfter(',') else "") + " €"
    }

    /** Every number written in [text]. */
    fun numbersIn(text: String): Set<BigDecimal> = number.findAll(TodoRules.plain(text)).mapNotNull(::value).toSet()

    fun holds(text: String, value: BigDecimal) = value.stripTrailingZeros() in numbersIn(text) ||
        value.setScale(0, java.math.RoundingMode.HALF_UP).stripTrailingZeros() in numbersIn(text)

    /** The sums of money and big numbers of [text] that are not in [known]: the model made them up, or added wrong. */
    fun unfounded(text: String, known: Set<BigDecimal>): List<String> {
        val plain = TodoRules.plain(text)
        return number.findAll(plain).filter { match ->
            val value = value(match) ?: return@filter false
            val isSum = money.matchesAt(plain, match.range.first) || ' ' in match.groupValues[1] || value >= BigDecimal(BIG)
            isSum && value.signum() != 0 && known.none { isClose(it, value) }
        }.map { it.value.trim() }.distinct().toList()
    }

    /** The only group of at least two [sums] that makes exactly [total], by their places. Null when there is none, or several. */
    fun partOf(total: BigDecimal, sums: List<BigDecimal>): Set<Int>? {
        if (sums.size !in 2..MAX_PARTS) return null
        val found = (1 until (1 shl sums.size)).filter { bits ->
            Integer.bitCount(bits) >= 2 &&
                sums.foldIndexed(BigDecimal.ZERO) { index, all, sum -> if (bits shr index and 1 == 1) all + sum else all }.compareTo(total) == 0
        }
        return found.singleOrNull()?.let { bits -> sums.indices.filter { bits shr it and 1 == 1 }.toSet() }
    }

    private const val MAX_PARTS = 12

    private val writtenDay = Regex("\\b(\\d{1,2})(?:er)? (janvier|fevrier|mars|avril|mai|juin|juillet|aout|septembre|octobre|novembre|decembre)\\b")

    private fun dayOf(at: Long) = java.util.Calendar.getInstance().let {
        it.timeInMillis = at
        it.get(java.util.Calendar.DAY_OF_MONTH) to it.get(java.util.Calendar.MONTH)
    }

    /** Every day written in [text], as a day and a month. */
    fun daysIn(text: String, now: Long): Set<Pair<Int, Int>> = TodoRules.dates(TodoRules.plain(text), now).map { dayOf(it.at) }.toSet()

    /** The days written in full in [text] that are not in [known]: « 20 septembre » for a mail of the 17th. */
    fun unfoundedDays(text: String, known: Set<Pair<Int, Int>>, now: Long): List<String> {
        val plain = TodoRules.plain(text)
        return writtenDay.findAll(plain).filter { match -> daysIn(match.value, now).any { it !in known && it != dayOf(now) } }.map { it.value }.distinct().toList()
    }

    /** The same number, or the same one rounded. */
    private fun isClose(known: BigDecimal, written: BigDecimal) =
        known.compareTo(written) == 0 || (written.scale() <= 0 && (known - written).abs() < BigDecimal.ONE)

    private val factor = Regex("(?<=[*/x×÷:])\\s*\\d{1,3}(?![\\d ]*\\d)|\\d+([.,]\\d+)?\\s*%")

    /** The numbers of a calculation that nobody gave. A small multiplier (« * 12 ») is allowed. */
    fun unknownOperands(expression: String, known: Set<BigDecimal>): List<String> =
        number.findAll(TodoRules.plain(expression).replace(factor, " ")).filter { match -> value(match)?.let { it !in known } == true }
            .map { it.value.trim() }.distinct().toList()

    private val sumWord = Regex("\\b(sommes?|total|totaux|totale|totalise\\w*|additionn\\w*|cumul\\w*)\\b")
    private val moneyWord = Regex(
        "\\b(salaires?|paies?|remunerations?|euros?|argent|depens\\w*|pay(e|er|es|ee|ees)|cout(e|es|er|ent)?|factur\\w*|loyers?|" +
            "rembours\\w*|montants?|gagn\\w*|touch(e|er|es)|achats?|achet\\w*|abonnements?|virements?|vers(e|es|ements?)|prel\\w*|impots?|frais|primes?)\\b|€",
    )
    private val paidWord = Regex("\\b(depens\\w*|pay(e|er|es|ee|ees)|coute?s?|gagn\\w*|touch(e|es)|rembours\\w*|verse\\w*|argent|euros?|preleve\\w*)\\b|€")
    private val aboutMails = Regex("\\b(mails?|messages?|courriels?)\\b")
    private val writing = Regex("\\b(ecris|ecrire|redige|raconte|invente|imagine|traduis|explique|poeme|histoire|conseil\\w*|idees?)\\b")

    /** « La somme de mes salaires », « combien j'ai dépensé chez X ? » : amounts to find in the mails, then to add. */
    fun asksTotal(question: String): Boolean {
        val plain = TodoRules.plain(question)
        // « combien font 45,90 + 12,50 ? » : les nombres sont donnés, il n'y a rien à chercher.
        if (writing.containsMatchIn(plain) || Regex("\\d\\s*€?\\s*[-+*/x]\\s*\\d").containsMatchIn(plain)) return false
        if (number.findAll(plain.replace(Regex("\\b(19|20)\\d\\d\\b"), "")).count() >= 2) return false
        if (sumWord.containsMatchIn(plain)) return moneyWord.containsMatchIn(plain)
        return "combien" in plain && paidWord.containsMatchIn(plain) && !(aboutMails.containsMatchIn(plain) && "combien de" in plain)
    }

    private val comparison = Regex("\\bplus (gros|grosse|grand|grande|petit|petite|eleve|elevee|haut|bas|chere?)s?\\b|\\bmoyennes?\\b|\\bmaxim\\w*|\\bminim\\w*")

    /** A total, or « mon plus gros salaire », « combien je paie en moyenne » : the amounts of several mails. */
    fun asksAmounts(question: String): Boolean = asksTotal(question) || asksGap(question) ||
        TodoRules.plain(question).let { comparison.containsMatchIn(it) && moneyWord.containsMatchIn(it) && !writing.containsMatchIn(it) }

    private val gapWord = Regex("\\b(differences?|ecarts?|(de|en) (plus|moins) (que|qu)|augment\\w*|baiss\\w*)\\b")

    /** « La différence entre mon salaire de décembre et celui de novembre ». */
    fun asksGap(question: String): Boolean = TodoRules.plain(question).let { plain ->
        gapWord.containsMatchIn(plain) && moneyWord.containsMatchIn(plain) && !writing.containsMatchIn(plain) &&
            topicWordsAndMonths(plain).count { it in monthNames } == 2
    }

    private fun topicWordsAndMonths(plain: String) = plain.split(Regex("[^\\p{L}]+")).distinct()

    /** « La différence entre décembre et novembre » : the places in [list] of the two mails to compare, the first one said first. */
    fun gap(question: String, list: List<Named>): Pair<Int, Int>? {
        if (!asksGap(question)) return null
        val months = topicWordsAndMonths(TodoRules.plain(question)).filter { it in monthNames }
        val (one, other) = months.map { month -> list.indices.singleOrNull { isNamed(month, list[it]) } ?: return null }
        return if (one == other) null else one to other
    }

    fun asksGross(question: String) = Regex("\\bbrute?s?\\b").containsMatchIn(TodoRules.plain(question))

    private val jobOffer = Regex("\\b(offres? d.emploi|postule[rz]?|recrut\\w*|candidat\\w*|(cdi|cdd)\\b[^.]{0,40}(poste|h/f)|(h/f|f/h))\\b")

    /** A job offer speaks of a salary nobody received. */
    fun isJobOffer(text: String) = jobOffer.containsMatchIn(TodoRules.plain(text))

    /** What the amount of a mail is worth for the question: counted, to be judged by the AI, or not what was asked. */
    enum class Fit { SURE, DOUBT, NO }

    private const val CLEAR_SCORE = 80
    private const val NAMED_SCORE = 55
    private const val NET_SCORE = 90
    private const val NET_IN_FILE = 60
    private val paySlip = Regex("\\b(bulletins?|fiches?|feuilles?) de (paies?|paye|salaires?)\\b")
    private val salaryWord = Regex("\\b(salaires?|paies?|paye|remunerations?)\\b")
    private val netPay = Regex("\\b(salaires?|paies?|paye|remunerations?)( mensuel\\w*)? net\\w*|\\bnet (verse|paye|percu|a payer)|\\bsalaire (verse|vire)")
    private val inGeneral = Regex("\\b(moyens?|moyenne|median\\w*|smic|minimum|annuel\\w*|par an|simul\\w*|estim\\w*|exemples?|pretentions?|jusqu.a|a partir de|francais|cadres?|en france|grille)\\b")
    private val adWords = Regex("\\b(desabonn\\w*|desinscri\\w*|newsletter|version en ligne|(votre|ton) navigateur|ne plus recevoir)\\b")

    /** Words written at the foot of ads and of news sent to everybody. */
    fun looksSentToAll(text: String) = adWords.containsMatchIn(TodoRules.plain(text))

    /**
     * A newsletter that speaks of pay slips is not a salary (2 janv. 2027: the capital of two companies was added). For a
     * salary, the amount must be the net pay of a pay slip; any other salary is left to the AI. [all] is everything the mail
     * and its attachments say.
     */
    fun salaryFit(sum: Sum, all: String, isInFile: Boolean, isAd: Boolean): Fit {
        val isSlip = paySlip.containsMatchIn(TodoRules.plain(all))
        return when {
            isInFile && isSlip -> if (sum.score >= NET_IN_FILE) Fit.SURE else Fit.NO
            isSlip && sum.score >= NET_SCORE -> if (isAd || inGeneral.containsMatchIn(sum.around)) Fit.DOUBT else Fit.SURE
            isAd || inGeneral.containsMatchIn(sum.around) || !salaryWord.containsMatchIn(sum.around) -> Fit.NO
            isSlip && netPay.containsMatchIn(sum.around) -> Fit.SURE
            else -> Fit.DOUBT
        }
    }

    /** « Bulletin de paie », « fiche de salaire »… is written there. */
    fun saysSlip(text: String) = paySlip.containsMatchIn(TodoRules.plain(text))

    /** A file is a pay slip by its name: « Bulletin_paie_11.pdf ». */
    fun isSlipName(name: String) = slipName.containsMatchIn(TodoRules.plain(name))

    private val slipName = Regex("(bulletins?|fiches?|feuilles?)[ _.-]*(de[ _.-]*)?(paies?|paye|salaires?)|(^|[^a-z])(bulletins?|bdp|paies?|salaires?)([^a-z]|$)")

    /** The net pay written in the pay slips attached to one mail, each slip once. Null when none can be read for sure. */
    fun slipsIn(files: List<String>, gross: Boolean): Sum? {
        val slips = files.filter { paySlip.containsMatchIn(TodoRules.plain(it)) }
            .mapNotNull { text -> best(text, gross)?.takeIf { it.score >= NET_IN_FILE }?.let { monthOf(text) to it } }
            .distinctBy { it.first to it.second.value }.map { it.second }
        if (slips.size < 2) return slips.firstOrNull()
        return Sum(slips.fold(BigDecimal.ZERO) { all, slip -> all + slip.value }, slips.joinToString(" + ") { it.quote }, slips.minOf { it.score }, around = slips.first().around)
    }

    /** The same for anything else: [words] are those looked for, none when only a sender was asked. */
    fun fit(sum: Sum, subject: String, words: List<String>, isAd: Boolean): Fit {
        val said = "${TodoRules.plain(subject)} ${sum.around}".split(Regex("[^\\p{L}\\p{N}]+"))
        return when {
            isAd -> if (sum.score >= CLEAR_SCORE) Fit.SURE else Fit.NO
            words.isEmpty() || sum.score >= NAMED_SCORE || words.any { word -> said.any { startsLike(it, word) } } -> Fit.SURE
            else -> Fit.DOUBT
        }
    }

    /** « Et sans le mois de septembre ? » : about the list of amounts just given. */
    fun goesOn(question: String) = question.length <= 90 &&
        Regex("^\\W*(et|ok|mais|alors|sans|sauf|hors|seulement|uniquement|juste|enleve|retire|garde|refais|recalcule)\\b").containsMatchIn(TodoRules.plain(question))

    private val leaveOut = Regex("\\b(?:sans|sauf|hors|enleve|retire|exclu\\w*|a part)\\b(.*)")
    private val keepOnly = Regex("\\b(?:seulement|uniquement|juste|garde|que)\\b(.*)")
    private val filler = setOf(
        "le", "la", "les", "l", "de", "du", "des", "d", "et", "mois", "mail", "mails", "celui", "celle", "ceux", "bulletin", "bulletins",
        "salaire", "salaires", "montant", "stp", "svp", "un", "une", "avec", "compter", "plus", "sans", "moi", "ce", "cette", "ca",
    )

    /** One mail of the list of amounts, as it can be named: what its subject and sender say, and its day. */
    data class Named(val said: String, val day: String)

    /**
     * « Sans le mois de septembre », « seulement les deux… » : the places of the mails to keep, when the words name some
     * of them without doubt. Null otherwise. [list] goes from the newest to the oldest.
     */
    fun kept(question: String, list: List<Named>): Set<Int>? {
        val plain = TodoRules.plain(question)
        val out = leaveOut.find(plain)
        val words = (out ?: keepOnly.find(plain))?.groupValues?.get(1) ?: return null
        val named = when {
            Regex("plus (ancien|vieux)|\\bpremier").containsMatchIn(words) -> setOf(list.lastIndex)
            Regex("plus recent|\\bdernier").containsMatchIn(words) -> setOf(0)
            else -> {
                val wanted = words.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 && it !in filler }
                if (wanted.isEmpty()) return null
                list.indices.filter { index -> wanted.all { isNamed(it, list[index]) } }.toSet()
            }
        }
        if (named.isEmpty() || named.size == list.size) return null
        return if (out != null) list.indices.toSet() - named else named
    }

    /** « Septembre » is the month written in the subject; the day of the mail only counts when the subject gives no month. */
    private fun isNamed(word: String, mail: Named): Boolean {
        val said = TodoRules.plain(mail.said).split(Regex("[^\\p{L}\\p{N}]+"))
        val day = TodoRules.plain(mail.day).split(' ')
        val givesMonth = word in monthNames && said.any { it in monthNames }
        return said.any { startsLike(it, word) } || (!givesMonth && word in day)
    }

    private val monthNames = setOf(
        "janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre",
    )

    private val monthInWords = Regex("\\b(${monthNames.joinToString("|")}) (20\\d\\d)\\b")
    private val monthInDigits = Regex("\\b(?:\\d{1,2}[/.-])?(0[1-9]|1[0-2])[/.-](20\\d\\d)\\b")

    /** The month a pay slip is for, « octobre 2026 » : it often comes by mail the month after. Empty when it is not said. */
    fun monthOf(text: String): String {
        val plain = TodoRules.plain(text)
        monthInWords.find(plain)?.let { return "${it.groupValues[1]} ${it.groupValues[2]}" }
        val (month, year) = monthInDigits.find(plain)?.destructured ?: return ""
        return "${monthNames.elementAt(month.toInt() - 1)} $year"
    }

    private val sources = Regex(
        "\\bsources?\\b|\\bd.ou (viennent|vient|sors|sortent|sort|tu (tiens|sors))|\\b(dans|sur) quels? mails?\\b|" +
            "\\bquels mails tu as (lus?|utilise)|\\btu as (trouve|vu|lu) (ca|cela) ou\\b|\\bprouve|\\bjustifie|\\bcomment tu (le )?sais\\b",
    )

    /** « Indique-moi tes sources » : about the answer just given. */
    fun asksSources(question: String): Boolean = question.length <= 90 && sources.containsMatchIn(TodoRules.plain(question))

    private val families = listOf(
        "salaires?|paies?|remunerations?" to "salaire | bulletin paie | fiche paie | paie | rémunération",
        "loyers?" to "loyer | quittance",
        "rembours\\w*" to "remboursement | remboursé",
        "assurances?" to "assurance",
        "abonnements?" to "abonnement | mensualité | prélèvement",
        "depens\\w*|achats?|achet\\w*" to "commande | facture | achat",
        "factur\\w*" to "facture",
    ).map { (words, terms) -> Regex("\\b(?:$words)\\b") to terms }

    private val emptyWords = (
        "indique indiquer moi toi lui donne donner dis dire fais faire fait calcule calculer quel quelle quels quelles quand combien " +
            "comment est sont etait ont ete avoir avait avons les des une mes mon mais pas plus moins tous tout toute toutes tes ton ses " +
            "son sur dans pour par avec sans que qui quoi dont ces cet cette recu recus recue recues somme sommes total totale montant " +
            "montants argent euros euro depuis jusque jusqu entre chez paye payer payes payee payees regle reglee reglees toutes gagne gagner touche coute coutent additionne cumul mail " +
            "mails message messages encore deja aussi bien stp svp merci peux tu veux voudrais savoir connaitre trouve cherche heure date " +
            "jour jours semaine mois annee annees dernier derniere derniers dernieres prochain prochaine ai as nos notre elle ils elles " +
            "ecrit ecrivent envoye nombre janvier fevrier mars avril mai juin juillet aout septembre octobre novembre decembre " +
            "dois doit doivent dire net nets nette nettes brut bruts brute brutes gros grosse grand grande petit petite eleve cher chere " +
            "difference ecart celui celle ceux moyenne maximum minimum reste rester plus avant apres quoi ensemble detail puis suis " +
            "aujourd hui hier demain boite reception"
        ).split(' ').toSet()

    /** The words a search needs, out of the words of the question. */
    fun topicWords(question: String): List<String> = TodoRules.plain(question).split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length >= MIN_WORD && it !in emptyWords && !gapWord.matches(it) && !it.all { c -> c.isDigit() } }.distinct()

    /** The same with the months: « on dort où en juillet ? » is found by its month when nothing else is. */
    fun wideWords(question: String): List<String> = (topicWords(question) + topicWordsAndMonths(TodoRules.plain(question)).filter { it in monthNames }).distinct()

    /** What to look for to answer a question about a total, with the other words that mails use for it. */
    fun topic(question: String): String = family(question) ?: topicWords(question).take(3).joinToString(" ")

    private val balance = Regex("\\b(sur mon compte|mon solde|en banque|a la banque|sur le compte)\\b")
    private val aboutBalance = setOf("compte", "solde", "banque", "restera", "resterait", "resteront", "paie", "paies", "regler", "achete")

    /** « Il me restera combien sur mon compte si je paie ça ? » */
    fun asksBalance(question: String): Boolean = TodoRules.plain(question).let { balance.containsMatchIn(it) && between.containsMatchIn(it) }

    private val between = Regex("\\b(rest(e|era|erait|ent)|difference|ecart|de plus que|de moins que|assez pour|suffi\\w*|si je (paie|paye|regle))\\b")

    /** « Si je paie ma facture d'eau avec mon salaire, que me reste-t-il ? » : the amounts of two subjects, or none. */
    fun twoSubjects(question: String): List<String> {
        // « Il me restera combien sur mon compte si je paie la réparation ? » : le solde, et ce qu'il faut payer.
        if (asksBalance(question)) {
            val other = family(question.replace(Regex("\\bpaie\\b"), "")) ?: topicWords(question).filter { it !in aboutBalance }.joinToString(" ")
            return if (other.isEmpty()) emptyList() else listOf("votre solde | solde compte", other)
        }
        val plain = TodoRules.plain(question).replace(Regex("\\bje paies?\\b"), "je")
        if (!between.containsMatchIn(TodoRules.plain(question)) || writing.containsMatchIn(plain)) return emptyList()
        return families.filter { it.first.containsMatchIn(plain) }.map { it.second }.take(2).takeIf { it.size == 2 }.orEmpty()
    }

    /** « Mon assurance moto » : the one of the car would be a wrong answer. A salary has no such second word that counts. */
    fun isStrict(family: String) = family == "facture" || family == "assurance" || family.startsWith("abonnement")

    /** What is said besides the family: « eau » in « ma facture d'eau ». */
    fun precision(question: String): String = topicWords(question).filter { word -> families.none { it.first.matches(word) } }
        .take(2).joinToString(" ")

    fun family(question: String): String? = TodoRules.plain(question).let { plain ->
        families.firstOrNull { it.first.containsMatchIn(plain) }?.second
    }

    private val asksFact = Regex("\\b(quand|combien|quels?|quelles?|ou (est|sont|en est)|c.est quoi|qui)\\b")
    private val mine = Regex("\\b(mon|ma|mes|nos|notre|j|je|m)\\b")

    /** « C'est quand mon rendez-vous chez le dentiste ? » : the answer is in the mails, not in the head of the model. */
    fun asksMyFacts(question: String): Boolean {
        val plain = TodoRules.plain(question)
        return asksFact.containsMatchIn(plain) && (mine.containsMatchIn(plain) || topicWords(question).size >= 2) && !writing.containsMatchIn(plain) && !aboutMails.containsMatchIn(plain)
    }

    // « Le code pour récupérer mon paquet » : une question, même sans point d'interrogation.
    private val nameOnly = Regex("^\\s*(le|la|les|l|mon|ma|mes)\\b")

    /** « Je dois payer les 1,99 € pour mon colis ? » : about something of the person, that a mail may tell. */
    fun asksAboutMine(question: String): Boolean {
        val plain = TodoRules.plain(question)
        return ('?' in question || nameOnly.containsMatchIn(plain)) && mine.containsMatchIn(plain) && !writing.containsMatchIn(plain) && topicWords(question).isNotEmpty()
    }

    /** « On dort où en juillet », « le code pour récupérer mon paquet » : a mail may tell, even if nothing says it is a question. */
    fun mayBeInMails(question: String): Boolean {
        val plain = TodoRules.plain(question)
        return factWords(question).size >= 2 && !writing.containsMatchIn(plain) && !aboutMails.containsMatchIn(plain) && "pourquoi" !in plain
    }

    /** The words of the question that a mail may hold, the months included. */
    fun factWords(question: String): List<String> = (topicWords(question) + topicWordsAndMonths(TodoRules.plain(question)).filter { it in monthNames }).distinct()

    // « paie » ne doit pas trouver « paiement », alors que « kiné » doit trouver « kinésithérapie ».
    private val wholeWords = setOf("paie", "paies", "paye", "payes")

    private fun stem(word: String) = if (word.length > SHORT) word.trimEnd('s', 'x') else word

    /** A word as it is looked for: « salaires » finds « salaire ». */
    fun pattern(word: String): String = if (word in wholeWords) "${Regex.escape(word.trimEnd('s'))}s?(?![\\p{L}\\p{N}])" else Regex.escape(stem(word))

    fun startsLike(token: String, word: String): Boolean =
        if (word in wholeWords) token.trimEnd('s') == word.trimEnd('s') else token.startsWith(stem(word))

    private const val SHORT = 4

    /** The passage of [text] around the first of these words. */
    fun excerpt(text: String, words: List<String>, size: Int): String {
        val clean = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFC).replace(Regex("[\\s\\u00a0\\u202f]+"), " ").trim()
        val plain = TodoRules.plain(clean)
        val at = words.mapNotNull { Regex("(?<![\\p{L}\\p{N}])" + pattern(it)).find(plain)?.range?.first }.minOrNull() ?: 0
        val from = (at - size / 3).coerceIn(0, clean.length)
        val to = (from + size).coerceAtMost(clean.length)
        return (if (from > 0) "…" else "") + clean.substring(from, to).trim() + (if (to < clean.length) "…" else "")
    }
}
