package ca.inventorytracker.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Small hand-drawn icons for the three tab glyphs that would otherwise need
 * the (35 MB) material-icons-extended artifact. Keeping this app on
 * material-icons-core only is what keeps the APK small enough to share.
 */
object AppIcons {

    /** Stacked shelves — Inventory. */
    val Inventory: ImageVector by lazy {
        ImageVector.Builder(
            name = "AppInventory", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 4f); horizontalLineTo(21f); verticalLineTo(7.5f); horizontalLineTo(3f); close()
                moveTo(3f, 10.25f); horizontalLineTo(21f); verticalLineTo(13.75f); horizontalLineTo(3f); close()
                moveTo(3f, 16.5f); horizontalLineTo(21f); verticalLineTo(20f); horizontalLineTo(3f); close()
            }
        }.build()
    }

    /** Receipt — Sales / point of sale. */
    val Receipt: ImageVector by lazy {
        ImageVector.Builder(
            name = "AppReceipt", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                // Outer ring (hole in the middle via opposite winding)
                moveTo(5f, 2f); horizontalLineTo(19f); verticalLineTo(22f)
                lineTo(16.5f, 20.4f); lineTo(14f, 22f); lineTo(11.5f, 20.4f)
                lineTo(9f, 22f); lineTo(6.5f, 20.4f); lineTo(5f, 22f); close()
                moveTo(7.5f, 4.5f); verticalLineTo(17f); horizontalLineTo(16.5f)
                verticalLineTo(4.5f); close()
                // Text lines on the receipt
                moveTo(9f, 8f); horizontalLineTo(15f); verticalLineTo(9.6f); horizontalLineTo(9f); close()
                moveTo(9f, 11.4f); horizontalLineTo(15f); verticalLineTo(13f); horizontalLineTo(9f); close()
            }
        }.build()
    }

    /** Bar chart — Analytics. */
    val BarChart: ImageVector by lazy {
        ImageVector.Builder(
            name = "AppBarChart", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 11f); horizontalLineTo(7.5f); verticalLineTo(20f); horizontalLineTo(4f); close()
                moveTo(10.25f, 4f); horizontalLineTo(13.75f); verticalLineTo(20f); horizontalLineTo(10.25f); close()
                moveTo(16.5f, 8f); horizontalLineTo(20f); verticalLineTo(20f); horizontalLineTo(16.5f); close()
            }
        }.build()
    }
}
