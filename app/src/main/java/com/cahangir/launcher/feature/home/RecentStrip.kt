package com.cahangir.launcher.feature.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.DockConfig
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Motion
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.ui.AppActions
import com.cahangir.launcher.ui.AppItem
import com.cahangir.launcher.ui.AppMembership

/** What the dock's "›" strip shows: today's recently opened apps (see core/model/RecentApps). */
class RecentStrip(
    val apps: List<AppEntry>,
    /** Usage access given: apps opened from anywhere count, not only from this launcher. */
    val usageAccess: Boolean,
    /** Called when the strip opens (the list is read again then). */
    val onOpen: () -> Unit,
    val onUsageAccess: () -> Unit,
)

/** The "›" key at the dock's end: a small raised glass key; it turns to "‹" while the strip is out. */
@Composable
internal fun RecentKey(open: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 1f else 0f, tween(Motion.MEDIUM, easing = Motion.Emphasized), label = "recent-key")
    val label = stringResource(if (open) R.string.recent_close else R.string.recent_open)
    val shape = RoundedCornerShape(50)
    Box(
        Modifier.padding(start = Spacing.xs).size(width = 28.dp, height = 48.dp)
            .clip(shape)
            .clickable(onClick = onClick, role = Role.Button)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 22.dp, height = 40.dp).glass(shape, level = GlassLevel.Raised).clip(shape), contentAlignment = Alignment.Center) {
            Icon(CahangirIcons.ChevronRight, null, tint = CahangirColors.Accent,
                modifier = Modifier.size(16.dp).graphicsLayer { rotationY = 180f * turn })
        }
    }
}

/**
 * The strip: a raised glass bar that slides out from the right over the dock, today's apps in it as lifted icons, the
 * latest first. A tap opens an app; a long press gives its card (Add to dock pins it). A tap outside or "‹" closes it.
 */
@Composable
internal fun RecentStripPopup(recent: RecentStrip, dock: DockConfig, membership: AppMembership, actions: AppActions, onClose: () -> Unit) {
    // Leaving home (an app opened) puts the strip away.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onClose() }
    Popup(alignment = Alignment.CenterEnd, onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        val slide = remember { Animatable(0f) }
        LaunchedEffect(Unit) { slide.animateTo(1f, Motion.surfaceSpring<Float>()) }
        val shape = RoundedCornerShape(dock.cornerRadiusDp.dp)
        Row(
            Modifier.fillMaxWidth()
                .padding(horizontal = Spacing.m)
                .graphicsLayer {
                    translationX = (1f - slide.value) * size.width * 0.6f
                    alpha = slide.value.coerceIn(0f, 1f)
                }
                .glass(shape, opacity = 1.3f, level = GlassLevel.Raised)
                .clip(shape)
                .padding(start = Spacing.xs, end = Spacing.s, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RecentKey(open = true, onClick = onClose)
            Spacer(Modifier.width(Spacing.xs))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.recent_title).uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent,
                    modifier = Modifier.padding(start = Spacing.s, top = Spacing.xs))
                if (recent.apps.isEmpty()) {
                    Text(stringResource(R.string.recent_empty), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary,
                        modifier = Modifier.padding(Spacing.s))
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        items(recent.apps, key = { it.key.encode() }) { entry ->
                            Box(contentAlignment = Alignment.BottomCenter) {
                                // Each icon sits on a small carved well, so the row reads as keys lifted out of the bar.
                                Box(Modifier.padding(bottom = 2.dp).size(width = 30.dp, height = 6.dp).clip(CircleShape)
                                    .background(Brush.verticalGradient(listOf(CahangirColors.Shadow.copy(alpha = 0f), CahangirColors.Shadow.copy(alpha = 0.35f)))))
                                AppItem(entry = entry, iconSize = (dock.iconSizeDp * 0.86f).dp, showLabel = false, membership = membership,
                                    actions = actions, labelSize = 10.sp)
                            }
                        }
                    }
                }
                if (!recent.usageAccess) {
                    Text(
                        stringResource(R.string.recent_usage_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = CahangirColors.TextMuted,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = recent.onUsageAccess)
                            .padding(horizontal = Spacing.s, vertical = Spacing.xs),
                    )
                }
            }
        }
    }
}
