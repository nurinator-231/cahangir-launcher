package com.cahangir.launcher.feature.apps

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.SearchConfig
import com.cahangir.launcher.core.search.Calculator
import com.cahangir.launcher.core.search.PlanItem
import com.cahangir.launcher.core.search.PlanSearch
import com.cahangir.launcher.core.search.SettingsShortcut
import com.cahangir.launcher.data.search.ContactHit
import com.cahangir.launcher.data.search.ContactsSearch
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.Radii
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.glass
import com.cahangir.launcher.designsystem.pressDepth
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** What the search field finds besides apps. */
@Immutable
data class SearchResults(
    val calc: Double? = null,
    val settings: List<SettingsShortcut> = emptyList(),
    val contacts: List<ContactHit> = emptyList(),
    val plan: List<PlanItem> = emptyList(),
    val web: Boolean = false,
) {
    val isEmpty: Boolean get() = calc == null && settings.isEmpty() && contacts.isEmpty() && plan.isEmpty() && !web
}

@Composable
fun rememberSearchResults(query: String, search: SearchConfig, planItems: List<PlanItem>): SearchResults {
    val context = LocalContext.current
    val q = query.trim()
    val calc = remember(q, search.calculator) { if (search.calculator) Calculator.evaluate(q) else null }
    val settings = remember(q, search.settings) { if (search.settings && calc == null) SettingsShortcut.match(q) else emptyList() }
    val plan = remember(q, search.plan, planItems) { if (search.plan) PlanSearch.match(planItems, q, LocalDate.now()) else emptyList() }
    // Contacts are read off the main thread, a moment after typing stops.
    val contacts by produceState(emptyList(), q, search.contacts) {
        value = if (!search.contacts || q.length < 2) emptyList() else { delay(CONTACTS_DEBOUNCE_MS); ContactsSearch.find(context, q) }
    }
    return SearchResults(calc, settings, contacts, plan, web = search.web && q.isNotEmpty() && calc == null)
}

/**
 * The search results besides apps, calm and grouped: the calculator's answer on one line, then each kind of result
 * (plan, contacts, settings) on one glass card with its rows split by hairlines, and the web search as a slim key last.
 * No icon wells inside wells, no chevrons: a row is the icon, the name and one quiet line, and the whole row is the key.
 */
@Composable
fun SearchExtras(
    results: SearchResults,
    query: String,
    search: SearchConfig,
    onOpenPlan: () -> Unit,
    say: (Int) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = Dp.Unspecified,
) {
    if (results.isEmpty) return
    val context = LocalContext.current
    Column(
        modifier
            .fillMaxWidth()
            .then(if (maxHeight != Dp.Unspecified) Modifier.heightIn(max = maxHeight) else Modifier)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.m, vertical = Spacing.xs),
        verticalArrangement = Arrangement.spacedBy(Spacing.s),
    ) {
        results.calc?.let { value ->
            val text = Calculator.format(value)
            CalcRow(text) {
                val clip = context.getSystemService(ClipboardManager::class.java)
                clip?.setPrimaryClip(ClipData.newPlainText("result", text))
                say(R.string.search_copied)
            }
        }
        if (results.plan.isNotEmpty()) ResultGroup(stringResource(R.string.search_section_plan)) {
            results.plan.forEachIndexed { i, item -> ResultRow(CahangirIcons.Calendar, item.title, planWhen(item), divider = i > 0, onClick = onOpenPlan) }
        }
        if (results.contacts.isNotEmpty()) ResultGroup(stringResource(R.string.search_section_contacts)) {
            results.contacts.forEachIndexed { i, c ->
                ResultRow(CahangirIcons.Chat, c.name, stringResource(R.string.search_contact_open), divider = i > 0) { open(context, Intent(Intent.ACTION_VIEW, c.uri)) }
            }
        }
        if (results.settings.isNotEmpty()) ResultGroup(stringResource(R.string.search_section_settings)) {
            results.settings.forEachIndexed { i, st ->
                ResultRow(CahangirIcons.Settings, stringResource(st.label()), stringResource(R.string.search_settings_open), divider = i > 0) {
                    if (!open(context, Intent(st.action()))) open(context, Intent(Settings.ACTION_SETTINGS))
                }
            }
        }
        if (results.web) WebKey(stringResource(R.string.search_web, query.trim()), stringResource(engineLabel(search.engine))) { webSearch(context, query, search) }
    }
}

