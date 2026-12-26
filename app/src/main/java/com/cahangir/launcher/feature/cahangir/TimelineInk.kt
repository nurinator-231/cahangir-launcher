package com.cahangir.launcher.feature.cahangir

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.PlanInk
import com.cahangir.launcher.data.cahangir.PlanInkStore
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.designsystem.pressDepth
import kotlin.math.roundToInt

/** What a finger does on the timeline while drawing. */
enum class InkTool { PEN, MARKER, TEXT, ERASER }

/**
 * The Day view's pen layer and zoom, for one screen. Every change of the drawing is saved at once (per day, on this
 * phone, [PlanInkStore]); undo walks back through this visit's changes.
 */
@Stable
class InkState(private val store: PlanInkStore) {
    var day by mutableLongStateOf(-1L); private set
    var ink by mutableStateOf(PlanInk.Day()); private set
    var editing by mutableStateOf(false)
    var tool by mutableStateOf(InkTool.PEN)
    var color by mutableLongStateOf(PlanInk.COLORS.first())
    var hidden by mutableStateOf(store.hidden); private set
    var hourDp by mutableFloatStateOf(store.hourDp); private set
    /** The line under the finger, drawn live and kept only when the finger lifts. */
    val live = mutableStateListOf<PlanInk.Point>()
    /** The note being written or changed (its dialog is open). */
    var note by mutableStateOf<PlanInk.Note?>(null)
    private val history = mutableStateListOf<PlanInk.Day>()
    private var batchStart: PlanInk.Day? = null
    val canUndo: Boolean get() = history.isNotEmpty()

    fun open(day: Long) {
        if (day == this.day) return
        this.day = day; ink = store.load(day); history.clear(); live.clear(); note = null
    }

    fun commit(next: PlanInk.Day) {
        if (next == ink) return
        history.add(ink); while (history.size > 40) history.removeAt(0)
        ink = next; store.save(day, next)
    }

    /** Erasing is one step for undo however many lines one swipe takes. */
    fun beginBatch() { batchStart = ink }
    fun live(next: PlanInk.Day) { ink = next }
    fun endBatch() {
        val start = batchStart ?: return
        batchStart = null
        if (start != ink) { history.add(start); while (history.size > 40) history.removeAt(0); store.save(day, ink) }
    }

    fun undo() { val prev = history.removeLastOrNull() ?: return; ink = prev; store.save(day, prev) }
    fun clear() = commit(PlanInk.Day())
    fun toggleHidden() { hidden = !hidden; store.hidden = hidden }
    fun setHour(dp: Float) { hourDp = PlanInk.clampHour(dp) }
    fun saveZoom() { store.hourDp = hourDp }
    fun zoomStep(up: Boolean) { setHour(if (up) hourDp * 1.25f else hourDp / 1.25f); saveZoom() }
    fun startDrawing() { editing = true; if (hidden) toggleHidden() }
}

/**
 * Two fingers anywhere on the timeline: zoom around the fingers and move the day. Read before the list and the
 * blocks see the touch (Initial pass), so two fingers never scroll, drag a block or draw. One finger is left alone.
 */
fun Modifier.timelinePinch(onPinch: (zoom: Float, centroidY: Float, panY: Float) -> Unit, onEnd: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var pinching = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                pinching = true
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                onPinch(zoom, event.calculateCentroid(useCurrent = true).y, pan.y)
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
        if (pinching) onEnd()
    }
}

/**
 * One finger on the hours while drawing: a line (pen, marker), a note where it lifts (text), or rubbing lines out
 * (eraser). A second finger cancels the line, so a pinch never leaves a scribble. [toPoint] maps a touch in the
 * rail to the timeline (lane fraction, minute of the day).
 */
