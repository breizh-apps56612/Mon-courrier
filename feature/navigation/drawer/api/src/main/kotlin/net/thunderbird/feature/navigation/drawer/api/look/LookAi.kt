package net.thunderbird.feature.navigation.drawer.api.look

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/** What a block written by the AI is for: each look gives it its own colours, in the app and on the widget. */
enum class AiRole {
    /** What the AI says. */
    SAY,

    /** What happens if nothing is done. */
    WARN,

    /** The main action: to answer, to write. */
    REPLY,

    /** The calendar, a place, a parcel. */
    DAY,

    /** A reminder, a bill. */
    CLOCK,

    /** The details, and what can wait. */
    QUIET,
}

/** The colours of an AI block in the look [look]. */
fun LookColors.ai(look: Look, role: AiRole): LookPair {
    val quiet = LookPair(back1, ink)
    return when (look) {
        Look.CASIERS -> when (role) {
            AiRole.SAY -> LookPair(accent, onAccent)
            AiRole.WARN -> category("PROMO")
            AiRole.REPLY -> category("PEOPLE")
            AiRole.DAY -> category("SOCIAL")
            AiRole.CLOCK -> category("BANK")
            AiRole.QUIET -> quiet
        }

        // Une seule couleur vive, comme sur ses cartes.
        Look.UN_PAR_UN, Look.CLASSIC -> when (role) {
            AiRole.SAY -> LookPair(night, onNight)
            AiRole.WARN, AiRole.REPLY -> LookPair(accent, onAccent)
            AiRole.DAY, AiRole.CLOCK -> LookPair(back2, ink)
            AiRole.QUIET -> quiet
        }

        // Le premier plan du paysage, puis les collines derrière lui.
        Look.PAYSAGE -> when (role) {
            AiRole.SAY -> LookPair(night, onNight)
            AiRole.WARN -> LookPair(accent, onAccent)
            AiRole.REPLY -> scene[HILL_REPLY]
            AiRole.DAY -> scene[HILL_DAY]
            AiRole.CLOCK -> scene[HILL_CLOCK]
            AiRole.QUIET -> quiet
        }

        Look.CADRAN -> when (role) {
            AiRole.SAY -> LookPair(night, onNight)
            AiRole.WARN -> LookPair(accent, onAccent)
            AiRole.REPLY -> category("PEOPLE")
            AiRole.DAY -> category("SERVICES")
            AiRole.CLOCK -> category("BANK")
            AiRole.QUIET -> quiet
        }

        Look.MOSAIQUE -> when (role) {
            AiRole.SAY -> scene.first()
            AiRole.WARN -> category("BANK")
            AiRole.REPLY -> category("PEOPLE")
            AiRole.DAY -> category("SERVICES")
            AiRole.CLOCK -> category("PARCELS")
            AiRole.QUIET -> quiet
        }

        Look.ORIGAMI -> when (role) {
            AiRole.SAY -> category("PARCELS")
            AiRole.WARN -> category("BANK")
            AiRole.REPLY -> category("PEOPLE")
            AiRole.DAY -> category("SERVICES")
            AiRole.CLOCK -> category("SOCIAL")
            AiRole.QUIET -> quiet
        }
    }
}

private const val HILL_DAY = 1
private const val HILL_CLOCK = 2
private const val HILL_REPLY = 3

/**
 * The scenery of the look behind what the AI says: a hill for Le paysage, a piece of the ring of days for Le cadran,
 * the shade and the folded corner of a sheet for L'origami. The text stays readable on all of them.
 */
fun Modifier.aiScenery(look: Look, colors: LookColors): Modifier = when (look) {
    Look.PAYSAGE -> clipToBounds().drawBehind {
        val top = size.height - 10.dp.toPx()
        translate(top = top) { drawHill(colors.nightLine, 0, 0.dp) }
    }

    Look.CADRAN -> clipToBounds().drawBehind {
        drawCircle(
            color = colors.nightLine,
            radius = 58.dp.toPx(),
            center = Offset(size.width - 28.dp.toPx(), 14.dp.toPx()),
            style = Stroke(12.dp.toPx()),
        )
    }

    Look.ORIGAMI -> aiPaper(colors.categoryShade("PARCELS"), colors.category("BANK").background)

    else -> this
}
