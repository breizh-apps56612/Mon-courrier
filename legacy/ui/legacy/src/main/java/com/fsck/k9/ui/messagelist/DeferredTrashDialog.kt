package com.fsck.k9.ui.messagelist

import android.content.Context
import android.widget.Toast
import app.k9mail.legacy.di.DI
import com.fsck.k9.controller.MessagingController
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** The window « À supprimer »: restores mails, or deletes them for good after a confirmation. */
internal object DeferredTrashDialog {
    fun show(context: Context) {
        val entries = DeferredTrash.entries()
        if (entries.isEmpty()) return
        val labels = entries.map { e ->
            val ago = when (e.daysAgo) {
                0 -> "aujourd'hui"
                1 -> "hier"
                else -> "il y a ${e.daysAgo} j"
            }
            "${e.who.ifBlank { "?" }} : ${e.subject.ifBlank { "(sans objet)" }}\nmis de côté $ago"
        }.toTypedArray()
        val checked = BooleanArray(entries.size)
        MaterialAlertDialogBuilder(context)
            .setTitle("À supprimer (${entries.size})")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Restaurer la sélection") { _, _ ->
                DeferredTrash.restore(entries.filterIndexed { index, _ -> checked[index] }.map { it.reference })
            }
            .setNeutralButton("Tout restaurer") { _, _ ->
                DeferredTrash.restore(entries.map { it.reference })
            }
            .setNegativeButton("Supprimer…") { _, _ ->
                val selected = entries.filterIndexed { index, _ -> checked[index] }
                confirmDeleteForGood(context, selected.ifEmpty { entries })
            }
            .show()
    }

    /** Nothing is ever deleted for good on its own: this is the only way out of the bin, and it asks first. */
    private fun confirmDeleteForGood(context: Context, entries: List<DeferredTrash.Entry>) {
        val count = entries.size
        MaterialAlertDialogBuilder(context)
            .setTitle("Supprimer définitivement $count mail${if (count > 1) "s" else ""} ?")
            .setMessage(
                "Ils partent dans la corbeille de ta boîte mail et ne pourront plus être restaurés depuis " +
                    "Mon Courrier.",
            )
            .setPositiveButton("Supprimer") { _, _ ->
                val controller = DI.get(MessagingController::class.java)
                val ok = DeferredTrash.deleteForGood(entries.map { it.reference }, controller)
                if (ok) {
                    ActionJournal.add(
                        context,
                        ActionJournal.Kind.INFO,
                        "$count mails supprimés définitivement (à ta demande)",
                    )
                }
                Toast.makeText(
                    context,
                    if (ok) "$count mail${if (count > 1) "s" else ""} supprimé${if (count > 1) "s" else ""}." else "La suppression n'a pas marché.",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }
}
