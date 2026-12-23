package com.fsck.k9.ui.messagelist

import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import org.junit.Test

class ExactMathTest {
    @Test
    fun `calculations written by the AI are exact`() {
        assertThat(result("45,90 + 12,50")).isEqualTo("58,40")
        assertThat(result("(10 + 2) × 3")).isEqualTo("36")
        assertThat(result("1 200 € / 12")).isEqualTo("100")
        assertThat(result("200 * 20%")).isEqualTo("40")
        assertThat(result("10 / 3")).isEqualTo("3,33")
        assertThat(result("-5 + 2.5")).isEqualTo("-2,50")
    }

    @Test
    fun `anything else gives nothing`() {
        listOf("", "bonjour", "3 +", "1 / 0", "(2", "2 3 a").forEach { assertThat(result(it), it).isNull() }
    }

    private fun result(expression: String) = ExactMath.compute(expression)?.let { ExactMath.write(it) }
}
