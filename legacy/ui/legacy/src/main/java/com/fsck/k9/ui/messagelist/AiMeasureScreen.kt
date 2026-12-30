package com.fsck.k9.ui.messagelist

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme

private const val OLDER_SHOWN = 5
private const val DAY_MS = 86_400_000L
private const val MODEL_REFRESH_MS = 3_000L

/** The numbers of the AI on this phone: a test on demand, and the real use. Nothing moves here during the test. */
@Composable
internal fun AiMeasureScreen() {
    val context = LocalContext.current
    val view = LocalView.current
    val history by AiMeasure.history.collectAsState()
    val progress by AiMeasure.progress.collectAsState()
    val register by AiRegister.entries.collectAsState()
    val isRunning = progress.step != null
    LaunchedEffect(Unit) { AiMeasure.open() }
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(isRunning) {
        // Suit un téléchargement ou un changement de modèle, jamais pendant l'essai.
        while (!isRunning) {
            refresh++
            delay(MODEL_REFRESH_MS)
        }
    }
    val chosen = remember(refresh) { chosenText() }
    DisposableEffect(isRunning) {
        view.keepScreenOn = isRunning
        onDispose { view.keepScreenOn = false }
    }
    val last = history.tests.firstOrNull()
    val usual = remember(history.uses) { AiMeasureText.usual(history.uses) }
    val work = remember(register) { AiWork.lines(AiWork.of(register, System.currentTimeMillis() - DAY_MS)) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val step = progress.step
        if (step != null) {
            ToolCard("⏱ Mesure en cours", "$step\nLaisse cet écran ouvert et ne touche à rien.")
            ToolPill("Arrêter") { AiMeasure.stop() }
        } else {
            ToolCard(
                "⏱ Mesurer l'IA sur ce téléphone",
                "Environ une minute, plus si l'IA est sur le processeur. Débranche le téléphone pour mesurer aussi la " +
                    "batterie. L'IA lit un mail inventé, jamais les tiens.",
            )
            ToolCard("🧠 Modèle qui sera mesuré", chosen) { AiPower.show(context) { refresh++ } }
            ToolPill("Mesurer maintenant", filled = true) { AiMeasure.start() }
            if (progress.message.isNotBlank()) Note(progress.message)
        }

        if (last != null) {
            ToolHeading("Dernière mesure, ${date(last.at)}")
            ToolCard("📦 Chargement", AiMeasureText.loading(last))
            ToolCard("✍️ Vitesse", AiMeasureText.speed(last))
            ToolCard("Puce utilisée", chipText(last))
            ToolCard("Mémoire", AiMeasureText.memory(last))
            ToolCard("Batterie", AiMeasureText.battery(last) + todayText(last, register))
            ToolCard("Température", AiMeasureText.temperature(last))
            if (last.saver) Note("L'économiseur de batterie était activé : l'IA peut être plus lente.")
            if (!isRunning) ToolPill("Partager ces chiffres") { share(context, last, usual, work) }
        }

        ToolHeading("Son travail des 24 dernières heures")
        if (work.isEmpty()) Note("Rien d'écrit dans le Registre.") else work.forEach { Note(it) }

        ToolHeading("En usage normal")
        if (usual.isEmpty()) {
            Note("Rien encore. L'appli note le temps des prochains chargements et des prochaines réponses.")
        } else {
            usual.forEach { Note(it) }
            Note("Valeur du milieu, sur les 100 derniers chargements et les 300 dernières réponses au plus.")
        }

        if (history.tests.size > 1) {
            ToolHeading("Mesures d'avant")
            history.tests.drop(1).take(OLDER_SHOWN).forEach { test ->
                Note(
                    "${date(test.at)} : chargement ${AiMeasureText.seconds(test.loadMs)}, " +
                        "${AiMeasureText.charsPerSecond(test.chars, test.writeMs)} caractères par seconde, " +
                        "${if (test.strong) "IA plus forte" else "IA habituelle"}, sur ${AiMeasureText.chip(test.backend)}.",
                )
            }
        }

        ToolHeading("Ce que valent ces chiffres")
        Note(
            "Les temps sont mesurés. Le chargement peut être plus long quand l'IA n'a pas servi depuis longtemps : Android " +
                "garde parfois une partie du modèle prête.",
        )
        Note(
            "La batterie est une estimation. Le téléphone donne sa consommation totale, écran compris : l'appli compare " +
                "avec et sans l'IA. Une autre appli qui travaille au même moment fausse le résultat.",
        )
        Note("Seuls des chiffres sont gardés, sur ton téléphone. Hors de ce test, l'appli note seulement des durées.")
    }
}

@Composable
private fun Note(text: String) = TextBodySmall(text = text, color = BoltTheme.colors.onSurfaceVariant)

/** The model the test will load, and why it is not the strong one. */
private fun chosenText(): String {
    val error = MailAi.lastError.takeIf { it.isNotBlank() }?.let { "\n⚠ $it" }.orEmpty()
    return when {
        MailAi.isStrongUsed -> "L'IA plus forte. Touche pour changer."
        MailAi.isStrongDownloading ->
            "L'IA habituelle : la plus forte se télécharge encore (${MailAi.downloadProgress() ?: 0} %). Attends la fin pour la mesurer."
        MailAi.isReady(AiModel.STRONG) -> "L'IA habituelle. La plus forte est sur ton téléphone : touche pour la choisir."
        else -> "L'IA habituelle. La plus forte n'est pas sur ton téléphone : touche pour la télécharger (3,5 Go)."
    } + error
}

private fun chipText(test: AiMeasure.Test): String = when {
    test.backend == "GPU" -> "L'IA tourne sur la puce graphique, la plus rapide."
    MailAi.isGpuAside -> "L'IA tourne sur le processeur, plus lent. La puce graphique est mise de côté jusqu'à la prochaine " +
        "mise à jour : la raison est dans le Registre."
    else -> "L'IA tourne sur ${AiMeasureText.chip(test.backend)}, plus lent que la puce graphique."
}

/** What the work written in the register today would have cost, with the numbers of this test. */
private fun todayText(test: AiMeasure.Test, register: List<AiRegister.Entry>): String {
    val total = AiRegisterView.total(register, startOfDay(System.currentTimeMillis()))
    val workMs = total.tookMs - total.chargingMs
    val percent = AiMeasureText.percentFor(test, workMs) ?: return ""
    if (workMs <= 0) return ""
    return "\nAujourd'hui, ${AiRegisterView.duration(workMs)} de travail hors charge : " +
        "de l'ordre de ${"%.1f".format(Locale.FRENCH, percent)} % de batterie (estimation)."
}

private fun date(at: Long): String = SimpleDateFormat("d MMMM 'à' H:mm", Locale.FRENCH).format(Date(at))

private fun share(context: Context, test: AiMeasure.Test, usual: List<String>, work: List<String>) {
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    val text = (
        listOf("Mon Courrier $version, ${Build.MODEL}, Android ${Build.VERSION.RELEASE}", "Mesure du ${date(test.at)}") +
            AiMeasureText.lines(test) + usual.map { "Usage normal : $it" } +
            listOf("Travail des 24 dernières heures :") + work.map { "- $it" }
        ).joinToString("\n")
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Partager ces chiffres"))
}
