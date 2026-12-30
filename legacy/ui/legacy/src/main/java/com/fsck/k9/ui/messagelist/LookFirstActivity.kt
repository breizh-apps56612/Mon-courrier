package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.k9mail.feature.launcher.FeatureLauncherActivity
import app.k9mail.feature.launcher.FeatureLauncherTarget
import com.fsck.k9.ui.R
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.fontFamily
import org.koin.android.ext.android.inject

private val screenHeight = 300.dp

/** The two looks side by side, to choose one: shown once, and again from « Apparence ». */
class LookFirstActivity : FirstRunActivity() {
    private val themeProvider: FeatureThemeProvider by inject()

    override val step get() = FirstRun.Step.LOOK

    private val beforeSetup get() = intent.getBooleanExtra(EXTRA_BEFORE_SETUP, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = if (beforeSetup) "Bienvenue ! Choisis ton thème" else "Choisis ton thème"
        supportActionBar?.setDisplayHomeAsUpEnabled(!beforeSetup)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { SideBySide(showClassic = !beforeSetup, onTake = ::take) }
        }
    }

    private fun take(look: Look) {
        LookStore.choose(look)
        MailCategoryHub.notifyRulesChanged()
        if (beforeSetup) FeatureLauncherActivity.launch(this, FeatureLauncherTarget.Onboarding)
        done()
    }

    companion object {
        private const val EXTRA_BEFORE_SETUP = "avant_compte"

        /** Opens the choice as the very first screen, before the account is added. False when already answered. */
        fun openBeforeSetup(context: Context): Boolean {
            if (FirstRun.isSeen(context, FirstRun.Step.LOOK)) return false
            context.startActivity(
                Intent(context, LookFirstActivity::class.java)
                    .putExtra(EXTRA_BEFORE_SETUP, true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            return true
        }
    }
}

@Composable
private fun SideBySide(showClassic: Boolean, onTake: (Look) -> Unit) {
    val ink = BoltTheme.colors.onSurface
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LookText(
                "Touche celui que tu préfères. Tu pourras en changer quand tu veux dans Menu > Apparence, où quatre autres t'attendent.",
                ink,
                size = 17,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Look.UN_PAR_UN, Look.CASIERS).forEach { look ->
                    LookColumn(look, Modifier.weight(1f)) { onTake(look) }
                }
            }
            if (showClassic) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { onTake(Look.CLASSIC) }
                        .heightIn(min = 52.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LookText("Garder l'aspect d'avant", ink, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun LookColumn(look: Look, modifier: Modifier, onTake: () -> Unit) {
    val colors = LookStore.paletteOf(look)?.light ?: return
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier.clip(shape).clickable(role = Role.Button, onClick = onTake),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(screenHeight)
                .clip(shape)
                .border(1.dp, BoltTheme.colors.outlineVariant, shape)
                // Un dessin : le lecteur d'écran lit le nom et la description, juste en dessous.
                .clearAndSetSemantics { },
        ) {
            if (look == Look.CASIERS) SmallRack(colors) else SmallPile(colors)
        }
        LookText(
            look.description,
            BoltTheme.colors.onSurfaceVariant,
            Modifier.heightIn(min = 76.dp),
            size = 14,
            font = look.fontFamily,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(BoltTheme.colors.primary)
                .heightIn(min = 52.dp),
            contentAlignment = Alignment.Center,
        ) {
            LookText(
                "Prendre ${look.label}",
                BoltTheme.colors.onPrimary,
                Modifier.padding(horizontal = 6.dp),
                size = 15,
                weight = FontWeight.Bold,
                align = TextAlign.Center,
                font = look.fontFamily,
            )
        }
    }
}

@Composable
private fun SmallPile(colors: LookColors) {
    val font = Look.UN_PAR_UN.fontFamily
    Column(Modifier.fillMaxSize().background(colors.bg)) {
        Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LookText("3 mails t'attendent", colors.ink, size = 17, weight = FontWeight.Bold, maxLines = 1, font = font)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.card)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.clip(CircleShape).background(colors.accent).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    LookText("Quelqu'un t'écrit", colors.onAccent, size = 10, weight = FontWeight.Bold, maxLines = 1, font = font)
                }
                LookText("Maman, 08:30", colors.ink, size = 12, weight = FontWeight.SemiBold, maxLines = 1, font = font)
                LookText("Repas de Noël", colors.ink, size = 17, weight = FontWeight.Bold, maxLines = 2, font = font)
                LookText("On se retrouve le 24 à 19 h ?", colors.soft, size = 12, maxLines = 3, font = font)
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(colors.primary).padding(8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LookText("Répondre", colors.onPrimary, size = 12, weight = FontWeight.Bold, maxLines = 1, font = font)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(30.dp).background(colors.night), contentAlignment = Alignment.Center) {
            Box(Modifier.height(18.dp).clip(RoundedCornerShape(6.dp)).background(colors.accent).padding(horizontal = 12.dp))
        }
    }
}

@Composable
private fun SmallRack(colors: LookColors) {
    val font = Look.CASIERS.fontFamily
    val people = LookInbox.categories.first()
    Column(Modifier.fillMaxSize().background(colors.rule), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth().background(colors.bg).padding(12.dp)) {
            LookText("13 non lus", colors.ink, size = 19, weight = FontWeight.ExtraBold, maxLines = 1, font = font)
        }
        SmallCell(people.label, "3", colors, people, Modifier.fillMaxWidth().weight(1f))
        LookInbox.categories.drop(1).zip(listOf("4", "3", "1", "2")).chunked(2).forEach { pair ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                pair.forEach { (category, count) ->
                    SmallCell(category.label, count, colors, category, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun SmallCell(label: String, count: String, colors: LookColors, category: MailCategory, modifier: Modifier) {
    val pair = colors.category(category.name)
    val font = Look.CASIERS.fontFamily
    Column(
        modifier = modifier.background(pair.background).padding(8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        LookText(label, pair.content, size = 11, weight = FontWeight.Bold, lineHeight = 1.1f, maxLines = 2, font = font)
        LookText(
            count,
            pair.content,
            Modifier.fillMaxWidth(),
            24,
            FontWeight.ExtraBold,
            1f,
            align = TextAlign.End,
            font = font,
        )
    }
}
