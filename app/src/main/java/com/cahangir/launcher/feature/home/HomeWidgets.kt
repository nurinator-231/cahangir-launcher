package com.cahangir.launcher.feature.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import com.cahangir.launcher.R
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.glass
import android.appwidget.AppWidgetHostView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.cahangir.launcher.core.config.HomeWidget
import com.cahangir.launcher.data.widgets.WidgetHost
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing

/** The app's widget host; null in previews and tests (widgets are then simply not drawn). */
val LocalWidgetHost = compositionLocalOf<WidgetHost?> { null }

/**
 * One native widget at its grid size. The provider is told the exact size in dp, so its app picks the layout it made
 * for that size (as on any launcher). While editing, a layer above it takes the touches, so the widget never reacts
 * and the drag moves it. A widget whose app is gone shows a quiet note while editing (and nothing otherwise).
 */
@Composable
fun HomeWidgetView(w: HomeWidget, size: DpSize, interactive: Boolean) {
    val host = LocalWidgetHost.current ?: return
    val info = remember(w.id) { host.info(w.id) }
    val shape = RoundedCornerShape(Radii.card)
    if (info == null) {
        if (!interactive) Box(Modifier.fillMaxSize().padding(4.dp).glass(shape).clip(shape).padding(Spacing.m), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.widget_unavailable), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary)
        }
        return
    }
    Box(Modifier.fillMaxSize().padding(4.dp).clip(shape)) {
        AndroidView(
            // No extra padding of the host's own: the widget gets exactly the size it is told (an older widget would
            // otherwise be laid out for the cell and drawn inset in it, so its edges were cut off).
            factory = { ctx -> host.createView(ctx, w.id, info).apply { setPadding(0, 0, 0, 0) } },
            modifier = Modifier.matchParentSize(),
            update = { v: AppWidgetHostView ->
                val wDp = (size.width.value - 8f).toInt().coerceAtLeast(1); val hDp = (size.height.value - 8f).toInt().coerceAtLeast(1)
                // Told once per size: every tell makes the widget's app rebuild it, and telling it on each redraw kept
                // some widgets (a search bar) rebuilding and half drawn.
                val told = wDp to hDp
                if (v.tag != told) {
                    v.tag = told
                    if (v.paddingLeft != 0 || v.paddingTop != 0) v.setPadding(0, 0, 0, 0)
                    tellSize(v, wDp, hDp)
                }
            },
        )
        // Editing: the topmost sibling takes the touches (the widget below gets none); the parent's drag still works.
        if (!interactive) Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial) } })
    }
}

/**
 * Tells the widget its exact size. From Android 12 the app gets the size list too, so a widget made of several layouts
 * (responsive, like a search bar or a photo frame) picks the one for this size instead of a phone-wide guess.
 */
private fun tellSize(v: AppWidgetHostView, wDp: Int, hDp: Int) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        val options = android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, wDp)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, wDp)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, hDp)
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, hDp)
        }
        v.updateAppWidgetSize(options, listOf(android.util.SizeF(wDp.toFloat(), hDp.toFloat())))
    } else {
        @Suppress("DEPRECATION")
        v.updateAppWidgetSize(null, wDp, hDp, wDp, hDp)
    }
}