/** Opens [query] in the chosen search engine (the browser picks it up). */
fun webSearch(context: Context, query: String, search: SearchConfig): Boolean {
    val q = query.trim()
    if (q.isEmpty()) return false
    return open(context, Intent(Intent.ACTION_VIEW, Uri.parse(search.engine.url + Uri.encode(q))))
}

fun engineLabel(engine: com.cahangir.launcher.core.config.WebEngine) = when (engine) {
    com.cahangir.launcher.core.config.WebEngine.GOOGLE -> R.string.search_engine_google
    com.cahangir.launcher.core.config.WebEngine.DUCKDUCKGO -> R.string.search_engine_duck
    com.cahangir.launcher.core.config.WebEngine.BING -> R.string.search_engine_bing
}

private fun open(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
}

@Composable
private fun planWhen(item: PlanItem): String {
    val today = LocalDate.now()
    val day = when (item.date) {
        today -> stringResource(R.string.search_today)
        today.plusDays(1) -> stringResource(R.string.search_tomorrow)
        else -> item.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) + " " + item.date.format(DateTimeFormatter.ofPattern("d MMM"))
    }
    val time = item.startMin?.let { "%02d:%02d".format(it / 60, it % 60) }
    return if (time != null) "$day · $time" else day
}

/** One kind of result: a quiet label, then its rows on one glass card. */
@Composable
private fun ResultGroup(title: String, rows: @Composable () -> Unit) {
    Column {
        Text(title.uppercase(), style = CahangirType.eyebrow, color = CahangirColors.TextMuted, modifier = Modifier.padding(start = Spacing.s, bottom = 4.dp))
        val shape = RoundedCornerShape(Radii.small + 6.dp)
        Column(Modifier.fillMaxWidth().glass(shape, opacity = 0.9f, level = GlassLevel.Card, shadow = false).clip(shape)) { rows() }
    }
}

/** A result: the icon in the accent, the name, one quiet line under it; a hairline above all but the first. */
@Composable
private fun ResultRow(icon: ImageVector, title: String, subtitle: String?, divider: Boolean, onClick: () -> Unit) {
    if (divider) Box(Modifier.fillMaxWidth().padding(start = 52.dp).height(0.5.dp).background(CahangirColors.Hairline))
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .semantics { role = Role.Button }
            .padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = CahangirColors.Accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Spacing.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted, maxLines = 1)
        }
    }
}

/** The calculator's answer: the number large on a raised card, "tap to copy" at its end. */
@Composable
private fun CalcRow(text: String, onCopy: () -> Unit) {
    val shape = RoundedCornerShape(Radii.small + 6.dp)
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().pressDepth(interaction).glass(shape, level = GlassLevel.Raised).clip(shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onCopy).semantics { role = Role.Button }
            .padding(horizontal = Spacing.l, vertical = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("= $text", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = CahangirColors.TextPrimary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.search_calc_copy), style = MaterialTheme.typography.labelSmall, color = CahangirColors.Accent)
    }
}

/** The web search: a slim key with the search icon, the words, and the engine's name at its end. */
@Composable
private fun WebKey(title: String, engine: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).pressDepth(interaction)
            .clip(shape).background(CahangirColors.SurfaceMuted.copy(alpha = 0.38f)).border(1.dp, CahangirColors.Hairline, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick).semantics { role = Role.Button }
            .padding(horizontal = Spacing.l, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(CahangirIcons.Search, null, tint = CahangirColors.Accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Spacing.m))
        Text(title, style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(Spacing.s))
        Text(engine, style = MaterialTheme.typography.labelSmall, color = CahangirColors.TextMuted)
    }
}

