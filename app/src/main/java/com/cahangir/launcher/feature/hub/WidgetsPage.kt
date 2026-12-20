package com.cahangir.launcher.feature.hub

import android.appwidget.AppWidgetProviderInfo
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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

/** One widget the phone offers, with what the list shows and searches (read off the main thread). */
private class Offer(val info: AppWidgetProviderInfo, val app: String, val label: String, val cols: Int, val rows: Int) {
    val key = "${info.provider.flattenToString()}#${info.profile.hashCode()}"
}

/**
 * Tools → Widgets: add a native widget (the system asks for permission the first time); it lands on the home grid at the
 * size its app prefers. Moving and resizing happen on home (Edit layout), within the sizes the widget's app allows; this
 * page lists them and removes them. The picker is grouped by app, each app on one glass card with its widgets as tiles:
 * the app's own preview kept in its shape in a carved well, the widget's name and its size in cells. A search finds a
 * widget by its own name or its app's.
 */
@Composable
fun WidgetsPage(
    host: WidgetHost,
    placed: List<HomeWidget>,
    onAdd: (AppWidgetProviderInfo) -> Unit,
    onRemove: (Int) -> Unit,
    onBack: () -> Unit,
    gridColumns: Int = com.cahangir.launcher.core.config.HomeGrid.DEFAULT_COLUMNS,
    gridRows: Int = com.cahangir.launcher.core.config.HomeGrid.DEFAULT_ROWS,
    /** Cahangir's own widgets, listed first (null = not offered here). */
    cahangir: CahangirWidgetChoices? = null,
) {
    val context = LocalContext.current
    var picking by rememberSaveable { mutableStateOf(placed.isEmpty()) }
    var query by rememberSaveable { mutableStateOf("") }
    val offers by produceState<List<Offer>?>(null, picking) {
        if (picking) value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            host.providers().map { info ->
                val sp = runCatching { host.spans(info, gridColumns, gridRows) }.getOrNull()
                Offer(info, host.appLabel(info), info.loadLabel(pm).toString(), sp?.defCols ?: 1, sp?.defRows ?: 1)
            }
        }
    }
    val groups = remember(offers, query) {
        val q = query.trim()
        offers?.filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) || it.app.contains(q, ignoreCase = true) }
            ?.groupBy { it.app }?.toList()
    }
    val full = placed.size >= HomeLayout.MAX_WIDGETS
    OverlaySurface {
        PanelHeader(stringResource(R.string.widgets_title), onBack, stringResource(R.string.back))
        LazyColumn(
            Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
            contentPadding = PaddingValues(horizontal = Spacing.l, vertical = Spacing.s),
            verticalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            // Cahangir's own widgets first: drawn in the theme, always up to date, no permission to ask.
            if (cahangir != null) item(key = "cahangir-widgets") { CahangirWidgetsCard(cahangir, gridColumns, gridRows) }
            if (placed.isEmpty()) item { Quiet(stringResource(R.string.widgets_empty)) }
            else item { Quiet(stringResource(R.string.widgets_arrange_hint)) }
            items(placed, key = { it.id }) { w ->
                val info = remember(w.id) { host.info(w.id) }
                PlacedRow(host, w, info, onRemove)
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
                item(key = "widget-search") { WidgetSearch(query, { query = it }) }
                val list = groups
                when {
                    list == null -> item { Quiet(stringResource(R.string.workspace_loading)) }
                    offers.isNullOrEmpty() -> item { Quiet(stringResource(R.string.widgets_none_installed)) }
                    list.isEmpty() -> item { Quiet(stringResource(R.string.widgets_no_match, query.trim())) }
                    else -> items(list, key = { it.first }) { (app, appOffers) ->
                        AppWidgetsCard(host, app, appOffers, enabled = !full, onAdd = onAdd)
                    }
                }
            }
        }
    }
}

/** The picker's search: a slim carved pill (as in All apps), the clear key when there is text. */
@Composable
private fun WidgetSearch(query: String, onQuery: (String) -> Unit) {
    val shape = RoundedCornerShape(50)
    androidx.compose.foundation.text.BasicTextField(
        value = query, onValueChange = onQuery, singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = CahangirColors.TextPrimary),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(CahangirColors.Accent),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                Modifier.height(44.dp).clip(shape)
                    .background(CahangirColors.SurfaceMuted.copy(alpha = 0.38f))
                    .border(1.dp, if (query.isNotEmpty()) CahangirColors.Accent.copy(alpha = 0.7f) else CahangirColors.Hairline, shape)
                    .padding(start = Spacing.m, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Icon(CahangirIcons.Search, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(Spacing.s))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(stringResource(R.string.widgets_search), style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextMuted, maxLines = 1)
                    inner()
                }
                if (query.isNotEmpty()) com.cahangir.launcher.designsystem.IconAction(CahangirIcons.Close, stringResource(R.string.clear_search), { onQuery("") }, size = 36.dp)
                else Spacer(Modifier.width(Spacing.s))
            }
        },
    )
}

