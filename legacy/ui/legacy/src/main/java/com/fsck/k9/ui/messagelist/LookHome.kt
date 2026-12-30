package com.fsck.k9.ui.messagelist

import android.app.Activity
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.Menu
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.MenuItemCompat
import androidx.core.view.WindowCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import app.k9mail.legacy.message.controller.MessageReference
import com.fsck.k9.controller.MessagingController
import com.fsck.k9.search.unifiedFolderRole
import com.fsck.k9.ui.R
import com.google.android.material.appbar.AppBarLayout
import java.lang.ref.WeakReference
import kotlinx.coroutines.delay
import net.thunderbird.core.android.account.LegacyAccountManager
import net.thunderbird.core.ui.theme.api.FeatureThemeProvider
import net.thunderbird.feature.mail.folder.FolderRole
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookNav
import net.thunderbird.feature.navigation.drawer.api.look.LookPage
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.LookText
import net.thunderbird.feature.navigation.drawer.api.look.currentLookColors
import net.thunderbird.feature.navigation.drawer.api.look.pleatShape
import net.thunderbird.feature.search.legacy.LocalMessageSearch
import org.koin.java.KoinJavaComponent.getKoin

private const val NOTICE_MS = 6_000L
private const val LIGHT_BACKGROUND = 0.5f
private const val READ_TITLE_SP = 16f
private const val READ_TITLE_WEIGHT = 650

/** Colours of the strips under the status bar and the navigation bar, so that a screen fills the whole phone. */
internal data class LookBars(val top: Color, val bottom: Color)

/**
 * The home screens of the looks Casiers and Un par un. They cover the mail list of the inbox, which stays loaded
 * underneath and is shown again for the other folders, with the classic look, or to pick several mails.
 */
internal object LookHome {
    private const val ABOVE_BUTTONS_DP = 16f

    private var host: WeakReference<Fragment>? = null
    private var isListVisible: Boolean by mutableStateOf(true)

    // Le fond d'origine de la barre du haut, pour le remettre.
    private var appBar: WeakReference<AppBarLayout>? = null
    private var appBarBackground: Drawable? = null
    private var titleColors: ColorStateList? = null
    private var titleSize = 0f
    private var titleTypeface: Typeface? = null
    private var toolbarBackground: Drawable? = null
    private var overflowIcon: Drawable? = null
    private var isReadBar = false

    private var adapter: WeakReference<MessageListAdapter>? = null
    private var actions: WeakReference<LookActions>? = null

    /** Called by the message list fragment when its view is ready. */
    fun <T> attach(
        fragment: T,
        root: View,
        adapter: MessageListAdapter,
        themeProvider: FeatureThemeProvider,
    ) where T : Fragment, T : MessageListFragmentBridgeContract, T : MessageListItemActionListener {
        val activity = fragment.requireActivity()
        val isThread = fragment.arguments?.getBoolean(MessageListFragmentBridgeContract.ARG_IS_THREAD_DISPLAY) == true
        // En vue partagée (tablette), la liste et le mail sont côte à côte : pas de place pour ces écrans.
        val isSplitView = activity.findViewById<View>(R.id.container) == null
        if (isThread || isSplitView || root !is CoordinatorLayout || !isInbox(fragment.localSearch)) {
            host = null
            if (!isThread) LookNav.page = LookPage.Home
            applyBars(activity, null)
            return
        }

        host = WeakReference(fragment)
        LookNav.openBin = { DeferredTrashDialog.show(activity) }
        val actions = LookActions(activity, fragment, fragment, getKoin().get<MessagingController>())
        this.adapter = WeakReference(adapter)
        this.actions = WeakReference(actions)
        val view = ComposeView(root.context).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            elevation = ABOVE_BUTTONS_DP * resources.displayMetrics.density
            outlineProvider = null
            isVisible = isShowing()
        }
        root.addView(
            view,
            CoordinatorLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        view.setContent {
            themeProvider.WithTheme {
                LookHomeContent(adapter, actions, onBars = { bars ->
                    view.isVisible = bars != null
                    root.children.filter { it !== view }.forEach {
                        it.importantForAccessibility = if (bars == null) {
                            View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                        } else {
                            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        }
                    }
                    if (host?.get() === fragment) applyBars(activity, bars.takeIf { isListVisible })
                })
            }
        }
    }

