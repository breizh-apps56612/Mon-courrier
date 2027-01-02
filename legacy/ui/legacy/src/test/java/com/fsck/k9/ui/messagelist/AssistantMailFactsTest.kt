package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import com.fsck.k9.FakeLegacyAccount
import com.fsck.k9.mail.Address
import net.thunderbird.core.android.testing.RobolectricTest
import net.thunderbird.feature.mail.folder.LegacyFolderIdFactory
import net.thunderbird.feature.mail.message.MessageIdFactory
import org.json.JSONObject
import org.junit.Test

private const val DAY = 86_400_000L

class AssistantMailFactsTest : RobolectricTest() {
    private val now = System.currentTimeMillis()
    private val mailbox = List(3) { mail("Camille Durand", "camille.durand@orange.fr", it, isRead = it > 0) } +
        mail("Orange", "facture@info.orange.fr", 40) +
        mail("Jean-Pierre Noël", "jpnoel@example.org", 2) +
        mail("La Banque Postale", "avis@labanquepostale.example", 3) +
        mail("Alex Petit", "a.petit@example.org", 5) +
        mail("Alex Roux", "a.roux@example.org", 6)

    @Test
    fun `the action follows what the person asked`() {
        val answer = JSONObject("""{"action":"repondre","de":"Mairie","idee":"Je te rappelle"}""")
        val (_, kept) = AssistantSaid.correct("", listOf(answer), "rappelle-moi le mail de la mairie demain", java.util.GregorianCalendar(2027, 0, 1, 8, 0).timeInMillis, false)
        assertThat(kept.single().getString("action")).isEqualTo("rappeler")
        assertThat(kept.single().getString("quand")).isEqualTo("2027-01-01 08:00")
        val poem = JSONObject("""{"action":"ecrire","objet":"Mamie","texte":"Bonne fête mamie, à très vite."}""")
        assertThat(AssistantSaid.correct("Voici :", listOf(poem), "écris un mot doux pour la fête de mamie", null, false))
            .isEqualTo("Voici :\n\nBonne fête mamie, à très vite." to emptyList<JSONObject>())
        val letter = JSONObject("""{"action":"ecrire","a":"Luc","texte":"C'est d'accord."}""")
        val reply = AssistantSaid.correct("", listOf(letter), "réponds-lui que c'est d'accord", null, false).second.single()
        assertThat(listOf("action", "de", "idee").map { reply.getString(it) }).containsExactly("repondre", "Luc", "C'est d'accord.")
        assertThat(AssistantSaid.correct("", listOf(poem), "écris un mail à mamie", null, false).second).isEqualTo(listOf(poem))
    }

    @Test
    fun `the request of the AI is looked for in every mail`() {
        assertThat(find("""{"action":"consulter","de":"camille"}""").count).isEqualTo(3)
        assertThat(find("""{"de":"Camille Durand","categorie":"Personnes"}""").count).isEqualTo(3)
        assertThat(find("""{"de":"camille","non_lus":true}""", "combien de non lus de Camille ?").count).isEqualTo(1)
        assertThat(find("""{"de":"camille","non_lus":true}""", "combien de mails de Camille ?").count).isEqualTo(3)
        assertThat(find("""{"de":"Jean-Pierre Noel"}""").count).isEqualTo(1)
        assertThat(find("""{"de":"camille","periode":"aujourd'hui"}""").count).isEqualTo(1)
        assertThat(find("""{"texte":"vacances"}""").count).isEqualTo(1)
    }

    @Test
    fun `a last name added by the AI does not hide the sender`() {
        assertThat(find("""{"de":"Camille Martin"}""", "des nouvelles de Camille ?").count).isEqualTo(3)
    }

    @Test
    fun `a mail provider is not everybody who has an address there`() {
        assertThat(find("""{"de":"Orange"}""").count).isEqualTo(1)
    }

    @Test
    fun `several people with the same name are told to the AI`() {
        assertThat(find("""{"de":"Alex"}""").facts).contains("Personnes différentes : Alex Petit (1), Alex Roux (1)")
    }

    @Test
    fun `an unknown sender gives zero and the mails that name it`() {
        val found = find("""{"de":"Solène"}""")

        assertThat(found.count).isEqualTo(0)
        assertThat(found.facts).contains("le nom est dans le texte de 1 mail")
    }

    @Test
    fun `a question about a sender is recognised when the AI did not look`() {
        assertThat(fromQuestion("Combien j'ai de mail de Camille ?")).isEqualTo("Camille")
        assertThat(fromQuestion("combien de mails de camille")).isEqualTo("camille")
        assertThat(fromQuestion("Que me veut Camille Durand ?")).isEqualTo("Camille Durand")
        assertThat(fromQuestion("Combien j'ai de mail de Solène ?")).isEqualTo("Solène")
        assertThat(fromQuestion("Combien de mails de la banque postale ?")).isEqualTo("banque")
    }

