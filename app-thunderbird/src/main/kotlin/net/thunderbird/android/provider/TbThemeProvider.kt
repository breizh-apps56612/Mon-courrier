package net.thunderbird.android.provider

import net.thunderbird.android.R
import net.thunderbird.core.ui.theme.api.ThemeProvider

internal class TbThemeProvider : ThemeProvider {
    override val appThemeResourceId: Int
        get() = currentLookStyles()?.dayNight ?: R.style.Theme_Thunderbird_DayNight
    override val appLightThemeResourceId: Int
        get() = currentLookStyles()?.light ?: R.style.Theme_Thunderbird_Light
    override val appDarkThemeResourceId: Int
        get() = currentLookStyles()?.dark ?: R.style.Theme_Thunderbird_Dark
    override val dialogThemeResourceId: Int
        get() = currentLookStyles()?.dayNight ?: R.style.Theme_Thunderbird_DayNight_Dialog
    override val translucentDialogThemeResourceId: Int
        get() = currentLookStyles()?.translucent ?: R.style.Theme_Thunderbird_DayNight_Dialog_Translucent
}
