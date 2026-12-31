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
    fun `a mail is named by the words of its subject`() {
        val question = "rappelle-moi le mail Repas de Noel demain matin"
        assertThat(AssistantTools.sharedWords(question, "Repas de Noël") > 0).isTrue()
        assertThat(AssistantTools.sharedWords("mets le mail Bon plan la friteuse dans les indesirables", "Bon plan : la friteuse à -40 %") > 0).isTrue()
        assertThat(AssistantTools.sharedWords(question, "Livraison demain matin")).isEqualTo(0)
        assertThat(AssistantTools.sharedWords("signale le mail de la Fnac", "Les soldes de la Fnac")).isEqualTo(0)
    }

    @Test
    fun `the examples given again name the mail`() {
        val text = AssistantBrain.examplesFor("rappelle-moi le mail Repas de Noel", "Maman", "Repas de \"Noël\"")
        assertThat(text.contains("\"de\":\"Maman\",\"objet\":\"Repas de \\\"Noël\\\"\"")).isTrue()
    }

    @Test
    fun `undo is about the last action only`() {
        listOf("annule", "Annule le déplacement", "annule, ce n'etait pas un indesirable", "non, remets-le").forEach {
            assertThat(AssistantTools.asksUndo(it)).isTrue()
        }
        listOf("annule mon rendez-vous chez le dentiste", "comment annuler ?", "le déplacement").forEach {
            assertThat(AssistantTools.asksUndo(it)).isEqualTo(false)
        }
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

    @Test
    fun `a sender is found by name, by address or by both`() {
        val senders = listOf("Infolettre Exemple" to "infos@lettre.example", "Camille" to "camille@exemple.test", "Infolettre" to "autre@x.example")
        fun found(asked: String) = AssistantTools.fromSender(asked, senders, { it.first }, { it.second }).map { it.second }
        listOf(
            "Infolettre Exemple",
            "infos@lettre.example",
            "Infolettre Exemple <infos@lettre.example>",
            "Infolettre <INFOS@lettre.example>",
            "Infolettre Exemple <faux@lettre.example>",
        ).forEach { assertThat(found(it)).isEqualTo(listOf("infos@lettre.example")) }
        assertThat(found("Sophie <sophie@exemple.test>")).isEqualTo(emptyList())
        assertThat(found("inconnu@exemple.test")).isEqualTo(emptyList())
        // Un nom illisible ne doit jamais viser toute la boîte.
        assertThat(found("...")).isEqualTo(emptyList())
    }

    private fun card(json: String) = AssistantTools.fromJson(JSONObject(json), emptyList(), null)
}
