package app.k9mail.feature.account.common.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.drawnFor
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

/** Mon Courrier: the top of the account setup screens, in the look the person chose. */
@Composable
internal fun LookTitleHeader(
    title: String,
    colors: LookColors,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isCasiers = LookStore.look == Look.CASIERS
    val band = colors.category("PEOPLE")
    val back = if (isCasiers) band.background else colors.card
    val ink = if (isCasiers) band.content else colors.ink
    val outside = if (isCasiers) Modifier else Modifier.padding(16.dp).clip(RoundedCornerShape(22.dp))
    Column(modifier.fillMaxWidth().then(outside).background(back).padding(horizontal = 20.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(
                Modifier
                    .size(48.dp)
                    .clip(if (isCasiers) RectangleShape else RoundedCornerShape(14.dp))
                    .background(colors.accent),
                contentAlignment = Alignment.Center,
            ) { lookIcon("mail")?.let { LookIcon(it.drawnFor(LookStore.look), colors.onAccent, 28.dp) } }
            LookText(
                title,
                ink,
                size = 28,
                weight = if (isCasiers) FontWeight.ExtraBold else FontWeight.Bold,
                lineHeight = 1.1f,
            )
        }
        content()
    }
}
