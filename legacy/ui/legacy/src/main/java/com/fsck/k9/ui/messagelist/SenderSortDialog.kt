package com.fsck.k9.ui.messagelist

import android.content.Context
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import net.thunderbird.feature.navigation.drawer.api.MailCategoryHub

/**
 * Asks where the mails of one sender belong. The categories are computed from rules, so one rule is enough to move
 * every mail of that sender, the old ones and the future ones.
 */
object SenderSortDialog {
    private val webmailDomains = setOf(
        "gmail.com", "googlemail.com", "outlook.com", "outlook.fr", "hotmail.com", "hotmail.fr", "live.com", "live.fr",
        "yahoo.com", "yahoo.fr", "laposte.net", "orange.fr", "wanadoo.fr", "free.fr", "sfr.fr", "neuf.fr",
        "icloud.com", "me.com", "proton.me", "protonmail.com", "gmx.com", "gmx.fr", "bbox.fr",
    )

    fun show(context: Context, address: String, name: String, subject: String) {
        if (address.isBlank()) {
            Toast.makeText(context, "Cet expéditeur n'a pas d'adresse.", Toast.LENGTH_LONG).show()
            return
        }
        val store = MailRulesStore(context)
        val suggested = MailSorter.classify(address, name, subject, store.rules())
        val who = name.ifBlank { address }
        val categories = MailCategory.entries.toList()
        val labels = categories.map { if (it == suggested) "${it.label} (suggéré)" else it.label }.toTypedArray()

        MaterialAlertDialogBuilder(context)
            .setTitle("Où ranger les mails de $who ?")
            .setSingleChoiceItems(labels, categories.indexOf(suggested), null)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Suivant") { dialog, _ ->
                val position = (dialog as androidx.appcompat.app.AlertDialog).listView.checkedItemPosition
                val category = categories.getOrNull(position) ?: suggested
                askScope(context, store, address, who, category, subject)
            }
            .show()
    }

    private fun askScope(
        context: Context,
        store: MailRulesStore,
        address: String,
        who: String,
        category: MailCategory,
        subject: String,
    ) {
        val domain = address.substringAfter('@', "").lowercase()
        val isCompany = domain.isNotBlank() && domain !in webmailDomains
        if (!isCompany) {
            askSubject(context, store, address, who, category, "cette adresse", subject)
            return
        }
        val options = arrayOf(
            "Toutes les adresses de @$domain",
            "Seulement $address",
        )
        val defaultChoice = if (category == MailCategory.PEOPLE) 1 else 0
        MaterialAlertDialogBuilder(context)
            .setTitle("Quels mails ranger dans « ${category.label} » ?")
            .setSingleChoiceItems(options, defaultChoice, null)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Ranger") { dialog, _ ->
                val position = (dialog as androidx.appcompat.app.AlertDialog).listView.checkedItemPosition
                if (position == 0) {
                    askSubject(context, store, "@$domain", who, category, "@$domain", subject)
                } else {
                    askSubject(context, store, address, who, category, "cette adresse", subject)
                }
            }
            .show()
    }

    private fun subjectWords(subject: String): List<String> {
        val cleaned = subject.replace(Regex("(?i)^((re|fwd?|tr)\\s*:\\s*)+"), "")
        return cleaned.split(Regex("[^\\p{L}]+"))
            .filter { it.length >= 4 }
            .distinctBy { it.lowercase() }
            .take(3)
    }

    private fun askSubject(
        context: Context,
        store: MailRulesStore,
        sender: String,
        who: String,
        category: MailCategory,
        scope: String,
        subject: String,
    ) {
        val words = subjectWords(subject)
        if (words.isEmpty()) {
            save(context, store, sender, who, category, scope)
            return
        }
        val options = (listOf("Tous les mails de $scope") + words.map { "Seulement si l'objet contient « $it »" }).toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle("Tous ses mails vont-ils dans « ${category.label} » ?")
            .setMessage("Objet de ce mail : $subject")
            .setSingleChoiceItems(options, 0, null)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Ranger") { dialog, _ ->
                val position = (dialog as androidx.appcompat.app.AlertDialog).listView.checkedItemPosition
                if (position <= 0) {
                    save(context, store, sender, who, category, scope)
                } else {
                    val word = words[position - 1].lowercase()
                    save(context, store, "$sender & $word", who, category, "$scope, objet « $word »")
                }
            }
            .show()
    }

    private fun save(
        context: Context,
        store: MailRulesStore,
        pattern: String,
        who: String,
        category: MailCategory,
        scope: String,
    ) {
        val key = MailRulesStore.normalize(pattern)
        val kept = store.text.lines().filter { line ->
            val index = line.lastIndexOf('=')
            index <= 0 || MailRulesStore.normalize(line.substring(0, index)) != key
        }.filter { it.isNotBlank() }
        store.text = (listOf("${pattern.trim()} = ${category.label}") + kept).joinToString("\n")
        MailCategoryHub.notifyRulesChanged()
        Toast.makeText(
            context,
            "Les mails de $who ($scope) sont rangés dans « ${category.label} », les anciens comme les futurs.",
            Toast.LENGTH_LONG,
        ).show()
    }
}
