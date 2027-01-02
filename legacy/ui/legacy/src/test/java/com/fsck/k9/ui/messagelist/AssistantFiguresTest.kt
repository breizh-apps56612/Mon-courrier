package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Test

class AssistantFiguresTest {
    private fun best(text: String, gross: Boolean = false) = AssistantFigures.best(text, gross)?.let { AssistantFigures.write(it.value) }

    @Test
    fun `the amount that counts is chosen`() {
        assertThat(best("Salaire brut : 2 950,00 €\nNet à payer : 2 298,50 €")).isEqualTo("2 298,50 €")
        assertThat(best("Salaire brut : 2 950,00 €\nNet à payer : 2 298,50 €", gross = true)).isEqualTo("2 950 €")
        assertThat(best("Net à payer avant impôt 1 921,30 Impôt 51,24 Net payé 1 870,06 Cumul imposable 15 204,00")).isEqualTo("1 870,06 €")
        assertThat(best("Livre 12,50 €, lampe 45,00 €. Total TTC : 57,50 €")).isEqualTo("57,50 €")
        assertThat(best("Jusqu'à 50 € de remise")).isNull()
    }

    private fun salary(text: String, file: String = "", isAd: Boolean = false): String {
        val inFile = AssistantFigures.best(file)
        val sum = listOfNotNull(AssistantFigures.best(text), inFile).maxByOrNull { it.score } ?: return "rien"
        return "${AssistantFigures.write(sum.value)} ${AssistantFigures.salaryFit(sum, "$text $file", sum === inFile, isAd || AssistantFigures.looksSentToAll(text))}"
    }

    @Test
    fun `a mail that speaks of salaries is not a salary`() {
        assertThat(salary("Gardez vos bulletins de paie. SA au capital de 4 812 300 500 euros")).isEqualTo("rien")
        assertThat(salary("La domiciliation de votre salaire. SA au capital de 48 250 310,40 €")).isEqualTo("rien")
        assertThat(salary("Le salaire des dirigeants. Abonnez-vous pour 34 €. Se désabonner")).isEqualTo("34 € NO")
        assertThat(salary("En France, le salaire net médian est de 2 190 €")).isEqualTo("2 190 € NO")
        assertThat(salary("J'ai touché mon salaire, 1 450 € !")).isEqualTo("1 450 € DOUBT")
        assertThat(salary("BULLETIN DE SALAIRE", "BULLETIN DE PAIE Salaire de base 151,67 15,20 2 305,38 Net payé le 30/11/2026 : 1 744,10 Cumul brut 20 000,00"))
            .isEqualTo("1 744,10 € SURE")
        assertThat(listOf("Bulletin_paie_10.pdf", "BULLETIN DE SALAIRE.pdf", "paiement.pdf", "facture.pdf").map { AssistantFigures.isSlipName(it) })
            .containsExactly(true, true, false, false)
        val slips = listOf("BULLETIN DE PAIE octobre 2026 Net payé 1 800,00", "BULLETIN DE PAIE novembre 2026 Net payé 1 800,00")
        assertThat(AssistantFigures.slipsIn(slips + slips, gross = false)?.let { AssistantFigures.write(it.value) }).isEqualTo("3 600 €")
        assertThat(salary("Votre bulletin de paie est disponible. Salaire net versé le 30 décembre : 2 145,30 €")).isEqualTo("2 145,30 € SURE")
    }

    @Test
    fun `what a mail may tell is looked for before asking back`() {
        val questions = listOf("on dort où en juillet", "le code pour récupérer mon paquet", "pourquoi le ciel est bleu ?", "trouve-moi trois idées de dessert", "bonjour")
        assertThat(questions.map { AssistantFigures.mayBeInMails(it) }).containsExactly(true, true, false, false, false)
    }

    @Test
    fun `figures from nowhere are seen`() {
        val known = AssistantFigures.numbersIn("1 842,10 € et 1 870,06, total 3 712,16 €")
        assertThat(AssistantFigures.unfounded("13 000 + 12 000 = 36", known)).containsExactly("13 000", "12 000")
        assertThat(AssistantFigures.unfounded("En 2026, 3 712,16 €, soit environ 3 712 €", known)).isEmpty()
        assertThat(AssistantFigures.unknownOperands("13+12+4", known)).containsExactly("13", "12", "4")
        assertThat(AssistantFigures.unknownOperands("1842,10 * 12", known)).isEmpty()
    }

    @Test
    fun `questions about amounts and sources are recognised`() {
        assertThat(AssistantFigures.asksTotal("Indique moi la somme de tous les salaires reçus")).isTrue()
        assertThat(AssistantFigures.asksTotal("combien font 45,90 + 12,50 ?")).isFalse()
        assertThat(AssistantFigures.asksTotal("Combien de mails de Paypal ?")).isFalse()
        assertThat(AssistantFigures.asksSources("Indique moi tes sources")).isTrue()
        assertThat(AssistantFigures.goesOn("et sans le mois de septembre ?")).isTrue()
        assertThat(AssistantFigures.startsLike("paiement", "paie")).isFalse()
        assertThat(AssistantFigures.startsLike("kinesitherapie", "kine")).isTrue()
    }
}
