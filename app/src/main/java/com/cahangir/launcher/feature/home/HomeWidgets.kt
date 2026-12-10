package com.cahangir.launcher.feature.home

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
 * Native widgets stacked below the module grid. A widget whose provider is gone (app uninstalled) is skipped
 * and stays listed in Tools → Widgets, where it can be removed. While editing, a layer takes the taps so no
 * widget reacts.
 */
@Composable
fun HomeWidgetStack(widgets: List<HomeWidget>, interactive: Boolean, onEdit: () -> Unit) {
    val host = LocalWidgetHost.current ?: return
    val density = LocalDensity.current
    Column(Modifier.fillMaxWidth()) {
        widgets.forEach { w ->
            val info = remember(w.id) { host.info(w.id) }
            if (info != null) key(w.id) {
                Spacer(Modifier.height(Spacing.s))
                // The widget's size in dp, told to the provider so it can pick a layout that fits.
                var sizeDp by remember { mutableStateOf<IntSize?>(null) }
                Box(Modifier.fillMaxWidth().height(w.heightDp.dp).clip(RoundedCornerShape(Radii.card))) {
                    AndroidView(
                        factory = { ctx -> host.createView(ctx, w.id, info) },
                        modifier = Modifier.matchParentSize().onSizeChanged { s ->
                            sizeDp = IntSize((s.width / density.density).toInt(), (s.height / density.density).toInt())
                        },
                        update = { v: AppWidgetHostView ->
                            sizeDp?.let { d ->
                                @Suppress("DEPRECATION") // the Bundle/SizeF overload needs API 31; minSdk is 29
                                v.updateAppWidgetSize(null, d.width, d.height, d.width, d.height)
                            }
                        },
                    )
                    if (!interactive) {
                        Box(Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null, onClick = onEdit))
                    }
                }
            }
        }
    }
}
