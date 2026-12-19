package com.cahangir.launcher.feature.focus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.imePadding
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import com.cahangir.launcher.designsystem.GlassLevel
import com.cahangir.launcher.designsystem.glass
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.cahangir.launcher.R
import com.cahangir.launcher.core.guard.GuardRules
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.core.system.FocusGuardService
import com.cahangir.launcher.core.system.SystemActions
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.guard.UsageClock
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.GlassCard
import com.cahangir.launcher.designsystem.IconAction
import com.cahangir.launcher.designsystem.Keycap
import com.cahangir.launcher.designsystem.MenuRow
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PanelHeader
import com.cahangir.launcher.designsystem.SectionLabel
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.feature.cahangir.GlassPopup
import com.cahangir.launcher.feature.cahangir.LitKey
import com.cahangir.launcher.feature.cahangir.companionOf
import com.cahangir.launcher.feature.editor.SwitchRow
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.ui.AppIcon

/** What the Focus page shows about the guard: limits, allowed chats, the emergency exit, today's use. */
class FocusGuardState(
    val settings: GuardRules.Settings,
    val pass: GuardRules.Pass,
    val usageToday: Map<String, Long>,
    val passesToday: Int,
)

class FocusActions(
    val onStart: (minutes: Int, lock: Boolean) -> Unit,
    val onPause: () -> Unit,
    val onResume: () -> Unit,
    val onStop: () -> Unit,
    val onToggleDistracting: (String) -> Unit,
    val onEmergency: () -> Unit,
    val onEndPass: () -> Unit,
    val onSetLimit: (pkg: String, minutes: Int) -> Unit,
    val onAddChat: (GuardRules.AllowedChat) -> Unit,
    val onRemoveChat: (GuardRules.AllowedChat) -> Unit,
    val onHoldNotifications: (Boolean) -> Unit,
    val onPassMinutes: (Int) -> Unit,
    /** The whole guard on or off (testing). */
    val onGuardEnabled: (Boolean) -> Unit,
    /** Off the main thread: chats of the distracting apps (their shortcuts and recent notifications). */
    val loadChats: () -> List<GuardRules.AllowedChat>,
    val onRefreshUsage: () -> Unit,
    val onBack: () -> Unit,
)

