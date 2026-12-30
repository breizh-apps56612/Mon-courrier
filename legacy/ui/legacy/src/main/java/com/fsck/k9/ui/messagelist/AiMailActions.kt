package com.fsck.k9.ui.messagelist

import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipDrawable
import com.google.android.material.shape.CornerFamily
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

    // L'origami : une bande de papier par bouton, avec deux coins pliés. Les mêmes couleurs en clair et en sombre.
    private val PAPERS = listOf(0xFFBDE7DC.toInt(), 0xFFF7B3C8.toInt(), 0xFFF7BE38.toInt())
    private const val PAPER_INK = 0xFF14243A.toInt()
    private const val PAPER_FOLD = 10f

    private fun Chip.foldLikePaper(paper: Int, density: Float) {
        val fold = PAPER_FOLD * density
        shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setTopLeftCorner(CornerFamily.CUT, fold)
            .setBottomRightCorner(CornerFamily.CUT, fold)
            .build()
        chipBackgroundColor = ColorStateList.valueOf(paper)
        chipStrokeWidth = 0f
        chipIconTint = ColorStateList.valueOf(PAPER_INK)
        setTextColor(PAPER_INK)
    }

    /** Fills [row] (and shows [container], the view around it) with the three buttons. */
    fun bind(container: View, row: LinearLayout, actions: Actions) {
        // Icône dessinée pour chaque thème (trait épais et angles droits pour Casiers, fin et arrondi sinon),
        // teintée avec la couleur principale du jeu de couleurs choisi.
        val look = LookStore.look
        val prefix = if (look.isSquare) "look_casiers_ia_" else "look_unparun_ia_"
        val corner = if (look.isSquare) 0f else 18f
        val buttons = listOf(
            Triple("Résumer", "resumer", actions.onSummary) to "✨",
            Triple("Qui est-ce ?", "qui", actions.onWhoIsIt) to "🔎",
            Triple("Répondre avec l'IA", "repondre", actions.onReply) to "✍️",
        )
        val context = row.context
        val density = context.resources.displayMetrics.density
        val primary = TypedValue().let { value ->
            if (context.theme.resolveAttribute(androidx.appcompat.R.attr.colorPrimary, value, true)) value.data else null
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
                    if (look == Look.ORIGAMI) foldLikePaper(PAPERS[row.childCount % PAPERS.size], density)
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
