package com.fsck.k9.ui.messagelist

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.fsck.k9.ui.R
import com.fsck.k9.ui.base.BaseActivity
import com.fsck.k9.ui.settings.SettingsActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.components.ui.bolt.atom.Surface
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub
import org.koin.android.ext.android.inject

/** « Mes outils »: search, attachments, later, smart notifications, backup and the tour, in one place. */
class ToolsActivity : BaseActivity() {
    private val themeProvider: FeatureThemeProvider by inject()
    private val version = mutableIntStateOf(0)

    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) backup(uri, export = true)
    }
    private val importLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmRestore(uri)
    }
    private val bancLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) bancDump(uri)
    }

    private fun bancDump(uri: Uri) {
        Toast.makeText(this, "Copie en cours…", Toast.LENGTH_SHORT).show()
        Thread {
            val message = runCatching {
                val s = BancDump.export(this, uri)
                "Copie chiffrée prête : ${s.files} fichiers (${s.bytes / 1024} Ko avant compression). " +
                    "Envoie ce fichier à Claude dans la discussion : seul ton banc de test privé peut le lire."
            }.getOrElse { "Échec : ${it.message}" }
            runOnUiThread {
                MaterialAlertDialogBuilder(this).setTitle("Copie pour le banc").setMessage(message).setPositiveButton("OK", null).show()
            }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setLayout(R.layout.activity_cleanup)
        title = "Mes outils"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeActionContentDescription(R.string.mon_courrier_navigation_back)
        MailRulesStore(this)
        findViewById<ComposeView>(R.id.cleanup_compose).setContent {
            themeProvider.WithTheme {
                ToolsScreen(version.intValue)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        version.intValue = version.intValue + 1
    }

    private fun backup(uri: Uri, export: Boolean) {
        Thread {
            val message = runCatching {
                if (export) {
                    val s = SettingsBackup.export(this, uri)
                    "Réglages sauvegardés : ${s.rules} règle(s) de tri, ${s.values} réglage(s)" +
                        (if (s.files > 0) ", historique de l'assistant." else ".")
                } else {
                    val s = SettingsBackup.restore(this, uri)
                    "Réglages restaurés : ${s.rules} règle(s). Ferme puis rouvre l'appli pour que tout soit pris en compte."
                }
            }.getOrElse { "Échec : ${it.message}" }
            runOnUiThread {
                MailCategoryHub.notifyRulesChanged()
                refresh()
                MaterialAlertDialogBuilder(this).setTitle("Sauvegarde").setMessage(message).setPositiveButton("OK", null).show()
            }
        }.start()
    }

    private fun confirmRestore(uri: Uri) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Restaurer cette sauvegarde ?")
            .setMessage("Tes règles et tes réglages de Mon Courrier seront remplacés par ceux du fichier. Tes mails ne changent pas.")
            .setPositiveButton("Restaurer") { _, _ -> backup(uri, export = false) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun digestHourDialog() {
        val hours = listOf(8, 12, 18, 21)
        MaterialAlertDialogBuilder(this)
            .setTitle("Heure du résumé")
            .setItems(hours.map { "$it h" }.toTypedArray()) { _, which ->
                SmartNotifications.setDigestHour(this, hours[which])
                refresh()
            }
            .show()
    }

    private fun laterActions(entry: Snooze.Entry) {
        MaterialAlertDialogBuilder(this)
            .setTitle(entry.who.ifBlank { "Mail mis de côté" })
            .setMessage("${entry.subject}\n\nRevient ${LaterPicker.label(entry.at)}.")
            .setPositiveButton("Le remettre maintenant") { _, _ ->
                Snooze.wake(this, entry.reference, notify = false)
                refresh()
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    private fun scheduledActions(entry: ScheduledSend.Entry) {
        fun run(action: () -> Boolean, ok: String, ko: String) {
            Thread {
                val done = runCatching(action).getOrDefault(false)
                runOnUiThread {
                    Toast.makeText(this, if (done) ok else ko, Toast.LENGTH_LONG).show()
                    refresh()
                }
            }.start()
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(entry.subject.ifBlank { "(sans objet)" })
            .setMessage("À ${entry.to}\nEnvoi prévu ${LaterPicker.label(entry.at)}.")
            .setPositiveButton("Envoyer maintenant") { _, _ ->
                run({ ScheduledSend.sendNow(this, entry.id) }, "Envoi en cours.", "Le mail n'a pas pu être envoyé.")
            }
            .setNeutralButton("Annuler l'envoi") { _, _ ->
                run(
                    { ScheduledSend.cancelToDrafts(this, entry.id) },
                    "Envoi annulé : le mail est dans tes brouillons.",
                    "Impossible de le remettre en brouillon : l'envoi reste programmé.",
                )
            }
            .setNegativeButton("Fermer", null)
            .show()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    @Composable
    private fun ToolsScreen(version: Int) {
        // version change à chaque retour sur l'écran : tout est relu.
        val enabled = SmartNotifications.isEnabled(this).also { version.hashCode() }
        val pending = SmartNotifications.pending(this)
        val snoozed = Snooze.entries()
        val scheduled = ScheduledSend.entries(this)
        Surface(modifier = Modifier.fillMaxSize(), color = BoltTheme.colors.surface) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ToolHeading("Retrouver")
                ToolCard("🔎 Rechercher avec mes mots", "« la facture Free de novembre », « pdf de 2026 »…") {
                    startActivity(Intent(this@ToolsActivity, SmartSearchActivity::class.java))
                }
                ToolCard("📎 Toutes mes pièces jointes", "Factures, billets, PDF et photos au même endroit") {
                    startActivity(Intent(this@ToolsActivity, AttachmentsActivity::class.java))
                }

                ToolCard("✅ À faire", "Le jour J, contrats à surveiller, factures, rendez-vous et réponses attendues, repérés dans tes mails") {
                    startActivity(Intent(this@ToolsActivity, TodoActivity::class.java))
                }

                ToolCard("🗂 Les dossiers de ta vie", "Voiture, santé, école, logement : mails et fichiers réunis par l'IA") {
                    LifeFoldersActivity.open(this@ToolsActivity)
                }

                ToolCard("🗄 Les tiroirs de l'IA", "Salaires, factures, assurances… : ce qu'elle retient en lisant tes mails à l'avance") {
                    DrawersActivity.open(this@ToolsActivity)
                }

                ToolCard("📜 Registre de l'IA", "Quand elle travaille, ce qu'elle lit, comprend et propose, et pourquoi elle s'arrête") {
                    AiLiveActivity.open(this@ToolsActivity, AiTab.REGISTER)
                }

                ToolCard("⏱ Mesures de l'IA", "Vitesse, mémoire, batterie et température, mesurées sur ce téléphone") {
                    AiLiveActivity.open(this@ToolsActivity, AiTab.MEASURE)
                }

                ToolCard("🎨 Apparence", "Thème de l'appli, couleurs, clair ou sombre") {
                    startActivity(Intent(this@ToolsActivity, LookActivity::class.java))
                }

                ToolCard("📭 Désabonnements", "Les listes que tu ne lis jamais, à quitter en un geste") {
                    UnsubscribeActivity.open(this@ToolsActivity)
                }

                ToolCard("🗑 Suppression automatique", AutoDelete.summary(this@ToolsActivity)) {
                    AutoDeleteActivity.open(this@ToolsActivity)
                }

                ToolHeading("⚠️ Alerte arnaque")
                val trusted = ScamStore.entries(ScamStore.Listed.TRUSTED)
                val blocked = ScamStore.entries(ScamStore.Listed.BLOCKED)
                ToolCard("Ma liste de confiance (${trusted.size})", "Ces expéditeurs ne déclenchent plus d'alerte") {
                    ScamView.showList(this@ToolsActivity, ScamStore.Listed.TRUSTED, ::refresh)
                }
                ToolCard("Ma liste noire (${blocked.size})", "Une alerte à chaque mail. Rien n'est bloqué ni supprimé") {
                    ScamView.showList(this@ToolsActivity, ScamStore.Listed.BLOCKED, ::refresh)
                }
                ToolCard("Listes publiques d'arnaques", ScamView.basesSummary(this@ToolsActivity)) {
                    ScamView.showBases(this@ToolsActivity, ::refresh)
                }

                ToolHeading("✍️ Mes réponses")
                val imitates = WritingStyle.isEnabled(this@ToolsActivity)
                ToolCard(
                    "Mon style d'écriture : " + if (imitates) "imité" else "non imité",
                    "Les brouillons de l'IA ressemblent à tes mails envoyés. Touche pour voir ce qu'elle a compris",
                ) { WritingStyle.showSettings(this@ToolsActivity) { refresh() } }

                ToolHeading("⏰ Plus tard")
                if (snoozed.isEmpty() && scheduled.isEmpty()) {
                    TextBodySmall(
                        text = "Rien en attente. Dans un mail : menu ⋮ > « Me le rappeler plus tard ». " +
                            "En écrivant : menu ⋮ > « Envoyer plus tard ».",
                        color = BoltTheme.colors.onSurfaceVariant,
                    )
                }
                scheduled.forEach { entry ->
                    ToolCard("📤 ${entry.subject.ifBlank { "(sans objet)" }}", "À ${entry.to} · envoi ${LaterPicker.label(entry.at)}") {
                        scheduledActions(entry)
                    }
                }
                snoozed.forEach { entry ->
                    ToolCard("💤 ${entry.who.ifBlank { "Mail" }} : ${entry.subject}", "Revient ${LaterPicker.label(entry.at)}") {
                        laterActions(entry)
                    }
                }

                ToolHeading("🔄 Synchronisation en direct")
                ToolCard("Mes boîtes en direct", "Voir si les mails arrivent aussitôt, et ce qui bloque sinon") {
                    LiveSyncView.show(this@ToolsActivity)
                }

                ToolHeading("🔔 Notifications intelligentes")
                TextBodySmall(
                    text = if (enabled) {
                        "Une notification seulement pour les catégories choisies. Les autres mails sont regroupés " +
                            "dans un résumé par jour, à ${SmartNotifications.digestHour(this@ToolsActivity)} h."
                    } else {
                        "Désactivées : une notification pour chaque mail, comme avant."
                    },
                    color = BoltTheme.colors.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ToolPill(if (enabled) "Activées" else "Désactivées", filled = enabled) {
                        SmartNotifications.setEnabled(this@ToolsActivity, !enabled)
                        refresh()
                    }
                    if (enabled) {
                        ToolPill("Résumé à ${SmartNotifications.digestHour(this@ToolsActivity)} h") { digestHourDialog() }
                    }
                }
                if (enabled) {
                    TextBodySmall(text = "Me prévenir tout de suite pour :", color = BoltTheme.colors.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MailCategory.entries.sortedBy { it != MailCategory.PEOPLE }.forEach { category ->
                            val on = SmartNotifications.notifies(this@ToolsActivity, category)
                            ToolPill((if (on) "✓ " else "") + category.label, filled = on) {
                                SmartNotifications.setNotifies(this@ToolsActivity, category, !on)
                                refresh()
                            }
                        }
                    }
                    val waiting = pending.entries.joinToString(", ") { (c, n) -> "$n ${c.label.lowercase()}" }
                    if (waiting.isNotBlank()) {
                        ToolCard("En attente pour le résumé : $waiting", "Touche pour voir le résumé maintenant") {
                            SmartNotifications.postDigest(this@ToolsActivity)
                            refresh()
                        }
                    }
                }

                LearningSection(version, onChange = ::refresh)

                ToolHeading("💾 Sauvegarde")
                ToolCard("Sauvegarder mes réglages", "Règles, notifications, IA et historique de l'assistant, dans un fichier") {
                    val day = SimpleDateFormat("yyyy-MM-dd", Locale.FRENCH).format(Date())
                    exportLauncher.launch("mon-courrier-reglages-$day.json")
                }
                ToolCard("Restaurer une sauvegarde", "Sur un nouveau téléphone, ou après une réinstallation") {
                    importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                }
                ToolCard(
                    "Comptes et mots de passe",
                    "Ils se sauvegardent à part : Réglages > Exporter les paramètres",
                ) { SettingsActivity.launch(this@ToolsActivity) }

                ToolHeading("🧪 Banc de test")
                ToolCard(
                    "Copier ma base pour le banc",
                    "Copie chiffrée de tes comptes et mails, lisible seulement par ton banc de test privé",
                ) {
                    val day = SimpleDateFormat("yyyy-MM-dd", Locale.FRENCH).format(Date())
                    bancLauncher.launch("mon-courrier-banc-$day.bin")
                }

                ToolHeading("🧭 Découvrir")
                ToolCard("L'IA : comment ça marche, installation", "Ce qu'elle fait, ce qu'elle lit, et son téléchargement") {
                    startActivity(Intent(this@ToolsActivity, AiIntroActivity::class.java))
                }
                ToolCard("🧠 Puissance de l'IA", AiPower.summary()) {
                    AiPower.show(this@ToolsActivity) { refresh() }
                }
                ToolCard("Revoir le tour de l'appli", "Toutes les fonctions de Mon Courrier en 9 pages") {
                    startActivity(Intent(this@ToolsActivity, TourActivity::class.java))
                }
            }
        }
    }
}