private fun SettingsShortcut.action(): String = when (this) {
    SettingsShortcut.WIFI -> Settings.ACTION_WIFI_SETTINGS
    SettingsShortcut.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
    SettingsShortcut.MOBILE_DATA -> Settings.ACTION_DATA_USAGE_SETTINGS
    SettingsShortcut.HOTSPOT -> Settings.ACTION_WIRELESS_SETTINGS
    SettingsShortcut.AIRPLANE -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
    SettingsShortcut.DISPLAY -> Settings.ACTION_DISPLAY_SETTINGS
    SettingsShortcut.SOUND -> Settings.ACTION_SOUND_SETTINGS
    SettingsShortcut.BATTERY -> Settings.ACTION_BATTERY_SAVER_SETTINGS
    SettingsShortcut.NOTIFICATIONS -> "android.settings.NOTIFICATION_SETTINGS"
    SettingsShortcut.DO_NOT_DISTURB -> "android.settings.ZEN_MODE_SETTINGS"
    SettingsShortcut.APPS -> Settings.ACTION_APPLICATION_SETTINGS
    SettingsShortcut.STORAGE -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
    SettingsShortcut.LOCATION -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
    SettingsShortcut.SECURITY -> Settings.ACTION_SECURITY_SETTINGS
    SettingsShortcut.PRIVACY -> Settings.ACTION_PRIVACY_SETTINGS
    SettingsShortcut.ACCESSIBILITY -> Settings.ACTION_ACCESSIBILITY_SETTINGS
    SettingsShortcut.DATE_TIME -> Settings.ACTION_DATE_SETTINGS
    SettingsShortcut.LANGUAGE -> Settings.ACTION_LOCALE_SETTINGS
    SettingsShortcut.NFC -> Settings.ACTION_NFC_SETTINGS
    SettingsShortcut.DEVELOPER -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
    SettingsShortcut.ABOUT -> Settings.ACTION_DEVICE_INFO_SETTINGS
    SettingsShortcut.HOME_APP -> Settings.ACTION_HOME_SETTINGS
}

private fun SettingsShortcut.label(): Int = when (this) {
    SettingsShortcut.WIFI -> R.string.set_wifi
    SettingsShortcut.BLUETOOTH -> R.string.set_bluetooth
    SettingsShortcut.MOBILE_DATA -> R.string.set_mobile_data
    SettingsShortcut.HOTSPOT -> R.string.set_hotspot
    SettingsShortcut.AIRPLANE -> R.string.set_airplane
    SettingsShortcut.DISPLAY -> R.string.set_display
    SettingsShortcut.SOUND -> R.string.set_sound
    SettingsShortcut.BATTERY -> R.string.set_battery
    SettingsShortcut.NOTIFICATIONS -> R.string.set_notifications
    SettingsShortcut.DO_NOT_DISTURB -> R.string.set_dnd
    SettingsShortcut.APPS -> R.string.set_apps
    SettingsShortcut.STORAGE -> R.string.set_storage
    SettingsShortcut.LOCATION -> R.string.set_location
    SettingsShortcut.SECURITY -> R.string.set_security
    SettingsShortcut.PRIVACY -> R.string.set_privacy
    SettingsShortcut.ACCESSIBILITY -> R.string.set_accessibility
    SettingsShortcut.DATE_TIME -> R.string.set_date_time
    SettingsShortcut.LANGUAGE -> R.string.set_language
    SettingsShortcut.NFC -> R.string.set_nfc
    SettingsShortcut.DEVELOPER -> R.string.set_developer
    SettingsShortcut.ABOUT -> R.string.set_about
    SettingsShortcut.HOME_APP -> R.string.set_home_app
}

private const val CONTACTS_DEBOUNCE_MS = 180L
