package net.thunderbird.feature.navigation.drawer.api.look

import android.os.Build
import androidx.annotation.FontRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import net.thunderbird.feature.navigation.drawer.api.R

private const val BIG_TEXT_SP = 24
private const val DEFAULT_LINE_HEIGHT = 1.35f

@OptIn(ExperimentalTextApi::class)
private fun variableFamily(resource: Int): FontFamily {
    // Les polices variables ne sont lues qu'à partir d'Android 8.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return FontFamily.SansSerif
    val weights = listOf(
        FontWeight.Normal,
        FontWeight.Medium,
        FontWeight.SemiBold,
        FontWeight.Bold,
        FontWeight.ExtraBold,
    )
    return FontFamily(
        weights.map { weight ->
            Font(
                resId = resource,
                weight = weight,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
            )
        },
    )
}

private val bricolage by lazy { variableFamily(R.font.navigation_drawer_bricolage_grotesque) }
private val schibsted by lazy { variableFamily(R.font.navigation_drawer_schibsted_grotesk) }
private val besley by lazy { variableFamily(R.font.navigation_drawer_besley) }
private val sofia by lazy { variableFamily(R.font.navigation_drawer_sofia_sans_condensed) }
private val familjen by lazy { variableFamily(R.font.navigation_drawer_familjen_grotesk) }
private val gabarito by lazy { variableFamily(R.font.navigation_drawer_gabarito) }
private val piazzolla by lazy { variableFamily(R.font.navigation_drawer_piazzolla) }

/** The font of a look. */
val Look.fontFamily: FontFamily
    get() = when (this) {
        Look.CASIERS -> bricolage
        Look.UN_PAR_UN -> schibsted
        Look.JOURNAL -> besley
        Look.ARRIVEES -> sofia
        Look.FIL -> familjen
        Look.BULLES -> gabarito
        Look.TIMBRES -> piazzolla
        Look.CLASSIC -> FontFamily.SansSerif
    }

/** The same font for the screens in XML. */
@get:FontRes
val Look.fontResource: Int
    get() = when (this) {
        Look.CASIERS -> R.font.navigation_drawer_bricolage_grotesque
        Look.JOURNAL -> R.font.navigation_drawer_besley
        Look.ARRIVEES -> R.font.navigation_drawer_sofia_sans_condensed
        Look.FIL -> R.font.navigation_drawer_familjen_grotesk
        Look.BULLES -> R.font.navigation_drawer_gabarito
        Look.TIMBRES -> R.font.navigation_drawer_piazzolla
        Look.UN_PAR_UN, Look.CLASSIC -> R.font.navigation_drawer_schibsted_grotesk
    }

/** A text in the font of the look in use. [size] follows the text size chosen in the phone settings. */
@Suppress("LongParameterList")
@Composable
fun LookText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    size: Int = 16,
    weight: FontWeight = FontWeight.Normal,
    lineHeight: Float = DEFAULT_LINE_HEIGHT,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
    font: FontFamily = LookStore.look.fontFamily,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontFamily = font,
            fontSize = size.sp,
            fontWeight = weight,
            lineHeight = lineHeight.em,
            letterSpacing = if (size >= BIG_TEXT_SP) (-0.02).em else 0.em,
            textAlign = align,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun LookIcon(icon: ImageVector, color: Color, size: Dp = 24.dp, description: String? = null) {
    Image(
        imageVector = icon.drawnFor(LookStore.look),
        contentDescription = description,
        colorFilter = ColorFilter.tint(color),
        modifier = Modifier.size(size),
    )
}

/** An icon that can be touched, 48 dp wide. [description] is read aloud by the screen reader. */
@Composable
fun LookIconButton(icon: ImageVector, description: String, color: Color, size: Dp = 26.dp, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        LookIcon(icon, color, size, description)
    }
}
