package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyLarge
import net.thunderbird.components.ui.bolt.atom.text.TextHeadlineSmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

/** The guided tour: shown once after the first start (and after this update), and again from « Mes outils ». */
class TourActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Découvrir Mon Courrier"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        markSeen(this)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { TourScreen(onDone = ::finish) }
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    companion object {
        private const val PREFS = "mon_courrier"
        private const val KEY_SEEN = "tour_vu_v1"

        private fun markSeen(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SEEN, true).apply()
        }

        /** Opens the tour if it was never shown. Called when the main screen appears. */
        fun showOnce(context: Context) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_SEEN, false)) return
            markSeen(context)
            context.startActivity(Intent(context, TourActivity::class.java))
        }
    }
}

private data class TourPage(val emoji: String, val title: String, val text: String)

private val pages = listOf(
    TourPage(
        "👋",
        "Bienvenue dans Mon Courrier",
        "Ta boîte mail, triée et rangée pour toi. Ce petit tour te montre tout ce que l'appli sait faire. " +
            "Tu pourras le revoir quand tu veux depuis « Mes outils », dans le menu à gauche.",
    ),
    TourPage(
        "🏷",
        "Le tri automatique",
        "En haut de la liste, les pastilles rangent tes mails : Colis, Banque et factures, Réseaux sociaux, Promos, " +
            "Personnes, avec des sous-filtres. Rien n'est déplacé sur le serveur. Avec « Règles », tu décides " +
            "toi-même où va un expéditeur, et depuis un mail : menu ⋮ > « Ranger cet expéditeur ».",
    ),
    TourPage(
        "✨",
        "L'IA, sur ton téléphone",
        "Une IA (Gemma) trie tes mails et répond à tes questions dans l'Assistant. Elle tourne entièrement sur " +
            "ton téléphone, sans Internet et gratuitement. Dans un mail : « Résumer avec l'IA » et « Répondre avec " +
            "l'IA » (tu relis toujours avant d'envoyer).",
    ),
    TourPage(
        "🔎",
        "Chercher avec tes mots",
        "Écris comme tu parles : « la facture Free de novembre », « colis de la semaine dernière », « pdf de 2026 ». " +
            "La recherche comprend la période, l'expéditeur, les non lus et les pièces jointes.",
    ),
    TourPage(
        "📎",
        "Toutes tes pièces jointes",
        "Factures, billets, PDF et photos rangés au même endroit. Touche un fichier pour l'ouvrir, ou « Mail » " +
            "pour retrouver le mail qui l'a apporté.",
    ),
    TourPage(
        "⏰",
        "Plus tard",
        "Dans un mail : menu ⋮ > « Me le rappeler plus tard ». Il quitte la liste et revient à l'heure choisie, " +
            "non lu, avec une notification. En écrivant un mail : menu ⋮ > « Envoyer plus tard ».",
    ),
    TourPage(
        "🔔",
        "Des notifications qui comptent",
        "Tu es prévenu pour tes proches, ta banque et tes colis. Les promos et les réseaux sociaux sont " +
            "regroupés en un seul résumé par jour (18 h par défaut). Tout se règle dans « Mes outils ».",
    ),
    TourPage(
        "🧹",
        "Le ménage, sans risque",
        "« Faire le ménage dans ma boîte » propose quoi archiver ou supprimer. Tout ce qui est supprimé attend " +
            "dans « À supprimer » sans être effacé : tu le restaures quand tu veux, et c'est toi qui vides. Le journal de l'assistant permet d'annuler.",
    ),
    TourPage(
        "💾",
        "Ne rien perdre",
        "« Mes outils » > « Sauvegarder mes réglages » garde tes règles, tes choix et l'historique dans un fichier. " +
            "Sur un nouveau téléphone, « Restaurer » les remet en place. C'est parti !",
    ),
)

@Composable
private fun TourScreen(onDone: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val page = pages[index]
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Spacer(Modifier.height(24.dp))
                ToolEmoji(page.emoji, big = true)
                TextHeadlineSmall(text = page.title, color = BoltTheme.colors.onSurface)
                TextBodyLarge(text = page.text, color = BoltTheme.colors.onSurfaceVariant)
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                pages.indices.forEach { i ->
                    Box(
                        Modifier
                            .padding(horizontal = 4.dp)
                            .size(if (i == index) 10.dp else 7.dp)
                            .clip(if (LookStore.look == Look.CASIERS) RectangleShape else CircleShape)
                            .background(if (i == index) BoltTheme.colors.primary else BoltTheme.colors.outlineVariant),
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (index < pages.lastIndex) ToolPill("Passer", onClick = onDone) else Spacer(Modifier.size(1.dp))
                Spacer(Modifier.weight(1f))
                if (index > 0) ToolPill("Retour") { index-- }
                Spacer(Modifier.size(8.dp))
                if (index < pages.lastIndex) {
                    ToolPill("Suivant", filled = true) { index++ }
                } else {
                    ToolPill("Terminer", filled = true, onClick = onDone)
                }
            }
        }
    }
}
