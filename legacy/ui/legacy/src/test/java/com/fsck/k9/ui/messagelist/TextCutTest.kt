package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

class TextCutTest {
    private val text = "port😀 à samedi"

    @Test
    fun `an emoji is kept whole or left out`() {
        assertThat(text.cut(4)).isEqualTo("port")
        assertThat(text.cut(5)).isEqualTo("port")
        assertThat(text.cut(6)).isEqualTo("port😀")
    }

    @Test
    fun `other texts are cut like with take`() {
        assertThat("".cut(5)).isEqualTo("")
        assertThat("bonjour".cut(0)).isEqualTo("")
        assertThat("bonjour".cut(3)).isEqualTo("bon")
        assertThat("bonjour".cut(7)).isEqualTo("bonjour")
        assertThat("bonjour".cut(50)).isEqualTo("bonjour")
    }
}
