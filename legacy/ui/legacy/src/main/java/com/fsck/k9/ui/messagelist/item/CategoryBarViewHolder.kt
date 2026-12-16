package com.fsck.k9.ui.messagelist.item

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.fsck.k9.ui.messagelist.MailCategory
import com.fsck.k9.ui.messagelist.MailFilter
import com.fsck.k9.ui.messagelist.MailRulesStore
import com.fsck.k9.ui.messagelist.MessageListViewItem
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** The row of chips at the top of the list: all, unread, one chip for each category, and the rules. */
class CategoryBarViewHolder private constructor(
    private val scroll: HorizontalScrollView,
    private val row: LinearLayout,
    private val onFilterSelected: (MailFilter) -> Unit,
    private val onRulesChanged: () -> Unit,
) : MessageListViewHolder(scroll) {

    fun bind(bar: MessageListViewItem.CategoryBar) {
        row.removeAllViews()
        val context = row.context
        row.addView(chip(context, "Tout", bar.selected.isAll) { onFilterSelected(MailFilter()) })
        row.addView(
            chip(context, "Non lus ${bar.unreadCount}", bar.selected.unreadOnly) {
                onFilterSelected(MailFilter(unreadOnly = !bar.selected.unreadOnly, category = bar.selected.category))
            },
        )
        MailCategory.entries.forEach { category ->
            val count = bar.counts[category] ?: 0
            val selected = bar.selected.category == category
            if (count > 0 || selected) {
                row.addView(
                    chip(context, "${category.label} $count", selected) {
                        onFilterSelected(
                            MailFilter(
                                unreadOnly = bar.selected.unreadOnly,
                                category = if (selected) null else category,
                            ),
                        )
                    },
                )
            }
        }
        row.addView(chip(context, "Règles", false, checkable = false) { showRules(context) })
    }

    private fun showRules(context: Context) {
        val store = MailRulesStore(context)
        val input = EditText(context).apply {
            setText(store.text)
            hint = "banque postale = Banque et factures\nlinkedin = Réseaux sociaux"
            minLines = 5
            setPadding(48, 24, 48, 24)
        }
        MaterialAlertDialogBuilder(context)
            .setTitle("Mes règles de tri")
            .setMessage(
                "Une règle par ligne : mot = catégorie. Le mot est cherché dans l'expéditeur et l'objet.\n" +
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
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(24, 12, 24, 12)
            }
            val scroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                addView(row)
            }
            return CategoryBarViewHolder(scroll, row, onFilterSelected, onRulesChanged)
        }
    }
}