fun Modifier.inkInput(state: InkState, widthPx: Float, hourPx: Float, eraserPx: Float, toPoint: (Offset) -> PlanInk.Point): Modifier =
    pointerInput(state.tool, widthPx, hourPx) {
        awaitEachGesture {
            val down = awaitFirstDown()
            when (state.tool) {
                InkTool.TEXT -> {
                    val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                    up.consume()
                    val at = toPoint(up.position)
                    state.note = PlanInk.Note("n" + System.currentTimeMillis().toString(36), at.x, at.minute, "", state.color)
                }
                InkTool.ERASER -> {
                    down.consume()
                    state.beginBatch()
                    state.live(PlanInk.erase(state.ink, toPoint(down.position), widthPx, hourPx, eraserPx))
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1) break
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        if (c.positionChange() != Offset.Zero) {
                            c.consume()
                            state.live(PlanInk.erase(state.ink, toPoint(c.position), widthPx, hourPx, eraserPx))
                        }
                    }
                    state.endBatch()
                }
                InkTool.PEN, InkTool.MARKER -> {
                    down.consume()
                    state.live.clear(); state.live += toPoint(down.position)
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.count { it.pressed } > 1) { cancelled = true; break }
                        val c = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!c.pressed) break
                        if (c.positionChange() != Offset.Zero) { c.consume(); state.live += toPoint(c.position) }
                    }
                    val points = state.live.toList()
                    state.live.clear()
                    if (!cancelled && points.isNotEmpty()) {
                        val tool = if (state.tool == InkTool.MARKER) PlanInk.Tool.MARKER else PlanInk.Tool.PEN
                        state.commit(PlanInk.addStroke(state.ink, PlanInk.Stroke(tool, state.color, PlanInk.thin(points, widthPx, hourPx))))
                    }
                }
            }
        }
    }

/** Paints the day's lines (and the one being drawn) over the hours. [toPx] maps a timeline point to the rail. */
@Composable
fun InkCanvas(state: InkState, modifier: Modifier, toPx: (PlanInk.Point) -> Offset) {
    Canvas(modifier) {
        if (!state.hidden) state.ink.strokes.forEach { drawInk(it.points, it.tool, Color(it.color), toPx) }
        if (state.live.isNotEmpty()) drawInk(state.live, if (state.tool == InkTool.MARKER) PlanInk.Tool.MARKER else PlanInk.Tool.PEN, Color(state.color), toPx)
    }
}

private fun DrawScope.drawInk(points: List<PlanInk.Point>, tool: PlanInk.Tool, color: Color, toPx: (PlanInk.Point) -> Offset) {
    val marker = tool == PlanInk.Tool.MARKER
    val width = if (marker) 16.dp.toPx() else 3.dp.toPx()
    val c = if (marker) color.copy(alpha = 0.32f) else color
    if (points.size == 1) { drawCircle(c, width / 2f + if (marker) 0f else 1.dp.toPx(), toPx(points[0])); return }
    val path = Path()
    val first = toPx(points[0]); path.moveTo(first.x, first.y)
    // Smoothed through the midpoints, so a quick line reads as handwriting, not a polygon.
    for (i in 1 until points.size - 1) {
        val p = toPx(points[i]); val n = toPx(points[i + 1])
        path.quadraticTo(p.x, p.y, (p.x + n.x) / 2f, (p.y + n.y) / 2f)
    }
    val last = toPx(points.last()); path.lineTo(last.x, last.y)
    // The pen gets a soft dark underlay, so it reads on light blocks and on the glass alike.
    if (!marker) drawPath(path, Color.Black.copy(alpha = 0.35f), style = Stroke(width + 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(path, c, style = Stroke(width, cap = if (marker) StrokeCap.Square else StrokeCap.Round, join = StrokeJoin.Round))
}

/** The day's notes as small glass labels pinned to their time. Tappable only while drawing (text: change, eraser: remove). */
@Composable
fun InkNotes(state: InkState, scale: Float, toPx: (PlanInk.Point) -> Offset) {
    if (state.hidden) return
    state.ink.notes.forEach { n ->
        val color = Color(n.color)
        val at = toPx(PlanInk.Point(n.x, n.minute))
        val shape = RoundedCornerShape(8.dp)
        val interactive = state.editing && (state.tool == InkTool.TEXT || state.tool == InkTool.ERASER)
        Row(
            Modifier
                .offset { IntOffset(at.x.roundToInt(), (at.y - 12.dp.toPx()).roundToInt()) }
                .widthIn(max = 220.dp)
                .glass(shape, level = GlassLevel.Raised)
                .border(1.dp, color.copy(alpha = 0.7f), shape)
                .clip(shape)
                .then(if (interactive) Modifier.clickable(role = Role.Button) {
                    if (state.tool == InkTool.ERASER) state.commit(PlanInk.removeNote(state.ink, n.id)) else state.note = n
                } else Modifier)
                .padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.size(6.dp))
            Text(n.text, color = CahangirColors.TextPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = (12f * scale).coerceIn(11f, 17f).sp, fontWeight = FontWeight.Medium))
        }
    }
}

