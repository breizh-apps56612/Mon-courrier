package com.fsck.k9.ui.messagelist

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.mailstore.LocalMessage
import com.fsck.k9.message.html.HtmlConverter
import com.fsck.k9.ui.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.thunderbird.feature.navigation.drawer.api.look.FoldedFigure
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookIcon
import net.thunderbird.feature.navigation.drawer.api.look.LookIcons
import net.thunderbird.feature.navigation.drawer.api.look.LookPair
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.categoryShade
import net.thunderbird.feature.navigation.drawer.api.look.foldedShade
import net.thunderbird.feature.navigation.drawer.api.look.fontResource
import net.thunderbird.feature.navigation.drawer.api.look.lookCorners
import net.thunderbird.feature.navigation.drawer.api.look.lookMainButton
import net.thunderbird.feature.navigation.drawer.api.look.mainButton

private const val SUBJECT_SP = 30f
private const val SENDER_SP = 17f
private const val SHEET_RADIUS_DP = 28
private const val EXTRA_BOLD = 800
private const val SEMI_BOLD = 650
private const val BOLD_FROM = 600
private const val REPLY_WEIGHT = 1.6f
private val rule = 4.dp

/** What the buttons under a mail do. [trash] is only used when the mail cannot go to « À supprimer ». */
internal class LookReadActions(
    val reply: () -> Unit,
    val archive: () -> Unit,
    val later: () -> Unit,
    val trash: () -> Unit,
    val leave: () -> Unit,
)

/**
 * The reading screen of the looks Casiers and Un par un. The official views stay in place and keep working: they are
 * only dressed, and a bar with the main actions is added under the mail.
 */
