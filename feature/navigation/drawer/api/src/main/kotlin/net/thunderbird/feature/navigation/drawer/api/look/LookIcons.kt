package net.thunderbird.feature.navigation.drawer.api.look

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private const val GRID = 24f
private const val STROKE = 1.8f

internal fun lineIcon(name: String, vararg paths: String): ImageVector {
    val builder = ImageVector.Builder(name, GRID.dp, GRID.dp, GRID, GRID)
    paths.forEach { path ->
        builder.addPath(
            pathData = addPathNodes(path),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

/** The line icons of the two looks, drawn for Mon Courrier. */
object LookIcons {
    val Menu: ImageVector by lazy {
        lineIcon(
            "Menu",
            "M4 7h16M4 12h16M4 17h10",
        )
    }
    val Search: ImageVector by lazy {
        lineIcon(
            "Search",
            "M4.5 11a6.5 6.5 0 1 0 13 0a6.5 6.5 0 1 0 -13 0",
            "m16 16 4.5 4.5",
        )
    }
    val Back: ImageVector by lazy {
        lineIcon(
            "Back",
            "M20 12H5m6-6.5L4.5 12l6.5 6.5",
        )
    }
    val Pen: ImageVector by lazy {
        lineIcon(
            "Pen",
            "M4 20l1-4.5L16.500 4a2 2 0 0 1 3 3L8.500 19z",
        )
    }
    val Spark: ImageVector by lazy {
        lineIcon(
            "Spark",
            "M12 3.500l2 6.500 6.500 2-6.500 2-2 6.500-2-6.500-6.500-2 6.500-2z",
        )
    }
    val Archive: ImageVector by lazy {
        lineIcon(
            "Archive",
            "M4 4.500h16v4H4zM5.500 8.500v11h13v-11M10 12.500h4",
        )
    }
    val Clock: ImageVector by lazy {
        lineIcon(
            "Clock",
            "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
            "M12 7v5l3.500 2",
        )
    }
    val Trash: ImageVector by lazy {
        lineIcon(
            "Trash",
            "M4 6.500h16M9 6.500V4h6v2.500M6 6.500 7 20h10l1-13.500",
        )
    }
    val Reply: ImageVector by lazy {
        lineIcon(
            "Reply",
            "M9.500 5 4 10.500 9.500 16M4.500 10.500H14a6 6 0 0 1 6 6V19",
        )
    }
    val Clip: ImageVector by lazy {
        lineIcon(
            "Clip",
            "m19 11-7.500 7.500a4.500 4.500 0 0 1-6.500-6.500L13 4.200a3 3 0 0 1 4.300 4.300L9.500 16.200a1.400 1.400 0 0 1-2-2l7-7",
        )
    }
    val Close: ImageVector by lazy {
        lineIcon(
            "Close",
            "m6 6 12 12M18 6 6 18",
        )
    }
    val Inbox: ImageVector by lazy {
        lineIcon(
            "Inbox",
            "M4 4.500h16v15H4zM4 14h4.500l1.500 2.500h4l1.500-2.500H20",
        )
    }
    val Send: ImageVector by lazy {
        lineIcon(
            "Send",
            "M4 12 3.500 4.500 21 12 3.500 19.500zM4 12h8",
        )
    }
    val Draft: ImageVector by lazy {
        lineIcon(
            "Draft",
            "M6 3.500h8l4 4v13H6zM9 12h6M9 16h4",
        )
    }
    val Spam: ImageVector by lazy {
        lineIcon(
            "Spam",
            "M3.5 12a8.5 8.5 0 1 0 17 0a8.5 8.5 0 1 0 -17 0",
            "M12 7.500v5.500M12 16v.5",
        )
    }
    val Gear: ImageVector by lazy {
        lineIcon(
            "Gear",
            "M4 7h9M17 7h3M4 17h3M11 17h9",
            "M13 7a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
            "M7 17a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
        )
    }
    val Broom: ImageVector by lazy {
        lineIcon(
            "Broom",
            "M12 3v8M7 11h10l2 9.500H5zM10 20v-4M14 20v-4",
        )
    }
    val Next: ImageVector by lazy {
        lineIcon(
            "Next",
            "m9 5.500 6.500 6.500L9 18.500",
        )
    }
    val Down: ImageVector by lazy {
        lineIcon(
            "Down",
            "m5.500 9 6.500 6.500L18.500 9",
        )
    }
    val Check: ImageVector by lazy {
        lineIcon(
            "Check",
            "m5 12.500 4.500 4.500L19 7.500",
        )
    }
    val Moon: ImageVector by lazy {
        lineIcon(
            "Moon",
            "M19.500 14.500A8 8 0 0 1 9.500 4.500a8 8 0 1 0 10 10z",
        )
    }
    val Rows: ImageVector by lazy {
        lineIcon(
            "Rows",
            "M4 6h2M4 12h2M4 18h2M9.500 6H20M9.500 12H20M9.500 18H20",
        )
    }
}
