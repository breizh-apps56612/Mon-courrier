package com.fsck.k9.ui.messagelist

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable

/**
 * The three AI actions of a mail, as buttons right under its subject: « Résumer », « Qui est-ce ? » and
 * « Répondre ». Any mail screen can use it: give it an empty horizontal [LinearLayout] and the three actions.
 */
object AiMailActions {
    class Actions(
        val onSummary: () -> Unit,
        val onWhoIsIt: () -> Unit,
        val onReply: () -> Unit,
    )

    /** Fills [row] (and shows [container], the view around it) with the three buttons. */
    fun bind(container: View, row: LinearLayout, actions: Actions) {
        val buttons = listOf(
            "✨ Résumer" to actions.onSummary,
            "🔎 Qui est-ce ?" to actions.onWhoIsIt,
            "✍️ Répondre avec l'IA" to actions.onReply,
        )
        row.removeAllViews()
        buttons.forEach { (label, action) ->
            row.addView(
                Chip(row.context).apply {
                    setChipDrawable(
                        ChipDrawable.createFromAttributes(
                            row.context,
                            null,
                            0,
                            com.google.android.material.R.style.Widget_Material3_Chip_Assist,
                        ),
                    )
                    text = label
                    contentDescription = label.substringAfter(' ')
                    setOnClickListener { action() }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { marginEnd = (8 * resources.displayMetrics.density).toInt() }
                },
            )
        }
        container.visibility = View.VISIBLE
    }
}
