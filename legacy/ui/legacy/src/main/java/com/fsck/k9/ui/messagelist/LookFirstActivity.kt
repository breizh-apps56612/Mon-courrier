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
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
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
class LookFirstActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Choisis ton thème"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { SideBySide(::take) }
        }
    }

    private fun take(look: Look) {
        LookStore.choose(look)
        MailCategoryHub.notifyRulesChanged()
        finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        private const val PREFS = "mon_courrier"
        private const val KEY_SEEN = "look_choix_vu_v1"

        /** Opens the choice if it was never shown. Called when the main screen appears. */
        fun showOnce(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_SEEN, false)) return
            prefs.edit().putBoolean(KEY_SEEN, true).apply()
            context.startActivity(Intent(context, LookFirstActivity::class.java))
        }
    }
}

@Composable
private fun SideBySide(onTake: (Look) -> Unit) {
    val ink = BoltTheme.colors.onSurface
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            LookText(
                "Touche celui que tu préfères. Tu pourras en changer quand tu veux dans Menu > Apparence.",
                ink,
                size = 17,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Look.UN_PAR_UN, Look.CASIERS).forEach { look ->
                    LookColumn(look, Modifier.weight(1f)) { onTake(look) }
                }
            }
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
