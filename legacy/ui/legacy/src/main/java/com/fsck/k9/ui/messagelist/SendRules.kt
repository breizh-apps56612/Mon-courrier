package com.fsck.k9.ui.messagelist

/** Something forgotten in the mail about to leave: [sentence] says it, [proof] quotes what shows it. */
internal data class Forgotten(val kind: Kind, val sentence: String, val proof: String) {
    enum class Kind { ATTACHMENT, QUESTION }
}

/**
 * Looks at a mail just before it leaves: a file announced but not joined, a question of the mail being answered that
 * got no answer. Better to say nothing than to stop the person for no reason, so only clear cases count. No Android
 * code here, so it can be tested.
 */
internal object SendRules {
    private const val MAX_QUOTE = 140
    private const val MAX_QUESTION = 200

    private val announced = Regex(
        "\\bci[- ]?joints?\\b|\\bci[- ]?jointes?\\b|\\bci[- ]attachee?s?\\b|\\ben (piece jointe|pj|fichier joint|annexe|attache)\\b|" +
            "\\bpieces? jointes?\\b|\\b(fichier|document|photo|facture|devis|attestation|justificatif|contrat|formulaire|cv)s? (est |sont )?jointe?s?\\b|" +
            "\\bjointe?s? (a|dans) (ce|mon|cet) (mail|message|courriel|envoi|e-mail)|" +
            "\\b(je (te|vous) (joins|mets en piece)|je joins)\\b|\\bvoici (le|la|les|mon|ma|mes|l.) ?" +
            "(fichier|document|photo|facture|devis|attestation|justificatif|contrat|formulaire|cv|pdf|scan)s?\\b",
    )

    // « ta pièce jointe », « sans pièce jointe », « pas pu ouvrir la pièce jointe » : rien n'est annoncé.
    private val notAnnounced = Regex(
        "\\b(ta|tes|votre|vos|sans|aucune?|pas de) (\\w+ )?(pieces? jointes?|fichiers?|documents?|photos?)|" +
            "\\b(recu|recue|ouvrir|ouverte?|lire|manque|oublie|renvoyer|renvoie|envoie[- ]moi|envoyer|enverrai|joindrai)\\b|" +
            "\\?\\s*$",
    )

    private val asksTime = Regex("\\bquand\\b|\\b(quelle?s?) (heure|jour|date|creneau|moment)s?\\b|\\bvers quelle heure\\b")
    private val asksHour = Regex("\\bquelle heure\\b")
    private val asksCount = Regex("\\bcombien\\b")
    private val asksPlace = Regex("(^|[ ,])ou (est|sont|se|on|veux|veut|voulez|preferes?|preferez|as|dois|faut|peut|puis|va|vas|allez|habites?|habitez)\\b|\\b(quelle? (adresse|endroit|lieu))\\b")

    // « Jeudi » ne répond pas à « à quelle heure ? ».
    private val saysHour = Regex("\\d ?(h|:)|\\b(a|vers|pour|avant|apres) \\d|\\b(midi|minuit|n.importe quand|tout de suite|maintenant|heures?)\\b")
    private val saysTime = Regex(
        "\\d|\\b(lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche|demain|aujourd.hui|ce soir|ce matin|midi|minuit|matin|soir|" +
            "apres-midi|week-end|semaine|mois|janvier|fevrier|mars|avril|mai|juin|juillet|aout|septembre|octobre|novembre|decembre|" +
            "tout de suite|maintenant|immediatement|n.importe quand|noel|paques)\\b",
    )
    private val saysCount = Regex(
        "\\d|\\b(un|une|deux|trois|quatre|cinq|six|sept|huit|neuf|dix|onze|douze|quinze|vingt|trente|quarante|cinquante|cent|mille|" +
            "aucune?|personne|seule?|gratuite?|rien|dizaine|douzaine|tous|toutes)\\b",
    )
    private val saysPlace = Regex(
        "\\d|\\b(chez|gare|rue|avenue|place|devant|dans|la-bas|ici|maison|bureau|restaurant|parking|au|aux|sur|pres|entree)\\b|\\ba (la|l.) ?",
    )

    /** The person answers that they will answer: that counts. */
    private val later = Regex(
        "\\b(je (ne )?sais pas( encore)?|aucune idee|pas encore|je (te|vous) (dis|dirai|redis|tiens|confirme|confirmerai|rappelle|reponds|repondrai)|" +
            "je (regarde|verifie|demande|reviens vers)|a voir|on verra|comme (tu|vous) (veux|voulez|preferes|preferez)|" +
            "peu importe|appelle[- ]moi|appelez[- ]moi|je t.appelle|je vous appelle)\\b",
    )

    /**
     * What is forgotten in the text [typed] by the person, the mail quoted below left out. [answered] is the text of
     * the mail replied to, null when this is not an answer.
     */
    fun check(typed: String, subject: String, hasFiles: Boolean, answered: String?): List<Forgotten> {
        val own = TodoRules.ownText(typed)
        return listOfNotNull(
            if (hasFiles) null else attachment(own, if (answered == null) subject else ""),
            answered?.let { question(own, it) },
        )
    }

    private fun attachment(own: String, subject: String): Forgotten? {
        val sentence = (sentences(own) + subject).firstOrNull {
            val plain = TodoRules.plain(it)
            announced.containsMatchIn(plain) && !notAnnounced.containsMatchIn(plain)
        } ?: return null
        return Forgotten(
            Forgotten.Kind.ATTACHMENT,
            "Tu annonces un fichier, mais rien n'est joint.",
            quote(sentence),
        )
    }

    private fun question(own: String, answered: String): Forgotten? {
        val reply = TodoRules.plain(own)
        if (reply.isBlank() || later.containsMatchIn(reply)) return null
        val missed = sentences(TodoRules.ownText(answered)).filter { it.endsWith("?") && it.length <= MAX_QUESTION && "http" !in it }
            .firstOrNull { question ->
                val asked = TodoRules.plain(question)
                when {
                    asksHour.containsMatchIn(asked) -> !saysHour.containsMatchIn(reply)
                    asksTime.containsMatchIn(asked) -> !saysTime.containsMatchIn(reply)
                    asksCount.containsMatchIn(asked) -> !saysCount.containsMatchIn(reply)
                    asksPlace.containsMatchIn(asked) -> !saysPlace.containsMatchIn(reply)
                    else -> false
                }
            } ?: return null
        val what = TodoRules.plain(missed).let {
            when {
                asksHour.containsMatchIn(it) -> "On te demandait l'heure, et ta réponse ne la dit pas."
                asksTime.containsMatchIn(it) -> "On te demandait quand, et ta réponse ne le dit pas."
                asksCount.containsMatchIn(it) -> "On te demandait combien, et ta réponse ne le dit pas."
                else -> "On te demandait où, et ta réponse ne le dit pas."
            }
        }
        return Forgotten(Forgotten.Kind.QUESTION, what, quote(missed))
    }

    private fun sentences(text: String) =
        text.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }

    private fun quote(text: String) = if (text.length <= MAX_QUOTE) text else text.take(MAX_QUOTE).trim() + "…"
}
