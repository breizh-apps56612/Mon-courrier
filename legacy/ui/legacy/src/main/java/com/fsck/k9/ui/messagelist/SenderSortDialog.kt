package com.fsck.k9.ui.messagelist

import android.content.Context
import android.widget.EditText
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
            askSub(context, store, sender, who, category, scope)
            return
        }
        val options = (listOf("Tous les mails de $scope") + words.map { "Seulement si l'objet contient « $it »" }).toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle("Objet : ${subject.take(40)}\nTout dans « ${category.label} » ?")
            .setSingleChoiceItems(options, 0, null)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Ranger") { dialog, _ ->
                val position = (dialog as androidx.appcompat.app.AlertDialog).listView.checkedItemPosition
                if (position <= 0) {
                    askSub(context, store, sender, who, category, scope)
                } else {
                    val word = words[position - 1].lowercase()
                    askSub(context, store, "$sender & objet:$word", who, category, "$scope, objet « $word »")
                }
            }
            .show()
    }

    /** Asks the sub-filter: chosen by the app, an existing one, or a new one named by the person. */
    private fun askSub(
        context: Context,
        store: MailRulesStore,
        pattern: String,
        who: String,
        category: MailCategory,
        scope: String,
    ) {
        val own = store.rules().filter { it.category == category }.mapNotNull { it.sub }
        val subs = (own + MailSorter.builtInSubs(category)).distinct().filter { it != MailSorter.OTHERS }
        val options = (listOf("Choisi par l'appli") + subs + "Nouveau sous-filtre…").toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle("Dans quel sous-filtre de « ${category.label} » ?")
            .setSingleChoiceItems(options, 0, null)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Ranger") { dialog, _ ->
                val position = (dialog as androidx.appcompat.app.AlertDialog).listView.checkedItemPosition
                when {
                    position <= 0 -> save(context, store, pattern, who, category, scope, null)
                    position <= subs.size -> save(context, store, pattern, who, category, scope, subs[position - 1])
                    else -> askNewSub(context, store, pattern, who, category, scope)
                }
            }
            .show()
    }

    private fun askNewSub(
        context: Context,
        store: MailRulesStore,
        pattern: String,
        who: String,
        category: MailCategory,
        scope: String,
    ) {
        val input = EditText(context).apply {
            hint = "Par exemple : Crédit maison"
            setSingleLine()
            setPadding(48, 24, 48, 24)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Nom du nouveau sous-filtre")
            .setView(input)
            .setNegativeButton("Annuler", null)
            .setPositiveButton("Ranger") { _, _ ->
                val name = input.text.toString().replace("=", " ").replace("/", " ").trim()
                save(context, store, pattern, who, category, scope, name.ifBlank { null })
            }
            .show()
    }

    @Suppress("LongParameterList")
    private fun save(
        context: Context,
        store: MailRulesStore,
        pattern: String,
        who: String,
        category: MailCategory,
        scope: String,
        sub: String?,
    ) {
        val key = MailRulesStore.normalize(pattern)
        val kept = store.text.lines().filter { line ->
            val index = line.lastIndexOf('=')
            index <= 0 || MailRulesStore.normalize(line.substring(0, index)) != key
        }.filter { it.isNotBlank() }
        val target = if (sub == null) category.label else "${category.label} / $sub"
        store.text = (listOf("${pattern.trim()} = $target") + kept).joinToString("\n")
        MailCategoryHub.notifyRulesChanged()
        Toast.makeText(
            context,
            "Les mails de $who ($scope) sont rangés dans « $target », les anciens comme les futurs.",
            Toast.LENGTH_LONG,
        ).show()
    }
}
