package com.fsck.k9.ui.messagelist

import androidx.core.net.toUri
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import com.fsck.k9.mail.Address
import net.thunderbird.components.core.logging.testing.TestLogger
import net.thunderbird.core.android.testing.RobolectricTest
import net.thunderbird.feature.mail.folder.FolderIdFactory
import net.thunderbird.feature.mail.message.MessageIdFactory
import org.junit.Test
import org.mockito.kotlin.mock

private const val DAY = 86_400_000L
private const val NOW = 1_000 * DAY

class UnsubscribeProposalsTest : RobolectricTest() {
    @Test
    fun `one click is preferred when the list allows it`() {
        val headers = "Subject: Hello\r\n" +
            "List-Unsubscribe: <mailto:stop@list.example>,\r\n <https://list.example/u?id=1>\r\n" +
            "List-Unsubscribe-Post: List-Unsubscribe=One-Click\r\n"

        assertThat(wayFrom(headers)).isEqualTo(UnsubscribeWay.OneClick("https://list.example/u?id=1".toUri()))
    }

    @Test
    fun `without one click a mail is preferred to a page`() {
        val headers = "List-Unsubscribe: <https://list.example/u>, <mailto:stop@list.example?subject=leave%20me>\r\n"

        assertThat(wayFrom(headers)).isEqualTo(UnsubscribeWay.Mail("stop@list.example", "leave me", "unsubscribe"))
    }

    @Test
    fun `line breaks and other recipients of the link are dropped`() {
        val headers = "List-Unsubscribe: " +
            "<mailto:stop@list.example?subject=a%0D%0ABcc:x@evil.example&cc=y@evil.example&to=z@evil.example>\r\n"

        assertThat(wayFrom(headers))
            .isEqualTo(UnsubscribeWay.Mail("stop@list.example", "a Bcc:x@evil.example", "unsubscribe"))
    }

    @Test
    fun `an unsafe link or no link gives nothing`() {
        assertThat(wayFrom("List-Unsubscribe: <http://list.example/u>\r\n")).isNull()
        assertThat(wayFrom("Subject: List-Unsubscribe: <https://list.example/u>\r\n")).isNull()
    }

    @Test
    fun `asking to leave the sender of the mail is understood without the AI`() {
        val sender = "Showroomprive.com"
        val asked = listOf("se désabonner", "Désabonne-moi", "je veux me désinscrire de Showroomprive.com stp")
        assertThat(asked.filterNot { UnsubscribeProposals.isPlainRequest(it, sender) }).isEmpty()
    }

    @Test
    fun `a question a refusal or another sender is left to the AI`() {
        val others = listOf(
            "ne me désabonne pas",
            "pourquoi me désabonner ?",
            "désabonne-moi de Netflix",
            "supprime ce mail",
            "suis-je désabonné ?",
        )
        assertThat(others.filter { UnsubscribeProposals.isPlainRequest(it, "Showroomprive.com") }).isEmpty()
    }

    @Test
    fun `only senders left unread for days are proposed`() {
        val mails = mails("news@list.example", unread = 4) +
            mails("read@list.example", unread = 3, read = 3) +
            mails("few@list.example", unread = 2) +
            mails("new@list.example", unread = 5, newest = NOW, step = 1_000)

        assertThat(proposed(mails)).containsExactly("news@list.example")
    }

    @Test
    fun `bills and parcels are never proposed`() {
        val mails = mails("bill@bank.example", unread = 5)

        assertThat(proposed(mails, category = MailCategory.BANK)).isEmpty()
        assertThat(proposed(mails, category = MailCategory.PARCELS)).isEmpty()
    }

    @Test
    fun `a kept list is not proposed again and a left one only when it goes on writing`() {
        val mails = mails("news@list.example", unread = 4)
        fun decision(isKept: Boolean, daysAgo: Int) =
            UnsubscribeProposals.Decision("news@list.example", "News", isKept, NOW - daysAgo * DAY)

        assertThat(proposed(mails, decision(isKept = true, daysAgo = 90))).isEmpty()
        assertThat(proposed(mails, decision(isKept = false, daysAgo = 5))).isEmpty()
        assertThat(proposed(mails, decision(isKept = false, daysAgo = 90))).containsExactly("news@list.example")
    }

    private fun wayFrom(headers: String) = UnsubscribeWay.from(headers, TestLogger())

    private fun proposed(
        mails: List<MessageListItem>,
        decision: UnsubscribeProposals.Decision? = null,
        category: MailCategory = MailCategory.PROMO,
    ) = UnsubscribeProposals.neverRead(mails, listOfNotNull(decision).associateBy { it.address }, NOW) { category }
        .map { it.first }

    private fun mails(
        address: String,
        unread: Int,
        read: Int = 0,
        newest: Long = NOW - 3 * DAY,
        step: Long = 5 * DAY,
    ) = List(unread + read) { index ->
        MessageListItem(
            account = mock(),
            subject = "irrelevant",
            threadCount = 0,
            messageDate = newest - index * step,
            internalDate = 0,
            displayName = "irrelevant",
            displayAddress = Address(address),
            displayMessageDateTime = "",
            previewText = "",
            isMessageEncrypted = false,
            isRead = index >= unread,
            isStarred = false,
            isAnswered = false,
            isForwarded = false,
            hasAttachments = false,
            uniqueId = index.toLong(),
            folderId = FolderIdFactory.create(),
            messageUid = "$address-$index",
            messageId = MessageIdFactory.create(),
            threadRoot = 0,
            contactColor = 0,
        )
    }
}
