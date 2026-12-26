package com.cahangir.launcher.feature.cahangir

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.QrMatrix
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Sizes
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass

/*
 * The "Scan a QR code" popup on Devices. Presentation only: the scanner itself is still Google's code scanner
 * (Play services, no CAMERA permission), and everything after a scan is the unchanged approval flow
 * (ApprovePairing.kt: owner sign-in, review, approve / reject).
 *
 * Depth, back to front: the Devices page (blurred on Android 12+), a navy scrim, two glass plates stacked under
 * the card like a deck, the card itself (glass + a cool light from the top left), and inside it a viewfinder
 * carved into the glass with a faint QR and four lit corners. One scan beam sweeps once when the popup opens and
 * rests in the middle: no looping animation.
 */

/** Tags for tests. */
object ScanPromptTags {
    const val POPUP = "scan-prompt"
    const val SCRIM = "scan-prompt-scrim"
}

@Composable
fun ScanPromptPopup(
    visible: Boolean,
    onScan: () -> Unit,
    onPaste: () -> Unit,
    onDismiss: () -> Unit,
    onInvite: () -> Unit = {},
) {
    val title = stringResource(R.string.scan_prompt_title)
    GlassPopup(visible, title, onDismiss, ScanPromptTags.POPUP, ScanPromptTags.SCRIM) { accent, companion ->
        Viewfinder(accent, companion)
        Spacer(Modifier.height(Spacing.xl))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.s))
        Text(
            stringResource(R.string.scan_prompt_body), style = MaterialTheme.typography.bodyLarge,
            color = CahangirColors.TextSecondary, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.m))
        Text(
            stringResource(R.string.scan_prompt_trust), style = MaterialTheme.typography.bodySmall,
            color = CahangirColors.TextMuted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Spacing.xl))
        LitKey(stringResource(R.string.scan_prompt_open), onScan, accent, companion)
        Spacer(Modifier.height(Spacing.m))
        // The other direction: this phone shows a code and the new phone scans it (one scan, nothing to type there).
        Keycap(stringResource(R.string.invite_phone), onInvite, Modifier.fillMaxWidth(), icon = CahangirIcons.Devices, fill = true)
        Spacer(Modifier.height(Spacing.s))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Keycap(stringResource(R.string.approve_paste), onPaste, Modifier.weight(1f), fill = true)
            Keycap(stringResource(R.string.scan_prompt_later), onDismiss, Modifier.weight(1f), fill = true)
        }
    }
}

/**
 * The shared glass popup: scrim, two plates under the card (the deck), the card with its light, and the one-shot
 * rise. Back closes it first: its BackHandler registers when it appears, after the page's own.
 */
/** The title (and an optional line under it) at the top of a glass popup's card. */
@Composable
internal fun ColumnScope.GlassDialogHeading(title: String, body: String?) {
    Text(title, style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center)
    if (body != null) {
        Spacer(Modifier.height(Spacing.xs))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
    }
    Spacer(Modifier.height(Spacing.m))
}

/**
 * A [GlassPopup] in a window of its own, for pages that are themselves sheets or dialogs (an editor, the timetable):
 * the same glass card, deck plates and lit keys, drawn over everything.
 */
@Composable
internal fun GlassDialog(
    title: String,
    onDismiss: () -> Unit,
    tag: String = "glass-dialog",
    content: @Composable ColumnScope.(accent: Color, companion: Color) -> Unit,
) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        GlassPopup(visible = true, title = title, onDismiss = onDismiss, tag = tag, scrimTag = "$tag-scrim", content = content)
    }
}