/**
 * Focus: the session (a ring carved into the glass with the time left, lit keys), the guard's state, what a locked
 * session does with notifications and chats, and the apps (distracting mark + daily limit). The limit and chat
 * pickers are the launcher's glass popups.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FocusScreen(focus: FocusState, nowMillis: Long, apps: List<AppEntry>, guard: FocusGuardState, actions: FocusActions) {
    val context = LocalContext.current
    var minutes by rememberSaveable { mutableIntStateOf(25) }
    var lock by rememberSaveable(guard.settings.lockFocus) { mutableStateOf(guard.settings.lockFocus) }
    val active = focus.isActive(nowMillis)
    val paused = focus.isPaused(nowMillis)
    val locked = focus.isLocked(nowMillis)
    val passOn = guard.pass.active(nowMillis)
    // During an emergency exit the Focus clock stands still: shown as it was when the exit started.
    val clock = guard.pass.focusClock(nowMillis)
    val guardEnabled = guard.settings.enabled
    var confirmOff by remember { mutableStateOf(false) }
    val accent = CahangirColors.Accent
    val companion = remember(accent) { companionOf(accent) }
    // Android settings can change while the page is away (the guard turned on, usage access given): look again on return.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++; actions.onRefreshUsage() }
    val guardOn = remember(resumes) { FocusGuardService.isEnabled(context) }
    val usageAccess = remember(resumes) { UsageClock.hasAccess(context) }
    // One row per package: distraction marks and limits apply to the whole app.
    val packages = remember(apps) { apps.distinctBy { it.key.packageName } }
    var limitFor by remember { mutableStateOf<AppEntry?>(null) }
    var pickingChat by remember { mutableStateOf(false) }
    var appQuery by rememberSaveable { mutableStateOf("") }
    val shown = remember(packages, appQuery) { com.cahangir.launcher.core.model.AppSearch.filter(packages, appQuery) { it.label } }
    val today = GuardRules.epochDay(nowMillis, java.time.ZoneId.systemDefault())

    Box(Modifier.fillMaxSize()) {
        OverlaySurface {
            PanelHeader(stringResource(R.string.focus_title), actions.onBack, stringResource(R.string.back))
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val searchIndex = 1
            LazyColumn(
                state = listState,
                modifier = Modifier.navigationBarsPadding().imePadding(),
                contentPadding = PaddingValues(horizontal = Spacing.l, vertical = Spacing.s),
            ) {
                item {
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.xl)) {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            val session = active || paused
                            TimeRing(if (session) focus.remainingFraction(clock) else 0f, side = 148.dp) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        if (session) durationText(focus.remainingMinutes(clock).coerceAtLeast(1)) else durationText(minutes),
                                        style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, fontWeight = FontWeight.SemiBold,
                                    )
                                    if (locked || (!session && lock && guardEnabled)) Icon(CahangirIcons.Lock, null, tint = CahangirColors.Accent, modifier = Modifier.padding(top = 2.dp).width(18.dp))
                                }
                            }
                            Spacer(Modifier.height(Spacing.l))
                            when {
                                locked -> {
                                    Text(stringResource(R.string.guard_block_focus_eyebrow).uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent)
                                    Spacer(Modifier.height(Spacing.xs))
                                    Text(stringResource(if (passOn && guard.pass.added > 0) R.string.guard_clock_held else R.string.guard_locked_until,
                                        clockText(context, focus.activeUntilMillis - guard.pass.heldMillis(nowMillis))),
                                        style = MaterialTheme.typography.bodyMedium, color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
                                    Spacer(Modifier.height(Spacing.l))
                                    if (passOn) {
                                        Text(stringResource(R.string.guard_pass_on, clockText(context, guard.pass.until)),
                                            style = MaterialTheme.typography.bodyMedium, color = CahangirColors.Danger, textAlign = TextAlign.Center)
                                        Spacer(Modifier.height(Spacing.m))
                                        LitKey(stringResource(R.string.guard_pass_end), actions.onEndPass, accent, companion, icon = CahangirIcons.Lock)
                                    } else {
                                        EmergencyExit(actions.onEmergency)
                                        Spacer(Modifier.height(Spacing.s))
                                        Text(stringResource(R.string.guard_emergency_note, guard.settings.passMinutes),
                                            style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
                                    }
                                }
                                session -> {
                                    Text(stringResource(if (active) R.string.focus_minutes_left else R.string.focus_paused_left, focus.remainingMinutes(nowMillis)),
                                        style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                                    Spacer(Modifier.height(Spacing.l))
                                    if (active) LitKey(stringResource(R.string.focus_pause), actions.onPause, accent, companion, icon = CahangirIcons.Pause)
                                    else LitKey(stringResource(R.string.focus_resume), actions.onResume, accent, companion, icon = CahangirIcons.Play)
                                    Spacer(Modifier.height(Spacing.s))
                                    Keycap(stringResource(R.string.focus_stop), actions.onStop, Modifier.fillMaxWidth(), fill = true)
                                    if (paused) {
                                        Spacer(Modifier.height(Spacing.s))
                                        Text(stringResource(R.string.focus_paused_note), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
                                    }
                                }
                                else -> {
                                    Text(stringResource(R.string.focus_choose_length), style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary)
                                    Spacer(Modifier.height(Spacing.m))
                                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                        FocusState.presetsMinutes.forEach { preset ->
                                            Keycap(stringResource(R.string.focus_minutes_short, preset), { minutes = preset }, selected = preset == minutes)
                                        }
                                    }
                                    Spacer(Modifier.height(Spacing.m))
                                    if (guardEnabled) SwitchRow(stringResource(R.string.guard_lock_label), lock, { lock = it }, stringResource(R.string.guard_lock_description))
                                    else Text(stringResource(R.string.guard_off_start_note), style = MaterialTheme.typography.bodySmall,
                                        color = CahangirColors.TextMuted, textAlign = TextAlign.Center)
                                    Spacer(Modifier.height(Spacing.l))
                                    LitKey(stringResource(R.string.focus_start), { actions.onStart(minutes, lock) }, accent, companion,
                                        icon = if (lock && guardEnabled) CahangirIcons.Lock else CahangirIcons.Play)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.m))
                    // The whole guard on or off (asked for while testing).
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.m)) {
                        SwitchRow(stringResource(R.string.guard_enabled_label), guardEnabled,
                            { on -> if (!on && locked) confirmOff = true else actions.onGuardEnabled(on) },
                            stringResource(if (guardEnabled) R.string.guard_enabled_on else R.string.guard_enabled_off))
                    }
                    Spacer(Modifier.height(Spacing.m))
                    if (guardEnabled && !guardOn) {
                        MenuRow(CahangirIcons.Shield, stringResource(R.string.guard_turn_on_title), { SystemActions.openAccessibilitySettings(context) },
                            subtitle = stringResource(R.string.guard_turn_on_subtitle))
                        Text(stringResource(R.string.gestures_restricted_hint), style = MaterialTheme.typography.bodySmall,
                            color = CahangirColors.TextMuted, modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs))
                        Spacer(Modifier.height(Spacing.s))
                    }
                    if (!usageAccess && guard.settings.limits.isNotEmpty()) {
                        MenuRow(CahangirIcons.Timer, stringResource(R.string.guard_usage_title), { UsageClock.openSettings(context) },
                            subtitle = stringResource(R.string.guard_usage_subtitle))
                        Spacer(Modifier.height(Spacing.s))
                    }
                    if (guardEnabled) Text(
                        stringResource(if (guardOn) R.string.guard_limitation_on else R.string.guard_limitation_off),
                        style = MaterialTheme.typography.bodySmall,
                        color = CahangirColors.TextMuted,
                        modifier = Modifier.padding(horizontal = Spacing.xs),
                    )
                    Spacer(Modifier.height(Spacing.xl))

                    // During a locked session: notifications, allowed chats, the emergency exit.
                    SectionLabel(stringResource(R.string.guard_session_section))
                    GlassCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(Spacing.m)) {
                        SwitchRow(stringResource(R.string.guard_hold_label), guard.settings.holdNotifications, actions.onHoldNotifications,
                            stringResource(R.string.guard_hold_description))
                        Spacer(Modifier.height(Spacing.m))
                        Text(stringResource(R.string.guard_chats_title), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                        Spacer(Modifier.height(Spacing.xs))
                        if (guard.settings.allowedChats.isEmpty()) {
                            Text(stringResource(R.string.guard_chats_none), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                        }
                        guard.settings.allowedChats.forEach { chat ->
                            RaisedPanel(Modifier.padding(vertical = Spacing.xs)) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Icon(CahangirIcons.Chat, null, tint = CahangirColors.Accent, modifier = Modifier.width(20.dp))
                                    Spacer(Modifier.width(Spacing.m))
                                    Column(Modifier.weight(1f)) {
                                        Text(chat.title, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                                        Text(appName(packages, chat.pkg), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                                    }
                                    IconAction(CahangirIcons.Close, stringResource(R.string.guard_chat_remove, chat.title), { actions.onRemoveChat(chat) })
                                }
                            }
                        }
                        Spacer(Modifier.height(Spacing.s))
                        Keycap(stringResource(R.string.guard_chat_add), { pickingChat = true }, Modifier.fillMaxWidth(), icon = CahangirIcons.Plus,
                            enabled = !locked, fill = true)
                        if (locked) Text(stringResource(R.string.guard_chat_locked), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                        Spacer(Modifier.height(Spacing.m))
                        Text(stringResource(R.string.guard_pass_length), style = MaterialTheme.typography.labelMedium, color = CahangirColors.TextSecondary)
                        Spacer(Modifier.height(Spacing.s))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                            GuardRules.passChoices.forEach { m ->
                                Keycap(stringResource(R.string.focus_minutes_short, m), { actions.onPassMinutes(m) }, selected = guard.settings.passMinutes == m,
                                    enabled = !locked || m <= guard.settings.passMinutes)
                            }
                        }
                        if (guard.passesToday > 0) {
                            Spacer(Modifier.height(Spacing.s))
                            Text(stringResource(R.string.guard_passes_today, guard.passesToday), style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted)
                        }
                    }
                    Spacer(Modifier.height(Spacing.xl))
                    SectionLabel(stringResource(R.string.guard_apps_section))
                    Text(stringResource(if (active || paused) R.string.guard_apps_fixed else R.string.guard_apps_hint),
                        style = MaterialTheme.typography.bodySmall, color = CahangirColors.TextMuted,
                        modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs))
                    Spacer(Modifier.height(Spacing.s))
                }
                // The search has an item of its own: when it gets the keyboard the list brings it to the top, above the keys.
                item(key = "app-search") {
                    FocusAppSearch(appQuery, { appQuery = it }, matches = if (appQuery.isBlank()) -1 else shown.size,
                        onFocused = { scope.launch { listState.animateScrollToItem(searchIndex) } })
                    Spacer(Modifier.height(Spacing.s))
                    // The best match, raised above the list: mark it or give it a limit right here.
                    val best = shown.firstOrNull()?.takeIf { appQuery.isNotBlank() }
                    if (best != null) {
                        val pkg = best.key.packageName
                        val marked = pkg in focus.distractingPackages
                        val bestLimit = guard.settings.limits[pkg]?.minutesOn(today) ?: 0
                        RaisedPanel(Modifier.padding(bottom = Spacing.s)) { Column {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                AppIcon(best, 44.dp)
                                Spacer(Modifier.width(Spacing.m))
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.search_top_hit).uppercase(), style = CahangirType.eyebrow, color = CahangirColors.Accent)
                                    Text(best.label, style = MaterialTheme.typography.titleMedium, color = CahangirColors.TextPrimary, maxLines = 1)
                                }
                            }
                            Spacer(Modifier.height(Spacing.s))
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                                Keycap(stringResource(if (marked) R.string.guard_search_marked else R.string.guard_search_mark),
                                    { actions.onToggleDistracting(pkg) }, Modifier.weight(1f), selected = marked, icon = CahangirIcons.Lock,
                                    enabled = !(active || paused), fill = true)
                                Keycap(if (bestLimit > 0) durationText(bestLimit) else stringResource(R.string.guard_limit_button), { limitFor = best },
                                    Modifier.weight(1f), selected = bestLimit > 0, icon = CahangirIcons.Timer, fill = true)
                            }
                        } }
                    }
                    if (appQuery.isNotBlank() && shown.isEmpty()) Text(stringResource(R.string.no_matching_apps), style = MaterialTheme.typography.bodyMedium,
                        color = CahangirColors.TextMuted, modifier = Modifier.padding(Spacing.s))
                }
                items(shown.drop(if (appQuery.isNotBlank()) 1 else 0), key = { it.key.packageName }) { entry ->
                    val pkg = entry.key.packageName
                    val checked = pkg in focus.distractingPackages
                    val limit = guard.settings.limits[pkg]
                    val todayLimit = limit?.minutesOn(today) ?: 0
                    val used = ((guard.usageToday[pkg] ?: 0L) / 60_000L).toInt()
                    // The list is chosen before a session starts and stays as it is while one runs (asked for).
                    val canToggle = !(active || paused)
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = canToggle) { actions.onToggleDistracting(pkg) }
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(entry, 36.dp)
                        Spacer(Modifier.width(Spacing.m))
                        Column(Modifier.weight(1f)) {
                            Text(entry.label, style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextPrimary, maxLines = 1)
                            if (limit != null) Text(
                                if (todayLimit > 0) stringResource(R.string.guard_limit_status, durationText(todayLimit), durationText(used.coerceAtLeast(0)))
                                else stringResource(R.string.guard_limit_none_today),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (todayLimit > 0 && used >= todayLimit) CahangirColors.Danger else CahangirColors.TextSecondary,
                            )
                        }
                        Keycap(if (todayLimit > 0) durationText(todayLimit) else stringResource(R.string.guard_limit_button), { limitFor = entry },
                            icon = CahangirIcons.Timer, minHeight = 36.dp, selected = todayLimit > 0)
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { if (canToggle) actions.onToggleDistracting(pkg) },
                            enabled = canToggle,
                            colors = CheckboxDefaults.colors(checkedColor = CahangirColors.Accent, checkmarkColor = CahangirColors.OnAccent),
                        )
                    }
                }
            }
        }

        val limitPkg = limitFor?.key?.packageName
        val limitNow = limitPkg?.let { guard.settings.limits[it] }
        LimitPopup(
            entry = limitFor,
            currentMinutes = limitNow?.minutesOn(today) ?: 0,
            usedMinutes = ((limitPkg?.let { guard.usageToday[it] } ?: 0L) / 60_000L).toInt(),
            nextMinutes = limitNow?.next,
            usageAccess = usageAccess,
            onSet = { m -> limitPkg?.let { actions.onSetLimit(it, m) } },
            onClose = { limitFor = null },
        )
        GlassPopup(confirmOff, stringResource(R.string.guard_off_confirm_title), { confirmOff = false }, "guard-off", "guard-off-scrim") { a, c ->
            TimeRing(0f, side = 88.dp) { Icon(CahangirIcons.Shield, null, tint = CahangirColors.Accent, modifier = Modifier.width(32.dp)) }
            Spacer(Modifier.height(Spacing.l))
            Text(stringResource(R.string.guard_off_confirm_title), style = MaterialTheme.typography.headlineSmall,
                color = CahangirColors.TextPrimary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.xs))
            Text(stringResource(R.string.guard_off_confirm_body), style = MaterialTheme.typography.bodyMedium,
                color = CahangirColors.TextSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.l))
            LitKey(stringResource(R.string.guard_off_confirm_keep), { confirmOff = false }, a, c, icon = CahangirIcons.Lock)
            Spacer(Modifier.height(Spacing.s))
            Keycap(stringResource(R.string.guard_off_confirm_ok), { confirmOff = false; actions.onGuardEnabled(false) }, Modifier.fillMaxWidth(), fill = true)
        }
        ChatPopup(
            visible = pickingChat,
            apps = packages.filter { it.key.packageName in focus.distractingPackages },
            loadChats = actions.loadChats,
            onAdd = actions.onAddChat,
            onClose = { pickingChat = false },
        )
    }
}

private fun appName(apps: List<AppEntry>, pkg: String): String = apps.firstOrNull { it.key.packageName == pkg }?.label ?: pkg

private fun clockText(context: android.content.Context, at: Long): String = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(at))

/**
 * Search for the Focus app list: a raised glass capsule (the popups' material). Its rim takes the accent colour while
 * it is in use; it shows how many apps match and clears in one tap.
 */
