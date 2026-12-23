package com.fsck.k9.ui.messagelist

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightRulesTest {
    private val sent = at(2026, 12, 22, 10)
    private val now = at(2026, 12, 23, 12)

    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, minute)
        }.timeInMillis

    private fun source(text: String, subject: String = "", isPerson: Boolean = false, isAd: Boolean = false) =
        TodoSource(subject, text, sent, isPerson, isAd, isNoReply = false)

    private fun build(source: TodoSource, isParcel: Boolean = false, ai: AiReading? = null) =
        InsightRules.build(source, TodoRules.find(source), isParcel, now, ai)

    @Test
    fun `appointment to confirm`() {
        val insight = build(
            source(
                "Bonjour, nous vous proposons un rendez-vous le mardi 5 janvier à 17 h 30. Merci de nous confirmer ce créneau.",
                "Votre rendez-vous est modifié",
            ),
        )

        assertEquals("Rendez-vous mardi 5 janvier à 17 h 30. On attend ta réponse.", insight.sentence)
        assertEquals(listOf("Confirmer", "Agenda", "Décaler"), insight.moves.map { it.label })
        assertEquals(at(2027, 1, 5, 17, 30), insight.moves[1].at)
    }

    @Test
    fun `parcel to pick up`() {
        val insight = build(
            source(
                "Votre colis est disponible au point relais Le Fournil, 12 rue des Lilas, 35000 Rennes jusqu'au 29 décembre. " +
                    "Présentez le code 4827 et une pièce d'identité.",
                "Votre colis est disponible",
            ),
            isParcel = true,
        )

        assertEquals("Colis à aller chercher au plus tard mardi 29 décembre. Il te faudra le code 4827.", insight.sentence)
        assertEquals(listOf("4827", "12 rue des Lilas, 35000 Rennes", ""), insight.moves.map { it.value })
        assertEquals(at(2026, 12, 28, 9), insight.moves[2].at)
    }

    @Test
    fun `delivered parcel has nothing to offer`() {
        assertTrue(build(source("Votre colis a été livré dans votre boîte aux lettres."), isParcel = true).moves.isEmpty())
    }

    @Test
    fun `invitation from a person`() {
        val insight = build(source("Rendez-vous samedi à 19 h 30 à la maison, tu viens ?", "Raclette", isPerson = true))

        assertEquals(listOf("Dire oui", "Dire non", "Agenda"), insight.moves.map { it.label })
    }

    @Test
    fun `yes or no question, then open question`() {
        val yesNo = build(source("Salut, tu peux me prêter ta perceuse ?", isPerson = true))
        val open = build(source("Salut, à quelle heure veux-tu passer ?", isPerson = true))

        assertEquals("Dire oui", yesNo.moves.first().label)
        assertEquals("Répondre", open.moves.first().label)
    }

    @Test
    fun `login code is offered only the first day`() {
        val mail = source("Votre code de vérification est : 482913. Il expire dans 10 minutes.")

        assertEquals("482913", InsightRules.build(mail, emptyList(), false, sent + 60_000).moves.single().value)
        assertTrue(InsightRules.build(mail, emptyList(), false, now + 3 * TodoRules.DAY_MS).moves.isEmpty())
    }

    @Test
    fun `bill to pay`() {
        val insight = build(source("Montant à payer : 186,40 €. Merci de régler avant le 5 janvier.", "Votre facture"))

        assertEquals("186,40 € à payer avant le mardi 5 janvier.", insight.sentence)
        assertEquals(listOf("Rappel", "Agenda", "C'est payé"), insight.moves.map { it.label })
    }

    @Test
    fun `an advert gets nothing`() {
        val insight = build(source("À payer avant le 5 janvier ! Sans réponse, l'offre sera perdue.", isAd = true))

        assertTrue(insight.moves.isEmpty())
        assertNull(insight.risk)
    }

    private val trial = source(
        "Merci d'avoir essayé StreamBox ! Sans annulation avant le 3 janvier, votre abonnement démarre à 12,99 € par mois.",
        "Votre essai se termine",
    )

    @Test
    fun `what happens without doing anything is quoted from the mail`() {
        val risk = build(trial).risk

        assertEquals("Sans annulation avant le 3 janvier, votre abonnement démarre à 12,99 € par mois.", risk?.proof)
        assertNull(build(source("Bonjour, voici les photos de samedi. Bonne journée")).risk)
    }

    @Test
    fun `answer of the AI is kept when the mail proves it`() {
        val reading = InsightRules.parse(
            """
            RÉSUMÉ : Ton essai StreamBox finit le 3 janvier.
            RISQUE : 12,99 € partiront dimanche 3 janvier, puis chaque mois.
            PREUVE : « Sans annulation avant le 3 janvier, votre abonnement démarre à 12,99 € par mois »
            """.trimIndent(),
            trial,
        )

        assertEquals("Ton essai StreamBox finit le 3 janvier.", reading?.sentence)
        assertEquals("12,99 € partiront dimanche 3 janvier, puis chaque mois.", reading?.risk?.text)
    }

    @Test
    fun `invented proof, number or day is thrown away`() {
        val invented = InsightRules.parse("RESUME: Tu dois 25 €.\nRISQUE: Tu perds ton compte.\nPREUVE: Votre compte sera fermé demain matin.", trial)
        val wrongDay = InsightRules.parse("RESUME: Ton essai finit mardi.\nRISQUE: RIEN\nPREUVE: -", trial)

        assertEquals("", invented?.sentence)
        assertNull(invented?.risk)
        assertEquals("", wrongDay?.sentence)
        assertTrue(wrongDay!!.nothing)
        assertFalse(InsightRules.isFaithful("Rendez-vous en mars", trial))
    }

    @Test
    fun `an answer without summary is not read`() {
        assertNull(InsightRules.parse("Je ne sais pas.", trial))
    }

    @Test
    fun `answers imagined by the AI take the place of the ready-made ones`() {
        val mail = TodoSource(
            subject = "Samedi", text = "Salut,\nTu peux apporter une salade samedi ?\nLéa", sent = trial.sent,
            isPerson = true, isAd = false, isNoReply = false,
        )
        val reading = InsightRules.parse(
            """
            RESUME: Léa te demande d'apporter une salade.
            RISQUE: RIEN
            PREUVE: -
            REPONSE: J'apporte | Oui, je fais une salade
            REPONSE 2: Autre chose | Je préfère apporter un dessert
            REPONSE: À 20 h | Je viendrai à 20 h
            REPONSE: Sans idée
            """.trimIndent(),
            mail,
        )!!
        assertEquals(listOf("J'apporte", "Autre chose"), reading.replies.map { it.label })
        val moves = InsightRules.build(mail, emptyList(), isParcel = false, now = mail.sent, ai = reading).moves
        assertEquals(listOf("Oui, je fais une salade", "Je préfère apporter un dessert"), moves.map { it.value })
        val automatic = InsightRules.build(mail.copy(isNoReply = true), emptyList(), isParcel = false, now = mail.sent, ai = reading)
        assertTrue(automatic.moves.isEmpty())
    }
}