/** One app's widgets: the app's name over a row of tiles that scrolls sideways when there are many. */
@Composable
private fun AppWidgetsCard(host: WidgetHost, app: String, offers: List<Offer>, enabled: Boolean, onAdd: (AppWidgetProviderInfo) -> Unit) {
    val shape = RoundedCornerShape(Radii.card)
    Column(Modifier.fillMaxWidth().glass(shape).clip(shape).padding(vertical = Spacing.m)) {
        Row(Modifier.padding(horizontal = Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            Text(app, style = MaterialTheme.typography.titleSmall, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.widgets_count, offers.size, offers.size),
                style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted)
        }
        Spacer(Modifier.height(Spacing.s))
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = Spacing.l),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            items(offers, key = { it.key }) { o -> WidgetTile(o, enabled) { onAdd(o.info) } }
        }
    }
}

/** A widget to add: its preview in a carved well (kept in its own shape, never stretched), its name and size in cells. */
@Composable
private fun WidgetTile(o: Offer, enabled: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val wellW = 148.dp; val wellH = 104.dp
    val maxW = with(density) { (wellW - 16.dp).roundToPx() }
    val maxH = with(density) { (wellH - 16.dp).roundToPx() }
    val preview by produceState<ImageBitmap?>(null, o.key) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val dpi = context.resources.displayMetrics.densityDpi
                val d: Drawable = info(o).loadPreviewImage(context, dpi) ?: info(o).loadIcon(context, dpi) ?: return@runCatching null
                val iw = d.intrinsicWidth.takeIf { it > 0 } ?: maxW
                val ih = d.intrinsicHeight.takeIf { it > 0 } ?: maxH
                val k = minOf(maxW.toFloat() / iw, maxH.toFloat() / ih)
                d.toBitmap((iw * k).toInt().coerceAtLeast(1), (ih * k).toInt().coerceAtLeast(1)).asImageBitmap()
            }.getOrNull()
        }
    }
    val tileShape = RoundedCornerShape(Radii.small + 6.dp)
    val well = RoundedCornerShape(Radii.small + 2.dp)
    Column(
        Modifier.width(wellW).clip(tileShape)
            .clickable(enabled = enabled, onClick = onClick, onClickLabel = stringResource(R.string.widgets_add_one, o.label))
            .semantics { role = Role.Button }
            .padding(bottom = Spacing.xs),
    ) {
        Box(
            Modifier.size(wellW, wellH).clip(well).background(CahangirColors.OverlayBottom.copy(alpha = 0.45f))
                .border(1.dp, CahangirColors.Hairline, well),
            contentAlignment = Alignment.Center,
        ) {
            val p = preview
            if (p != null) Image(p, null)
            else androidx.compose.material3.Icon(CahangirIcons.Apps, null, tint = CahangirColors.TextMuted, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(o.label, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp))
        Text(stringResource(R.string.widgets_size_short, o.cols, o.rows), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted,
            modifier = Modifier.padding(horizontal = 2.dp))
    }
}

private fun info(o: Offer) = o.info

@Composable
private fun PlacedRow(host: WidgetHost, w: HomeWidget, info: AppWidgetProviderInfo?, onRemove: (Int) -> Unit) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(Radii.card)
    Row(Modifier.fillMaxWidth().glass(shape).clip(shape).padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.m),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                info?.loadLabel(context.packageManager) ?: stringResource(R.string.widgets_missing),
                style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val where = if (w.isPlaced) stringResource(R.string.widgets_size, w.colSpan, w.rowSpan) else stringResource(R.string.widgets_waiting)
            Text(listOfNotNull(info?.let { host.appLabel(it) }, where).joinToString("  ·  "), style = MaterialTheme.typography.bodyMedium,
                color = CahangirColors.TextSecondary, maxLines = 1)
        }
        Keycap(stringResource(R.string.widgets_remove), { onRemove(w.id) }, icon = CahangirIcons.Trash)
    }
}

@Composable
private fun Quiet(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, modifier = Modifier.padding(vertical = Spacing.xs))
}

