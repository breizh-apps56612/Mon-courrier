package net.thunderbird.feature.navigation.drawer.api.look

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/*
 * The paper of L'origami: sheets of colour with a fold in the light and a fold in the shade, and folded figures.
 */

private const val FIGURE_SIDE = 100f
private const val SHADE_ALPHA = 0.45f
private val cornerFold = 16.dp

/** The papers of L'origami, in the order of the pleats. The shade of each one is at the same place in the scene. */
private val foldKeys = listOf("PEOPLE", "PARCELS", "BANK", "SERVICES", "SOCIAL", "PROMO")

/** How many papers follow each other before the first one comes back. */
const val FOLD_COLORS = 5

/** The paper at [index], for a list of pleats of any length. */
fun LookColors.fold(index: Int): LookPair = category(foldKeys[index % FOLD_COLORS])

/** The side of the paper at [index] that is in the shade. */
fun LookColors.foldShade(index: Int): Color = scene[index % FOLD_COLORS].background

/** The shade of the paper of a mail category. */
fun LookColors.categoryShade(key: String?): Color =
    scene.getOrNull(foldKeys.indexOf(key))?.background ?: nightLine

/** One side of a folded figure: its colour, then its points in a square of 100. */
@Immutable
internal class FigureFace(val color: Long, val points: List<Float>)

private fun polygon(points: List<Offset>): Path = Path().apply {
    moveTo(points.first().x, points.first().y)
    points.drop(1).forEach { lineTo(it.x, it.y) }
    close()
}

/** A folded figure. It is only there to be looked at: the screen reader does not speak of it. */
@Composable
fun FoldedFigure(figure: LookFigure, size: Dp, modifier: Modifier = Modifier) {
    Spacer(
        modifier.size(size).drawWithCache {
            val scale = this.size.width / FIGURE_SIDE
            val paths = figure.faces.map { face ->
                Color(face.color) to polygon(face.points.chunked(2) { (x, y) -> Offset(x * scale, y * scale) })
            }
            onDrawBehind { paths.forEach { (color, path) -> drawPath(path, color) } }
        },
    )
}

/** The half of a sheet that is in the shade, under the diagonal that starts at the top left or at the top right. */
fun Modifier.foldedShade(shade: Color, fromLeft: Boolean = true): Modifier = drawWithCache {
    val far = Offset(size.width, size.height)
    val right = Offset(size.width, 0f)
    val path = polygon(
        if (fromLeft) listOf(Offset.Zero, right, far) else listOf(right, far, Offset(0f, size.height)),
    )
    onDrawBehind { drawPath(path, shade, alpha = SHADE_ALPHA) }
}

private class PolygonShape(private val points: Density.(Size) -> List<Offset>) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(polygon(density.points(size)))
}

/** A pleat of the accordion: it gets narrower towards the bottom, or wider for every second one. */
private fun pleat(narrowsDown: Boolean): Shape = PolygonShape { size ->
    val inset = cornerFold.toPx()
    val top = if (narrowsDown) 0f else inset
    val bottom = inset - top
    listOf(
        Offset(top, 0f),
        Offset(size.width - top, 0f),
        Offset(size.width - bottom, size.height),
        Offset(bottom, size.height),
    )
}

private val pleatDown = pleat(narrowsDown = true)
private val pleatUp = pleat(narrowsDown = false)

/** The shape of the pleat at [index]. */
fun pleatShape(index: Int): Shape = if (index % 2 == 0) pleatDown else pleatUp

/** A leaning strip of paper, for the buttons. [startsStraight] keeps the left side upright. */
class SlantShape(startsStraight: Boolean = false) : Shape by PolygonShape({ size ->
    val inset = 12.dp.toPx()
    listOf(
        Offset(if (startsStraight) 0f else inset, 0f),
        Offset(size.width, 0f),
        Offset(size.width - inset, size.height),
        Offset(0f, size.height),
    )
})

/** Round corners of [corner], or the folded top corner of L'origami. */
fun lookCorners(corner: Dp): Shape =
    if (LookStore.look == Look.ORIGAMI) CutCornerShape(topEnd = minOf(corner, cornerFold)) else RoundedCornerShape(corner)

/** The shape of the main button of a bar: a leaning strip for L'origami, else round corners of [corner]. */
fun lookMainButton(corner: Dp): Shape =
    if (LookStore.look == Look.ORIGAMI) SlantShape(startsStraight = true) else RoundedCornerShape(corner)

/** The colours of the main button of a bar: the red paper for L'origami, else the main colour of the look. */
val LookColors.mainButton: LookPair
    get() = if (LookStore.look == Look.ORIGAMI) LookPair(accent, onAccent) else LookPair(primary, onPrimary)

/** The folded corner of what the AI says, at the top right of its sheet. */
val aiFlap = 40.dp

/** The blue sheet of what the AI says, with its corner folded on its yellow side. */
internal fun Modifier.aiPaper(shade: Color, flap: Color): Modifier = foldedShade(shade, fromLeft = false).drawWithCache {
    val side = aiFlap.toPx()
    val left = size.width - side
    val path = polygon(listOf(Offset(left, 0f), Offset(size.width, side), Offset(left, side)))
    onDrawBehind { drawPath(path, flap) }
}