    /** Called by the main screen when it shows the mail list ([visible]) or a mail. */
    fun onListVisible(activity: Activity, visible: Boolean) {
        isListVisible = visible
        val palette = LookStore.palette
        val isSplitView = activity.findViewById<View>(R.id.container) == null
        if (visible) {
            if (host?.get()?.isAdded != true || !isShowing()) applyBars(activity, null)
        } else if (palette == null || isSplitView) {
            applyBars(activity, null)
        } else {
            // Couleurs neutres, le temps que le mail donne sa catégorie.
            val colors = if (isNight(activity)) palette.dark else palette.light
            applyReadBars(activity, LookBars(colors.bg, colors.bg), colors.ink, title = "", menu = null)
        }
    }

    /** The mail of the inbox behind [reference], if the inbox is loaded. */
    fun find(reference: MessageReference): LookMail? {
        if (host?.get()?.isAdded != true) return null
        val sorted = adapter?.get()?.sorted ?: return null
        val item = sorted.items.firstOrNull { it.messageReference == reference } ?: return null
        return sorted.sorts[item.uniqueId]?.let { LookMail(item, it) }
    }

    /** Puts a mail in « À supprimer », with « Annuler » on the home screen. */
    fun trash(mail: LookMail) {
        actions?.get()?.trash(mail)
    }

    /** The back gesture: returns to the home screen. False when the home screen is already there. */
    fun onBack(): Boolean {
        if (host?.get()?.isAdded != true || LookStore.look == Look.CLASSIC || LookNav.page == LookPage.Home) return false
        LookNav.page = LookPage.Home
        return true
    }

    private fun isShowing() = LookStore.look != Look.CLASSIC && LookNav.page != LookPage.FullList

    private fun isInbox(search: LocalMessageSearch): Boolean {
        if (search.isManualSearch) return false
        if (search.unifiedFolderRole == FolderRole.INBOX) return true
        val accountId = search.accountIds.singleOrNull() ?: return false
        val folderId = search.folderIds.singleOrNull() ?: return false
        return getKoin().get<LegacyAccountManager>().findById(accountId)?.inboxFolderId == folderId
    }

    @Composable
    private fun LookHomeContent(adapter: MessageListAdapter, actions: LookActions, onBars: (LookBars?) -> Unit) {
        val colors = currentLookColors()
        if (colors == null || !isShowing()) {
            LaunchedEffect(Unit) { onBars(null) }
            return
        }
        val sorted = adapter.sorted
        val inbox = remember(sorted, actions.gone) { sorted?.let { LookInbox(it, actions.gone) } }
        val page = LookNav.page
        val bars = homeBars(page, colors)
        LaunchedEffect(bars, isListVisible) { onBars(bars) }
        LaunchedEffect(sorted) { LookNav.binCount = DeferredTrash.count }
        RefreshUnsubscribeProposals(LocalContext.current, sorted?.items?.size ?: 0)

        Box(Modifier.fillMaxSize().background(colors.bg)) {
            when {
                LookStore.look == Look.CASIERS -> CasiersScreen(inbox, page, colors, actions)
                LookStore.look == Look.UN_PAR_UN -> UnParUnScreen(inbox, page, colors, actions)
                else -> MoreLooksScreen(inbox, page, colors, actions)
            }
            NoticeBar(actions, colors, Modifier.align(Alignment.BottomCenter))
        }
    }

