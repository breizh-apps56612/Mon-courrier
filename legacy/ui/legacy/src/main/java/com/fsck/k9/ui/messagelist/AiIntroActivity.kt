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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import kotlinx.coroutines.delay
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodyLarge
import net.thunderbird.components.ui.bolt.atom.text.TextHeadlineSmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import org.koin.android.ext.android.inject

private const val LAST_PAGE = 2
private const val REFRESH_MS = 1_000L

/** What the AI does, how it works, and its installation: at the first start, then from the menu (« L'IA »). */
class AiIntroActivity : FirstRunActivity() {
    private val themeProvider: FeatureThemeProvider by inject()

    override val step get() = FirstRun.Step.AI

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "L'IA de Mon Courrier"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        MailAi.init(this)
        val firstPage = if (intent.getBooleanExtra(EXTRA_INSTALL, false)) LAST_PAGE else 0
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme { AiIntroScreen(firstPage, onDone = ::done) }
        }
    }

    companion object {
        private const val EXTRA_INSTALL = "installation"

        /** Opens the installation page, for a function that needs the AI. */
        fun openInstall(context: Context) {
            context.startActivity(Intent(context, AiIntroActivity::class.java).putExtra(EXTRA_INSTALL, true))
        }
    }
}

/** Where the installation of the AI stands. */
private data class Install(
    val ready: Boolean,
    val active: Boolean,
    val percent: Int?,
    val waitingWifi: Boolean,
    val paused: Int?,
    val error: String,
) {
    companion object {
        fun read() = Install(
            ready = MailAi.isModelReady,
            active = MailAi.isActive,
            percent = MailAi.downloadProgress(),
            waitingWifi = MailAi.isWaitingWifi,
            paused = MailAi.pausedProgress(),
            error = MailAi.lastError,
        )
    }
}

@Composable
private fun AiIntroScreen(firstPage: Int, onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(firstPage) }
    var install by remember { mutableStateOf(Install.read()) }
    LaunchedEffect(Unit) {
        while (true) {
            install = Install.read()
            delay(REFRESH_MS)
        }
    }
    Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            key(page) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (page) {
                        0 -> WhatItDoes()
                        1 -> HowItWorks()
                        else -> Installation(install)
                    }
                }
            }
            Buttons(
                page = page,
                install = install,
                onPage = { page = it },
                onInstall = {
                    MailAi.enabled = true
                    MailAi.startDownload()
                    install = Install.read()
                },
                onDone = onDone,
            )
        }
    }
}

@Composable
private fun PageTitle(emoji: String, title: String, text: String) {
    ToolEmoji(emoji, big = true)
    TextHeadlineSmall(text = title, color = BoltTheme.colors.onSurface)
    TextBodyLarge(text = text, color = BoltTheme.colors.onSurfaceVariant)
}

@Composable
private fun WhatItDoes() {
    PageTitle(
        "✨",
        "Une IA range ton courrier",
        "Mon Courrier a sa propre IA, Gemma. Elle est gratuite et vit dans ton téléphone.",
    )
    ToolCard("🏷 Elle trie", "Chaque mail va dans la bonne catégorie, avec un sous-filtre et le nom de l'expéditeur.")
    ToolCard("📄 Elle résume", "Dans un mail, touche « Résumer » : l'essentiel en quelques lignes.")
    ToolCard("✍️ Elle prépare tes réponses", "Elle écrit un brouillon dans ton style, d'après tes mails envoyés. Tu le relis, et c'est toi qui l'envoies.")
    ToolCard("🔎 Elle répond à tes questions", "Dans l'Assistant, demande-lui par exemple de résumer tes mails non lus.")
}

