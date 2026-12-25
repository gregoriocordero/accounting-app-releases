package app.accounting.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * One line-icon set: 24x24, stroke 1.6, round caps and joins, no fill. The paths are SVG path data.
 * Tinted by the caller. [autoMirror] flips the arrows and chevrons in right-to-left layouts.
 */
private fun lineIcon(name: String, vararg paths: String, autoMirror: Boolean = false): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror).apply {
        paths.forEach { data ->
            addPath(
                pathData = addPathNodes(data),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

/** Roof and walls with a door. */
val HomeIcon: ImageVector = lineIcon("Home", "M4 10.5L12 4l8 6.5V20a1 1 0 0 1-1 1h-4.5v-5.5h-5V21H5a1 1 0 0 1-1-1z")

/** Pie with three quarters, the top-right quarter pulled out. */
val PieChartIcon: ImageVector = lineIcon(
    "PieChart",
    "M11 5A8 8 0 1 0 19 13L11 13Z",
    "M13 11L13 3A8 8 0 0 1 21 11Z",
)

/** Three vertical bars of different heights. */
val BarChartIcon: ImageVector = lineIcon("BarChart", "M5 20v-7M12 20V4M19 20v-10")

/** Three lines, each with a dot at its start. */
val ListIcon: ImageVector = lineIcon(
    "List",
    "M3.7 7a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0",
    "M3.7 12a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0",
    "M3.7 17a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0-2.6 0",
    "M9 7h11M9 12h11M9 17h11",
)

/** Rising line ending in an arrow head. */
val InvestmentsIcon: ImageVector = lineIcon("Investments", "M3 17l6-6 4 4 8-8", "M15 7h6v6")

/** Rising line without an arrow head. */
val LineChartIcon: ImageVector = lineIcon("LineChart", "M3 17l6-6 4 4 8-8")

/** Gear: eight rounded teeth around a centre circle. */
val SettingsIcon: ImageVector = lineIcon(
    "Settings",
    "M18.31 10.07L20.86 10.44L20.86 13.56L18.31 13.93L17.83 15.10L19.37 17.16L17.16 19.37L15.10 17.83L13.93 18.31L13.56 20.86L10.44 20.86L10.07 18.31L8.90 17.83L6.84 19.37L4.63 17.16L6.17 15.10L5.69 13.93L3.14 13.56L3.14 10.44L5.69 10.07L6.17 8.90L4.63 6.84L6.84 4.63L8.90 6.17L10.07 5.69L10.44 3.14L13.56 3.14L13.93 5.69L15.10 6.17L17.16 4.63L19.37 6.84L17.83 8.90Z",
    "M14.8 12A2.8 2.8 0 1 1 9.2 12A2.8 2.8 0 1 1 14.8 12Z",
)

/** Arrow pointing left; mirrored in right-to-left layouts. */
val BackIcon: ImageVector = lineIcon("Back", "M19 12H5M11 18l-6-6 6-6", autoMirror = true)

/** Chevron pointing left; mirrored in right-to-left layouts. */
val ChevronLeftIcon: ImageVector = lineIcon("ChevronLeft", "M15 6l-6 6 6 6", autoMirror = true)

/** Chevron pointing right; mirrored in right-to-left layouts. */
val ChevronRightIcon: ImageVector = lineIcon("ChevronRight", "M9 6l6 6-6 6", autoMirror = true)

/** Check mark. */
val CheckIcon: ImageVector = lineIcon("Check", "M5 12.5l4.5 4.5L19 7.5")

/** Padlock with a shackle. */
val LockIcon: ImageVector = lineIcon(
    "Lock",
    "M7 11h10a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H7a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1z",
    "M8 11V8a4 4 0 0 1 8 0v3",
)

/** Bin with a lid and a handle. */
val TrashIcon: ImageVector = lineIcon("Trash", "M4 7h16", "M9 7V4.5h6V7", "M6 7l1 13h10l1-13")

/** Magnifying glass: a ring and its handle. */
val SearchIcon: ImageVector = lineIcon("Search", "M10.5 4.5a6 6 0 1 0 0 12a6 6 0 1 0 0-12z", "M15 15l5 5")

/** Cross of two strokes. */
val CloseIcon: ImageVector = lineIcon("Close", "M6 6l12 12M18 6L6 18")

/** Circle with a question mark: help. */
val HelpIcon: ImageVector = lineIcon(
    "Help",
    "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0",
    "M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.6.3-1 .8-1 1.5v.7",
    "M12 17h.01",
)
/** Two arrows chasing each other around a circle: refresh. */
val RefreshIcon: ImageVector = lineIcon(
    "Refresh",
    "M3 12a9 9 0 0 1 15.5-6.2L21 8",
    "M21 3v5h-5",
    "M21 12a9 9 0 0 1-15.5 6.2L3 16",
    "M3 21v-5h5",
)

/** Piggy bank: a round body with legs, a coin slot, an eye and a snout. */
val PotIcon: ImageVector = lineIcon(
    "Pot",
    "M5 10.5C5 7.5 8.1 5.5 12 5.5S19 7.5 19 10.5c0 1.3-.4 2.4-1.2 3.2V19h-2.6v-1.6h-4.4V19H7.2v-5.3C5.6 13 5 11.8 5 10.5z",
    "M9 8.5h4",
    "M15.2 9.5h.01",
    "M19 10.5h1.5v2H19",
)

/** Pencil: a point and a line across its body. */
val EditIcon: ImageVector = lineIcon("Edit", "M4.5 19.5l1-4L16 5.5a2 2 0 0 1 2.8 2.8L8.5 18.3z", "M14 7.5l2.8 2.8")
