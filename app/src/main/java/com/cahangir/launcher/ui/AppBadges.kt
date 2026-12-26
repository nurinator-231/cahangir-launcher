package com.cahangir.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.BadgeStyle
import com.cahangir.launcher.core.notify.NotificationRules
import com.cahangir.launcher.core.system.NotificationHub
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing

/** What the app icons show about notifications. Empty (no dots, no preview) until Notification access is on. */
@Immutable
data class AppBadges(
    val apps: Map<String, NotificationHub.AppNotes> = emptyMap(),
    val dots: Boolean = false,
    val style: BadgeStyle = BadgeStyle.DOT,
    val preview: Boolean = false,
) {
    fun count(pkg: String): Int = if (dots) apps[pkg]?.count ?: 0 else 0
    fun latest(pkg: String): List<NotificationHub.Note> = if (preview) apps[pkg]?.latest.orEmpty() else emptyList()
}

val LocalAppBadges = staticCompositionLocalOf { AppBadges() }

/** The icon with its notification dot (or count) on the top-right shoulder, raised like a small bead of light. */
@Composable
fun BadgedAppIcon(entry: com.cahangir.launcher.data.apps.AppEntry, size: Dp) {
    BadgedContent(LocalAppBadges.current.count(entry.key.packageName), size) { AppIcon(entry, size) }
}

/** [content] (an icon of [size]) with the notification bead for [count] on its shoulder; nothing extra when 0. */
@Composable
internal fun BadgedContent(count: Int, size: Dp, content: @Composable () -> Unit) {
    val badges = LocalAppBadges.current
    val text = NotificationRules.badgeText(count, badges.style)
    if (text == null) {
        content()
        return
    }
    val label = pluralStringResource(R.plurals.notif_badge_description, count, count)
    Box(Modifier.size(size).semantics { contentDescription = label }) {
        content()
        val accent = CahangirColors.Accent
        val bead = Brush.radialGradient(listOf(Color.White.copy(alpha = if (CahangirColors.Flat) 0f else 0.55f).compositeOver(accent), accent), radius = 18f)
        if (text.isEmpty()) {
            val d = (size * 0.24f).coerceIn(8.dp, 14.dp)
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = d / 4, y = -d / 4).size(d)
                    .shadow(3.dp, CircleShape, clip = false)
                    .clip(CircleShape).background(bead)
                    .border(1.5.dp, CahangirColors.Shadow.copy(alpha = 0.55f), CircleShape),
            )
        } else {
            val h = (size * 0.34f).coerceIn(15.dp, 20.dp)
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = h / 3, y = -h / 3).height(h).widthIn(min = h)
                    .shadow(3.dp, CircleShape, clip = false)
                    .clip(CircleShape).background(bead)
                    .border(1.dp, CahangirColors.Shadow.copy(alpha = 0.5f), CircleShape)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text, color = CahangirColors.OnAccent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

/** The newest notifications of an app, at the top of its long-press menu. Tap one to open it. */
@Composable
internal fun NotificationPreview(notes: List<NotificationHub.Note>, onOpen: (NotificationHub.Note) -> Unit) {
    if (notes.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.s, vertical = Spacing.xs)) {
        notes.forEach { n ->
            Column(
                Modifier.fillMaxWidth().padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(Radii.small))
                    .background(CahangirColors.SurfaceMuted.copy(alpha = 0.55f))
                    .clickable { onOpen(n) }
                    .padding(horizontal = Spacing.m, vertical = Spacing.s),
            ) {
                val title = n.title.ifBlank { stringResource(R.string.notif_preview_hidden) }
                Text(title, style = MaterialTheme.typography.labelLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (n.text.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(n.text, style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
