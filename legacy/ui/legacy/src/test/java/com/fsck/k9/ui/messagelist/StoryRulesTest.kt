package com.fsck.k9.ui.messagelist

import java.util.Calendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryRulesTest {
    private val now = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, 23, 14, 0)
    }.timeInMillis

    private fun mail(sender: String, subject: String, text: String, isPerson: Boolean = false) =
        StoryMail("$sender/$subject", sender, subject, text, now - 2 * TodoRules.DAY_MS, isPerson)

    private val train = mail("SNCF", "Votre billet de train", "Votre réservation est confirmée.\nParis → Rennes\nDépart le 8 janvier 2027 à 18h12.")
    private val hotel = mail("Hôtel du Parc", "Réservation confirmée", "Votre séjour de 2 nuits à Rennes, arrivée le 8 janvier 2027. 148 € sur place.")
    private val dinner = mail("Hugo", "Dîner", "On se voit samedi 9 janvier à 20h chez moi à Rennes, apporte juste le dessert.", isPerson = true)
    private val back = mail("SNCF", "Votre billet de train retour Paris", "Réservation confirmée.\nRennes → Paris\nDépart le 10 janvier 2027 à 17h05.")
    private val garage = mail("Garage", "Rendez-vous", "Votre rendez-vous est confirmé le 9 janvier 2027 à 9h.")
    private val other = mail("Zoé", "Cinéma", "On se voit le 9 janvier à 18h au cinéma de Brest ?", isPerson = true)

    @Test
    fun `the mails of one trip are gathered in order and the way back is missing`() {
        val story = StoryRules.find(listOf(dinner, hotel, train, garage, other), now).single()
        assertEquals("Rennes", story.place)
        assertEquals(setOf("SNCF", "Hôtel du Parc", "Hugo"), story.steps.map { it.mail.sender }.toSet())
        assertEquals("Hugo", story.steps.last().mail.sender)
        assertTrue(story.missesReturn)
    }

    @Test
    fun `with the way back nothing is missing`() {
        val story = StoryRules.find(listOf(dinner, hotel, train, back), now).single()
        assertEquals(4, story.steps.size)
        assertFalse(story.missesReturn)
    }

    @Test
    fun `a return ticket is not reported as missing`() {
        val both = train.copy(text = train.text + "\nRetour le 10 janvier 2027 à 17h05.")
        assertFalse(StoryRules.find(listOf(both, hotel), now).single().missesReturn)
    }

    @Test
    fun `one mail, adverts and cancelled trips make no story`() {
        assertTrue(StoryRules.find(listOf(train), now).isEmpty())
        val advert = mail("SNCF", "Offre TGV", "Votre voyage à Rennes le 8 janvier 2027, réservez, promo dès 19 €.")
        assertTrue(StoryRules.find(listOf(advert, hotel), now).isEmpty())
        val cancelled = train.copy(text = "Votre billet Paris → Rennes du 8 janvier 2027 est annulé. Annulation confirmée.")
        assertTrue(StoryRules.find(listOf(cancelled, hotel), now).isEmpty())
    }

    @Test
    fun `two trips stay apart`() {
        val lyon = mail("Hôtel des Quais", "Réservation confirmée", "Votre séjour de 1 nuit à Lyon, arrivée le 9 janvier 2027.")
        val story = StoryRules.find(listOf(train, hotel, lyon), now).single()
        assertFalse("Hôtel des Quais" in story.steps.map { it.mail.sender })
    }
}
