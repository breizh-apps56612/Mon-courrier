package com.fsck.k9.ui.messagelist

/**
 * Corrects the small mistakes of French a small model makes: elisions, doubled words, spaces. Only what is never right is
 * changed, and what is between quotes (a subject, the words of a mail) is left as it is. No Android code here.
 */
internal object FrenchPolish {
    private val quoted = Regex("«[^»]*»|\"[^\"\\n]*\"|https?://\\S+|\\S+@\\S+")
    private val ignore = RegexOption.IGNORE_CASE

    private val fixes: List<Pair<Regex, String>> = listOf(
        Regex("\\bde le (?=[bcdfgjklmnpqrstvwxz]\\p{L}* (?:mois|mail|jour|dossier|message)\\b|mois\\b|mail\\b|jour\\b|dossier\\b|message\\b|compte\\b|montant\\b|total\\b)", ignore) to "du ",
        Regex("\\bde les (?=mails\\b|messages\\b|factures\\b|promos\\b|colis\\b|montants\\b|salaires\\b|personnes\\b)", ignore) to "des ",
        Regex("\\bà le (?=mois\\b|mail\\b|jour\\b|dossier\\b|message\\b|compte\\b|montant\\b|total\\b)", ignore) to "au ",
        Regex("\\bà les (?=mails\\b|messages\\b|factures\\b|promos\\b|personnes\\b)", ignore) to "aux ",
        Regex("\\b(s)i (?=ils?\\b)", ignore) to "$1'",
        Regex("\\b(qu|lorsqu|puisqu|jusqu)e (?=(?:ils?|elles?|on|un|une|aucun|aucune|en|à|au|aux)\\b)", ignore) to "$1'",
        Regex("\\b([jnmtsd])e (?=(?:ai|as|a|avais|avait|avez|avons|ont|est|es|étais|était|aime|aimes|aimerais|arrive|attends|envoie|envoies|écris|ouvre|aide|aider)\\b)", ignore) to "$1'",
        Regex("\\b(ce) (?=(?:est|était|étaient)\\b)", ignore) to "c'",
        Regex("\\bmalgré que\\b") to "bien que",
        Regex("\\bau jour d'aujourd'hui\\b") to "aujourd'hui",
        Regex("\\be-?mails\\b") to "mails",
        Regex("\\be-?mail\\b") to "mail",
        // « nous nous voyons » est juste : seuls les petits mots qui ne se répètent jamais.
        Regex("\\b(de|le|la|les|un|une|des|du|et|est|dans|pour|sur|avec|je|tu|il|elle|que|qui|ton|ta|tes) \\1\\b", ignore) to "$1",
        Regex("[ \\t]+([,.])(?=\\s|$)") to "$1",
        Regex("(?<=[\\p{L}\\p{N})])[ \\t]*([!?])(?=\\s|$)") to "\u00a0$1",
        Regex("[ \\t]{2,}") to " ",
    )
    private val markdown = Regex("(?m)^#{1,4} +|\\*\\*")
    private val star = Regex("(?m)^(\\s*)\\* +")

    fun fix(text: String): String = outsideQuotes(star.replace(markdown.replace(text, ""), "$1- "), ::correct).trim()

    private val feminine = "facture|commande|carte|livraison|place|demande|maison|voiture|banque|mutuelle|box|ligne|garantie|cotisation|taxe"
    private val masculine = "colis|compte|contrat|billet|bulletin|passeport|loyer|paiement|abonnement|avis|espace|adresse|assurance|" +
        "inscription|attestation|échéance|ordonnance|prélèvement|rendez-vous|dossier|solde|relevé|achat|train|logement|paquet"
    private val yourFeminine = Regex("\\bvotre (?=(?:$feminine)\\b)", ignore)
    private val yourMasculine = Regex("\\bvotre (?=(?:$masculine)(?!\\p{L}))", ignore)

    /** « votre facture », copied from a mail, becomes « ta facture ». Only known words; the rest and what is quoted stay. */
    fun familiar(text: String): String = outsideQuotes(text) { part ->
        fun said(regex: Regex, word: String, from: String) =
            regex.replace(from) { if (it.value.first().isUpperCase()) word.replaceFirstChar(Char::uppercaseChar) else word }
        said(yourMasculine, "ton ", said(yourFeminine, "ta ", part))
    }

    private fun outsideQuotes(plain: String, change: (String) -> String): String {
        val fixed = StringBuilder()
        var at = 0
        quoted.findAll(plain).forEach { match ->
            fixed.append(change(plain.substring(at, match.range.first))).append(match.value)
            at = match.range.last + 1
        }
        return fixed.append(change(plain.substring(at))).toString()
    }

    private fun correct(part: String) = fixes.fold(part) { text, (wrong, right) ->
        wrong.replace(text) { match ->
            val written = Regex("\\$(\\d)").replace(right) { Regex.escapeReplacement(match.groupValues[it.groupValues[1].toInt()]) }.replace("\\", "")
            // « Si il » en début de phrase garde sa majuscule.
            if (match.value.first().isUpperCase()) written.replaceFirstChar { it.uppercaseChar() } else written
        }
    }
}
