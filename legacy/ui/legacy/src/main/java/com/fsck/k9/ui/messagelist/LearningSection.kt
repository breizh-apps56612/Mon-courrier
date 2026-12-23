package com.fsck.k9.ui.messagelist

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.thunderbird.components.ui.bolt.atom.text.TextBodySmall
import net.thunderbird.components.ui.bolt.theme.BoltTheme

/**
 * The part of « Mes outils » about what the sorting learned and the sorting at night. Everything is read again when
 * [version] changes: without it, Compose skips this part and the button keeps its old text.
 */
@Composable
internal fun LearningSection(version: Int, onChange: () -> Unit) {
    val context = LocalContext.current
    val lessons = remember(version) { MailLessons.book.lessons }
    val night = remember(version) { NightSort.isEnabled(context) }
    val nightText = remember(version) { nightText(context, night) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ToolHeading("🧠 Tri qui apprend")
        ToolCard(
            title = when (lessons.size) {
                0 -> "Aucune correction pour l'instant"
                1 -> "1 correction retenue"
                else -> "${lessons.size} corrections retenues"
            },
            text = if (lessons.isEmpty()) {
                "Un mail mal rangé ? Ouvre-le, menu ⋮ > « Ranger ce mail ailleurs ». Le tri s'en souvient pour les suivants."
            } else {
                "Touche pour les voir, ou en oublier une"
            },
            onClick = if (lessons.isEmpty()) null else ({ showLessons(context, onChange) }),
        )
        TextBodySmall(text = nightText, color = BoltTheme.colors.onSurfaceVariant)
        ToolPill(if (night) "🌙 Tri de nuit activé" else "🌙 Tri de nuit désactivé", filled = night) {
            NightSort.setEnabled(context, !night)
            onChange()
        }
    }
}

internal fun nightText(context: Context, enabled: Boolean): String {
    if (!enabled) return "L'IA trie seulement quand l'appli est ouverte ou que l'écran vient de s'éteindre."
    val how = "Pendant la charge, écran éteint, l'IA trie les mails en retard et relit ceux que tes corrections concernent."
    if (!MailAi.isActive) return "$how Il faut d'abord activer l'IA."
    val report = NightSort.report(context) ?: return "$how Aucun passage pour l'instant."
    val date = SimpleDateFormat("d MMMM 'à' HH:mm", Locale.FRENCH).format(Date(report.at))
    val left = if (report.left > 0) ", ${report.left} à lire la prochaine fois" else ""
    return "$how\nDernier passage le $date : ${report.read} mails lus, ${report.moved} changés de place$left."
}

private fun showLessons(context: Context, onChange: () -> Unit) {
    val lessons = MailLessons.book.lessons
    val labels = lessons.map { "${it.name.ifBlank { it.sender }} : ${it.subject.take(50)}\n→ ${target(it)}" }
    MaterialAlertDialogBuilder(context)
        .setTitle("Tes corrections")
        .setItems(labels.toTypedArray()) { _, which ->
            val lesson = lessons[which]
            MaterialAlertDialogBuilder(context)
                .setTitle("Oublier cette correction ?")
                .setMessage(
                    "« ${lesson.subject.take(80)} » ne sera plus rangé d'office dans « ${target(lesson)} », et le tri " +
                        "ne s'en servira plus pour les autres mails.",
                )
                .setPositiveButton("Oublier") { _, _ ->
                    MailLessons.forget(lesson)
                    onChange()
                }
                .setNegativeButton("Garder", null)
                .show()
        }
        .setPositiveButton("Fermer", null)
        .show()
}

private fun target(lesson: Lesson): String =
    lesson.toCategory.label + if (lesson.toSub.isBlank()) "" else " / ${lesson.toSub}"