/** Zoom out / level / zoom in, the drawing key and show/hide: the row above the hours. Buttons are the no-pinch way in. */
@Composable
fun TimelineControls(state: InkState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        val pill = RoundedCornerShape(50)
        Row(Modifier.glass(pill, level = GlassLevel.Raised).clip(pill), verticalAlignment = Alignment.CenterVertically) {
            RoundTool(CahangirIcons.Minus, stringResource(R.string.zoom_out), selected = false, enabled = state.hourDp > PlanInk.MIN_HOUR_DP) { state.zoomStep(false) }
            Text(stringResource(R.string.zoom_level, (state.hourDp / PlanInk.DEFAULT_HOUR_DP * 100).roundToInt()),
                style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary, modifier = Modifier.widthIn(min = 40.dp))
            RoundTool(CahangirIcons.Plus, stringResource(R.string.zoom_in), selected = false, enabled = state.hourDp < PlanInk.MAX_HOUR_DP) { state.zoomStep(true) }
        }
        Spacer(Modifier.weight(1f))
        if (!state.ink.isEmpty) RoundTool(if (state.hidden) CahangirIcons.EyeOff else CahangirIcons.Eye,
            stringResource(if (state.hidden) R.string.ink_show else R.string.ink_hide), selected = false) { state.toggleHidden() }
        RoundTool(CahangirIcons.Pen, stringResource(R.string.ink_draw), selected = state.editing, raised = true) {
            if (state.editing) state.editing = false else state.startDrawing()
        }
    }
}

