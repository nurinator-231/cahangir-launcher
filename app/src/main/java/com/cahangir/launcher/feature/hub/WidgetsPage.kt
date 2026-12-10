package com.cahangir.launcher.feature.hub

import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.HomeLayout
import com.cahangir.launcher.core.config.HomeWidget
import com.cahangir.launcher.data.widgets.WidgetHost
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.KeyRow
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The three widget heights offered (dp). Any stored value between 80 and 480 still works. */
private val HEIGHTS = listOf(120f to R.string.widgets_small, 180f to R.string.widgets_medium, 280f to R.string.widgets_large)

/**
 * Tools → Widgets: the native widgets below the home modules. Add one from the system's widget list (the system
 * asks for permission the first time), then reorder, resize or remove it here.
 */
@Composable
fun WidgetsPage(
    host: WidgetHost,
    placed: List<HomeWidget>,
    onAdd: (AppWidgetProviderInfo) -> Unit,
    onRemove: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onHeight: (Int, Float) -> Unit,
    onBack: () -> Unit,
) {
    var picking by rememberSaveable { mutableStateOf(placed.isEmpty()) }
    val providers by produceState<List<AppWidgetProviderInfo>?>(null, picking) {
        if (picking) value = withContext(Dispatchers.IO) { host.providers() }
    }
    val full = placed.size >= HomeLayout.MAX_WIDGETS
    OverlaySurface {
        PanelHeader(stringResource(R.string.widgets_title), onBack, stringResource(R.string.back))
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = Spacing.l, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            if (placed.isEmpty()) item { Quiet(stringResource(R.string.widgets_empty)) }
            items(placed, key = { it.id }) { w ->
                val info = remember(w.id) { host.info(w.id) }
                PlacedRow(host, w, info, first = w == placed.first(), last = w == placed.last(), onRemove, onMove, onHeight)
            }
            item {
                KeyRow {
                    Keycap(
                        stringResource(if (picking) R.string.widgets_hide_list else R.string.widgets_add),
                        { picking = !picking }, selected = picking, icon = CahangirIcons.Plus, enabled = !full || picking,
                    )
                }
                if (full) Quiet(stringResource(R.string.widgets_full, HomeLayout.MAX_WIDGETS))
            }
            if (picking) {
                val list = providers
                when {
                    list == null -> item { Quiet(stringResource(R.string.workspace_loading)) }
                    list.isEmpty() -> item { Quiet(stringResource(R.string.widgets_none_installed)) }
                    else -> items(list, key = { "${it.provider.flattenToString()}#${it.profile.hashCode()}" }) { info ->
                        ProviderRow(host, info, enabled = !full) { onAdd(info) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlacedRow(
    host: WidgetHost, w: HomeWidget, info: AppWidgetProviderInfo?, first: Boolean, last: Boolean,
    onRemove: (Int) -> Unit, onMove: (Int, Int) -> Unit, onHeight: (Int, Float) -> Unit,
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(Radii.card)
    Column(Modifier.fillMaxWidth().glass(shape).clip(shape).padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(
            info?.loadLabel(context.packageManager) ?: stringResource(R.string.widgets_missing),
            style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        info?.let { Text(host.appLabel(it), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 1) }
        KeyRow {
            HEIGHTS.forEach { (h, label) -> Keycap(stringResource(label), { onHeight(w.id, h) }, selected = w.heightDp == h, role = Role.RadioButton) }
        }
        KeyRow {
            Keycap(stringResource(R.string.widgets_up), { onMove(w.id, -1) }, icon = CahangirIcons.ChevronUp, enabled = !first)
            Keycap(stringResource(R.string.widgets_down), { onMove(w.id, 1) }, icon = CahangirIcons.ChevronDown, enabled = !last)
            Keycap(stringResource(R.string.widgets_remove), { onRemove(w.id) }, icon = CahangirIcons.Trash)
        }
    }
}

@Composable
private fun ProviderRow(host: WidgetHost, info: AppWidgetProviderInfo, enabled: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = with(density) { 56.dp.roundToPx() }
    val preview by produceState<ImageBitmap?>(null, info) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val d: Drawable? = info.loadPreviewImage(context, density.density.toInt() * 160) ?: info.loadIcon(context, density.density.toInt() * 160)
                d?.toBitmap(sizePx, sizePx)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val shape = RoundedCornerShape(Radii.small)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).glass(shape).clip(shape)
            .clickable(enabled = enabled, onClick = onClick).semantics { role = Role.Button }
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { preview?.let { Image(it, null) } }
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f)) {
            Text(info.loadLabel(context.packageManager), style = MaterialTheme.typography.titleSmall, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(host.appLabel(info), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.padding(vertical = Spacing.xs))
}
