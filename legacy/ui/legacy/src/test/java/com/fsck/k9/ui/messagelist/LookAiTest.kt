package com.fsck.k9.ui.messagelist

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import assertk.assertThat
import assertk.assertions.isEmpty
import net.thunderbird.feature.navigation.drawer.api.look.AiRole
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.ai
import org.junit.Test

class LookAiTest {
    @Test
    fun `what the AI says is readable in every look and colour set, light and dark`() {
        val weak = Look.entries.flatMap { LookStore.palettes(it) }.flatMap { palette ->
            listOf(palette.light, palette.dark).flatMap { colors ->
                AiRole.entries.mapNotNull { role ->
                    val pair = colors.ai(palette.look, role)
                    "${palette.label} $role".takeIf { contrast(pair.background, pair.content) < 4.5 }
                }
            }
        }

        assertThat(weak).isEmpty()
    }

    private fun contrast(a: Color, b: Color): Double {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05) / (dark + 0.05)
    }
}
