package com.fsck.k9.ui.messagelist.item

import android.content.Context
import android.graphics.Typeface
import android.util.TypedValue
import android.view.ViewGroup
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.color.MaterialColors
import com.google.android.material.textview.MaterialTextView

/** A small title such as "Aujourd'hui" or "Hier" above the mails of that day. */
class DayHeaderViewHolder private constructor(
    private val title: MaterialTextView,
) : MessageListViewHolder(title) {

    fun bind(label: String) {
        title.text = label
    }

    companion object {
        fun create(context: Context): DayHeaderViewHolder {
            val density = context.resources.displayMetrics.density
            val title = MaterialTextView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                setPadding((18 * density).toInt(), (14 * density).toInt(), (18 * density).toInt(), (4 * density).toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(
                    MaterialColors.getColor(this, com.google.android.material.R.attr.colorPrimary),
                )
            }
            return DayHeaderViewHolder(title)
        }
    }
}