@Composable
private fun FocusAppSearch(query: String, onQuery: (String) -> Unit, matches: Int, onFocused: () -> Unit = {}) {
    val shape = RoundedCornerShape(50)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val inUse = focused || query.isNotEmpty()
    val latestFocused by rememberUpdatedState(onFocused)
    // The keyboard takes a moment to rise; scroll once it is up, so the field ends above it.
    LaunchedEffect(focused) { if (focused) { kotlinx.coroutines.delay(250); latestFocused() } }
    androidx.compose.foundation.text.BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        interactionSource = interaction,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = CahangirColors.TextPrimary),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(CahangirColors.Accent),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Row(
                Modifier.height(50.dp)
                    .glass(shape, opacity = 1.1f, level = GlassLevel.Raised)
                    .clip(shape)
                    .border(1.dp, if (inUse) CahangirColors.Accent.copy(alpha = 0.8f) else CahangirColors.Hairline, shape)
                    .padding(start = Spacing.l, end = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(CahangirIcons.Search, null, tint = if (inUse) CahangirColors.Accent else CahangirColors.TextMuted, modifier = Modifier.width(18.dp))
                Spacer(Modifier.width(Spacing.s))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text(stringResource(R.string.guard_search_hint), style = MaterialTheme.typography.bodyLarge, color = CahangirColors.TextMuted, maxLines = 1)
                    inner()
                }
                if (query.isNotEmpty()) {
                    if (matches >= 0) Text(matches.toString(), style = MaterialTheme.typography.labelMedium,
                        color = if (matches == 0) CahangirColors.TextMuted else CahangirColors.Accent, modifier = Modifier.padding(horizontal = Spacing.xs))
                    IconAction(CahangirIcons.Close, stringResource(R.string.clear_search), { onQuery("") }, size = 40.dp)
                } else Spacer(Modifier.width(Spacing.s))
            }
        },
    )
}