    @Test
    fun `other questions are left to the AI`() {
        listOf(
            "Combien de mails par jour ?",
            "Combien de mails j'ai envoyé à Camille ?",
            "combien de mails non lus ?",
            "Écris un poème sur un chat",
            "asdfgh",
            "?",
        ).forEach { assertThat(fromQuestion(it), it).isNull() }
    }

    @Test
    fun `a name nobody writes under brings the mails that hold it`() {
        val found = find("""{"de":"Solène"}""", "Combien de mails de Solène ?")
        assertThat(found.count).isEqualTo(0)
        assertThat(found.card.mails.size).isEqualTo(1)
        assertThat(found.facts).contains("le nom est dans le texte de 1 mail")
        assertThat(found.facts).contains("Alex Roux")
    }

    @Test
    fun `useless words and a copied address do not hide the mails`() {
        val found = find("""{"de":"Camille","texte":"quoi"}""", "Elle voulait quoi, Camille ?", holding = emptySet())
        assertThat(found.count).isEqualTo(3)
        assertThat(found.facts).contains("Voici donc tous ses mails")
        assertThat(find("""{"de":"Alex Petit <a.petit@example.org>"}""").count).isEqualTo(1)
    }

    @Test
    fun `numbers written in letters are read`() {
        assertThat(listOf(0, 17, 21, 26, 71, 80, 92).map { FrenchNumbers.write(it) })
            .isEqualTo(listOf("zero", "dix-sept", "vingt-et-un", "vingt-six", "soixante-et-onze", "quatre-vingts", "quatre-vingt-douze"))
        assertThat(FrenchNumbers.plain("Zéro, vingt et un")).isEqualTo("zero, vingt-et-un")
    }

    @Test
    fun `a request without anything precise is refused`() {
        assertThat(AssistantMailFacts.fromAi(JSONObject("""{"action":"consulter","de":"tous"}"""), "alors ?")).isNull()
    }

    @Test
    fun `what the person said of a relative is used`() {
        val box = AssistantMailFacts.Mailbox({ mailbox }, { MailCategory.PEOPLE }, { emptySet() }, meaningOf = { if (it == "maman") "Camille Durand" else null })
        val request = AssistantMailFacts.Request(from = "maman")
        assertThat(AssistantMailFacts.find(request, "combien de mails de maman ?", box).count).isEqualTo(3)
    }

    @Test
    fun `people of the same name are given to choose from`() {
        assertThat(find("""{"de":"Alex"}""").people).isEqualTo(listOf("Alex Petit", "Alex Roux"))
        assertThat(find("""{"de":"Camille"}""").people).isEqualTo(emptyList<String>())
    }

    @Test
    fun `a long mail is read in parts`() {
        val long = List(30) { "Article $it. " + "texte du contrat ".repeat(20) }.joinToString("\n\n")
        val box = AssistantMailFacts.Mailbox({ mailbox }, { MailCategory.PEOPLE }, { emptySet() }, texts = { keys -> keys.associateWith { long } })
        box.memory.shown = listOf(mailbox.first())
        val parts = AssistantMailFacts.parts(1, box)
        assertThat(parts.size).isEqualTo(3)
        assertThat(parts.first()).contains("Article 0.")
        assertThat(parts.last()).contains("Article 29.")
    }

    private fun fromQuestion(question: String) = AssistantMailFacts.fromQuestion(question, mailbox)?.from

    private fun find(json: String, question: String = "", holding: Set<String> = setOf(mailbox.last().messageReference.toIdentityString())) = AssistantMailFacts.find(
        checkNotNull(AssistantMailFacts.fromAi(JSONObject(json), question)),
        question,
        AssistantMailFacts.Mailbox({ mailbox }, { MailCategory.PEOPLE }, { holding }),
    )

    private fun mail(name: String, address: String, daysAgo: Int, isRead: Boolean = true) = MessageListItem(
        account = FakeLegacyAccount.create(),
        subject = "irrelevant",
        threadCount = 0,
        messageDate = now - daysAgo * DAY,
        internalDate = 0,
        displayName = name,
        displayAddress = Address(address),
        displayMessageDateTime = "",
        previewText = "",
        isMessageEncrypted = false,
        isRead = isRead,
        isStarred = false,
        isAnswered = false,
        isForwarded = false,
        hasAttachments = false,
        uniqueId = daysAgo.toLong(),
        folderId = LegacyFolderIdFactory.of(FakeLegacyAccount.create().id.value, 1),
        messageUid = "$address-$daysAgo",
        messageId = MessageIdFactory.create(),
        threadRoot = 0,
        contactColor = 0,
    )
}