@Composable
internal fun GlassPopup(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    tag: String,
    scrimTag: String,
    content: @Composable ColumnScope.(accent: Color, companion: Color) -> Unit,
) {
    BackHandler(enabled = visible, onBack = onDismiss)
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible

    AnimatedVisibility(visibleState = state, enter = fadeIn(tween(Motion.MEDIUM)), exit = fadeOut(tween(Motion.MEDIUM))) {
        val rise by transition.animateFloat({ tween(Motion.EXPAND, easing = Motion.Emphasized) }, label = "rise") { shown(it) }
        // The plates settle a beat after the card, so the stack reads as layers rather than one picture.
        val settle by transition.animateFloat(
            { tween(Motion.EXPAND + 120, delayMillis = if (targetState == EnterExitState.Visible) 70 else 0, easing = Motion.Emphasized) },
            label = "settle",
        ) { shown(it) }
        val scrimTop = CahangirColors.OverlayTop
        val scrimBottom = CahangirColors.OverlayBottom

        Box(Modifier.fillMaxSize().testTag(tag)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag(scrimTag)
                    .background(Brush.verticalGradient(listOf(scrimTop.copy(alpha = 0.64f), scrimBottom.copy(alpha = 0.82f))))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                    .clearAndSetSemantics { }, // the card's own close key is the accessible way out
            )
            Box(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(Spacing.l), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .widthIn(max = 380.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = rise
                            translationY = (1f - rise) * 32.dp.toPx()
                            val s = 0.94f + 0.06f * rise
                            scaleX = s; scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 1f)
                        },
                    contentAlignment = Alignment.TopCenter,
                ) {
                    val shape = RoundedCornerShape(Radii.sheet)
                    DeckPlate(inset = 30.dp, drop = 22.dp, settle = settle, opacity = 0.45f, shape = shape)
                    DeckPlate(inset = 15.dp, drop = 11.dp, settle = settle, opacity = 0.75f, shape = shape)
                    GlassCard(title, shape, content)
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.DeckPlate(
    inset: androidx.compose.ui.unit.Dp, drop: androidx.compose.ui.unit.Dp, settle: Float, opacity: Float,
    shape: RoundedCornerShape,
) {
    Box(
        Modifier
            .matchParentSize()
            .padding(horizontal = inset)
            .graphicsLayer { translationY = drop.toPx() * settle; alpha = settle }
            .glass(shape, opacity = opacity, level = GlassLevel.Card),
    )
}

@Composable
private fun GlassCard(title: String, shape: RoundedCornerShape, content: @Composable ColumnScope.(accent: Color, companion: Color) -> Unit) {
    val accent = CahangirColors.Accent
    val companion = remember(accent) { companionOf(accent) }
    val flat = CahangirColors.Flat
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { paneTitle = title }
            .glass(shape, opacity = 1.4f)
            .clip(shape)
            // A cool light from the top left (the Cahangir green) and the accent pooling bottom right.
            .drawBehind {
                if (flat) return@drawBehind
                drawRect(Brush.radialGradient(listOf(companion.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.12f, 0f), radius = size.width * 0.95f))
                drawRect(Brush.radialGradient(listOf(accent.copy(alpha = 0.10f), Color.Transparent), center = Offset(size.width, size.height), radius = size.width * 0.9f))
            }
            // Short screens, landscape or a large font: the card scrolls instead of squeezing its keys.
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.xl, vertical = Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Inside a popup, keys and chips stand on the card, not on the wallpaper: they get the solid 3D slab, so none of
        // them shows a piece of the wallpaper through the card.
        val env = com.cahangir.launcher.designsystem.LocalLiquid.current
        androidx.compose.runtime.CompositionLocalProvider(
            com.cahangir.launcher.designsystem.LocalLiquid provides env.copy(backdrop = null),
        ) { content(accent, companion) }
    }
}

/**
 * A viewfinder carved into the glass: dark well, lit corners and one scan-beam sweep.
 * Without [code] it shows a faint made-up QR (decorative, scanning side) and the beam rests in the middle.
 * With [code] it shows this phone's real QR code on a light raised tile with a quiet zone, dark on light for every
 * scanner whatever the theme; its beam sweeps once and then fades, so nothing is left drawn over the code.
 * [dim] (0–1) veils an expired code; [done] replaces it with a check.
 */
@Composable
internal fun Viewfinder(
    accent: Color,
    companion: Color,
    modifier: Modifier = Modifier,
    code: QrMatrix? = null,
    dim: Float = 0f,
    done: Boolean = false,
    side: androidx.compose.ui.unit.Dp = 196.dp,
) {
    val beam = remember(code) { Animatable(0f) }
    val beamAlpha = remember(code) { Animatable(1f) }
    LaunchedEffect(code, done) {
        if (done) { beamAlpha.snapTo(0f); return@LaunchedEffect }
        beam.animateTo(1f, tween(1300, delayMillis = 180, easing = Motion.Standard))
        if (code == null) beam.animateTo(0.5f, tween(700, easing = Motion.Emphasized))
        else beamAlpha.animateTo(0f, tween(Motion.MEDIUM))
    }
    val veil by animateFloatAsState(dim, tween(Motion.MEDIUM), label = "veil")
    val check by animateFloatAsState(if (done) 1f else 0f, tween(Motion.EXPAND, easing = Motion.Emphasized), label = "check")
    val text = CahangirColors.TextPrimary
    val shadow = CahangirColors.Shadow
    val edge = CahangirColors.EdgeLight
    val well = CahangirColors.OverlayBottom
    Canvas(modifier.size(side).clearAndSetSemantics { }) {
        val r = CornerRadius(26.dp.toPx())
        // The well: darker toward the top, as if the light falls into it; the lit edge is the bottom one.
        drawRoundRect(Brush.verticalGradient(listOf(shadow.copy(alpha = 0.62f), well.copy(alpha = 0.42f))), cornerRadius = r)
        drawRoundRect(
            Brush.verticalGradient(0f to shadow.copy(alpha = 0.55f), 0.25f to Color.Transparent, 0.8f to Color.Transparent, 1f to edge.copy(alpha = edge.alpha * 0.9f)),
            cornerRadius = r, style = Stroke(1.5.dp.toPx()),
        )
        when {
            check > 0f -> drawCheck(check, accent, companion)
            code != null -> drawRealQr(code, veil, well)
            else -> drawQr(text, beam.value, accent, companion)
        }
        drawCorners(accent, companion)
        if (beamAlpha.value > 0f && check == 0f) drawBeam(beam.value, accent, companion, beamAlpha.value)
        // A reflection across the glass that covers the well (kept off a live code's tile).
        if (code == null || check > 0f) drawRoundRect(
            Brush.linearGradient(0f to Color.White.copy(alpha = 0.07f), 0.35f to Color.Transparent, start = Offset.Zero, end = Offset(size.width, size.height)),
            cornerRadius = r,
        )
    }
}

/** Paper and ink of a live QR code: fixed, because a scanner needs dark on light whatever the theme. */
private val QR_PAPER = Color(0xFFF1F5FB)
private val QR_INK = Color(0xFF0D1626)

private fun DrawScope.drawRealQr(code: QrMatrix, veil: Float, well: Color) {
    val tile = size.minDimension * 0.76f
    val origin = Offset((size.width - tile) / 2f, (size.height - tile) / 2f)
    val corner = CornerRadius(14.dp.toPx())
    // The tile stands up out of the well: a soft drop under it, then the paper with a light top lip.
    for ((dy, a) in listOf(2.dp.toPx() to 0.35f, 5.dp.toPx() to 0.18f)) {
        drawRoundRect(Color.Black.copy(alpha = a), Offset(origin.x, origin.y + dy), Size(tile, tile), corner)
    }
    drawRoundRect(QR_PAPER, origin, Size(tile, tile), corner)
    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.9f), Color.Transparent), startY = origin.y, endY = origin.y + 10.dp.toPx()),
        origin, Size(tile, tile), corner, style = Stroke(1.dp.toPx()))
    val quiet = 4 // modules of light margin on every side, as the QR standard asks
    val cell = tile / (code.size + 2 * quiet)
    val start = Offset(origin.x + quiet * cell, origin.y + quiet * cell)
    val seam = 0.6f // a hair of overlap, so neighbouring modules never show a light line between them
    for (y in 0 until code.size) for (x in 0 until code.size) {
        if (code[x, y]) drawRect(QR_INK, Offset(start.x + x * cell, start.y + y * cell), Size(cell + seam, cell + seam))
    }
    if (veil > 0f) drawRoundRect(well.copy(alpha = 0.86f * veil), origin, Size(tile, tile), corner)
}