internal class LookRead private constructor(
    private val fragment: Fragment,
    private val reference: MessageReference,
    private val colors: LookColors,
    private val actions: LookReadActions,
) {
    private val isCasiers = LookStore.look.isSquare
    private val isOrigami = LookStore.look == Look.ORIGAMI
    private var sort: MailSort? by mutableStateOf(null)
    private var facts: List<Pair<String, String>> by mutableStateOf(emptyList())

    private val pair: LookPair
        get() = sort?.let { colors.category(it.category.name) } ?: LookPair(colors.night, colors.onNight)

    /** Called when the sender and the subject are known: finds the category, which gives the colour of the screen. */
    fun onMessage(message: LocalMessage) {
        val sender = message.from?.firstOrNull()
        sort = LookHome.find(reference)?.sort ?: MailSorter.sort(
            sender = sender?.address.orEmpty(),
            name = sender?.personal.orEmpty(),
            subject = message.subject.orEmpty(),
            rules = MailRulesStore(fragment.requireContext()).rules(),
            preview = message.preview.orEmpty(),
        )
    }

    /** Called with the text of the mail: shows the amounts and the tracking numbers of invoices and parcels. */
    fun onBody(html: String?) {
        val category = sort?.category
        if (html == null || (category != MailCategory.BANK && category != MailCategory.PARCELS)) return
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            facts = withContext(Dispatchers.Default) {
                MailFacts.find(HtmlConverter.htmlToText(html)).map { fact ->
                    fact.substringBefore(" : ") to fact.substringAfter(" : ")
                }
            }
        }
    }

    /** Called each time the top bar is prepared for this mail: colours it and leaves in it what the bar below lacks. */
    fun onMenu(menu: Menu) {
        menu.findItem(R.id.delete)?.isVisible = false
        menu.findItem(R.id.archive)?.isVisible = false
        val path = sort?.let { sort ->
            listOf(sort.category.label, sort.sub, sort.detail).filter { it.isNotBlank() }.joinToString(" › ")
        }.orEmpty()
        val bars = when {
            isCasiers -> LookBars(pair.background, colors.fill)
            isOrigami -> LookBars(pair.background, colors.card)
            else -> LookBars(colors.bg, colors.card)
        }
        LookHome.applyReadBars(
            activity = fragment.requireActivity(),
            bars = bars,
            content = if (isCasiers || isOrigami) pair.content else colors.ink,
            title = path,
            menu = menu,
        )
    }

    private fun trash() {
        val mail = LookHome.find(reference)
        if (mail == null) {
            actions.trash()
        } else {
            actions.leave()
            LookHome.trash(mail)
        }
    }

    private fun decide(action: () -> Unit) {
        LookKept.remove(reference.toIdentityString())
        action()
    }

    private fun dress(root: ViewGroup) {
        val context = root.context
        val paper = if (isCasiers) colors.bg else colors.card
        root.setBackgroundColor(colors.bg.toArgb())
        val scroll = root.findViewById<ViewGroup>(R.id.message_scrollview)
        scroll.getChildAt(0).background = GradientDrawable().apply {
            setColor(paper.toArgb())
            if (!isCasiers && !isOrigami) {
                val radius = context.px(SHEET_RADIUS_DP).toFloat()
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
        }
        scroll.setBackgroundColor(colors.bg.toArgb())

        root.findViewById<TextView>(R.id.subject).apply {
            textSize = SUBJECT_SP
            setTextColor(colors.ink.toArgb())
            useLookFont(EXTRA_BOLD)
            updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = context.px(20) }
        }
        root.findViewById<TextView>(R.id.from).apply {
            textSize = SENDER_SP
            setTextColor(colors.ink.toArgb())
            useLookFont(SEMI_BOLD)
            updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = context.px(20) }
        }
        root.findViewById<TextView>(R.id.date).setTextColor(colors.soft.toArgb())
        // La photo et la petite flèche « répondre » n'ont pas leur place ici : la barre du bas répond.
        root.findViewById<View>(R.id.contact_picture).fold()
        root.findViewById<View>(R.id.menu_primary_action).fold()
        root.findViewById<View>(R.id.recipients).updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart = context.px(20)
        }

        root.findViewById<View>(R.id.ai_mail_actions)?.updatePadding(left = context.px(20), right = context.px(20))
        val attachmentPaper = (if (isCasiers) colors.fill else colors.bg).toArgb()
        root.findViewById<View>(R.id.attachment_summary_container).apply {
            background = GradientDrawable().apply {
                setColor(attachmentPaper)
                if (!isCasiers && !isOrigami) cornerRadius = context.px(20).toFloat()
            }
            updatePadding(top = context.px(14), bottom = context.px(14))
            updateLayoutParams<ViewGroup.MarginLayoutParams> {
                setMargins(context.px(20), context.px(4), context.px(20), context.px(12))
            }
        }

        val header = root.findViewById<LinearLayout>(R.id.header_container)
        val factsIndex = header.indexOfChild(root.findViewById(R.id.attachment_summary_container))
        header.addView(composeView(context) { Facts() }, factsIndex, wide())
        if (isOrigami) header.addView(composeView(context) { FoldedBand() }, 0, wide())
        root.addView(composeView(context) { ActionBar() }, wide())
    }

    /** L'origami: the paper of the category under the top bar, with its folded figure. */
    @Composable
    private fun FoldedBand() {
        val category = sort?.category
        val shade = colors.categoryShade(category?.name)
        Box(
            modifier = Modifier
                .padding(bottom = 14.dp)
                .fillMaxWidth()
                .height(92.dp)
                .background(pair.background)
                .foldedShade(shade)
                .padding(end = 34.dp, bottom = 6.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            FoldedFigure(category.figure(), 86.dp)
        }
    }

    @Composable
    private fun Facts() {
        if (facts.isEmpty()) return
        if (isCasiers) {
            Column(Modifier.fillMaxWidth().background(colors.rule).padding(vertical = rule), Arrangement.spacedBy(rule)) {
                facts.forEach { (label, value) ->
                    Column(Modifier.fillMaxWidth().background(colors.fill).padding(horizontal = 20.dp, vertical = 12.dp)) {
                        Fact(label, value)
                    }
                }
            }
            return
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
                .clip(lookCorners(20.dp))
                .background(colors.bg)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            facts.forEach { (label, value) -> Column { Fact(label, value) } }
        }
    }

    @Composable
    private fun Fact(label: String, value: String) {
        LookText("$label dans ce mail", colors.soft, size = 14)
        LookText(value, colors.ink, size = 18, weight = FontWeight.Bold)
    }

    @Composable
    private fun ActionBar() {
        if (isCasiers) CasiersBar() else UnParUnBar()
    }

    @Composable
    private fun CasiersBar() {
        Row(
            modifier = Modifier.fillMaxWidth().background(colors.rule).padding(top = rule),
            horizontalArrangement = Arrangement.spacedBy(rule),
        ) {
            Row(
                modifier = Modifier
                    .weight(REPLY_WEIGHT)
                    .background(pair.background)
                    .clickable { decide(actions.reply) }
                    .height(68.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(LookIcons.Reply, pair.content, 22.dp)
                Spacer(Modifier.width(8.dp))
                LookText("Répondre", pair.content, weight = FontWeight.Bold, maxLines = 1)
            }
            CasiersButton("Archiver", LookIcons.Archive, Modifier.weight(1f)) { decide(actions.archive) }
            CasiersButton("Plus tard", LookIcons.Clock, Modifier.weight(1f), actions.later)
            CasiersButton("Jeter", LookIcons.Trash, Modifier.weight(1f)) { decide(::trash) }
        }
    }

    @Composable
    private fun CasiersButton(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
        Column(
            modifier = modifier.background(colors.fill).clickable(onClick = onClick).height(68.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            LookIcon(icon, colors.ink, 22.dp)
            Spacer(Modifier.height(3.dp))
            LookText(label, colors.ink, size = 13, weight = FontWeight.SemiBold, maxLines = 1)
        }
    }

    @Composable
    private fun UnParUnBar() {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.card)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(lookMainButton(18.dp))
                    .background(colors.mainButton.background)
                    .clickable { decide(actions.reply) }
                    .heightIn(min = 56.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LookIcon(LookIcons.Reply, colors.mainButton.content, 22.dp)
                Spacer(Modifier.width(8.dp))
                LookText("Répondre", colors.mainButton.content, size = 17, weight = FontWeight.Bold, maxLines = 1)
            }
            SquareButton("Archiver", LookIcons.Archive) { decide(actions.archive) }
            SquareButton("Plus tard", LookIcons.Clock, actions.later)
            SquareButton("Jeter", LookIcons.Trash) { decide(::trash) }
        }
    }

    @Composable
    private fun SquareButton(label: String, icon: ImageVector, onClick: () -> Unit) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(lookCorners(18.dp))
                .background(if (colors.fill == colors.card) colors.bg else colors.fill)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            LookIcon(icon, colors.ink, 24.dp, label)
        }
    }

    companion object {
        /** Dresses [root], the view of one mail. Returns `null` with the classic look and on tablets. */
        fun attach(
            fragment: Fragment,
            root: ViewGroup,
            reference: MessageReference,
            isDark: Boolean,
            actions: LookReadActions,
        ): LookRead? {
            val palette = LookStore.palette ?: return null
            // En vue partagée (tablette), la liste et le mail partagent la barre du haut : aspect d'origine.
            if (fragment.requireActivity().findViewById<View>(R.id.container) == null) return null
            val colors = if (isDark) palette.dark else palette.light
            return LookRead(fragment, reference, colors, actions).apply { dress(root) }
        }

        private fun wide() = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )

        private fun composeView(context: Context, content: @Composable () -> Unit) = ComposeView(context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent(content)
        }
    }
}

private fun Context.px(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

/** Hides a view that the official code shows again by itself: it keeps no room and cannot be touched. */
private fun View.fold() {
    alpha = 0f
    isEnabled = false
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    updateLayoutParams<ViewGroup.MarginLayoutParams> {
        width = 1
        setMargins(0, 0, 0, 0)
    }
}

/** Writes a text of an XML screen in the font of the look in use. */
internal fun TextView.useLookFont(weight: Int) {
    val bold = weight >= BOLD_FROM
    // Les polices variables ne sont lues qu'à partir d'Android 8.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
        setTypeface(Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        return
    }
    typeface = ResourcesCompat.getFont(context, LookStore.look.fontResource)
    fontVariationSettings = "'wght' $weight"
}