    /** Colours the top bar while a mail is read. [content] is the colour of its title and icons. */
    fun applyReadBars(activity: Activity, bars: LookBars, content: Color, title: String, menu: Menu?) {
        if (isListVisible) return
        applyBars(activity, bars)
        val toolbar = activity.findViewById<Toolbar>(R.id.toolbar) ?: return
        val titleView = activity.findViewById<TextView>(R.id.toolbarTitle) ?: return
        if (!isReadBar) {
            isReadBar = true
            titleColors = titleView.textColors
            titleSize = titleView.textSize
            titleTypeface = titleView.typeface
            toolbarBackground = toolbar.background
            overflowIcon = toolbar.overflowIcon
        }
        val tint = ColorStateList.valueOf(content.toArgb())
        toolbar.isVisible = true
        // Son propre fond cacherait la couleur donnée à la barre.
        toolbar.background = null
        toolbar.navigationIcon = toolbar.navigationIcon?.mutate()?.apply { setTintList(tint) }
        toolbar.overflowIcon = overflowIcon?.constantState?.newDrawable(activity.resources)?.mutate()?.apply {
            setTintList(tint)
        }
        menu?.children?.forEach { MenuItemCompat.setIconTintList(it, tint) }
        titleView.text = title
        titleView.setTextColor(tint)
        titleView.textSize = READ_TITLE_SP
        titleView.useLookFont(READ_TITLE_WEIGHT)
    }

    private fun resetReadBar(activity: Activity) {
        if (!isReadBar) return
        isReadBar = false
        activity.findViewById<Toolbar>(R.id.toolbar)?.let {
            it.overflowIcon = overflowIcon
            it.background = toolbarBackground
        }
        activity.findViewById<TextView>(R.id.toolbarTitle)?.apply {
            titleColors?.let(::setTextColor)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, titleSize)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) fontVariationSettings = null
            typeface = titleTypeface
        }
    }

    private fun isNight(activity: Activity) =
        activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** Fills the strips behind the status and navigation bars, or puts the normal top bar back ([bars] = `null`). */
    private fun applyBars(activity: Activity, bars: LookBars?) {
        val appBar = activity.findViewById<AppBarLayout>(R.id.app_bar_layout) ?: return
        val toolbar = activity.findViewById<View>(R.id.toolbar) ?: return
        val container = activity.findViewById<View>(R.id.content_container) ?: return
        if (this.appBar?.get() !== appBar) {
            this.appBar = WeakReference(appBar)
            appBarBackground = appBar.background
            // Nouvel écran : sa barre du haut est encore celle d'origine.
            isReadBar = false
        }
        if (bars == null || isListVisible) resetReadBar(activity)
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (bars != null) {
            toolbar.isVisible = false
            appBar.setBackgroundColor(bars.top.toArgb())
            container.setBackgroundColor(bars.bottom.toArgb())
            controller.isAppearanceLightStatusBars = bars.top.luminance() > LIGHT_BACKGROUND
            controller.isAppearanceLightNavigationBars = bars.bottom.luminance() > LIGHT_BACKGROUND
        } else {
            val isNight = isNight(activity)
            toolbar.isVisible = true
            appBar.background = appBarBackground
            container.background = null
            controller.isAppearanceLightStatusBars = !isNight
            controller.isAppearanceLightNavigationBars = !isNight
        }
    }
}

/** « Archivé », « Mis dans À supprimer »… with an undo when there is one. */
@Composable
private fun NoticeBar(actions: LookActions, colors: LookColors, modifier: Modifier = Modifier) {
    val notice = actions.notice ?: return
    LaunchedEffect(notice) {
        delay(NOTICE_MS)
        actions.notice = null
    }
    val background = if (colors.isDark) colors.ink else colors.night
    val content = if (colors.isDark) colors.bg else colors.onNight
    Row(
        modifier = modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 88.dp)
            .fillMaxWidth()
            .clip(if (LookStore.look == Look.ORIGAMI) pleatShape(0) else RoundedCornerShape(if (LookStore.look.isSquare) 0.dp else 18.dp))
            .background(background)
            .heightIn(min = 52.dp)
            .padding(start = if (LookStore.look == Look.ORIGAMI) 28.dp else 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LookText(notice.text, content, Modifier.weight(1f).padding(vertical = 12.dp), weight = FontWeight.SemiBold)
        notice.undo?.let { undo ->
            Box(
                modifier = Modifier
                    .clickable {
                        undo()
                        actions.notice = null
                    }
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                LookText("Annuler", content, weight = FontWeight.ExtraBold)
            }
        }
    }
}
