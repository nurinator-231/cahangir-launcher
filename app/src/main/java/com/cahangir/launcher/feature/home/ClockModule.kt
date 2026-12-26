package com.cahangir.launcher.feature.home

import android.graphics.Typeface
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cahangir.launcher.core.config.ClockBackground
import com.cahangir.launcher.core.config.ClockConfig
import com.cahangir.launcher.core.config.ClockFont
import com.cahangir.launcher.core.config.DateStyle
import com.cahangir.launcher.core.config.DatePosition
import com.cahangir.launcher.core.config.HorizontalAlign
import com.cahangir.launcher.core.config.HourFormat
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.WallpaperTextShadow
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.delay

private val condensed by lazy { FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL)) }
private val serifMono by lazy { FontFamily(Typeface.create("serif-monospace", Typeface.NORMAL)) }

fun ClockFont.family(): FontFamily = when (this) {
    ClockFont.SANS -> FontFamily.SansSerif
    ClockFont.SANS_CONDENSED -> condensed
    ClockFont.SERIF -> FontFamily.Serif
    ClockFont.MONO -> FontFamily.Monospace
    ClockFont.SERIF_MONO -> serifMono
}

/**
 * Seconds need a per-second update; it only runs while seconds are enabled AND the launcher is
 * resumed. Minute updates come from the system TIME_TICK broadcast ([minuteMillis]).
 */
@Composable
private fun rememberDisplayTime(minuteMillis: Long, showSeconds: Boolean): Long {
    var now by remember { mutableLongStateOf(minuteMillis) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(minuteMillis, showSeconds) {
        now = System.currentTimeMillis()
        if (!showSeconds) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                now = System.currentTimeMillis()
                delay(1000L - now % 1000L)
            }
        }
    }
    return if (showSeconds) now else minuteMillis
}

@Composable
fun ClockModule(
    config: ClockConfig,
    minuteMillis: Long,
    modifier: Modifier = Modifier,
    /** On the home grid: the cell area. The time shrinks to fit it (never grows past [ClockConfig.sizeSp]). */
    fitInto: DpSize? = null,
) {
    val fontScale = LocalDensity.current.fontScale
    val fitted = if (fitInto == null) config else {
        val dateDp = if (config.showDate) config.dateSizeSp * fontScale * 1.6f else 0f
        val captionDp = if (config.caption.isNotBlank()) 26f * fontScale else 0f
        val byHeight = (fitInto.height.value - dateDp - captionDp - 8f) / (config.lineHeightScale * fontScale)
        val chars = 5 + (if (config.showSeconds) 3 else 0)
        val byWidth = fitInto.width.value / (chars * 0.58f * fontScale)
        config.copy(sizeSp = minOf(config.sizeSp, byHeight, byWidth).coerceAtLeast(18f), topOffsetDp = 0f, widthFraction = 1f)
    }
    ClockContent(fitted, minuteMillis, modifier)
}

@Composable
private fun ClockContent(config: ClockConfig, minuteMillis: Long, modifier: Modifier) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val is24h = when (config.hourFormat) {
        HourFormat.SYSTEM -> DateFormat.is24HourFormat(context)
        HourFormat.H12 -> false
        HourFormat.H24 -> true
    }
    val timePattern = (if (is24h) "HH:mm" else "h:mm") + if (config.showSeconds) ":ss" else ""
    val timeFormat = remember(locale, timePattern) { SimpleDateFormat(timePattern, locale) }
    val dateSkeleton = when (config.dateStyle) {
        DateStyle.LONG -> "MMMMd"
        DateStyle.MEDIUM -> "MMMd"
        DateStyle.SHORT -> "Md"
        DateStyle.NUMERIC -> "yMd"
    }.let { if (config.showWeekday) (if (config.dateStyle == DateStyle.LONG) "EEEE" else "EEE") + it else it }
    val dateFormat = remember(locale, dateSkeleton) { SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, dateSkeleton), locale) }

    val now = rememberDisplayTime(minuteMillis, config.showSeconds)
    val date = Date(now)

    val baseColor = config.color?.let { Color(it) } ?: CahangirColors.WallpaperText
    val textAlign = when (config.align) {
        HorizontalAlign.START -> TextAlign.Start
        HorizontalAlign.CENTER -> TextAlign.Center
        HorizontalAlign.END -> TextAlign.End
    }
    val shadow = if (config.shadow && !com.cahangir.launcher.designsystem.LocalThemeTokens.current.flat) WallpaperTextShadow else null
    val timeStyle = TextStyle(
        fontFamily = config.font.family(),
        fontWeight = FontWeight(config.weight),
        fontSize = config.sizeSp.sp,
        lineHeight = (config.sizeSp * config.lineHeightScale).sp,
        letterSpacing = config.letterSpacingEm.em,
        color = baseColor.copy(alpha = config.opacity),
        textAlign = textAlign,
        shadow = shadow,
    )
    val dateStyle = MaterialTheme.typography.titleMedium.copy(
        fontFamily = config.font.family(),
        fontSize = config.dateSizeSp.sp,
        color = (if (config.accentDate) CahangirColors.WallpaperAccent else baseColor.copy(alpha = 0.8f)).copy(alpha = config.opacity),
        textAlign = textAlign,
        shadow = shadow,
    )
    val horizontal = when (config.align) {
        HorizontalAlign.START -> Alignment.Start
        HorizontalAlign.CENTER -> Alignment.CenterHorizontally
        HorizontalAlign.END -> Alignment.End
    }

    val dateText = dateFormat.format(date).let { if (config.dateAllCaps) it.uppercase(locale) else it }
    // Above the time, the date is a small spaced label (the signature layout); below, a regular line.
    val dateAboveStyle = dateStyle.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.1.em)
    val captionStyle = MaterialTheme.typography.bodyLarge.copy(
        color = baseColor.copy(alpha = 0.78f * config.opacity),
        textAlign = textAlign,
        shadow = shadow,
    )

    val content: @Composable () -> Unit = {
        if (config.compact) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = horizontal) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.m, horizontal),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(timeFormat.format(date), style = timeStyle, maxLines = 1)
                    if (config.showDate) Text(dateText, style = dateStyle, maxLines = 1, modifier = Modifier.padding(bottom = 10.dp))
                }
                if (config.caption.isNotBlank()) Text(config.caption, style = captionStyle)
            }
        } else {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = horizontal) {
                if (config.showDate && config.datePosition == DatePosition.ABOVE) {
                    Text(dateText, style = dateAboveStyle, maxLines = 1, modifier = Modifier.padding(horizontal = 2.dp))
                }
                Text(timeFormat.format(date), style = timeStyle, maxLines = 1, softWrap = false)
                if (config.showDate && config.datePosition == DatePosition.BELOW) {
                    Text(dateText, style = dateStyle, modifier = Modifier.padding(horizontal = 2.dp))
                }
                if (config.caption.isNotBlank()) {
                    Text(config.caption, style = captionStyle, modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp))
                }
            }
        }
    }

    Box(modifier.fillMaxWidth().padding(top = config.topOffsetDp.dp), contentAlignment = horizontal.toBoxAlignment()) {
        Box(Modifier.fillMaxWidth(config.widthFraction)) {
            if (config.background == ClockBackground.GLASS) GlassCard(Modifier.fillMaxWidth()) { content() } else content()
        }
    }
}

private fun Alignment.Horizontal.toBoxAlignment(): Alignment = when (this) {
    Alignment.CenterHorizontally -> Alignment.TopCenter
    Alignment.End -> Alignment.TopEnd
    else -> Alignment.TopStart
}
