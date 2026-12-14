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
            factory = { ctx -> host.createView(ctx, w.id, info) },
            modifier = Modifier.matchParentSize(),
            update = { v: AppWidgetHostView ->
                val wDp = (size.width.value - 8f).toInt().coerceAtLeast(1); val hDp = (size.height.value - 8f).toInt().coerceAtLeast(1)
                @Suppress("DEPRECATION") // the Bundle/SizeF overload needs API 31; minSdk is 29, and this one works on all
                v.updateAppWidgetSize(null, wDp, hDp, wDp, hDp)
            },
        )
        // Editing: the topmost sibling takes the touches (the widget below gets none); the parent's drag still works.
        if (!interactive) Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial) } })
    }
}
