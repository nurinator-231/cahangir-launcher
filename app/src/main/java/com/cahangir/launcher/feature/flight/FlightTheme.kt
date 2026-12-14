package com.cahangir.launcher.feature.flight

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.core.flight.CopilotLink
import com.cahangir.launcher.core.flight.LinkStatus
import com.cahangir.launcher.core.flight.Zone

/**
 * The Cahangir Flight palette, shared with the Copilot desktop cockpit (Copilot repo: docs/DESIGN.md,
 * copilot/web/cockpit.css). Flight Mode is a dark cockpit surface regardless of the launcher theme, so these
 * are fixed colours; the soft blue heading colour is the launcher's Midnight Navy accent.
 */
object FlightColors {
    val Background = Color(0xFF05080C)
    val Background2 = Color(0xFF0A1017)
    val Panel = Color(0xD10E151E)
    val PanelSolid = Color(0xFF0E151E)
    val Raised = Color(0xFF131C27)
    val Border = Color(0xFF1B2837)
    val BorderLit = Color(0xFF2A4058)
    val Text = Color(0xFFE3ECF5)
    val Muted = Color(0xFF8495A8)
    val Faint = Color(0xFF4B5B6D)
    val Blue = Color(0xFF4DA8FF)
    val BlueSoft = Color(0xFF9CC3F0)
    val Green = Color(0xFF3DDC97)
    val Amber = Color(0xFFFFB547)
    val Red = Color(0xFFFF5D5D)
    val Violet = Color(0xFFA98BFF)
    val Grey = Color(0xFF7D8A99)
    val Scrim = Color(0xB3020407)

    fun status(s: LinkStatus): Color = when (s) {
        LinkStatus.CONNECTED -> Green
        LinkStatus.SIMULATED -> Violet
        LinkStatus.STALE -> Amber
        LinkStatus.DISCONNECTED -> Red
        LinkStatus.NOT_CONFIGURED, LinkStatus.UNKNOWN -> Grey
    }

    fun link(l: CopilotLink): Color = when (l) {
        CopilotLink.ONLINE -> Green
        CopilotLink.CONNECTING -> BlueSoft
        CopilotLink.UNREACHABLE, CopilotLink.BAD_RESPONSE -> Red
        CopilotLink.PAIRING_REQUIRED -> Amber
        CopilotLink.NOT_CONFIGURED -> Grey
    }

    fun zone(z: Zone): Color = when (z) {
        Zone.NEAR -> Red
        Zone.FAR -> Amber
        Zone.NONE -> Blue
    }
}

/** Line icons for Flight Mode in the launcher's CahangirIcons style (24 grid, 1.8 stroke, round caps). */
object FlightIcons {
    val Menu by lazy { icon("menu") { moveTo(4f, 7f); lineTo(20f, 7f); moveTo(4f, 12f); lineTo(20f, 12f); moveTo(4f, 17f); lineTo(14f, 17f) } }
    val Radar by lazy {
        icon("radar") {
            moveTo(3f, 18f); arcTo(9f, 9f, 0f, false, true, 21f, 18f)
            moveTo(7f, 18f); arcTo(5f, 5f, 0f, false, true, 17f, 18f)
            moveTo(12f, 18f); lineTo(17.5f, 9.5f)
        }
    }
    /** Cahangir AIR: a sensor with sound waves (one fixed beam, not a radar sweep). */
    val Air by lazy {
        icon("air") {
            moveTo(4f, 10.5f); lineTo(6f, 10.5f); lineTo(6f, 13.5f); lineTo(4f, 13.5f); close()
            moveTo(10f, 8f); arcTo(5f, 5f, 0f, false, true, 10f, 16f)
            moveTo(14f, 5f); arcTo(8f, 8f, 0f, false, true, 14f, 19f)
            moveTo(18f, 2.5f); arcTo(11f, 11f, 0f, false, true, 18f, 21.5f)
        }
    }
    val Link by lazy {
        icon("link") {
            moveTo(9f, 15f); lineTo(15f, 9f)
            moveTo(10f, 6f); lineTo(11f, 5f); arcTo(4f, 4f, 0f, false, true, 17f, 11f); lineTo(16f, 12f)
            moveTo(14f, 18f); lineTo(13f, 19f); arcTo(4f, 4f, 0f, false, true, 7f, 13f); lineTo(8f, 12f)
        }
    }
    val Pulse by lazy { icon("pulse") { moveTo(3f, 12f); lineTo(7f, 12f); lineTo(9f, 7f); lineTo(13f, 17f); lineTo(15f, 12f); lineTo(21f, 12f) } }
    val Bars by lazy { icon("bars") { moveTo(3f, 20f); lineTo(21f, 20f); moveTo(7f, 16f); lineTo(7f, 11f); moveTo(12f, 16f); lineTo(12f, 6f); moveTo(17f, 16f); lineTo(17f, 9f) } }
    val Plane by lazy { icon("plane") { moveTo(12f, 3f); lineTo(12f, 21f); moveTo(12f, 9f); lineTo(3f, 14f); lineTo(3f, 16f); lineTo(12f, 13f); lineTo(21f, 16f); lineTo(21f, 14f); lineTo(12f, 9f); moveTo(9f, 20f); lineTo(15f, 20f) } }
    val List by lazy { icon("list") { moveTo(8f, 6f); lineTo(21f, 6f); moveTo(8f, 12f); lineTo(21f, 12f); moveTo(8f, 18f); lineTo(21f, 18f); moveTo(4f, 6f); lineTo(4.01f, 6f); moveTo(4f, 12f); lineTo(4.01f, 12f); moveTo(4f, 18f); lineTo(4.01f, 18f) } }
    val Wrench by lazy {
        icon("wrench") {
            moveTo(14.5f, 5.5f); arcTo(4f, 4f, 0f, false, false, 19.5f, 10.5f)
            lineTo(12f, 18f); arcTo(2.1f, 2.1f, 0f, false, true, 9f, 15f); lineTo(16.5f, 7.5f)
            moveTo(14.5f, 5.5f); lineTo(17f, 3f); lineTo(21f, 7f); lineTo(18.5f, 9.5f)
        }
    }
    val Refresh by lazy {
        icon("refresh") {
            moveTo(20f, 11f); arcTo(8f, 8f, 0f, true, false, 17.7f, 17.7f)
            moveTo(20f, 5f); lineTo(20f, 11f); lineTo(14f, 11f)
        }
    }

    private fun icon(name: String, block: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .path(
                stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round, pathFillType = PathFillType.NonZero, pathBuilder = block,
            )
            .build()
}
