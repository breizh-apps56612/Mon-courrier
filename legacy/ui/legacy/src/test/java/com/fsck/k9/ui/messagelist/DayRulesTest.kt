package com.fsck.k9.ui.messagelist

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DayRulesTest {
    private fun at(day: Int, hour: Int, minute: Int = 0, month: Int = Calendar.JANUARY, year: Int = 2027) = Calendar.getInstance().apply {
        clear()
        set(year, month, day, hour, minute)
    }.timeInMillis

    private val sent = at(23, 14, month = Calendar.DECEMBER, year = 2026)
    private val now = at(28, 20, month = Calendar.DECEMBER, year = 2026)

    private fun mail(sender: String, subject: String, text: String, hasFiles: Boolean = false) =
        StoryMail("$sender/$subject", sender, subject, text, sent, isPerson = false, hasFiles = hasFiles)

    private val dentist = mail(
        "Cabinet des Halles",
        "Rappel de votre rendez-vous",
        "Bonjour,\n\nVotre rendez-vous est prévu le 5 janvier 2027 à 14h30, au 12 rue des Lilas, 35000 Rennes.\n" +
            "Merci d'apporter votre carte Vitale, votre carte de mutuelle et vos dernières radios.\nSonnez à l'interphone B.\n",
    )
    private val train = mail(
        "SNCF",
        "Votre billet de train",
        "Commande du 23 décembre 2026. Votre réservation est confirmée.\nDossier : QX7RTL\nParis → Rennes\n" +
            "Départ le 8 janvier 2027 à 6h12.\nRetour le 10 janvier 2027 à 17h05.",
        hasFiles = true,
    )

    private fun events(readings: Map<String, DayReading> = emptyMap()) =
        DayRules.events(listOf(dentist, train), listOf(dentist to TodoFact(TodoKind.MEETING, at(5, 14, 30), true)), readings, now)

    @Test
    fun `the appointment comes with its address and the papers`() {
        val event = events().first()
        assertEquals("Cabinet des Halles", event.title)
        assertEquals("12 rue des Lilas, 35000 Rennes", event.place)
        assertEquals(listOf("carte Vitale", "carte de mutuelle", "radios et résultats d'examens"), event.bring)
        assertEquals(at(5, 7), DayRules.ringAt(event))
        assertEquals("Aujourd'hui à 14 h 30", DayRules.whenLabel(event, at(5, 7)))
    }

    @Test
    fun `a surgery filed among people keeps its own name`() {
        val filed = dentist.copy(isPerson = true, isSomeone = false)
        val meeting = filed to TodoFact(TodoKind.MEETING, at(5, 14, 30), true)
        assertEquals("Cabinet des Halles", DayRules.events(listOf(filed), listOf(meeting), emptyMap(), now).single().title)
    }

    @Test
    fun `an early train is announced the evening before, and so is the way back`() {
        val (out, back) = events().filter { it.kind == StoryStep.Kind.TRAVEL }
        assertEquals("Trajet vers Rennes", out.title)
        assertEquals(at(8, 6, 12), out.at)
        assertEquals(at(7, 20), DayRules.ringAt(out))
        assertEquals("Demain à 6 h 12", DayRules.whenLabel(out, at(7, 20)))
        assertEquals("QX7RTL", out.booking)
        assertTrue(DayRules.details(out).any { "billet" in it })
        assertEquals("Retour vers Paris", back.title)
        assertEquals(at(10, 17, 5), back.at)
    }

    @Test
    fun `what is behind is left out`() {
        val later = DayRules.events(listOf(train), emptyList(), emptyMap(), at(9, 8))
        assertEquals(listOf("Retour vers Paris"), later.map { it.title })
    }

    @Test
    fun `the AI may only say what the mail says`() {
        val good = DayRules.parse("LIEU: 12 rue des Lilas\nAPPORTER: carte Vitale ; passeport ; interphone\nCONSEIL: Sonnez à l'interphone B.", dentist)
        assertEquals("12 rue des Lilas", good.place)
        assertEquals(listOf("carte Vitale", "interphone"), good.bring)
        assertEquals("Sonnez à l'interphone B.", good.tip)
        assertEquals(DayReading(), DayRules.parse("LIEU: 3 avenue Foch\nAPPORTER: -\nCONSEIL: Venez à jeun ce matin-là.", dentist))
        assertEquals(3, events(mapOf(dentist.ref to good.copy(bring = listOf("carte Vitale")))).first().bring.size)
    }
}
