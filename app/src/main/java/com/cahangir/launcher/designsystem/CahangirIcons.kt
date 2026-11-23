package com.cahangir.launcher.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Small hand-drawn line icon set (24x24, 1.8 stroke). Avoids pulling in the large
 * material-icons artifacts for the handful of glyphs the launcher needs.
 */
object CahangirIcons {
    val Search by lazy {
        icon("search") {
            circle(10.5f, 10.5f, 6f)
            moveTo(15f, 15f); lineTo(20f, 20f)
        }
    }
    val Tune by lazy {
        icon("tune") {
            moveTo(4f, 7f); lineTo(13f, 7f)
            moveTo(19f, 7f); lineTo(20f, 7f)
            circle(16f, 7f, 2.5f)
            moveTo(4f, 17f); lineTo(5f, 17f)
            moveTo(11f, 17f); lineTo(20f, 17f)
            circle(8f, 17f, 2.5f)
        }
    }
    val Apps by lazy {
        icon("apps") {
            roundSquare(4f, 4f); roundSquare(14f, 4f)
            roundSquare(4f, 14f); roundSquare(14f, 14f)
        }
    }
    val Mic by lazy {
        icon("mic") {
            moveTo(9f, 6f)
            arcTo(3f, 3f, 0f, false, true, 15f, 6f)
            lineTo(15f, 11f)
            arcTo(3f, 3f, 0f, false, true, 9f, 11f)
            close()
            moveTo(5.5f, 11f)
            arcTo(6.5f, 6.5f, 0f, false, false, 18.5f, 11f)
            moveTo(12f, 17.5f); lineTo(12f, 21f)
        }
    }
    val Close by lazy {
        icon("close") {
            moveTo(6f, 6f); lineTo(18f, 18f)
            moveTo(18f, 6f); lineTo(6f, 18f)
        }
    }
    val Back by lazy { icon("back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) } }
    val ChevronUp by lazy { icon("up") { moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f) } }
    val ChevronDown by lazy { icon("down") { moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f) } }
    val Plus by lazy { icon("plus") { moveTo(5f, 12f); lineTo(19f, 12f); moveTo(12f, 5f); lineTo(12f, 19f) } }
    val Minus by lazy { icon("minus") { moveTo(5f, 12f); lineTo(19f, 12f) } }
    val Undo by lazy {
        icon("undo") {
            moveTo(9f, 14f); lineTo(4f, 9f); lineTo(9f, 4f)
            moveTo(4f, 9f); lineTo(14.5f, 9f)
            arcTo(5.5f, 5.5f, 0f, false, true, 14.5f, 20f)
            lineTo(11f, 20f)
        }
    }
    val Redo by lazy {
        icon("redo") {
            moveTo(15f, 14f); lineTo(20f, 9f); lineTo(15f, 4f)
            moveTo(20f, 9f); lineTo(9.5f, 9f)
            arcTo(5.5f, 5.5f, 0f, false, false, 9.5f, 20f)
            lineTo(13f, 20f)
        }
    }
    val Focus by lazy { icon("focus") { circle(12f, 12f, 8f); circle(12f, 12f, 3f) } }
    val Send by lazy {
        icon("send") {
            moveTo(5f, 12f); lineTo(19f, 12f)
            moveTo(13f, 6f); lineTo(19f, 12f); lineTo(13f, 18f)
        }
    }
    val Sparkle by lazy {
        icon("sparkle") {
            moveTo(12f, 3f)
            quadTo(12.8f, 11.2f, 21f, 12f)
            quadTo(12.8f, 12.8f, 12f, 21f)
            quadTo(11.2f, 12.8f, 3f, 12f)
            quadTo(11.2f, 11.2f, 12f, 3f)
            close()
        }
    }

    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block,
            )
            .build()

    private fun PathBuilder.circle(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, false, true, cx + r, cy)
        arcTo(r, r, 0f, false, true, cx - r, cy)
        close()
    }

    private fun PathBuilder.roundSquare(x: Float, y: Float, size: Float = 6f, r: Float = 1.6f) {
        moveTo(x + r, y)
        lineTo(x + size - r, y)
        quadTo(x + size, y, x + size, y + r)
        lineTo(x + size, y + size - r)
        quadTo(x + size, y + size, x + size - r, y + size)
        lineTo(x + r, y + size)
        quadTo(x, y + size, x, y + size - r)
        lineTo(x, y + r)
        quadTo(x, y, x + r, y)
        close()
    }
}
