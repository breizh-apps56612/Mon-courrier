package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import org.junit.Test

class AssistantDrawersTest {
    private val slip = DrawerRules.Written("doc.pdf", "BULLETIN DE PAIE NOVEMBRE 2026 TOTAL BRUT 2 305,38 NET PAYÉ EN EUROS 1 744,10 Cumul brut 18 400,00")

    private fun settle(line: String, subject: String, text: String, vararg files: DrawerRules.Written, isAd: Boolean = false) =
        DrawerRules.settle(DrawerRules.parse(line, 1).single(), "Alex", subject, text, files.toList(), missing = 0, isAd = isAd, isScam = false)

    @Test
    fun `each line of the AI goes to its mail`() {
        val said = DrawerRules.parse("Voici :\n1|autre|Julie|Julie parle des vacances.\n**3**| Impôts |Trésor| Avis de mars.\n9|rien|x|y", 3)

        assertThat(said.map { it?.drawer }).containsExactly(Drawer.OTHER, null, Drawer.TAX)
        assertThat(said[2]?.sentence).isEqualTo("Avis de mars.")
    }

    @Test
    fun `a pay slip is a salary whatever the AI says, an ad never is`() {
        val paid = settle("1|autre|Rocade|Un document.", "Document", "Voir la pièce jointe", slip)
        assertThat("${paid.drawer} ${paid.amount?.toPlainString()} ${paid.month} ${paid.proof}").isEqualTo("SALARY 1744.1 ${paid.month} doc.pdf")

        val ad = settle("1|paie|Coffre|Gardez vos bulletins.", "Vos bulletins de paie", "Gardez vos bulletins de salaire. SA au capital de 4 812 300 500 euros. Se désabonner", isAd = true)
        assertThat(ad.drawer).isEqualTo(Drawer.NOTHING)
        assertThat(ad.amount).isEqualTo(null)

        val offer = settle("1|paie|Emplois|Une offre.", "3 offres d'emploi près de chez vous", "Plombier (H/F), CDI. Salaire : 2 650 € par mois. Postulez.")
        assertThat(offer.drawer).isEqualTo(Drawer.NOTHING)
        val loan = settle("1|banque|Banque|Un prêt.", "Prêt personnel", "Empruntez jusqu'à 30 000 € dès 1 500 € de salaire.", isAd = true)
        assertThat(loan.drawer).isEqualTo(Drawer.NOTHING)

        val friend = settle("1|paie|Maud|Maud a son salaire.", "Enfin !", "J'ai touché mon premier salaire, 1 450 € !")
        assertThat(friend.sure).isFalse()
    }

    @Test
    fun `the same pay slip sent twice counts once`() {
        val one = settle("1|paie|Rocade|Bulletin.", "Bulletin", "Ci-joint", slip)

        assertThat(DrawerRules.counted(listOf(one, one, one.copy(month = "octobre 2026"), one.copy(month = "août 2026", sure = false)))).containsExactly(0, 2)
    }
}
