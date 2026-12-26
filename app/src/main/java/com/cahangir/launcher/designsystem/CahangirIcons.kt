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
    val Lock by lazy {
        icon("lock") {
            // Body
            moveTo(7f, 11f); lineTo(17f, 11f); quadTo(19f, 11f, 19f, 13f); lineTo(19f, 19f); quadTo(19f, 21f, 17f, 21f)
            lineTo(7f, 21f); quadTo(5f, 21f, 5f, 19f); lineTo(5f, 13f); quadTo(5f, 11f, 7f, 11f)
            // Shackle
            moveTo(8f, 11f); lineTo(8f, 8f)
            arcTo(4f, 4f, 0f, false, true, 16f, 8f)
            lineTo(16f, 11f)
            moveTo(12f, 15f); lineTo(12f, 17f)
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
    /** Tools: three tiles and a plus (add things to home, open settings). */
    val Tools by lazy {
        icon("tools") {
            roundSquare(4f, 4f); roundSquare(14f, 4f); roundSquare(4f, 14f)
            moveTo(17f, 14.5f); lineTo(17f, 19.5f)
            moveTo(14.5f, 17f); lineTo(19.5f, 17f)
        }
    }
    val Settings by lazy {
        icon("settings") {
            circle(12f, 12f, 3f)
            // a calm 8-tooth gear outline
            moveTo(12f, 3f); lineTo(12f, 5.5f); moveTo(12f, 18.5f); lineTo(12f, 21f)
            moveTo(3f, 12f); lineTo(5.5f, 12f); moveTo(18.5f, 12f); lineTo(21f, 12f)
            moveTo(5.6f, 5.6f); lineTo(7.4f, 7.4f); moveTo(16.6f, 16.6f); lineTo(18.4f, 18.4f)
            moveTo(5.6f, 18.4f); lineTo(7.4f, 16.6f); moveTo(16.6f, 7.4f); lineTo(18.4f, 5.6f)
            circle(12f, 12f, 6.5f)
        }
    }
    val ChevronRight by lazy { icon("right") { moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f) } }
    val Resize by lazy {
        icon("resize") {
            moveTo(9f, 20f); lineTo(20f, 9f)
            moveTo(14f, 20f); lineTo(20f, 14f)
        }
    }
    val Gamepad by lazy {
        icon("gamepad") {
            moveTo(7f, 8f); lineTo(17f, 8f)
            arcTo(4f, 4f, 0f, false, true, 21f, 12f); lineTo(21f, 14f)
            arcTo(3f, 3f, 0f, false, true, 16f, 16f); lineTo(15f, 15f); lineTo(9f, 15f); lineTo(8f, 16f)
            arcTo(3f, 3f, 0f, false, true, 3f, 14f); lineTo(3f, 12f)
            arcTo(4f, 4f, 0f, false, true, 7f, 8f); close()
            moveTo(7f, 10.5f); lineTo(7f, 13.5f); moveTo(5.5f, 12f); lineTo(8.5f, 12f)
            moveTo(16f, 11f); lineTo(16f, 11.1f); moveTo(18f, 13f); lineTo(18f, 13.1f)
        }
    }
    val Info by lazy {
        icon("info") {
            circle(12f, 12f, 9f)
            moveTo(12f, 11f); lineTo(12f, 16.5f)
            moveTo(12f, 7.6f); lineTo(12f, 7.7f)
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

    /** Two diagonal arrows: "expand to full screen". */
    val Expand by lazy {
        icon("expand") {
            moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f)
            moveTo(20f, 4f); lineTo(13.5f, 10.5f)
            moveTo(10f, 20f); lineTo(4f, 20f); lineTo(4f, 14f)
            moveTo(4f, 20f); lineTo(10.5f, 13.5f)
        }
    }
    val ArrowUpRight by lazy { icon("open") { moveTo(7f, 17f); lineTo(17f, 7f); moveTo(9f, 7f); lineTo(17f, 7f); lineTo(17f, 15f) } }
    val Play by lazy { icon("play") { moveTo(8f, 5.5f); lineTo(18.5f, 12f); lineTo(8f, 18.5f); close() } }
    val Pause by lazy { icon("pause") { moveTo(9f, 6f); lineTo(9f, 18f); moveTo(15f, 6f); lineTo(15f, 18f) } }
    val Stop by lazy { icon("stop") { roundSquare(6.5f, 6.5f, size = 11f, r = 2f) } }
    val Timer by lazy { icon("timer") { circle(12f, 13f, 8f); moveTo(12f, 9f); lineTo(12f, 13f); lineTo(14.5f, 15f); moveTo(10f, 2.8f); lineTo(14f, 2.8f) } }
    val Eye by lazy {
        icon("eye") {
            moveTo(2.5f, 12f); quadTo(12f, 2f, 21.5f, 12f); quadTo(12f, 22f, 2.5f, 12f); close()
            circle(12f, 12f, 3f)
        }
    }
    val EyeOff by lazy {
        icon("eye_off") {
            moveTo(2.5f, 12f); quadTo(12f, 2f, 21.5f, 12f); quadTo(12f, 22f, 2.5f, 12f); close()
            moveTo(4f, 4f); lineTo(20f, 20f)
        }
    }
    val Calendar by lazy {
        icon("calendar") {
            moveTo(5f, 6f); lineTo(19f, 6f); lineTo(19f, 20f); lineTo(5f, 20f); close()
            moveTo(5f, 10f); lineTo(19f, 10f); moveTo(9f, 3.5f); lineTo(9f, 7.5f); moveTo(15f, 3.5f); lineTo(15f, 7.5f)
            moveTo(9f, 14f); lineTo(10f, 14f); moveTo(14f, 14f); lineTo(15f, 14f); moveTo(9f, 17f); lineTo(10f, 17f)
        }
    }
    val Target by lazy { icon("target") { circle(12f, 12f, 8f); circle(12f, 12f, 4.5f); circle(12f, 12f, 1f) } }
    val Speaker by lazy {
        icon("speaker") {
            moveTo(4f, 9.5f); lineTo(8f, 9.5f); lineTo(12.5f, 5.5f); lineTo(12.5f, 18.5f); lineTo(8f, 14.5f); lineTo(4f, 14.5f); close()
            moveTo(16f, 9f); quadTo(18f, 12f, 16f, 15f); moveTo(18.5f, 6.5f); quadTo(22.5f, 12f, 18.5f, 17.5f)
        }
    }
    val Sort by lazy { icon("sort") { moveTo(4f, 7f); lineTo(20f, 7f); moveTo(7f, 12f); lineTo(17f, 12f); moveTo(10f, 17f); lineTo(14f, 17f) } }
    val Pin by lazy { icon("pin") { roundSquare(4f, 4f); roundSquare(14f, 4f); roundSquare(4f, 14f); moveTo(17f, 14f); lineTo(17f, 20f); moveTo(14f, 17f); lineTo(20f, 17f) } }

    val Edit by lazy { icon("edit") { moveTo(4f, 20f); lineTo(8f, 19f); lineTo(19f, 8f); lineTo(16f, 5f); lineTo(5f, 16f); close(); moveTo(14f, 7f); lineTo(17f, 10f) } }
    /** A fine-tipped pen (the drawing layer's line tool). */
    val Pen by lazy {
        icon("pen") {
            moveTo(5f, 19f); lineTo(6f, 15f); lineTo(16.5f, 4.5f); quadTo(18f, 3f, 19.5f, 4.5f); quadTo(21f, 6f, 19.5f, 7.5f)
            lineTo(9f, 18f); close(); moveTo(14.5f, 6.5f); lineTo(17.5f, 9.5f); moveTo(3f, 21f); lineTo(8f, 21f)
        }
    }
    /** A chisel-tipped marker (wide, see-through strokes for spans of time). */
    val Marker by lazy {
        icon("marker") {
            moveTo(9f, 15f); lineTo(5f, 19f); lineTo(9f, 19f); lineTo(11f, 17f)
            moveTo(9f, 15f); lineTo(11f, 17f); lineTo(20f, 8f); lineTo(16f, 4f); lineTo(7f, 13f); close()
            moveTo(3f, 21f); lineTo(21f, 21f)
        }
    }
    /** A "T" in a note: write text on the timeline. */
    val TextNote by lazy {
        icon("text_note") {
            moveTo(6f, 7f); lineTo(18f, 7f); moveTo(12f, 7f); lineTo(12f, 18f); moveTo(9.5f, 18f); lineTo(14.5f, 18f)
        }
    }
    val Eraser by lazy {
        icon("eraser") {
            moveTo(8.5f, 19f); lineTo(4.5f, 15f); quadTo(3.5f, 14f, 4.5f, 13f); lineTo(13f, 4.5f); quadTo(14f, 3.5f, 15f, 4.5f)
            lineTo(19.5f, 9f); quadTo(20.5f, 10f, 19.5f, 11f); lineTo(11.5f, 19f); close(); moveTo(9f, 8.5f); lineTo(15.5f, 15f); moveTo(11.5f, 19f); lineTo(20f, 19f)
        }
    }
    val Moon by lazy {
        icon("moon") {
            // A crescent: the outer arc, then the inner bite back to the start.
            moveTo(20f, 14.5f); quadTo(17.5f, 20.5f, 11.5f, 20.5f); quadTo(3.5f, 20f, 3.5f, 12f); quadTo(4f, 5.5f, 10f, 3.8f)
            quadTo(7.5f, 9f, 11f, 13f); quadTo(14.5f, 16.5f, 20f, 14.5f); close()
        }
    }
    val Bell by lazy {
        icon("bell") {
            // A bell: dome and flared rim, then the clapper below.
            moveTo(6f, 16.5f); lineTo(6f, 11f); quadTo(6f, 5f, 12f, 5f); quadTo(18f, 5f, 18f, 11f); lineTo(18f, 16.5f)
            lineTo(19.5f, 18f); lineTo(4.5f, 18f); close()
            moveTo(12f, 3f); lineTo(12f, 5f); moveTo(10f, 20.5f); quadTo(12f, 22f, 14f, 20.5f)
        }
    }
    val Note by lazy {
        icon("note") {
            // A page with a turned corner and two lines written on it.
            moveTo(5f, 4f); lineTo(19f, 4f); lineTo(19f, 14f); lineTo(13f, 20f); lineTo(5f, 20f); close()
            moveTo(19f, 14f); lineTo(13f, 14f); lineTo(13f, 20f); moveTo(8.5f, 8.5f); lineTo(15.5f, 8.5f); moveTo(8.5f, 12f); lineTo(11f, 12f)
        }
    }
    val Copy by lazy {
        icon("copy") {
            // One sheet in front of another.
            moveTo(9f, 8f); lineTo(19f, 8f); lineTo(19f, 20f); lineTo(9f, 20f); close()
            moveTo(15f, 8f); lineTo(15f, 4f); lineTo(5f, 4f); lineTo(5f, 16f); lineTo(9f, 16f)
        }
    }
    val Share by lazy {
        icon("share") {
            // An arrow leaving a tray.
            moveTo(12f, 15f); lineTo(12f, 3.5f); moveTo(8f, 7.5f); lineTo(12f, 3.5f); lineTo(16f, 7.5f)
            moveTo(5f, 12f); lineTo(5f, 20f); lineTo(19f, 20f); lineTo(19f, 12f)
        }
    }
    val CalendarClear by lazy {
        icon("calendarclear") {
            // A calendar page with nothing left on it but a cross.
            moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(4f, 10f); lineTo(20f, 10f); moveTo(8f, 3.5f); lineTo(8f, 6f); moveTo(16f, 3.5f); lineTo(16f, 6f)
            moveTo(9.8f, 12.8f); lineTo(14.2f, 17.2f); moveTo(14.2f, 12.8f); lineTo(9.8f, 17.2f)
        }
    }
    val Shield by lazy {
        icon("shield") {
            // A shield with a check: privacy.
            moveTo(12f, 3f); lineTo(19f, 6f); lineTo(19f, 11.5f); quadTo(19f, 17.5f, 12f, 21f); quadTo(5f, 17.5f, 5f, 11.5f); lineTo(5f, 6f); close()
            moveTo(9f, 12f); lineTo(11.2f, 14.2f); lineTo(15f, 10f)
        }
    }
    val Trash by lazy {
        icon("trash") {
            moveTo(4f, 7f); lineTo(20f, 7f); moveTo(9f, 7f); lineTo(9f, 4.5f); lineTo(15f, 4.5f); lineTo(15f, 7f)
            moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f); moveTo(10f, 11f); lineTo(10f, 16f); moveTo(14f, 11f); lineTo(14f, 16f)
        }
    }
    val Move by lazy {
        icon("move") {
            moveTo(12f, 3f); lineTo(12f, 21f); moveTo(3f, 12f); lineTo(21f, 12f)
            moveTo(9f, 6f); lineTo(12f, 3f); lineTo(15f, 6f); moveTo(9f, 18f); lineTo(12f, 21f); lineTo(15f, 18f)
            moveTo(6f, 9f); lineTo(3f, 12f); lineTo(6f, 15f); moveTo(18f, 9f); lineTo(21f, 12f); lineTo(18f, 15f)
        }
    }

    // Cahangir menu (24×24 line icons, same stroke as the rest of the set).
    val Plane by lazy {
        icon("plane") {
            moveTo(12f, 3f); lineTo(13.5f, 9f); lineTo(21f, 13f); lineTo(21f, 14.5f); lineTo(13.5f, 12.5f)
            lineTo(13f, 18f); lineTo(15.5f, 20f); lineTo(15.5f, 21f); lineTo(12f, 20f); lineTo(8.5f, 21f); lineTo(8.5f, 20f)
            lineTo(11f, 18f); lineTo(10.5f, 12.5f); lineTo(3f, 14.5f); lineTo(3f, 13f); lineTo(10.5f, 9f); close()
        }
    }
    val Memory by lazy {
        icon("memory") {
            roundSquare(5f, 4f, size = 14f, r = 2.5f)
            moveTo(9f, 9f); lineTo(15f, 9f); moveTo(9f, 12f); lineTo(15f, 12f); moveTo(9f, 15f); lineTo(12.5f, 15f)
        }
    }
    val Checklist by lazy {
        icon("checklist") {
            moveTo(4f, 7f); lineTo(5.5f, 8.5f); lineTo(8f, 6f); moveTo(11f, 7f); lineTo(20f, 7f)
            moveTo(4f, 13f); lineTo(5.5f, 14.5f); lineTo(8f, 12f); moveTo(11f, 13f); lineTo(20f, 13f)
            moveTo(11f, 19f); lineTo(20f, 19f); circle(6f, 19f, 1.3f)
        }
    }
    val Devices by lazy {
        icon("devices") {
            roundSquare(7f, 7f, size = 10f, r = 2f)
            moveTo(10f, 4f); lineTo(10f, 7f); moveTo(14f, 4f); lineTo(14f, 7f)
            moveTo(10f, 17f); lineTo(10f, 20f); moveTo(14f, 17f); lineTo(14f, 20f)
            moveTo(4f, 10f); lineTo(7f, 10f); moveTo(4f, 14f); lineTo(7f, 14f)
            moveTo(17f, 10f); lineTo(20f, 10f); moveTo(17f, 14f); lineTo(20f, 14f)
        }
    }
    val Scan by lazy {
        icon("scan") {
            moveTo(4f, 8f); lineTo(4f, 5.5f); lineTo(5.5f, 4f); lineTo(8f, 4f)
            moveTo(16f, 4f); lineTo(18.5f, 4f); lineTo(20f, 5.5f); lineTo(20f, 8f)
            moveTo(20f, 16f); lineTo(20f, 18.5f); lineTo(18.5f, 20f); lineTo(16f, 20f)
            moveTo(8f, 20f); lineTo(5.5f, 20f); lineTo(4f, 18.5f); lineTo(4f, 16f)
            moveTo(4f, 12f); lineTo(20f, 12f)
        }
    }
    val Folder by lazy {
        icon("folder") {
            moveTo(4f, 7f); quadTo(4f, 5f, 6f, 5f); lineTo(9.5f, 5f); lineTo(11.5f, 7.5f); lineTo(18f, 7.5f)
            quadTo(20f, 7.5f, 20f, 9.5f); lineTo(20f, 17f); quadTo(20f, 19f, 18f, 19f); lineTo(6f, 19f); quadTo(4f, 19f, 4f, 17f); close()
            moveTo(4f, 10.5f); lineTo(20f, 10.5f)
        }
    }
    val File by lazy {
        icon("file") {
            moveTo(7f, 3.5f); lineTo(13.5f, 3.5f); lineTo(18.5f, 8.5f); lineTo(18.5f, 19f); quadTo(18.5f, 20.5f, 17f, 20.5f)
            lineTo(7f, 20.5f); quadTo(5.5f, 20.5f, 5.5f, 19f); lineTo(5.5f, 5f); quadTo(5.5f, 3.5f, 7f, 3.5f); close()
            moveTo(13.5f, 3.5f); lineTo(13.5f, 8.5f); lineTo(18.5f, 8.5f)
            moveTo(8.5f, 13f); lineTo(15.5f, 13f); moveTo(8.5f, 16.5f); lineTo(13f, 16.5f)
        }
    }
    val Check by lazy {
        icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    }
    /** A clock face with a back arrow: recently opened. */
    val History by lazy {
        icon("history") {
            moveTo(4.5f, 12f)
            arcTo(7.5f, 7.5f, 0f, true, true, 7f, 17.5f)
            moveTo(4.5f, 12f); lineTo(3f, 10f); moveTo(4.5f, 12f); lineTo(6.5f, 10.5f)
            moveTo(12f, 8f); lineTo(12f, 12f); lineTo(15f, 14f)
        }
    }
    /** A screen with icons laid out on it (the home desktop). */
    val Desktop by lazy {
        icon("desktop") {
            roundSquare(3.5f, 4.5f, size = 17f, r = 2.5f)
            moveTo(7f, 8.5f); lineTo(9f, 8.5f); moveTo(7f, 12f); lineTo(9f, 12f); moveTo(13f, 8.5f); lineTo(17f, 8.5f)
        }
    }
    val Select by lazy {
        icon("select") {
            moveTo(4f, 7f); lineTo(4f, 4f); lineTo(7f, 4f); moveTo(11f, 4f); lineTo(13f, 4f); moveTo(17f, 4f); lineTo(20f, 4f); lineTo(20f, 7f)
            moveTo(20f, 11f); lineTo(20f, 13f); moveTo(4f, 11f); lineTo(4f, 13f); moveTo(4f, 17f); lineTo(4f, 20f); lineTo(7f, 20f)
            moveTo(11f, 20f); lineTo(13f, 20f); moveTo(14f, 14f); lineTo(20f, 16.5f); lineTo(17.5f, 17.5f); lineTo(16.5f, 20f); close()
        }
    }
    /** Three dots in a column: a screen's own options (⋮). */
    val More by lazy {
        icon("more") {
            for (y in listOf(5f, 12f, 19f)) { moveTo(12f, y - 1f); arcToRelative(1f, 1f, 0f, true, true, 0f, 2f); arcToRelative(1f, 1f, 0f, true, true, 0f, -2f) }
        }
    }
    val Pulse by lazy { icon("pulse") { moveTo(3f, 12f); lineTo(7.5f, 12f); lineTo(9.5f, 7f); lineTo(13.5f, 17f); lineTo(15.5f, 12f); lineTo(21f, 12f) } }
    val Chat by lazy {
        icon("chat") {
            moveTo(5f, 5f); lineTo(19f, 5f); quadTo(20f, 5f, 20f, 6f); lineTo(20f, 15f); quadTo(20f, 16f, 19f, 16f)
            lineTo(10f, 16f); lineTo(6f, 19.5f); lineTo(6f, 16f); lineTo(5f, 16f); quadTo(4f, 16f, 4f, 15f)
            lineTo(4f, 6f); quadTo(4f, 5f, 5f, 5f); close()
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
