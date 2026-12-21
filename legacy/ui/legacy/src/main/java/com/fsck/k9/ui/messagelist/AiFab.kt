package com.fsck.k9.ui.messagelist

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import com.fsck.k9.ui.R

/**
 * Bouton flottant en bas à gauche de la boîte de réception.
 * Un appui ouvre l'assistant (le chat). Un appui long ouvre « L'IA en direct ».
 */
internal object AiFab {
    fun setup(root: View) {
        val fab = root.findViewById<View>(R.id.ai_fab) ?: return
        val context = root.context
        fab.setOnClickListener {
            context.startActivity(Intent(context, AssistantActivity::class.java))
        }
        fab.setOnLongClickListener {
            Toast.makeText(context, "L'IA en direct", Toast.LENGTH_SHORT).show()
            context.startActivity(Intent(context, AiLiveActivity::class.java))
            true
        }
        ViewCompat.setOnApplyWindowInsetsListener(fab) { v, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val margin = v.resources.getDimensionPixelSize(R.dimen.floatingActionButtonMargin)
            v.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                leftMargin = margin + insets.left
                bottomMargin = margin + insets.bottom
            }
            windowInsets
        }
    }
}
