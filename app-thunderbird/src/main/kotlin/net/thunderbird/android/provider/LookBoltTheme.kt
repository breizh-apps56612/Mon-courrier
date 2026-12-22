package net.thunderbird.android.provider

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import net.thunderbird.android.R
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.components.ui.bolt.theme.ThemeColorScheme
import net.thunderbird.components.ui.bolt.theme.ThemeColorSchemeVariants
import net.thunderbird.components.ui.bolt.theme.ThemeConfig
import net.thunderbird.components.ui.bolt.theme.ThemeImageVariants
import net.thunderbird.components.ui.bolt.theme.ThemeTypography
import net.thunderbird.components.ui.bolt.theme.thunderbird.ThunderbirdBoltTheme
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.fontFamily

/**
 * The Compose theme of the app, with the colours and the font of the look the person chose. With the classic look it
 * is the plain [ThunderbirdBoltTheme].
 */
@Composable
internal fun LookBoltTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    ThunderbirdBoltTheme(darkTheme = darkTheme) {
        val palette = LookStore.palette
        if (palette == null) {
            content()
        } else {
            val baseColors = BoltTheme.colors
            val baseTypography = BoltTheme.typography
            val colors = remember(palette, darkTheme, baseColors) {
                baseColors.with(if (darkTheme) palette.dark else palette.light)
            }
            val typography = remember(palette.look, baseTypography) { baseTypography.with(palette.look) }
            BoltTheme(
                themeConfig = ThemeConfig(
                    colors = ThemeColorSchemeVariants(dark = colors, light = colors),
                    elevations = BoltTheme.elevations,
                    images = ThemeImageVariants(dark = BoltTheme.images, light = BoltTheme.images),
                    shapes = BoltTheme.shapes,
                    sizes = BoltTheme.sizes,
                    spacings = BoltTheme.spacings,
                    typography = typography,
                ),
                darkTheme = darkTheme,
                content = content,
            )
        }
    }
}

private fun ThemeColorScheme.with(look: LookColors): ThemeColorScheme = copy(
    primary = look.primary,
    onPrimary = look.onPrimary,
    primaryContainer = look.primary,
    onPrimaryContainer = look.onPrimary,
    secondary = look.primary,
    onSecondary = look.onPrimary,
    secondaryContainer = look.accent,
    onSecondaryContainer = look.onAccent,
    tertiary = look.primary,
    onTertiary = look.onPrimary,
    tertiaryContainer = look.accent,
    onTertiaryContainer = look.onAccent,
    surfaceDim = look.bg,
    surface = look.bg,
    surfaceBright = look.card,
    onSurface = look.ink,
    onSurfaceVariant = look.soft,
    surfaceContainerLowest = look.bg,
    surfaceContainerLow = look.panel,
    surfaceContainer = look.panel,
    surfaceContainerHigh = look.panel,
    surfaceContainerHighest = look.back1,
    inverseSurface = look.night,
    inverseOnSurface = look.onNight,
    inversePrimary = look.accent,
    outline = look.soft,
    outlineVariant = look.hair,
)

private fun ThemeTypography.with(look: Look): ThemeTypography {
    val font = look.fontFamily
    return copy(
        displayLarge = displayLarge.copy(fontFamily = font),
        displayMedium = displayMedium.copy(fontFamily = font),
        displaySmall = displaySmall.copy(fontFamily = font),
        headlineLarge = headlineLarge.copy(fontFamily = font),
        headlineMedium = headlineMedium.copy(fontFamily = font),
        headlineSmall = headlineSmall.copy(fontFamily = font),
        titleLarge = titleLarge.copy(fontFamily = font),
        titleMedium = titleMedium.copy(fontFamily = font),
        titleSmall = titleSmall.copy(fontFamily = font),
        bodyLarge = bodyLarge.copy(fontFamily = font),
        bodyMedium = bodyMedium.copy(fontFamily = font),
        bodySmall = bodySmall.copy(fontFamily = font),
        labelLarge = labelLarge.copy(fontFamily = font),
        labelMedium = labelMedium.copy(fontFamily = font),
        labelSmall = labelSmall.copy(fontFamily = font),
    )
}

/** The XML styles of a colour set (see look_themes.xml). */
internal data class LookStyles(val dayNight: Int, val light: Int, val dark: Int)

internal fun currentLookStyles(): LookStyles? {
    val palette = LookStore.palette ?: return null
    return styles["${palette.look.key}/${palette.key}"]
}

private val styles = mapOf(
    "casiers/franc" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Franc,
        light = R.style.Theme_Thunderbird_Look_Casiers_Franc_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Franc_Dark,
    ),
    "casiers/mer" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Mer,
        light = R.style.Theme_Thunderbird_Look_Casiers_Mer_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Mer_Dark,
    ),
    "casiers/epices" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Epices,
        light = R.style.Theme_Thunderbird_Look_Casiers_Epices_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Epices_Dark,
    ),
    "casiers/craie" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Craie,
        light = R.style.Theme_Thunderbird_Look_Casiers_Craie_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Craie_Dark,
    ),
    "un_par_un/nuit" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Nuit,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Nuit_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Nuit_Dark,
    ),
    "un_par_un/eau" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Eau,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Eau_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Eau_Dark,
    ),
    "un_par_un/prune" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Prune,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Prune_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Prune_Dark,
    ),
    "un_par_un/encre" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Encre,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Encre_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Encre_Dark,
    ),
)