/**
 * The drawing tools, floating over the bottom of the Day view as a raised glass slab: tools on top, colours, undo,
 * clear and done below. Two fingers keep zooming and moving the day while it is open.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InkToolbar(state: InkState, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(26.dp)
    val shadow = CahangirColors.Shadow
    Column(
        modifier
            .drawBehind {
                // A soft floor shadow: the slab floats above the timeline it draws on.
                drawRoundRect(Brush.verticalGradient(listOf(Color.Transparent, shadow.copy(alpha = 0.55f))),
                    topLeft = Offset(8.dp.toPx(), 10.dp.toPx()), size = size.copy(width = size.width - 16.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(26.dp.toPx()))
            }
            .glass(shape, level = GlassLevel.Solid)
            .clip(shape)
            .padding(horizontal = Spacing.s, vertical = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(if (state.tool == InkTool.TEXT) R.string.ink_text_hint else R.string.ink_hint),
            style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, modifier = Modifier.padding(bottom = Spacing.xs))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            RoundTool(CahangirIcons.Pen, stringResource(R.string.ink_pen), state.tool == InkTool.PEN) { state.tool = InkTool.PEN }
            RoundTool(CahangirIcons.Marker, stringResource(R.string.ink_marker), state.tool == InkTool.MARKER) { state.tool = InkTool.MARKER }
            RoundTool(CahangirIcons.TextNote, stringResource(R.string.ink_text), state.tool == InkTool.TEXT) { state.tool = InkTool.TEXT }
            RoundTool(CahangirIcons.Eraser, stringResource(R.string.ink_eraser), state.tool == InkTool.ERASER) { state.tool = InkTool.ERASER }
            Box(Modifier.padding(horizontal = 2.dp).size(1.dp, 28.dp).background(CahangirColors.Hairline))
            RoundTool(CahangirIcons.Undo, stringResource(R.string.ink_undo), selected = false, enabled = state.canUndo) { state.undo() }
            RoundTool(CahangirIcons.Trash, stringResource(R.string.ink_clear), selected = false, enabled = !state.ink.isEmpty) { state.clear() }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(top = Spacing.xs)) {
            PlanInk.COLORS.forEachIndexed { i, c -> ColorDot(Color(c), INK_COLOR_NAMES[i], state.color == c, enabled = state.tool != InkTool.ERASER) { state.color = c } }
            Box(Modifier.padding(horizontal = 2.dp).size(1.dp, 28.dp).background(CahangirColors.Hairline))
            RoundTool(CahangirIcons.Close, stringResource(R.string.ink_done), selected = false, raised = true) { state.editing = false }
        }
    }
}

private val INK_COLOR_NAMES = listOf(R.string.ink_color_teal, R.string.ink_color_amber, R.string.ink_color_red, R.string.ink_color_blue, R.string.ink_color_white)

/** A 44dp round key (48dp touch target): sunk with an accent rim when selected, lifted when [raised]. */
@Composable
private fun RoundTool(icon: ImageVector, label: String, selected: Boolean, enabled: Boolean = true, raised: Boolean = false, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val accent = CahangirColors.Accent
    Box(
        Modifier.size(48.dp)
            .semantics { this.selected = selected; role = Role.Button; contentDescription = label }
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp)
                .pressDepth(interaction)
                .then(if (selected || raised) Modifier.glass(CircleShape, level = if (selected) GlassLevel.Card else GlassLevel.Raised) else Modifier)
                .then(if (selected) Modifier.border(1.5.dp, accent.copy(alpha = 0.9f), CircleShape) else Modifier)
                .clip(CircleShape)
                .then(if (selected) Modifier.background(accent.copy(alpha = 0.16f)) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = when { !enabled -> CahangirColors.TextMuted.copy(alpha = 0.4f); selected -> accent; else -> CahangirColors.TextSecondary },
                modifier = Modifier.size(20.dp))
        }
    }
}

/** A colour as a small glass bead; the chosen one sits lifted with a white ring. */
@Composable
private fun ColorDot(color: Color, name: Int, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(name)
    val flat = CahangirColors.Flat
    Box(
        Modifier.size(44.dp)
            .semantics { this.selected = selected; role = Role.RadioButton; contentDescription = label }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(if (selected) 30.dp else 24.dp)
                .graphicsLayer { alpha = if (enabled) 1f else 0.35f; shadowElevation = if (selected) 6.dp.toPx() else 0f; shape = CircleShape; clip = true }
                .background(color)
                .drawBehind { if (!flat) drawCircle(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.5f to Color.Transparent)) }
                .then(if (selected) Modifier.border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape) else Modifier),
        )
    }
}

/** Writing (or changing) one note: its text and colour. Saving it blank removes it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InkNoteDialog(state: InkState) {
    val note = state.note ?: return
    var text by remember(note.id) { mutableStateOf(note.text) }
    var color by remember(note.id) { mutableLongStateOf(note.color) }
    val exists = state.ink.notes.any { it.id == note.id }
    val close = { state.note = null }
    AlertDialog(
        onDismissRequest = close,
        containerColor = CahangirColors.SurfaceRaised,
        title = { Text(stringResource(R.string.ink_note_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                CahangirField(text, { if (it.length <= PlanInk.MAX_NOTE_LENGTH) text = it }, stringResource(R.string.ink_note_placeholder))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    PlanInk.COLORS.forEachIndexed { i, c -> ColorDot(Color(c), INK_COLOR_NAMES[i], color == c, enabled = true) { color = c } }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { state.commit(PlanInk.putNote(state.ink, note.copy(text = text, color = color))); state.color = color; close() },
                enabled = text.isNotBlank() || exists) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (exists) TextButton(onClick = { state.commit(PlanInk.removeNote(state.ink, note.id)); close() }) { Text(stringResource(R.string.delete), color = CahangirColors.Danger) }
                TextButton(onClick = close) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
