package net.thunderbird.android.provider

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.thunderbird.android.R
import net.thunderbird.components.ui.bolt.atom.icon.LocalIconSwap
import net.thunderbird.components.ui.bolt.theme.BoltTheme
import net.thunderbird.components.ui.bolt.theme.ThemeColorScheme
import net.thunderbird.components.ui.bolt.theme.ThemeColorSchemeVariants
import net.thunderbird.components.ui.bolt.theme.ThemeConfig
import net.thunderbird.components.ui.bolt.theme.ThemeImageVariants
import net.thunderbird.components.ui.bolt.theme.ThemeShapes
import net.thunderbird.components.ui.bolt.theme.ThemeTypography
import net.thunderbird.components.ui.bolt.theme.thunderbird.ThunderbirdBoltTheme
import net.thunderbird.feature.navigation.drawer.api.look.Look
import net.thunderbird.feature.navigation.drawer.api.look.LookColors
import net.thunderbird.feature.navigation.drawer.api.look.LookStore
import net.thunderbird.feature.navigation.drawer.api.look.fontFamily
import net.thunderbird.feature.navigation.drawer.api.look.swapOfficialIcon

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
                baseColors.with(palette.look, if (darkTheme) palette.dark else palette.light)
            }
            val typography = remember(palette.look, baseTypography) { baseTypography.with(palette.look) }
            BoltTheme(
                themeConfig = ThemeConfig(
                    colors = ThemeColorSchemeVariants(dark = colors, light = colors),
                    elevations = BoltTheme.elevations,
                    images = ThemeImageVariants(dark = BoltTheme.images, light = BoltTheme.images),
                    shapes = palette.look.shapes,
                    sizes = BoltTheme.sizes,
                    spacings = BoltTheme.spacings,
                    typography = typography,
                ),
                darkTheme = darkTheme,
            ) {
                CompositionLocalProvider(LocalIconSwap provides ::swapOfficialIcon, content = content)
            }
        }
    }
}

private fun ThemeColorScheme.with(kind: Look, look: LookColors): ThemeColorScheme = copy(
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
    // La barre du haut : posée sur le fond avec Un par un, dans une bande avec Casiers.
    surfaceContainer = if (!kind.isSquare) look.bg else look.panel,
    surfaceContainerHigh = look.panel,
    surfaceContainerHighest = look.back1,
    inverseSurface = look.night,
    inverseOnSurface = look.onNight,
    inversePrimary = look.accent,
    outline = look.soft,
    outlineVariant = look.hair,
)

private const val B_SMALL = 8
private const val B_MEDIUM = 14
private const val B_LARGE = 20
private const val B_EXTRA_LARGE = 28

/** Square corners for Casiers, generous ones for Un par un. */
private val Look.shapes: ThemeShapes
    get() = when {
        isSquare -> squareShapes
        this == Look.ORIGAMI -> foldedShapes
        else -> roundShapes
    }

/** The top corner folded, as on the sheets of L'origami. */
private val foldedShapes = ThemeShapes(
    extraSmall = CutCornerShape(topEnd = B_SMALL.dp),
    small = CutCornerShape(topEnd = B_SMALL.dp),
    medium = CutCornerShape(topEnd = B_MEDIUM.dp),
    large = CutCornerShape(topEnd = B_MEDIUM.dp),
    extraLarge = CutCornerShape(topEnd = B_LARGE.dp),
)

private val squareShapes = RoundedCornerShape(0.dp).let { ThemeShapes(it, it, it, it, it) }

private val roundShapes = ThemeShapes(
    extraSmall = RoundedCornerShape(B_MEDIUM.dp),
    small = RoundedCornerShape(B_SMALL.dp),
    medium = RoundedCornerShape(B_MEDIUM.dp),
    large = RoundedCornerShape(B_LARGE.dp),
    extraLarge = RoundedCornerShape(B_EXTRA_LARGE.dp),
)

private fun ThemeTypography.with(look: Look): ThemeTypography {
    val font = look.fontFamily
    return copy(
        displayLarge = displayLarge.copy(letterSpacing = 0.sp, fontFamily = font),
        displayMedium = displayMedium.copy(letterSpacing = 0.sp, fontFamily = font),
        displaySmall = displaySmall.copy(letterSpacing = 0.sp, fontFamily = font),
        headlineLarge = headlineLarge.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.Bold),
        titleSmall = titleSmall.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.Bold),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.sp, fontFamily = font),
        bodyMedium = bodyMedium.copy(letterSpacing = 0.sp, fontFamily = font),
        bodySmall = bodySmall.copy(letterSpacing = 0.sp, fontFamily = font),
        labelLarge = labelLarge.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.SemiBold),
        labelSmall = labelSmall.copy(letterSpacing = 0.sp, fontFamily = font, fontWeight = FontWeight.SemiBold),
    )
}

/** The XML styles of a colour set (see look_themes.xml). */
internal data class LookStyles(val dayNight: Int, val light: Int, val dark: Int, val translucent: Int)

internal fun currentLookStyles(): LookStyles? {
    val palette = LookStore.palette ?: return null
    val key = "${palette.look.key}/${palette.key}"
    return styles[key] ?: stylesMore[key]
}

private val styles = mapOf(
    "casiers/franc" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Franc,
        light = R.style.Theme_Thunderbird_Look_Casiers_Franc_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Franc_Dark,
        translucent = R.style.Theme_Thunderbird_Look_Casiers_Franc_Translucent,
    ),
    "casiers/mer" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Mer,
        light = R.style.Theme_Thunderbird_Look_Casiers_Mer_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Mer_Dark,
        translucent = R.style.Theme_Thunderbird_Look_Casiers_Mer_Translucent,
    ),
    "casiers/epices" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Epices,
        light = R.style.Theme_Thunderbird_Look_Casiers_Epices_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Epices_Dark,
        translucent = R.style.Theme_Thunderbird_Look_Casiers_Epices_Translucent,
    ),
    "casiers/craie" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_Casiers_Craie,
        light = R.style.Theme_Thunderbird_Look_Casiers_Craie_Light,
        dark = R.style.Theme_Thunderbird_Look_Casiers_Craie_Dark,
        translucent = R.style.Theme_Thunderbird_Look_Casiers_Craie_Translucent,
    ),
    "un_par_un/nuit" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Nuit,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Nuit_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Nuit_Dark,
        translucent = R.style.Theme_Thunderbird_Look_UnParUn_Nuit_Translucent,
    ),
    "un_par_un/eau" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Eau,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Eau_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Eau_Dark,
        translucent = R.style.Theme_Thunderbird_Look_UnParUn_Eau_Translucent,
    ),
    "un_par_un/prune" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Prune,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Prune_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Prune_Dark,
        translucent = R.style.Theme_Thunderbird_Look_UnParUn_Prune_Translucent,
    ),
    "un_par_un/encre" to LookStyles(
        dayNight = R.style.Theme_Thunderbird_Look_UnParUn_Encre,
        light = R.style.Theme_Thunderbird_Look_UnParUn_Encre_Light,
        dark = R.style.Theme_Thunderbird_Look_UnParUn_Encre_Dark,
        translucent = R.style.Theme_Thunderbird_Look_UnParUn_Encre_Translucent,
    ),
)
