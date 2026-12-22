package com.fsck.k9.ui.messagelist

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.content.res.ColorStateList
import android.util.TypedValue
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookStore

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
        // Icône dessinée pour chaque thème (trait épais et angles droits pour Casiers, fin et arrondi sinon),
        // teintée avec la couleur principale du jeu de couleurs choisi.
        val look = LookStore.look
        val prefix = if (look == Look.CASIERS) "look_casiers_ia_" else "look_unparun_ia_"
        val corner = if (look == Look.CASIERS) 0f else 18f
        val buttons = listOf(
            Triple("Résumer", "resumer", actions.onSummary) to "✨",
            Triple("Qui est-ce ?", "qui", actions.onWhoIsIt) to "🔎",
            Triple("Répondre avec l'IA", "repondre", actions.onReply) to "✍️",
        )
        val context = row.context
        val density = context.resources.displayMetrics.density
        val primary = TypedValue().let { value ->
            if (context.theme.resolveAttribute(com.google.android.material.R.attr.colorPrimary, value, true)) value.data else null
        }
        row.removeAllViews()
        buttons.forEach { (spec, emoji) ->
            val (label, icon, action) = spec
            @Suppress("DiscouragedApi") // Les icônes des thèmes arrivent à part : on les cherche par leur nom.
            val iconId = context.resources.getIdentifier(prefix + icon, "drawable", context.packageName)
            row.addView(
                Chip(context).apply {
                    setChipDrawable(
                        ChipDrawable.createFromAttributes(
                            context,
                            null,
                            0,
                            com.google.android.material.R.style.Widget_Material3_Chip_Assist,
                        ),
                    )
                    text = if (iconId != 0) label else "$emoji $label"
                    contentDescription = label
                    if (iconId != 0) {
                        setChipIconResource(iconId)
                        isChipIconVisible = true
                        primary?.let { chipIconTint = ColorStateList.valueOf(it) }
                    }
                    shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCornerSizes(corner * density).build()
                    setOnClickListener { action() }
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { marginEnd = (8 * density).toInt() }
                },
            )
        }
        container.visibility = View.VISIBLE
    }
}
