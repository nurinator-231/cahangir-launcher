package com.cahangir.launcher.feature.drawer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.model.AppKey
import com.cahangir.launcher.core.model.AppSearch
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirTextField
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppItem

@Composable
fun AppDrawer(
    apps: List<AppEntry>,
    loaded: Boolean,
    dockKeys: Set<AppKey>,
    distracting: Set<String>,
    actions: AppActions,
    onClose: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(apps, query) { AppSearch.filter(apps, query) { it.label } }

    OverlaySurface {
        Row(
            Modifier.statusBarsPadding().padding(start = Spacing.l, end = Spacing.s, top = Spacing.m, bottom = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            CahangirTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.search_apps),
                leadingIcon = CahangirIcons.Search,
                imeAction = ImeAction.Go,
                onImeAction = { results.firstOrNull()?.let(actions.launch) },
                clearDescription = stringResource(R.string.clear_search),
                modifier = Modifier.weight(1f),
            )
            IconAction(CahangirIcons.Close, stringResource(R.string.close), onClose, tint = CahangirColors.TextPrimary)
        }

        val emptyText = when {
            !loaded -> R.string.apps_loading
            results.isEmpty() && query.isNotBlank() -> R.string.no_matching_apps
            results.isEmpty() -> R.string.no_apps
            else -> null
        }
        if (emptyText != null) {
            Box(Modifier.fillMaxWidth().padding(Spacing.xxl), contentAlignment = Alignment.Center) {
                Text(stringResource(emptyText), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextSecondary)
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 84.dp),
            contentPadding = PaddingValues(horizontal = Spacing.m, vertical = Spacing.s),
            modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        ) {
            items(results, key = { it.key.encode() }, contentType = { "app" }) { entry ->
                AppItem(
                    entry = entry,
                    iconSize = 52.dp,
                    showLabel = true,
                    inDock = entry.key in dockKeys,
                    distracting = entry.key.packageName in distracting,
                    actions = actions,
                    modifier = Modifier.padding(vertical = Spacing.xs),
                )
            }
        }
    }
}
