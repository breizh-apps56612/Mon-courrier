package net.thunderbird.feature.navigation.drawer.api.look

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val DRAWN_WIDTH = 390f

/**
 * Le paysage: a hill behind a line of the screen. Its wavy top rises above the line, and it goes on [below] it, so that
 * the next line draws its own hill in front. The waves alternate with [index].
 */
fun Modifier.hill(color: Color, index: Int, below: Dp = 60.dp): Modifier = drawBehind { drawHill(color, index, below) }

@Suppress("MagicNumber")
internal fun DrawScope.drawHill(color: Color, index: Int, below: Dp) {
    val unit = 1.dp.toPx()
    fun x(value: Float) = value / DRAWN_WIDTH * size.width
    val path = Path().apply {
        if (index % 2 == 0) {
            moveTo(0f, 0f)
            cubicTo(x(60f), -32f * unit, x(140f), -32f * unit, x(200f), -9.6f * unit)
            cubicTo(x(260f), 12.8f * unit, x(330f), 9.6f * unit, size.width, -16f * unit)
        } else {
            moveTo(0f, -14f * unit)
            cubicTo(x(80f), 16.6f * unit, x(150f), 7.6f * unit, x(220f), -14f * unit)
            cubicTo(x(290f), -35.6f * unit, x(340f), -32f * unit, size.width, 4f * unit)
        }
        lineTo(size.width, size.height + below.toPx())
        lineTo(0f, size.height + below.toPx())
        close()
    }
    drawPath(path, color)
}
