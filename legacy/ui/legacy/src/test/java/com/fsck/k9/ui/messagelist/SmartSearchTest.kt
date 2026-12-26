package com.fsck.k9.ui.messagelist

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartSearchTest {
    @Test
    fun `everyday word typed alone is searched`() {
        assertEquals(listOf("retrouve"), SmartSearch.parseTyped("Retrouve ").words)
        assertEquals(listOf("dernier"), SmartSearch.parseTyped("dernier").words)
    }

    @Test
    fun `everyday words stay left out of a sentence`() {
        assertEquals(listOf("chronopost"), SmartSearch.parseTyped("retrouve les mails chronopost").words)
        assertEquals(SmartSearch.Query(), SmartSearch.parseTyped("montre tous mes mails"))
    }

    @Test
    fun `filter typed alone stays a filter`() {
        assertEquals(SmartSearch.Query(attachments = true), SmartSearch.parseTyped("pdf"))
    }
}
