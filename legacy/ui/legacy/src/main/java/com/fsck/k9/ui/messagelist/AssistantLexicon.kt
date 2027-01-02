package com.fsck.k9.ui.messagelist

/**
 * The words that say the same thing in the mails. A small model looks for « médecin » and stops there: the app also looks
 * for « docteur » and « consultation ». No Android code here, so it can be tested.
 */
internal object AssistantLexicon {
    private const val MAX_OTHERS = 6

    // Sans accents : les mails et les questions sont comparés ainsi.
    private val groups = """
        rendez-vous | rdv | consultation | creneau
        facture | echeance | note d'honoraires | releve
        salaire | paie | bulletin de paie | remuneration
        colis | livraison | expedition | suivi
        commande | achat
        voiture | vehicule | auto | automobile
        garage | revision | controle technique
        medecin | docteur | consultation | cabinet medical
        dentiste | dentaire
        medicament | ordonnance | pharmacie
        mutuelle | complementaire sante
        secu | assurance maladie | ameli
        ecole | college | lycee | classe
        prof | professeur | enseignant
        impot | fiscal | taxe | dgfip
        train | sncf | billet
        avion | vol | embarquement
        hotel | hebergement | reservation | sejour | gite | nuit | dormir
        vacances | conges | sejour
        contrat | adhesion
        resiliation | resilier
        remboursement | rembourse | avoir
        telephone | mobile | forfait
        internet | fibre | box
        electricite | energie | edf
        gaz | chauffage | chaudiere
        loyer | quittance | bail
        appart | appartement | logement
        boulot | travail | emploi | poste
        embauche | recrutement | candidature
        anniversaire | fete
        mot de passe | identifiant | connexion
        panne | reparation | depannage
        garantie | sav | service apres-vente
        devis | estimation | chiffrage
        cantine | restauration scolaire
        creche | nounou | assistante maternelle
        permis | conduite
        amende | contravention | pv
        demenagement | changement d'adresse
        plombier | plomberie
        concert | spectacle | place
        gamin | enfant
        sous | argent
    """.trimIndent().lines().map { line -> line.split(" | ") }

    /** [word] and the other ways to write it. */
    fun same(word: String): List<String> {
        val plain = stem(TodoRules.plain(word))
        return (listOf(word) + groups.filter { group -> group.any { stem(it) == plain } }.flatten()).distinctBy { stem(TodoRules.plain(it)) }
    }

    /**
     * The words of a search with the other words for the same thing, for [AssistantMailFacts.Request.text]: one part is
     * enough to find a mail. Empty when there is no other word.
     */
    fun widen(text: String): String {
        val parts = text.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val others = parts.flatMap { part ->
            // « rdv dentiste » : un seul mot est remplacé à la fois, l'autre reste demandé.
            same(part).drop(1) + part.split(' ').filter { ' ' in part }.flatMap { word ->
                same(word).drop(1).map { other -> part.split(' ').joinToString(" ") { if (it == word) other else it } }
            }
        }.distinct().filter { it !in parts }.take(MAX_OTHERS)
        return if (others.isEmpty()) "" else (parts + others).joinToString(" | ")
    }

    private fun stem(word: String) = if (word.length > 3) word.trimEnd('s', 'x') else word
}
