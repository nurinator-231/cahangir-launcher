package com.cahangir.launcher.feature.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.IconShape
import com.cahangir.launcher.core.config.IconTint
import com.cahangir.launcher.core.config.IconsConfig
import com.cahangir.launcher.core.icons.IconPacks
import com.cahangir.launcher.core.icons.IconRenderer
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.apps.IconStyle
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.ui.AppIcon
import com.cahangir.launcher.ui.LocalIconStyle

/** Icon look: a live row of your own apps, then shape, 3D light, monochrome and icon pack. */
fun LazyListScope.iconsSection(icons: IconsConfig, apps: List<AppEntry>, edit: ConfigEdit) {
    val set: ((IconsConfig) -> IconsConfig) -> Unit = { f -> edit(null) { it.copy(icons = f(it.icons)) } }
    item(key = "icons-preview") {
        EditorGroup(stringResource(R.string.icons_group_preview)) {
            IconPreviewRow(icons, apps)
            HintText(stringResource(R.string.icons_preview_hint))
        }
    }
    item(key = "icons-shape") {
        EditorGroup(stringResource(R.string.icons_group_shape)) {
            ChoiceRow(null, IconShape.entries, icons.shape, { shapeLabel(it) }) { s -> set { it.copy(shape = s) } }
            SwitchRow(stringResource(R.string.icons_depth), icons.depth, { on -> set { it.copy(depth = on) } }, stringResource(R.string.icons_depth_hint))
        }
    }
    item(key = "icons-mono") {
        EditorGroup(stringResource(R.string.icons_group_mono)) {
            SwitchRow(stringResource(R.string.icons_mono), icons.monochrome, { on -> set { it.copy(monochrome = on) } }, stringResource(R.string.icons_mono_hint))
            if (icons.monochrome) {
                ChoiceRow(stringResource(R.string.icons_mono_tint), IconTint.entries, icons.monoTint, {
                    stringResource(if (it == IconTint.ACCENT) R.string.icons_tint_accent else R.string.icons_tint_white)
                }) { t -> set { it.copy(monoTint = t) } }
            }
        }
    }
    item(key = "icons-pack") {
        EditorGroup(stringResource(R.string.icons_group_pack)) {
            val context = LocalContext.current
            val loaded by produceState<List<IconPacks.Pack>?>(null) {
                value = withContext(Dispatchers.IO) { runCatching { IconPacks(context).installed() }.getOrDefault(emptyList()) }
            }
            val packs = loaded.orEmpty()
            val none = IconPacks.Pack("", stringResource(R.string.icons_pack_none))
            val options = listOf(none) + packs
            val selected = options.firstOrNull { it.pkg == (icons.pack ?: "") } ?: none
            ChoiceRow(null, options, selected, { it.label }) { p -> set { it.copy(pack = p.pkg.ifEmpty { null }) } }
            if (loaded != null) {
                if (icons.pack != null && packs.none { it.pkg == icons.pack }) HintText(stringResource(R.string.icons_pack_missing))
                HintText(stringResource(if (packs.isEmpty()) R.string.icons_pack_none_installed else R.string.icons_pack_hint))
            }
        }
    }
}

@Composable
private fun IconPreviewRow(icons: IconsConfig, apps: List<AppEntry>) {
    val colors = IconRenderer.Colors(CahangirColors.Accent.toArgb(), CahangirColors.SurfaceRaised.copy(alpha = 1f).toArgb())
    val style = remember(icons, colors) { IconStyle(icons, colors) }
    CompositionLocalProvider(LocalIconStyle provides style) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.m)) {
            apps.take(5).forEach { AppIcon(it, 48.dp) }
        }
    }
}

@Composable
private fun shapeLabel(s: IconShape): String = stringResource(
    when (s) {
        IconShape.SYSTEM -> R.string.icons_shape_system
        IconShape.CIRCLE -> R.string.icons_shape_circle
        IconShape.SQUIRCLE -> R.string.icons_shape_squircle
        IconShape.ROUNDED -> R.string.icons_shape_rounded
        IconShape.TEARDROP -> R.string.icons_shape_teardrop
    },
)
