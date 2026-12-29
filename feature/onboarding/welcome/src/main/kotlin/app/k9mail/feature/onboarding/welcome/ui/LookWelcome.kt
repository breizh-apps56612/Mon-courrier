package app.k9mail.feature.onboarding.welcome.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.k9mail.feature.onboarding.welcome.R
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.drawnFor
import net.thunderbird.feature.navigation.drawer.api.look.lookIcon

private const val TITLE = "Ton courrier, rangé pour toi"
private const val TEXT = "Ajoute ton adresse mail : tes messages se rangent tout seuls par catégorie."
private val rackRule = 4.dp

/** Mon Courrier: the welcome screen drawn in the look chosen just before (Casiers or Un par un). */
@Composable
internal fun LookWelcome(colors: LookColors, onStartClick: () -> Unit, onImportClick: () -> Unit) {
    val isCasiers = LookStore.look == Look.CASIERS
    val shape = if (isCasiers) RectangleShape else RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxSize().background(colors.bg).systemBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (isCasiers) Rack(colors) else Pile(colors)
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LookText(
                    TITLE,
                    colors.ink,
                    size = 34,
                    weight = if (isCasiers) FontWeight.ExtraBold else FontWeight.Bold,
                    lineHeight = 1.1f,
                )
                LookText(TEXT, colors.soft, size = 17)
            }
        }
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
            WideButton(
                stringResource(R.string.onboarding_welcome_start_button),
                colors.primary,
                colors.onPrimary,
                shape,
                Modifier.testTag(OnboardingWelcomeTestTags.TEST_TAG_BTN_WELCOME_GET_STARTED),
                onStartClick,
            )
            WideButton("J'ai une sauvegarde à importer", Color.Transparent, colors.ink, shape, onClick = onImportClick)
        }
    }
}

@Composable
private fun WideButton(
    text: String,
    background: Color,
    content: Color,
    shape: Shape,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp),
        contentAlignment = Alignment.Center,
    ) {
        LookText(text, content, Modifier.padding(horizontal = 12.dp), size = 17, weight = FontWeight.Bold)
    }
}

/** The rack of Casiers: one cell per category, edge to edge. */
@Composable
private fun Rack(colors: LookColors) {
    Column(
        Modifier.fillMaxWidth().background(colors.rule).padding(bottom = rackRule),
        verticalArrangement = Arrangement.spacedBy(rackRule),
    ) {
        Cell("PEOPLE", "Personnes", "person", colors, Modifier.fillMaxWidth().height(120.dp))
        Row(Modifier.height(96.dp), horizontalArrangement = Arrangement.spacedBy(rackRule)) {
            Cell("BANK", "Banque", "bank", colors, Modifier.weight(1f).fillMaxHeight())
            Cell("PARCELS", "Colis", "box", colors, Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.height(96.dp), horizontalArrangement = Arrangement.spacedBy(rackRule)) {
            Cell("SOCIAL", "Réseaux", "forum", colors, Modifier.weight(1f).fillMaxHeight())
            Cell("PROMO", "Promos", "tag", colors, Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun Cell(category: String, label: String, icon: String, colors: LookColors, modifier: Modifier) {
    val pair = colors.category(category)
    Column(modifier.background(pair.background).padding(14.dp)) {
        LookText(label, pair.content, size = 18, weight = FontWeight.Bold, maxLines = 1)
        Spacer(Modifier.weight(1f))
        lookIcon(icon)?.let { LookIcon(it.drawnFor(Look.CASIERS), pair.content, 32.dp) }
    }
}

/** The pile of Un par un: one card in front, the next ones behind it. */
@Composable
private fun Pile(colors: LookColors) {
    Box(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 40.dp).height(250.dp)) {
        val round = RoundedCornerShape(26.dp)
        Box(Modifier.fillMaxSize().padding(horizontal = 36.dp).clip(round).background(colors.back2))
        Box(Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, top = 14.dp).clip(round).background(colors.back1))
        Column(Modifier.fillMaxSize().padding(top = 28.dp).clip(round).background(colors.card).padding(22.dp)) {
            Box(
                Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(colors.accent),
                contentAlignment = Alignment.Center,
            ) { lookIcon("mail")?.let { LookIcon(it, colors.onAccent, 34.dp) } }
            Spacer(Modifier.weight(1f))
            LookText("Mon Courrier", colors.ink, size = 26, weight = FontWeight.Bold, maxLines = 1)
            LookText("Un mail à la fois, et c'est réglé.", colors.soft, size = 16)
        }
    }
}
