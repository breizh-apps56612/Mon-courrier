package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.text.SimpleDateFormat
import java.util.Locale
import net.thunderbird.core.android.testing.RobolectricTest
import net.thunderbird.feature.navigation.drawer.api.look.Look
import org.json.JSONObject
import org.junit.Test

class AssistantToolsTest : RobolectricTest() {
    private val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.FRANCE)
    private val now = format.parse("2026-12-29 20:00")!!.time

    @Test
    fun `a date to come is read, with or without the time`() {
        assertThat(AssistantTools.dateOf("2026-12-30 18:30", now)).isEqualTo(format.parse("2026-12-30 18:30")!!.time)
        assertThat(AssistantTools.dateOf("2026-12-30", now)).isEqualTo(format.parse("2026-12-30 08:00")!!.time)
    }

    @Test
    fun `a past or false date is left to the person`() {
        assertThat(AssistantTools.dateOf("2026-12-28 18:30", now)).isNull()
        assertThat(AssistantTools.dateOf("2026-13-45 18:30", now)).isNull()
        assertThat(AssistantTools.dateOf("demain", now)).isNull()
    }

    @Test
    fun `themes are found by their name`() {
        assertThat(AssistantTools.themeOf("casiers")).isEqualTo(Look.CASIERS)
        assertThat(AssistantTools.themeOf("mosaïque")).isEqualTo(Look.MOSAIQUE)
        assertThat(AssistantTools.themeOf("bleu")).isNull()
    }

    @Test
    fun `an unknown screen or function gives no card`() {
        assertThat(card("""{"action":"ecran","nom":"virement"}""")).isNull()
        assertThat(card("""{"action":"vider_corbeille"}""")).isNull()
    }

    @Test
    fun `the bin and the automatic deletion can only be opened`() {
        listOf("corbeille", "suppression_auto").forEach { name ->
            val card = card("""{"action":"ecran","nom":"$name"}""")
            assertThat(card).isNotNull()
            assertThat(card!!.tool!!.staysOpen).isTrue()
        }
        assertThat(card("""{"action":"regler","reglage":"suppression_auto","valeur":"oui"}""")).isNull()
    }

    @Test
    fun `an answer without a known mail says so instead of choosing one`() {
        val card = card("""{"action":"repondre","de":"Sophie","idee":"oui"}""")
        assertThat(card!!.tool).isNull()
        assertThat(card.problem.isNotEmpty()).isTrue()
    }

    @Test
    fun `a folder is chosen only when its name is clear`() {
        val folders = listOf("Famille" to 1, "Famille Noël" to 2, "Travail" to 3)
        assertThat(AssistantTools.folderNamed("famille", folders)?.second).isEqualTo(1)
        assertThat(AssistantTools.folderNamed("noel", folders)?.second).isEqualTo(2)
        assertThat(AssistantTools.folderNamed("fam", folders)).isNull()
        assertThat(AssistantTools.folderNamed("", folders)).isNull()
    }

    @Test
    fun `a setting written another way by the AI is understood`() {
        listOf(
            """{"action":"regler","reglage":"theme","valeur":"Casiers"}""",
            """{"action":"theme","valeur":"Casiers"}""",
            """{"action":"theme","nom":"Casiers"}""",
            """{"action":"regler","theme":"Casiers"}""",
        ).forEach { assertThat(card(it)?.title).isEqualTo("Thème « Casiers »") }
    }

    @Test
    fun `the AI is only reminded of the functions that were asked`() {
        assertThat("zalando" in AssistantBrain.examplesFor("fais moi des filtres")).isEqualTo(false)
        assertThat("deplacer" in AssistantBrain.examplesFor("déplace le mail de maman dans Famille")).isTrue()
        assertThat("creer_filtre" in AssistantBrain.examplesFor("mets le thème Casiers")).isEqualTo(false)
    }

    private fun card(json: String) = AssistantTools.fromJson(JSONObject(json), emptyList(), null)
}
