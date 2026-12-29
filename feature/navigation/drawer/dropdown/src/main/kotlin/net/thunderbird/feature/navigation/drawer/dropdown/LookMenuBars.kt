package net.thunderbird.feature.navigation.drawer.dropdown

import android.app.Activity
import android.content.res.Configuration
import android.view.View
import androidx.core.view.WindowCompat
import androidx.drawerlayout.widget.DrawerLayout
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookStore

private const val HALF_OPEN = 0.5f

/**
 * Mon Courrier: the menu of the looks covers the whole screen, so the time and the battery must be readable on the
 * colour of the menu while it is open, and on the colour of the screen below once it is closed.
 */
internal class LookMenuBars(private val activity: Activity) : DrawerLayout.SimpleDrawerListener() {
    private var before: Pair<Boolean, Boolean>? = null
    private var ours = false
    private var oursBelow = false

    override fun onDrawerSlide(drawerView: View, slideOffset: Float) {
        if (slideOffset > HALF_OPEN) cover() else restore()
    }

    override fun onDrawerClosed(drawerView: View) = restore()

    private fun cover() {
        if (before != null || LookStore.look == Look.CLASSIC) return
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        before = bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        // Certains menus sont toujours sombres (Un par un), les autres suivent le mode clair ou sombre.
        ours = !LookStore.look.hasNightMenu && night != Configuration.UI_MODE_NIGHT_YES
        bars.isAppearanceLightStatusBars = ours
        // Le menu du Paysage finit toujours sur une colline sombre.
        oursBelow = ours && LookStore.look != Look.PAYSAGE
        bars.isAppearanceLightNavigationBars = oursBelow
    }

    private fun restore() {
        val (status, navigation) = before ?: return
        before = null
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        // L'écran du dessous a pu choisir ses propres couleurs entre-temps : on n'y touche pas.
        if (bars.isAppearanceLightStatusBars == ours) bars.isAppearanceLightStatusBars = status
        if (bars.isAppearanceLightNavigationBars == oursBelow) bars.isAppearanceLightNavigationBars = navigation
    }
}