/** Cahangir's own home widgets for the picker: which are on home, and how to add or take one off. */
class CahangirWidgetChoices(
    val onHome: Set<com.cahangir.launcher.core.config.ModuleType>,
    val add: (com.cahangir.launcher.core.config.ModuleType) -> Unit,
    val remove: (com.cahangir.launcher.core.config.ModuleType) -> Unit,
)

/**
 * The picker's first card: Cahangir's widgets as tiles, each a small glass plate with its mark, its default size in cells
 * and what it shows. A tap adds it to the first free space on home, or takes it off when it is already there.
 */
@Composable
private fun CahangirWidgetsCard(choices: CahangirWidgetChoices, columns: Int, rows: Int) {
    val shape = RoundedCornerShape(Radii.card)
    val types = com.cahangir.launcher.core.config.ModuleType.entries.filter { it.cahangir }
    Column(Modifier.fillMaxWidth().glass(shape).clip(shape).padding(vertical = Spacing.m)) {
        Row(Modifier.padding(horizontal = Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.widgets_cahangir_group), style = MaterialTheme.typography.titleSmall, color = CahangirColors.TextPrimary,
                maxLines = 1, modifier = Modifier.weight(1f))
            Text(androidx.compose.ui.res.pluralStringResource(R.plurals.widgets_count, types.size, types.size),
                style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted)
        }
        Text(stringResource(R.string.widgets_cahangir_hint), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary,
            modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.xs))
        Spacer(Modifier.height(Spacing.xs))
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = PaddingValues(horizontal = Spacing.l),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            items(types, key = { it.key }) { type ->
                val present = type in choices.onHome
                val spec = com.cahangir.launcher.core.config.HomeGrid.spec(type, columns, rows)
                CahangirWidgetTile(type, present, spec.defCols, spec.defRows) { if (present) choices.remove(type) else choices.add(type) }
            }
        }
    }
}

@Composable
private fun CahangirWidgetTile(type: com.cahangir.launcher.core.config.ModuleType, present: Boolean, cols: Int, rows: Int, onClick: () -> Unit) {
    val wellW = 148.dp; val wellH = 104.dp
    val tileShape = RoundedCornerShape(Radii.small + 6.dp)
    val well = RoundedCornerShape(Radii.small + 2.dp)
    val name = type.title()
    Column(
        Modifier.width(wellW).clip(tileShape)
            .clickable(onClick = onClick, onClickLabel = stringResource(if (present) R.string.widgets_take_off_one else R.string.widgets_add_one, name))
            .semantics { role = Role.Button }
            .padding(bottom = Spacing.xs),
    ) {
        // The plate: a raised glass card (lighter than the card it sits on) in a carved well, the widget's mark and size.
        Box(
            Modifier.size(wellW, wellH).clip(well).background(CahangirColors.OverlayBottom.copy(alpha = 0.45f))
                .border(1.dp, if (present) CahangirColors.Accent.copy(alpha = 0.7f) else CahangirColors.Hairline, well)
                .padding(10.dp),
        ) {
            val plate = RoundedCornerShape(Radii.small)
            Column(Modifier.fillMaxSize().glass(plate, level = com.cahangir.launcher.designsystem.GlassLevel.Raised).padding(10.dp)) {
                androidx.compose.material3.Icon(type.icon(), null, tint = CahangirColors.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.weight(1f))
                Text(stringResource(descriptionOf(type)), style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextSecondary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp))
        Text(
            if (present) stringResource(R.string.tools_on_home) else stringResource(R.string.widgets_size_short, cols, rows),
            style = MaterialTheme.typography.labelSmall, color = if (present) CahangirColors.Accent else CahangirColors.TextMuted,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

private fun descriptionOf(type: com.cahangir.launcher.core.config.ModuleType): Int = when (type) {
    com.cahangir.launcher.core.config.ModuleType.DAY_TIME -> R.string.widget_desc_day_time
    com.cahangir.launcher.core.config.ModuleType.NEXT_UP -> R.string.widget_desc_next_up
    com.cahangir.launcher.core.config.ModuleType.AGENDA -> R.string.widget_desc_agenda
    com.cahangir.launcher.core.config.ModuleType.NEXT_LESSON -> R.string.widget_desc_next_lesson
    com.cahangir.launcher.core.config.ModuleType.TASKS -> R.string.widget_desc_tasks
    com.cahangir.launcher.core.config.ModuleType.OCCASIONS -> R.string.widget_desc_occasions
    else -> R.string.tools_tap_to_add
}