private fun DrawScope.drawCheck(t: Float, accent: Color, companion: Color) {
    val c = Offset(size.width / 2f, size.height / 2f)
    val rad = size.minDimension * 0.24f
    drawCircle(Brush.radialGradient(listOf(companion.copy(alpha = 0.28f * t), Color.Transparent), center = c, radius = rad * 1.9f), rad * 1.9f, c)
    drawCircle(Brush.linearGradient(listOf(companion, accent), start = Offset(c.x - rad, c.y - rad), end = Offset(c.x + rad, c.y + rad)),
        rad, c, alpha = t, style = Stroke(3.dp.toPx()))
    val path = Path().apply {
        moveTo(c.x - rad * 0.42f, c.y + rad * 0.02f); lineTo(c.x - rad * 0.1f, c.y + rad * 0.34f); lineTo(c.x + rad * 0.46f, c.y - rad * 0.3f)
    }
    drawPath(path, Brush.linearGradient(listOf(companion, accent)), alpha = t, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
}

private fun shown(s: EnterExitState): Float = if (s == EnterExitState.Visible) 1f else 0f

private const val QR_N = 21

/** A fixed, made-up QR-like pattern (three finder squares + scattered modules). It encodes nothing. */
private val QR_MODULES: List<Pair<Int, Int>> = buildList {
    fun finder(x: Int, y: Int) = (x in 0..6 && y in 0..6) || (x in QR_N - 7 until QR_N && y in 0..6) || (x in 0..6 && y in QR_N - 7 until QR_N)
    for (y in 0 until QR_N) for (x in 0 until QR_N) {
        if (finder(x, y)) {
            val fx = if (x >= QR_N - 7) x - (QR_N - 7) else x
            val fy = if (y >= QR_N - 7) y - (QR_N - 7) else y
            val ring = fx == 0 || fx == 6 || fy == 0 || fy == 6
            val core = fx in 2..4 && fy in 2..4
            if (ring || core) add(x to y)
        } else if (y == 6 || x == 6) {
            if ((x + y) % 2 == 0) add(x to y) // timing rows, as in a real code
        } else if (!(x <= 7 && y <= 7) && !(x >= QR_N - 8 && y <= 7) && !(x <= 7 && y >= QR_N - 8)) {
            var h = x * 374761393 + y * 668265263 // fixed hash: the same pattern every time
            h = (h xor (h ushr 13)) * 1274126177
            if ((h ushr 16) and 0xFF < 118) add(x to y)
        }
    }
}

private fun DrawScope.drawQr(color: Color, beam: Float, accent: Color, companion: Color) {
    val side = size.minDimension * 0.58f
    val origin = Offset((size.width - side) / 2f, (size.height - side) / 2f)
    val cell = side / QR_N
    val beamY = beamY(beam)
    val reach = 22.dp.toPx()
    val dot = Size(cell * 0.82f, cell * 0.82f)
    val corner = CornerRadius(cell * 0.28f)
    for ((x, y) in QR_MODULES) {
        val top = origin.y + y * cell
        val near = (1f - kotlin.math.abs(top + cell / 2f - beamY) / reach).coerceIn(0f, 1f)
        val tint = if (near > 0f) lerpColor(color, if (x % 2 == 0) companion else accent, near) else color
        drawRoundRect(tint.copy(alpha = 0.16f + 0.5f * near), Offset(origin.x + x * cell, top), dot, corner)
    }
}

private fun DrawScope.drawCorners(accent: Color, companion: Color) {
    val m = 18.dp.toPx()
    val len = 30.dp.toPx()
    val bend = 12.dp.toPx()
    val w = size.width; val h = size.height
    val path = Path().apply {
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            moveTo(x, y + dy * len); lineTo(x, y + dy * bend)
            quadraticTo(x, y, x + dx * bend, y); lineTo(x + dx * len, y)
        }
        corner(m, m, 1f, 1f); corner(w - m, m, -1f, 1f); corner(w - m, h - m, -1f, -1f); corner(m, h - m, 1f, -1f)
    }
    val brush = Brush.linearGradient(listOf(companion, accent), start = Offset.Zero, end = Offset(w, h))
    drawPath(path, brush, alpha = 0.18f, style = Stroke(10.dp.toPx(), cap = StrokeCap.Round)) // glow
    drawPath(path, brush, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
}

private fun DrawScope.beamY(beam: Float): Float {
    val m = 30.dp.toPx()
    return m + (size.height - 2 * m) * beam
}

private fun DrawScope.drawBeam(beam: Float, accent: Color, companion: Color, alpha: Float = 1f) {
    val y = beamY(beam)
    val m = 26.dp.toPx()
    val trail = 26.dp.toPx()
    // A soft oval glow around the line (no hard edges), then the line itself, brightest in the middle.
    val center = Offset(size.width / 2f, y)
    val radius = size.width / 2f - m
    withTransform({ scale(1f, trail / radius, pivot = center) }) {
        drawCircle(Brush.radialGradient(listOf(companion.copy(alpha = 0.26f), Color.Transparent), center = center, radius = radius), radius, center, alpha = alpha)
    }
    drawLine(
        Brush.horizontalGradient(0f to Color.Transparent, 0.3f to companion, 0.7f to accent, 1f to Color.Transparent, startX = m, endX = size.width - m),
        Offset(m, y), Offset(size.width - m, y), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round, alpha = alpha,
    )
}

/** The primary key: lit from inside (accent to green), with a skirt it sinks onto when pressed. */
@Composable
internal fun LitKey(text: String, onClick: () -> Unit, accent: Color, companion: Color, icon: androidx.compose.ui.graphics.vector.ImageVector? = CahangirIcons.Scan) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val down by animateFloatAsState(if (pressed) 1f else 0f, tween(Motion.SHORT, easing = Motion.Standard), label = "litkey")
    val travel = 4.dp
    val shape = RoundedCornerShape(50)
    val skirt = lerpColor(accent, CahangirColors.Shadow, 0.55f)
    val edge = CahangirColors.EdgeLight
    val onAccent = CahangirColors.OnAccent
    val flat = CahangirColors.Flat
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = Sizes.touch + 6.dp + travel)
            .drawBehind {
                if (!flat) drawRoundRect(skirt, topLeft = Offset(0f, travel.toPx()), size = Size(size.width, size.height - travel.toPx()), cornerRadius = CornerRadius(size.height / 2f))
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = Sizes.touch + 6.dp)
                .graphicsLayer { translationY = down * travel.toPx() }
                .clip(shape)
                .background(Brush.horizontalGradient(listOf(accent, if (flat) accent else lerpColor(accent, companion, 0.55f))))
                .drawBehind {
                    if (flat) return@drawBehind
                    // Light on the top half of the cap and a thin bright lip.
                    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.22f), 0.5f to Color.Transparent))
                    drawRoundRect(edge.copy(alpha = 0.5f), cornerRadius = CornerRadius(size.height / 2f), style = Stroke(1.dp.toPx()))
                }
                .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
                .padding(horizontal = Spacing.xl, vertical = Spacing.m),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = onAccent, modifier = Modifier.size(Sizes.iconSmall))
                Spacer(Modifier.width(Spacing.s))
            }
            Text(text, style = MaterialTheme.typography.titleMedium, color = onAccent)
        }
    }
}

/**
 * The Cahangir green: the theme's accent turned 52° toward green, so it follows every preset (Midnight Navy's
 * #9CC3F0 becomes a soft mint) instead of being a hardcoded second accent.
 */
internal fun companionOf(accent: Color): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
    hsv[0] = (hsv[0] - 52f + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor((accent.alpha * 255).toInt(), hsv))
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = androidx.compose.ui.graphics.lerp(a, b, t)
