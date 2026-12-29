package net.thunderbird.feature.navigation.drawer.api.look

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt

private const val HOLE_PART = 0.31f

/** A sheet of [paper] with the edges of a stamp: holes of the colour of the page ([page]) all around. */
fun Modifier.stampPaper(paper: Color, page: Color, tooth: Dp = 11.dp): Modifier = drawBehind {
    drawRect(paper)
    val step = tooth.toPx()
    holes(size.width, step) { at, radius ->
        drawCircle(page, radius, Offset(at, 0f))
        drawCircle(page, radius, Offset(at, size.height))
    }
    holes(size.height, step) { at, radius ->
        drawCircle(page, radius, Offset(0f, at))
        drawCircle(page, radius, Offset(size.width, at))
    }
}

/** The holes along one side: a whole number of them, one in each corner. */
private inline fun DrawScope.holes(length: Float, step: Float, draw: DrawScope.(Float, Float) -> Unit) {
    val count = max(1, (length / step).roundToInt())
    val exact = length / count
    for (index in 0..count) draw(index * exact, exact * HOLE_PART)
}
