package com.fsck.k9.ui.messagelist.item

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.fsck.k9.ui.messagelist.MailAi
import com.fsck.k9.ui.messagelist.MailCategory
import com.fsck.k9.ui.messagelist.MailFilter
import com.fsck.k9.ui.messagelist.MailRulesStore
import com.fsck.k9.ui.messagelist.MessageListViewItem
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * The chips at the top of the list. First row: all, unread, starred, attachments, one chip for each category, and
 * the rules. Second row, when a category is picked: its sub-filters (for example Impôts, Factures, Paiements).
 */
class CategoryBarViewHolder private constructor(
    root: LinearLayout,
    private val row: LinearLayout,
    private val subScroll: HorizontalScrollView,
    private val subRow: LinearLayout,
    private val onFilterSelected: (MailFilter) -> Unit,
    private val onRulesChanged: () -> Unit,
) : MessageListViewHolder(root) {

    fun bind(bar: MessageListViewItem.CategoryBar) {
        row.removeAllViews()
        val context = row.context
        row.addView(chip(context, "Tout", bar.selected.isAll) { onFilterSelected(MailFilter()) })
        row.addView(
            chip(context, "Non lus ${bar.unreadCount}", bar.selected.unreadOnly) {
                onFilterSelected(bar.selected.copy(unreadOnly = !bar.selected.unreadOnly))
            },
        )
        if (bar.starredCount > 0 || bar.selected.starredOnly) {
            row.addView(
                chip(context, "★ Suivis ${bar.starredCount}", bar.selected.starredOnly) {
                    onFilterSelected(bar.selected.copy(starredOnly = !bar.selected.starredOnly))
                },
            )
        }
        if (bar.attachmentCount > 0 || bar.selected.attachmentsOnly) {
            row.addView(
                chip(context, "Pièces jointes ${bar.attachmentCount}", bar.selected.attachmentsOnly) {
                    onFilterSelected(bar.selected.copy(attachmentsOnly = !bar.selected.attachmentsOnly))
                },
            )
        }
        MailCategory.entries.forEach { category ->
            val count = bar.counts[category] ?: 0
            val selected = bar.selected.category == category
            if (count > 0 || selected) {
                row.addView(
                    chip(context, "${category.label} $count", selected) {
                        onFilterSelected(bar.selected.copy(category = if (selected) null else category, sub = null))
                    },
                )
            }
        }
        row.addView(chip(context, "Règles", false, checkable = false) { showRules(context) })
        val aiLabel = when {
            MailAi.isActive -> "✨ IA activée"
            MailAi.downloadProgress() != null -> "✨ IA ${MailAi.downloadProgress()} %"
            else -> "✨ IA"
        }
        row.addView(chip(context, aiLabel, MailAi.isActive, checkable = false) { showAi(context) })
        bindSubs(bar)
    }

    private fun bindSubs(bar: MessageListViewItem.CategoryBar) {
        subRow.removeAllViews()
        val category = bar.selected.category
        val subs = bar.subCounts.toMutableList()
        val current = bar.selected.sub
        if (current != null && subs.none { it.first == current }) subs.add(current to 0)
        // Un seul sous-filtre n'apporte rien : la deuxième ligne n'apparaît qu'à partir de deux.
        if (category == null || subs.size < 2) {
            subScroll.visibility = View.GONE
            return
        }
        subScroll.visibility = View.VISIBLE
        val context = subRow.context
        val total = subs.sumOf { it.second }
        subRow.addView(
            chip(context, "Tout « ${category.label} » $total", current == null) {
                onFilterSelected(bar.selected.copy(sub = null))
            },
        )
        subs.forEach { (sub, count) ->
            val selected = current == sub
            subRow.addView(
                chip(context, "$sub $count", selected) {
                    onFilterSelected(bar.selected.copy(sub = if (selected) null else sub))
                },
            )
        }
    }

    private fun showRules(context: Context) {
        val store = MailRulesStore(context)
        val input = EditText(context).apply {
            setText(store.text)
            hint = "banque postale = Banque et factures\n" +
                "de:edf & objet:echeance = Banque et factures / Électricité\n" +
                "colissimo | chronopost = Colis\n" +
                "de:amazon & sauf objet:livre = Promos / Amazon"
            minLines = 6
            setPadding(48, 24, 48, 24)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Mes règles de tri")
            .setMessage(
                "Une règle par ligne : condition = catégorie, ou condition = catégorie / sous-filtre " +
                    "(le sous-filtre est créé s'il n'existe pas).\n" +
                    "• mot : cherché dans l'expéditeur et l'objet\n" +
                    "• de:mot, objet:mot, texte:mot : cherché seulement là\n" +
                    "• mot1 | mot2 : l'un ou l'autre\n" +
                    "• sauf mot (ou !mot) : sans ce mot\n" +
                    "• & : toutes les conditions à la fois\n" +
                    "La première règle qui correspond gagne. Une ligne qui commence par # est une note.\n" +
                    "Catégories : " + MailCategory.entries.joinToString(", ") { it.label },
            )
            .setView(input)
            .setPositiveButton("Enregistrer") { _, _ ->
                store.text = input.text.toString()
                onRulesChanged()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showAi(context: Context) {
        val progress = MailAi.downloadProgress()
        val ready = MailAi.isModelReady
        val status = buildString {
            append(
                "Une IA (Gemma, de Google) range tes mails dans les catégories et les sous-filtres. " +
                    "Elle tourne entièrement sur ton téléphone : rien n'est envoyé sur Internet. " +
                    "Elle lit l'expéditeur et l'objet, pas le texte des mails. Tes règles passent toujours avant elle.\n\n",
            )
            when {
                progress != null -> append("Téléchargement du modèle : $progress % (Wi-Fi seulement).")
                !ready -> append(
                    "Il faut d'abord télécharger le modèle : environ 2,5 Go, une seule fois, en Wi-Fi. " +
                        "Le tri se fait ensuite en arrière-plan, quelques mails toutes les 30 secondes environ.",
                )
                else -> {
                    append(if (MailAi.isActive) "État : activée. " else "État : désactivée. ")
                    append("${MailAi.sortedCount} mails triés par l'IA")
                    val waiting = MailAi.waitingCount
                    if (waiting > 0) append(", $waiting en attente")
                    append(".")
                }
            }
            MailAi.lastError.takeIf { it.isNotBlank() }?.let { append("\n⚠ $it") }
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle("Tri par l'IA")
            .setMessage(status)
        when {
            progress != null -> dialog.setPositiveButton("OK", null)
            !ready -> dialog
                .setPositiveButton("Télécharger") { _, _ ->
                    MailAi.enabled = true
                    MailAi.startDownload()
                }
                .setNegativeButton("Annuler", null)
            MailAi.isActive -> dialog
                .setPositiveButton("OK", null)
                .setNegativeButton("Désactiver") { _, _ ->
                    MailAi.enabled = false
                    onRulesChanged()
                }
                .setNeutralButton("Tout retrier") { _, _ ->
                    MailAi.clear()
                    onRulesChanged()
                }
            else -> dialog
                .setPositiveButton("Activer") { _, _ ->
                    MailAi.enabled = true
                    onRulesChanged()
                }
                .setNegativeButton("Annuler", null)
                .setNeutralButton("Supprimer le modèle") { _, _ ->
                    MailAi.deleteModel()
                    onRulesChanged()
                }
        }
        dialog.show()
    }

    private fun chip(
        context: Context,
        text: String,
        selected: Boolean,
        checkable: Boolean = true,
        onClick: () -> Unit,
    ): Chip = Chip(context).apply {
        setChipDrawable(
            ChipDrawable.createFromAttributes(
                context,
                null,
                0,
                com.google.android.material.R.style.Widget_Material3_Chip_Filter,
            ),
        )
        this.text = text
        isCheckable = checkable
        isChecked = selected
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { marginEnd = 12 }
    }

    companion object {
        fun create(
            context: Context,
            onFilterSelected: (MailFilter) -> Unit,
            onRulesChanged: () -> Unit,
        ): CategoryBarViewHolder {
            fun scrollingRow(top: Int, bottom: Int): Pair<HorizontalScrollView, LinearLayout> {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(24, top, 24, bottom)
                }
                val scroll = HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    )
                    addView(row)
                }
                return scroll to row
            }
            val (scroll, row) = scrollingRow(12, 12)
            val (subScroll, subRow) = scrollingRow(0, 12)
            subScroll.visibility = View.GONE
            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                addView(scroll)
                addView(subScroll)
            }
            return CategoryBarViewHolder(root, row, subScroll, subRow, onFilterSelected, onRulesChanged)
        }
    }
}
