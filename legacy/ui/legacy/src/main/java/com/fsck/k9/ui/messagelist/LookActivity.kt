package com.fsck.k9.ui.messagelist

import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.preference.AppTheme
import net.thunderbird.core.preference.GeneralSettingsManager
import net.thunderbird.core.preference.update
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookPage
import net.thunderbird.feature.navigation.drawer.api.look.LookPalette
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.fontFamily
import org.koin.android.ext.android.inject

private val radius = 18.dp

/** « Apparence » : le thème de l'appli, sa couleur, et clair ou sombre. */
class LookActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val generalSettingsManager: GeneralSettingsManager by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Apparence"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { Choices() }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    @Composable
    private fun Choices() {
        val ink = BoltTheme.colors.onSurface
        Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LookText("Thème de l'appli", ink, size = 20, weight = FontWeight.Bold)
                Look.entries.forEach { look ->
                    LookChoice(look, look == LookStore.look) {
                        // Une nouvelle apparence se découvre par son accueil, pas par la liste restée ouverte.
                        if (look != LookStore.look) LookNav.page = LookPage.Home
                        LookStore.choose(look)
                        MailCategoryHub.notifyRulesChanged()
                        recreateCompat()
                    }
                }
                ChoiceRow("Voir Un par un et Casiers côte à côte", selected = false) {
                    startActivity(Intent(this@LookActivity, LookFirstActivity::class.java))
                }
                val palettes = LookStore.palettes(LookStore.look)
                if (palettes.isNotEmpty()) {
                    LookText(
                        "Couleurs de « ${LookStore.look.label} »",
                        ink,
                        Modifier.padding(top = 14.dp),
                        20,
                        FontWeight.Bold,
                    )
                    palettes.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { palette ->
                                PaletteChoice(palette, palette == LookStore.palette, Modifier.weight(1f)) {
                                    LookStore.choose(palette)
                                    MailCategoryHub.notifyRulesChanged()
                                    recreateCompat()
                                }
                            }
                        }
                    }
                }
                LookText("Clair ou sombre", ink, Modifier.padding(top = 14.dp), 20, FontWeight.Bold)
                val current = generalSettingsManager.getConfig().display.coreSettings.appTheme
                listOf(
                    AppTheme.FOLLOW_SYSTEM to "Comme le téléphone",
                    AppTheme.LIGHT to "Clair",
                    AppTheme.DARK to "Sombre",
                ).forEach { (theme, label) ->
                    ChoiceRow(label, theme == current) { chooseLight(theme) }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    private fun chooseLight(theme: AppTheme) {
        generalSettingsManager.update { settings ->
            settings.copy(
                display = settings.display.copy(
                    coreSettings = settings.display.coreSettings.copy(appTheme = theme),
                ),
            )
        }
        recreateCompat()
    }
}

@Composable
private fun Modifier.choice(selected: Boolean, onClick: () -> Unit): Modifier = this
    .fillMaxWidth()
    .clip(lookShape(radius))
    .background(BoltTheme.colors.surfaceContainerLow)
    .border(
        width = if (selected) 3.dp else 1.dp,
        color = if (selected) BoltTheme.colors.primary else BoltTheme.colors.outlineVariant,
        shape = lookShape(radius),
    )
    .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.choice(selected, onClick).heightIn(min = 52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookText(label, BoltTheme.colors.onSurface, Modifier.weight(1f), weight = FontWeight.SemiBold)
        if (selected) LookIcon(LookIcons.Check, BoltTheme.colors.onSurface, 22.dp)
    }
}

@Composable
private fun LookChoice(look: Look, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.choice(selected, onClick).height(IntrinsicSize.Min).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(64.dp).heightIn(min = 84.dp).clip(lookShape(8.dp))) { Preview(look) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            LookText(
                look.label,
                BoltTheme.colors.onSurface,
                size = 20,
                weight = FontWeight.Bold,
                font = look.fontFamily,
            )
            LookText(look.description, BoltTheme.colors.onSurfaceVariant, size = 14, font = look.fontFamily)
        }
        if (selected) LookIcon(LookIcons.Check, BoltTheme.colors.onSurface, 24.dp)
    }
}

/** A tiny drawing of the home screen of a look, in its current colours. */
@Composable
private fun Preview(look: Look) {
    val colors = LookStore.paletteOf(look)?.light
    when {
        look == Look.CASIERS && colors != null -> Rack(colors, Modifier.height(84.dp))
        look == Look.UN_PAR_UN && colors != null -> Pile(colors, Modifier.height(84.dp))
        colors != null -> MoreLooksPreview(look, colors, Modifier.height(84.dp))
        else -> Column(
            modifier = Modifier.fillMaxWidth().height(84.dp).background(BoltTheme.colors.surfaceContainerHighest)
                .padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            repeat(CLASSIC_LINES) {
                Box(Modifier.fillMaxWidth().height(6.dp).background(BoltTheme.colors.onSurfaceVariant))
            }
        }
    }
}

private const val CLASSIC_LINES = 6

@Composable
private fun Rack(colors: LookColors, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().background(colors.rule),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(Modifier.fillMaxWidth().weight(1f).background(colors.category(MailCategory.PEOPLE.name).background))
        LookInbox.categories.drop(1).chunked(2).forEach { pair ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                pair.forEach {
                    Box(Modifier.weight(1f).fillMaxHeight().background(colors.category(it.name).background))
                }
            }
        }
    }
}

@Composable
private fun Pile(colors: LookColors, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(colors.bg)) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(8.dp))
                .background(colors.card).padding(6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(Modifier.width(22.dp).height(7.dp).clip(RoundedCornerShape(4.dp)).background(colors.accent))
            Box(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(4.dp)).background(colors.primary))
        }
        Box(Modifier.fillMaxWidth().height(14.dp).background(colors.night))
    }
}

@Composable
private fun PaletteChoice(palette: LookPalette, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier) {
        Column(Modifier.choice(selected, onClick).padding(10.dp)) {
            Box(Modifier.clip(lookShape(8.dp))) {
                when (palette.look) {
                    Look.CASIERS -> Rack(palette.light, Modifier.height(72.dp))
                    Look.UN_PAR_UN -> Pile(palette.light, Modifier.height(72.dp))
                    else -> MoreLooksPreview(palette.look, palette.light, Modifier.height(72.dp))
                }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                LookText(
                    palette.label,
                    BoltTheme.colors.onSurface,
                    Modifier.weight(1f),
                    weight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                if (selected) LookIcon(LookIcons.Check, BoltTheme.colors.onSurface, 20.dp)
            }
        }
    }
}
