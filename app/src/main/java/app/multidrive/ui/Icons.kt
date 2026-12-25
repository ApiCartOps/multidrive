package app.multidrive.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The few icons the app needs, so it doesn't depend on an icon library. Tinted where drawn. */
internal object Icons {
    val Close = line("M6 6l12 12M18 6L6 18")
    val SelectAll = line("M4 4h16v16H4zM8 12l3 3l5 -6")
    val Checked = solid(
        "M12 2a10 10 0 1 0 0 20a10 10 0 1 0 0 -20zM10.5 16.5l-4 -4l1.5 -1.5l2.5 2.5l5.5 -5.5l1.5 1.5z",
        evenOdd = true,
    )
    val Recent = line("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0M12 7v5l3 2")
    val Minus = line("M5 12h14")
    val Menu = line("M4 6h16M4 12h16M4 18h16")
    val Grip = line("M9 6h.01M15 6h.01M9 12h.01M15 12h.01M9 18h.01M15 18h.01")
    val ChevronRight = line("M9 6l6 6l-6 6")
    val Phone = line("M7 3h10v18H7zM11 18h2")
    val Move = line("M3 12h12M11 7l5 5l-5 5M20 4v16")
    val Lock = line("M6 11h12v10H6zM9 11V7a3 3 0 0 1 6 0v4")
    val Accounts = line("M8 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M4 21a8 7 0 0 1 16 0")
    val Search = line("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0M20 20l-4 -4")
    val Back = line("M19 12H5M11 18l-6 -6l6 -6")
    val Add = line("M12 5v14M5 12h14")
    val Refresh = line("M20 11a8 8 0 1 0 -2 6M20 5v6h-6")
    val Open = line("M14 4h6v6M20 4l-9 9M18 14v6H4V6h6")
    val Download = line("M12 4v11M7 11l5 5l5 -5M5 20h14")
    val Upload = line("M12 16V5M7 9l5 -5l5 5M5 20h14")
    val Copy = line("M9 9h11v11H9zM5 15H4V4h11v1")
    val Rename = line("M4 20h4L19 9l-4 -4L4 16z")
    val Trash = line("M4 7h16M9 7V4h6v3M6 7l1 13h10l1 -13")
    val More = solid(
        "M10 5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0M10 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0" +
            "M10 19a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
    )
    val Folder = solid("M3 6a2 2 0 0 1 2 -2h5l2 3h7a2 2 0 0 1 2 2v9a2 2 0 0 1 -2 2H5a2 2 0 0 1 -2 -2z")
    val File = solid(
        "M6 2h8l6 6v12a2 2 0 0 1 -2 2H6a2 2 0 0 1 -2 -2V4a2 2 0 0 1 2 -2z" +
            "M7 12v2h10v-2zM7 16v2h7v-2z",
        evenOdd = true,
    )

    private fun builder() = ImageVector.Builder(
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    )

    private fun line(data: String) = builder().addPath(
        pathData = addPathNodes(data),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

    private fun solid(data: String, evenOdd: Boolean = false) = builder().addPath(
        pathData = addPathNodes(data),
        pathFillType = if (evenOdd) {
            androidx.compose.ui.graphics.PathFillType.EvenOdd
        } else {
            androidx.compose.ui.graphics.PathFillType.NonZero
        },
        fill = SolidColor(Color.Black),
    ).build()
}