@Composable
private fun HowItWorks() {
    PageTitle(
        "🔒",
        "Tes mails restent chez toi",
        "L'IA lit et réfléchit sur ton téléphone, même sans Internet. Tes mails ne lui sont pas envoyés ailleurs.",
    )
    ToolCard("👀 Ce qu'elle lit pour trier", "L'expéditeur, l'objet et le début du texte. Tes règles passent toujours avant elle.")
    ToolCard("🌙 Quand elle travaille", "Surtout pendant la charge, écran éteint, et aussi quand l'appli est ouverte sans que tu y touches. " +
        "Tout est noté dans Menu > Registre.")
    ToolCard("🧹 Rien n'est supprimé sans ton accord", "L'Assistant propose, tu confirmes. Un mail supprimé attend dans « À supprimer ».")
    ToolCard(
        "🌐 Une seule exception",
        "Le bouton « Qui est-ce ? » cherche sur Internet, si tu le touches. Seul le nom du site de l'expéditeur " +
            "est envoyé, jamais le mail.",
    )
}

@Composable
private fun Installation(install: Install) {
    when {
        install.active -> PageTitle(
            "✅",
            "L'IA est installée",
            "Elle trie tes mails petit à petit. La première fois, compte un peu de temps si ta boîte est pleine.",
        )
        install.ready -> PageTitle("⬇", "L'IA est prête", "Elle est déjà sur ton téléphone. Il reste à l'activer.")
        install.percent != null -> PageTitle(
            "⬇",
            if (install.waitingWifi) "En attente du Wi-Fi" else "Installation en cours : ${install.percent} %",
            if (install.waitingWifi) {
                "Le téléchargement commence dès que ton téléphone est en Wi-Fi."
            } else {
                "Tu peux continuer et utiliser l'appli pendant ce temps. L'IA s'active toute seule à la fin."
            },
        )
        install.paused != null -> PageTitle(
            "⏸",
            "Installation en pause à ${install.paused} %",
            "Elle reprend là où elle s'est arrêtée, sans tout recommencer.",
        )
        else -> PageTitle(
            "⬇",
            "Installer l'IA",
            "Il faut la télécharger une fois. Ensuite, elle fonctionne sans Internet.",
        )
    }
    install.percent?.let { ProgressLine(it) }
    if (install.active) {
        val context = LocalContext.current
        ToolCard("🧠 Puissance de l'IA", AiPower.summary()) { AiPower.show(context) { } }
    }
    if (!install.ready && install.error.isNotBlank()) ToolCard("Le téléchargement s'est arrêté", install.error)
    if (!install.ready) {
        ToolCard("📦 Environ 2,5 Go", "C'est la place qu'il faut sur ton téléphone. Tu peux la libérer plus tard.")
        ToolCard("📶 En Wi-Fi seulement", "Ton forfait mobile n'est pas utilisé. Si le Wi-Fi coupe, ça reprend tout seul.")
        ToolCard("🕘 Pas maintenant ?", "L'appli trie déjà sans l'IA, par mots-clés. Tu retrouves cette page dans Menu > L'IA.")
    }
}

@Composable
private fun ProgressLine(percent: Int) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(lookShape(6.dp))
            .background(BoltTheme.colors.surfaceContainerHighest),
    ) {
        Box(Modifier.fillMaxWidth(percent / 100f).fillMaxHeight().background(BoltTheme.colors.primary))
    }
}

@Composable
private fun Buttons(page: Int, install: Install, onPage: (Int) -> Unit, onInstall: () -> Unit, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (page > 0) ToolPill("Retour") { onPage(page - 1) }
        Spacer(Modifier.weight(1f))
        when {
            page < LAST_PAGE -> ToolPill("Suivant", filled = true) { onPage(page + 1) }
            install.active -> ToolPill("Terminer", filled = true, onClick = onDone)
            install.percent != null -> ToolPill("Continuer", filled = true, onClick = onDone)
            else -> {
                ToolPill("Plus tard", onClick = onDone)
                Spacer(Modifier.size(8.dp))
                val label = when {
                    install.ready -> "Activer l'IA"
                    install.paused != null -> "Reprendre"
                    else -> "Installer l'IA"
                }
                ToolPill(label, filled = true, onClick = onInstall)
            }
        }
    }
}
