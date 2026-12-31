package com.fsck.k9.ui.messagelist

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.MenuItemCompat
import androidx.core.view.WindowCompat
import androidx.core.view.children
import androidx.core.view.updatePadding
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.ui.R
import com.google.android.material.appbar.AppBarLayout
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.lookCorners
import net.thunderbird.feature.navigation.drawer.api.look.lookMainButton
import net.thunderbird.feature.navigation.drawer.api.look.mainButton

private const val TITLE_SP = 26f
private const val TITLE_WEIGHT = 800
private const val FIELD_WEIGHT = 600
private const val BODY_SP = 18f
private const val SHEET_RADIUS_DP = 28
private const val BODY_PADDING_DP = 20
private const val ROW_INSET_DP = 8
private const val LIGHT = 0.5f
private const val SEND_WEIGHT = 1.6f
private val rule = 4.dp

/**
 * The writing screen of the looks Casiers and Un par un. The official fields stay in place: they are only dressed, and
 * « Envoyer » and « Plus tard » are moved to a bar at the bottom, above the keyboard.
 */
internal class LookWrite private constructor(
    private val activity: AppCompatActivity,
    private val colors: LookColors,
    private val header: LookPair,
    private val onSend: Runnable,
    private val onLater: Runnable,
) {
    private val isCasiers = LookStore.look.isSquare

    /** Called each time the top bar is prepared: only the AI button, the attachment button and the ⋮ menu stay in it. */
    fun onMenu(menu: Menu) {
        menu.findItem(R.id.send)?.isVisible = false
        menu.findItem(R.id.send_later)?.isVisible = false
        val tint = ColorStateList.valueOf(header.content.toArgb())
        menu.findItem(R.id.add_attachment)?.let { MenuItemCompat.setIconTintList(it, tint) }
        menu.findItem(R.id.writing_help)?.let { MenuItemCompat.setIconTintList(it, tint) }
    }

    private fun dress() {
        val content = activity.findViewById<LinearLayout>(R.id.content_container)
        dressTopBar()
        content.setBackgroundColor((if (isCasiers) colors.fill else colors.card).toArgb())

        val subject = activity.findViewById<TextView>(R.id.subject)
        val body = activity.findViewById<TextView>(R.id.message_content)
        val subjectRow = subject.parent as View
        val column = subjectRow.parent as View
        val sheet = column.parent as View
        val density = activity.resources.displayMetrics.density
        // Sous les coins arrondis, le fond de l'écran doit se voir.
        sheet.setBackgroundColor(colors.bg.toArgb())
        val paper = (if (isCasiers) colors.bg else colors.card).toArgb()
        column.background = GradientDrawable().apply {
            setColor(paper)
            if (!isCasiers && LookStore.look != Look.ORIGAMI) {
                val radius = SHEET_RADIUS_DP * density
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
        }
        val inset = (ROW_INSET_DP * density).toInt()
        (activity.findViewById<View>(R.id.to_wrapper).parent as View).apply {
            background = null
            updatePadding(left = inset, right = inset, top = if (isCasiers) 0 else inset)
        }
        subjectRow.background = null
        subjectRow.updatePadding(left = inset, right = inset)

        subject.setTextColor(colors.ink.toArgb())
        subject.setHintTextColor(colors.soft.toArgb())
        subject.useLookFont(FIELD_WEIGHT)
        body.setTextColor(colors.ink.toArgb())
        body.setHintTextColor(colors.soft.toArgb())
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, BODY_SP)
        val side = (BODY_PADDING_DP * density).toInt()
        body.updatePadding(left = side, right = side, top = side)

        content.addView(
            ComposeView(activity).apply { setContent { if (isCasiers) CasiersBar() else UnParUnBar() } },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
    }

    private fun dressTopBar() {
        activity.findViewById<AppBarLayout>(R.id.app_bar_layout).setBackgroundColor(header.background.toArgb())
        val toolbar = activity.findViewById<Toolbar>(com.fsck.k9.ui.base.R.id.toolbar)
        val content = header.content.toArgb()
        val tint = ColorStateList.valueOf(content)
        toolbar.setBackgroundColor(header.background.toArgb())
        toolbar.setTitleTextColor(content)
        toolbar.children.filterIsInstance<TextView>().firstOrNull()?.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE_SP)
            useLookFont(TITLE_WEIGHT)
        }
        toolbar.navigationIcon = toolbar.navigationIcon?.mutate()?.apply { setTintList(tint) }
        toolbar.overflowIcon = toolbar.overflowIcon?.mutate()?.apply { setTintList(tint) }
        val bottom = if (isCasiers) colors.fill else colors.card
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = header.background.luminance() > LIGHT
            isAppearanceLightNavigationBars = bottom.luminance() > LIGHT
        }
    }

    @Composable
    private fun CasiersBar() {
        Row(
            modifier = Modifier.fillMaxWidth().background(colors.rule).padding(top = rule),
            horizontalArrangement = Arrangement.spacedBy(rule),
        ) {
            Row(
                modifier = Modifier
                    .weight(SEND_WEIGHT)
                    .background(header.background)
                    .clickable { onSend.run() }
                    .height(64.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(LookIcons.Send, header.content, 22.dp)
                Spacer(Modifier.width(10.dp))
                LookText("Envoyer", header.content, size = 17, weight = FontWeight.Bold, maxLines = 1)
            }
            Row(
                modifier = Modifier.weight(1f).background(colors.fill).clickable { onLater.run() }.height(64.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(LookIcons.Clock, colors.ink, 22.dp)
                Spacer(Modifier.width(10.dp))
                LookText("Plus tard", colors.ink, weight = FontWeight.Bold, maxLines = 1)
            }
        }
    }

    @Composable
    private fun UnParUnBar() {
        Row(
            modifier = Modifier.fillMaxWidth().background(colors.card).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(lookMainButton(18.dp))
                    .background(colors.mainButton.background)
                    .clickable { onSend.run() }
                    .heightIn(min = 56.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(LookIcons.Send, colors.mainButton.content, 22.dp)
                Spacer(Modifier.width(10.dp))
                LookText("Envoyer", colors.mainButton.content, size = 17, weight = FontWeight.Bold, maxLines = 1)
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(lookCorners(18.dp))
                    .background(if (colors.fill == colors.card) colors.bg else colors.fill)
                    .clickable { onLater.run() },
                contentAlignment = Alignment.Center,
            ) {
                LookIcon(LookIcons.Clock, colors.ink, 24.dp, "Envoyer plus tard")
            }
        }
    }

    companion object {
        /** Dresses the writing screen. Returns `null` with the classic look. [answered] is the mail replied to, if any. */
        @JvmStatic
        fun attach(
            activity: AppCompatActivity,
            answered: MessageReference?,
            isDark: Boolean,
            onSend: Runnable,
            onLater: Runnable,
        ): LookWrite? {
            val palette = LookStore.palette ?: return null
            val colors = if (isDark) palette.dark else palette.light
            val header = if (LookStore.look.isSquare) {
                val category = answered?.let(LookHome::find)?.sort?.category ?: MailCategory.PEOPLE
                colors.category(category.name)
            } else {
                LookPair(colors.bg, colors.ink)
            }
            return LookWrite(activity, colors, header, onSend, onLater).apply { dress() }
        }
    }
}
