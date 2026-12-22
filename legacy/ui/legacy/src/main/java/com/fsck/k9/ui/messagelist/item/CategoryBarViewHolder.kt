package com.fsck.k9.ui.messagelist.item

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.ProgressBar
import android.widget.TextView
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.fsck.k9.ui.messagelist.AiLiveActivity
import com.fsck.k9.ui.messagelist.AssistantActivity
import com.fsck.k9.ui.messagelist.DeferredTrash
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
 * Third row, when a sub-filter is picked: what is inside it (for example PayPal, Lydia).
 */
class CategoryBarViewHolder private constructor(
    root: LinearLayout,
    private val row: LinearLayout,
    private val subScroll: HorizontalScrollView,
    private val subRow: LinearLayout,
    private val detailScroll: HorizontalScrollView,
    private val detailRow: LinearLayout,
    private val onFilterSelected: (MailFilter) -> Unit,
    private val onRulesChanged: () -> Unit,
) : MessageListViewHolder(root) {

    fun bind(bar: MessageListViewItem.CategoryBar) {
        val chips = mutableListOf<ChipSpec>()
        val context = row.context
        chips.add(ChipSpec("Tout", bar.selected.isAll) { onFilterSelected(MailFilter()) })
        chips.add(
            ChipSpec("Non lus ${bar.unreadCount}", bar.selected.unreadOnly) {
                onFilterSelected(bar.selected.copy(unreadOnly = !bar.selected.unreadOnly))
            },
        )
        if (bar.starredCount > 0 || bar.selected.starredOnly) {
            chips.add(
                ChipSpec("★ Suivis ${bar.starredCount}", bar.selected.starredOnly) {
                    onFilterSelected(bar.selected.copy(starredOnly = !bar.selected.starredOnly))
                },
            )
        }
        if (bar.attachmentCount > 0 || bar.selected.attachmentsOnly) {
            chips.add(
                ChipSpec("Pièces jointes ${bar.attachmentCount}", bar.selected.attachmentsOnly) {
                    onFilterSelected(bar.selected.copy(attachmentsOnly = !bar.selected.attachmentsOnly))
                },
            )
        }
        MailCategory.entries.forEach { category ->
            val count = bar.counts[category] ?: 0
            val selected = bar.selected.category == category
            if (count > 0 || selected) {
                chips.add(
                    ChipSpec("${category.label} $count", selected) {
                        onFilterSelected(bar.selected.copy(category = if (selected) null else category, sub = null, detail = null))
                    },
                )
            }
        }
        chips.add(ChipSpec("Règles", false, checkable = false) { showRules(context) })
        val aiLabel = when {
            MailAi.isActive -> "✨ IA activée"
            MailAi.downloadProgress() != null -> "✨ IA ${MailAi.downloadProgress()} %"
            MailAi.pausedProgress() != null -> "✨ IA en pause"
            else -> "✨ IA"
        }
        chips.add(ChipSpec(aiLabel, MailAi.isActive, checkable = false) { showAi(context) })
        if (MailAi.isModelReady) {
            chips.add(
                ChipSpec("💬 Assistant", false, checkable = false) {
                    context.startActivity(Intent(context, AssistantActivity::class.java))
                },
            )
            chips.add(
                ChipSpec("👁 IA en direct", false, checkable = false) {
                    context.startActivity(Intent(context, AiLiveActivity::class.java))
                },
            )
        }
        val waiting = DeferredTrash.count
        if (waiting > 0) {
            chips.add(ChipSpec("🗑 À supprimer $waiting", false, checkable = false) { showTrash(context) })
        }
        render(row, chips)
        bindSubs(bar)
    }

    private fun bindSubs(bar: MessageListViewItem.CategoryBar) {
        val category = bar.selected.category
        val subs = bar.subCounts.toMutableList()
        val current = bar.selected.sub
        if (current != null && subs.none { it.first == current }) subs.add(current to 0)
        // Un seul sous-filtre n'apporte rien : la deuxième ligne n'apparaît qu'à partir de deux.
        if (category == null || subs.size < 2) {
            subScroll.visibility = View.GONE
            detailScroll.visibility = View.GONE
            return
        }
        subScroll.visibility = View.VISIBLE
        val chips = mutableListOf<ChipSpec>()
        val total = subs.sumOf { it.second }
        chips.add(
            ChipSpec("Tout « ${category.label} » $total", current == null) {
                onFilterSelected(bar.selected.copy(sub = null, detail = null))
            },
        )
        subs.forEach { (sub, count) ->
            val selected = current == sub
            chips.add(
                ChipSpec("$sub $count", selected) {
                    onFilterSelected(bar.selected.copy(sub = if (selected) null else sub, detail = null))
                },
            )
        }
        render(subRow, chips)
        bindDetails(bar)
    }

    /** Third row, when a sub-filter is picked: what is inside it (the senders, or the kind of notification). */
    private fun bindDetails(bar: MessageListViewItem.CategoryBar) {
        val sub = bar.selected.sub
        val details = bar.detailCounts.toMutableList()
        val current = bar.selected.detail
        if (current != null && details.none { it.first == current }) details.add(current to 0)
        if (sub == null || details.size < 2) {
            detailScroll.visibility = View.GONE
            return
        }
        detailScroll.visibility = View.VISIBLE
        val chips = mutableListOf<ChipSpec>()
        chips.add(
            ChipSpec("Tout « $sub » ${details.sumOf { it.second }}", current == null) {
                onFilterSelected(bar.selected.copy(detail = null))
            },
        )
        details.forEach { (detail, count) ->
            val selected = current == detail
            chips.add(
                ChipSpec("$detail $count", selected) {
                    onFilterSelected(bar.selected.copy(detail = if (selected) null else detail))
                },
            )
        }
        render(detailRow, chips)
    }

    /** What a chip shows. */
    private class ChipSpec(
        val text: String,
        val selected: Boolean,
        val checkable: Boolean = true,
        val onClick: () -> Unit,
    )

    /** Shows [specs] in [target], keeping the chips already there: making them all again caused a visible stutter. */
    private fun render(target: LinearLayout, specs: List<ChipSpec>) {
        specs.forEachIndexed { index, spec ->
            val chip = target.getChildAt(index) as? Chip ?: newChip(target.context).also { target.addView(it) }
            if (chip.text.toString() != spec.text) chip.text = spec.text
            if (chip.isCheckable != spec.checkable) {
                chip.isChecked = false
                chip.isCheckable = spec.checkable
            }
            if (chip.isChecked != spec.selected) chip.isChecked = spec.selected
            chip.setOnClickListener { spec.onClick() }
        }
        if (target.childCount > specs.size) target.removeViews(specs.size, target.childCount - specs.size)
    }

    private fun showRules(context: Context) {
        val store = MailRulesStore(context)
        val input = EditText(context).apply {
            setText(store.text)
            hint = "banque postale = Banque et factures\n" +
                "de:edf & objet:echeance = Banque et factures / Électricité\n" +
                "colissimo | chronopost = Colis\n" +
                "de:amazon & sauf objet:livre = Promos / Amazon\n" +
                "de:paypal & objet:leboncoin = Banque et factures / Paiements / Leboncoin"
            minLines = 7
            setPadding(48, 24, 48, 24)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Mes règles de tri")
            .setMessage(
                "Une règle par ligne : condition = catégorie, condition = catégorie / sous-filtre, ou " +
                    "condition = catégorie / sous-filtre / sous-sous-filtre (créés s'ils n'existent pas).\n" +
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
        val paused = MailAi.pausedProgress()
        val ready = MailAi.isModelReady
        val status = buildString {
            append(
                "Une IA (Gemma, de Google) range tes mails dans les catégories et les sous-filtres. " +
                    "Elle tourne entièrement sur ton téléphone : rien n'est envoyé sur Internet. " +
                    "Elle lit l'expéditeur, l'objet et le début du texte de chaque mail. " +
                    "Tes règles passent toujours avant elle.\n\n",
            )
            when {
                progress != null -> append(
                    "Téléchargement du modèle en cours (Wi-Fi seulement). Tu peux fermer l'appli : " +
                        "il continue, et s'il est coupé il reprend là où il s'est arrêté.",
                )
                paused != null -> append(
                    "Téléchargement en pause à $paused %. Il reprend là où il s'est arrêté, " +
                        "sans tout recommencer.",
                )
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
        if (progress != null) dialog.setView(downloadView(context))
        when {
            progress != null -> dialog.setPositiveButton("OK", null)
            paused != null -> dialog
                .setPositiveButton("Reprendre") { _, _ ->
                    MailAi.startDownload()
                    showAi(context)
                }
                .setNegativeButton("Annuler", null)
                .setNeutralButton("Abandonner") { _, _ ->
                    MailAi.deleteModel()
                    onRulesChanged()
                }
            !ready -> dialog
                .setPositiveButton("Télécharger") { _, _ ->
                    MailAi.enabled = true
                    MailAi.startDownload()
                    showAi(context)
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

    /** A progress bar that follows the download of the model, refreshed every second while it is shown. */
    private fun downloadView(context: Context): View {
        val label = TextView(context)
        val bar = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(64, 16, 64, 0)
            addView(bar)
            addView(label)
        }
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            private var shown = false
            private var ticks = 0

            override fun run() {
                if (box.isAttachedToWindow) shown = true
                if ((shown && !box.isAttachedToWindow) || ticks++ > 3_600) return
                val percent = MailAi.downloadProgress()
                when {
                    percent != null && MailAi.isWaitingWifi -> {
                        bar.progress = percent
                        label.text = "$percent % : en attente du Wi-Fi…"
                    }
                    percent != null -> {
                        bar.progress = percent
                        label.text = "$percent % sur environ 2,5 Go"
                    }
                    MailAi.isModelReady -> {
                        bar.progress = 100
                        label.text = "Téléchargé. L'IA commence à trier."
                        onRulesChanged()
                        return
                    }
                    else -> {
                        label.text = MailAi.lastError.ifBlank { "Téléchargement arrêté." }
                        onRulesChanged()
                        return
                    }
                }
                handler.postDelayed(this, 1_000)
            }
        }
        handler.post(tick)
        return box
    }

    private fun showTrash(context: Context) {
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

    /** Nothing is ever deleted on its own: this is the only way out of the bin, and it asks first. */
    private fun confirmDeleteForGood(context: Context, entries: List<DeferredTrash.Entry>) {
        val count = entries.size
        MaterialAlertDialogBuilder(context)
            .setTitle("Supprimer définitivement $count mail${if (count > 1) "s" else ""} ?")
            .setMessage(
                "Ils partent dans la corbeille de ta boîte mail et ne pourront plus être restaurés depuis " +
                    "Mon Courrier.",
            )
            .setPositiveButton("Supprimer") { _, _ ->
                val controller = app.k9mail.legacy.di.DI.get(com.fsck.k9.controller.MessagingController::class.java)
                val ok = DeferredTrash.deleteForGood(entries.map { it.reference }, controller)
                if (ok) {
                    com.fsck.k9.ui.messagelist.ActionJournal.add(
                        context,
                        com.fsck.k9.ui.messagelist.ActionJournal.Kind.INFO,
                        "$count mails supprimés définitivement (à ta demande)",
                    )
                }
                android.widget.Toast.makeText(
                    context,
                    if (ok) "$count mail${if (count > 1) "s" else ""} supprimé${if (count > 1) "s" else ""}." else "La suppression n'a pas marché.",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun newChip(context: Context): Chip = Chip(context).apply {
        setChipDrawable(
            ChipDrawable.createFromAttributes(
                context,
                null,
                0,
                com.google.android.material.R.style.Widget_Material3_Chip_Filter,
            ),
        )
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
            val (detailScroll, detailRow) = scrollingRow(0, 12)
            detailScroll.visibility = View.GONE
            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                addView(scroll)
                addView(subScroll)
                addView(detailScroll)
            }
            return CategoryBarViewHolder(
                root, row, subScroll, subRow, detailScroll, detailRow, onFilterSelected, onRulesChanged,
            )
        }
    }
}
