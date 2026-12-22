package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.doesNotContain
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import org.junit.Test

class StyleProfileTest {
    private val maman = "maman@example.com"
    private val paul = "paul@example.com"

    private fun mail(to: String, text: String, subject: String = "Re: Dimanche") = SentMail(setOf(to), subject, text)

    private val sent = listOf(
        mail(maman, "Hello maman !\n\nOui ça me va, je passe vers midi.\n\nBizz\nAlexis"),
        mail(maman, "Hello maman !\n\nJe te les apporte la prochaine fois.\n\nBizz\nAlexis"),
        mail(paul, "Bonjour Paul,\n\nPouvez-vous me rappeler votre adresse ?\n\nCordialement,\nAlexis"),
    )

    @Test
    fun `ownText should drop quoted mails and signatures`() {
        val expected = "Ok pour moi.\n\nBizz"
        listOf(
            "Ok pour moi.\r\n\r\nBizz\r\n\r\nLe 13 déc. 2026 à 10:02, Maman <m@example.com> a écrit :\r\n> Tu viens ?",
            "Ok pour moi.\n\nBizz\n\nLe dim. 13 déc. 2026 à 10:02, Maman <m@example.com>\na écrit :\n\nTu viens ?",
            "Ok pour moi.\n\nBizz\n\n-- \nAlexis, 06 00 00 00 00",
            "Ok pour moi.\n\nBizz\n\nDe : Maman\nEnvoyé : dimanche\nObjet : Midi\n\nTu viens ?",
            "Ok pour moi.\n\nBizz\n\n-----Message d'origine-----\nTu viens ?",
            "Ok pour moi.\n\nBizz\n\nEnvoyé depuis mon téléphone",
        ).forEach { assertThat(StyleProfile.ownText(it)).isEqualTo(expected) }
        assertThat(StyleProfile.ownText("Ok pour moi.\n\nBizz\nAlexis du Club", "Alexis du Club")).isEqualTo(expected)
    }

    @Test
    fun `ownText should keep a sentence that starts like a quote header`() {
        val text = "Le train part à midi.\nDe toute façon je suis là."

        assertThat(StyleProfile.ownText(text)).isEqualTo(text)
    }

    @Test
    fun `habits should be the most frequent ones`() {
        val profile = StyleProfile.of(sent, "Alexis Martin")

        assertThat(profile.greeting).isEqualTo("Hello")
        assertThat(profile.closing).isEqualTo("Bizz")
        assertThat(profile.signsWith).isEqualTo("Alexis")
    }

    @Test
    fun `forwards and unsubscribe mails should be ignored`() {
        val automatic = listOf(
            mail(paul, "Voici le mail que tu voulais voir", subject = "Fwd: Facture"),
            mail(paul, "Merci de me retirer de cette liste", subject = "unsubscribe"),
            mail(paul, "ok"),
        )

        assertThat(StyleProfile.of(automatic, null).isEmpty).isTrue()
    }

    @Test
    fun `prompt should put the mails sent to the same person first`() {
        val prompt = StyleProfile.of(sent.reversed(), "Alexis").prompt(maman, "Tu viens dimanche ?")

        assertThat(prompt.indexOf("prochaine fois") in 0 until prompt.indexOf("Pouvez-vous")).isTrue()
        assertThat(prompt).contains("Commence souvent par « Hello »")
        assertThat(prompt).contains("Tutoie")
    }

    @Test
    fun `prompt should not give the name of another person to greet`() {
        val prompt = StyleProfile.of(sent, "Alexis").prompt("autre@example.com", "Pouvez-vous me répondre ?")

        assertThat(prompt).doesNotContain("Paul")
        assertThat(prompt).doesNotContain("Hello maman")
        assertThat(prompt).contains("Vouvoie")
    }

    @Test
    fun `unknownNumbers should find only invented numbers`() {
        assertThat(StyleProfile.unknownNumbers("Ok le 24 à 19h", "On se voit le 24 à 19h")).isEmpty()
        assertThat(StyleProfile.unknownNumbers("Ok le 24 à 20h", "On se voit le 24 à 19h")).containsExactly("20")
    }
}
