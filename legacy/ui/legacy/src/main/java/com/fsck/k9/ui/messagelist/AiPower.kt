package com.fsck.k9.ui.messagelist

import android.app.ActivityManager
import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * The models the app can run. All of them work on the phone only. The test benches (tests.yml, feuille.yml) read the
 * first address of this file: keep it whole, on one line, and the usual model first.
 */
internal enum class AiModel(val size: Long, val url: String) {
    LIGHT(
        2_481_831_936L,
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm",
    ),
    STRONG(
        3_486_040_064L,
        "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/main/gemma-4-E4B-it.litertlm",
    ),
    ;

    val file: String = url.substringAfterLast('/')
}

/** « Puissance de l'IA » : chooses between the usual model and a bigger one, slower but better at understanding. */
internal object AiPower {
    // En dessous, le grand modèle ne tient pas en mémoire. Un téléphone vendu avec 8 Go en annonce un peu plus de 7.
    private const val MIN_MEMORY = 6_800_000_000L

    // Le modèle prend à lui seul environ 4 Go (estimation) : avec 8 Go, Android et les autres applis n'ont plus la place.
    private const val TIGHT_MEMORY = 10_000_000_000L

    private fun advice(context: Context): String = if (totalMemory(context) >= TIGHT_MEMORY) "" else
        "\n\nDéconseillée sur ce téléphone : elle demande environ 4 Go de mémoire libre (estimation), et l'appli peut " +
            "s'arrêter. Si cela arrive, l'IA habituelle reprend sa place et le Registre donne la raison."

    fun summary(): String = when {
        MailAi.isStrongUsed -> "IA plus forte utilisée. Touche pour revenir à l'IA habituelle"
        MailAi.isStrongDownloading -> "IA plus forte : ${MailAi.downloadProgress() ?: 0} % téléchargés"
        MailAi.isReady(AiModel.STRONG) -> "IA habituelle utilisée. L'IA plus forte est sur ton téléphone"
        else -> "IA habituelle utilisée. Tu peux en essayer une plus forte (3,5 Go)"
    }

    private fun hasEnoughMemory(context: Context): Boolean = totalMemory(context) >= MIN_MEMORY

    private fun totalMemory(context: Context): Long {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        return memory.totalMem
    }

    fun show(context: Context, onChanged: () -> Unit) {
        MailRulesStore(context) // Prépare l'IA.
        if (!MailAi.isModelReady) {
            AiIntroActivity.openInstall(context)
            return
        }
        val dialog = MaterialAlertDialogBuilder(context).setTitle("Puissance de l'IA")
        val error = MailAi.lastError.takeIf { it.isNotBlank() }?.let { "\n\n⚠ $it" }.orEmpty()
        val strongReady = MailAi.isReady(AiModel.STRONG)
        when {
            MailAi.isStrongUsed -> dialog
                .setMessage(
                    "L'IA plus forte est utilisée partout : tri, résumés, réponses, Assistant. Elle est plus lente et " +
                        "chauffe plus. Si elle ne te convient pas, reviens à l'IA habituelle.$error",
                )
                .setPositiveButton("Garder", null)
                .setNegativeButton("IA habituelle") { _, _ -> change(false, onChanged) }
            MailAi.isStrongDownloading -> dialog
                .setMessage(
                    "Téléchargement en cours : ${MailAi.downloadProgress() ?: 0} %, en Wi-Fi seulement. L'IA habituelle " +
                        "continue de travailler. La plus forte prendra sa place à la fin.$error",
                )
                .setPositiveButton("OK", null)
                .setNegativeButton("Arrêter") { _, _ ->
                    MailAi.deleteStrong()
                    onChanged()
                }
            strongReady -> dialog
                .setMessage("L'IA plus forte est sur ton téléphone, mais c'est l'IA habituelle qui travaille.$error${advice(context)}")
                .setPositiveButton("IA plus forte") { _, _ -> change(true, onChanged) }
                .setNegativeButton("Fermer", null)
                .setNeutralButton("Supprimer (3,5 Go)") { _, _ ->
                    MailAi.deleteStrong()
                    onChanged()
                }
            !hasEnoughMemory(context) -> dialog
                .setMessage("Ton téléphone n'a pas assez de mémoire pour l'IA plus forte. Il en faut 8 Go.")
                .setPositiveButton("OK", null)
            else -> dialog
                .setMessage(
                    "Gemma 4 E4B comprend et écrit mieux que l'IA habituelle. Elle est gratuite et reste, elle aussi, " +
                        "entièrement sur ton téléphone.\n\n" +
                        "Elle demande 3,5 Go de plus et répond environ deux fois plus lentement. Elle peut aussi faire " +
                        "chauffer le téléphone. L'IA habituelle reste installée : si la plus forte ne démarre pas, " +
                        "l'appli y revient toute seule.$error${advice(context)}",
                )
                .setPositiveButton("Télécharger") { _, _ ->
                    MailAi.enabled = true
                    MailAi.startDownload(AiModel.STRONG)
                    onChanged()
                }
                .setNegativeButton("Annuler", null)
        }
        dialog.show()
    }

    private fun change(strong: Boolean, onChanged: () -> Unit) {
        MailAi.useStrong(strong)
        onChanged()
    }
}
