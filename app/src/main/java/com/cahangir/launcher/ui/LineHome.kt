package com.cahangir.launcher.ui

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.DayRibbon
import com.cahangir.launcher.core.cahangir.Evening
import com.cahangir.launcher.core.config.DayMode
import com.cahangir.launcher.core.config.HomeGesture
import com.cahangir.launcher.core.config.LauncherConfig
import com.cahangir.launcher.core.config.LineDial
import com.cahangir.launcher.core.config.LinePage
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LineSide
import com.cahangir.launcher.core.model.CahangirDestination
import com.cahangir.launcher.core.model.FocusState
import com.cahangir.launcher.core.search.PlanItem
import com.cahangir.launcher.data.apps.AppEntry
import com.cahangir.launcher.data.cahangir.Connection
import com.cahangir.launcher.designsystem.CahangirIcons
import com.cahangir.launcher.designsystem.LineTheme
import com.cahangir.launcher.feature.apps.AppsStage
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import com.cahangir.launcher.feature.cahangir.WorkspaceUi
import com.cahangir.launcher.feature.editor.EditorSection
import com.cahangir.launcher.feature.flight.FlightViewModel
import com.cahangir.launcher.feature.home.DayModeUi
import com.cahangir.launcher.feature.home.HomeCallbacks
import com.cahangir.launcher.feature.home.RecentStrip
import com.cahangir.launcher.feature.home.durationText
import com.cahangir.launcher.feature.line.*
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** The names of the pages as the user sees them (their own name wins). */
@Composable
internal fun linePageTitle(p: LinePage): String = p.name.ifBlank {
    when (p.kind) {
        LinePageKind.HOME -> stringResource(R.string.line_page_home)
        LinePageKind.APPS -> stringResource(R.string.line_page_apps)
        LinePageKind.FOCUS -> stringResource(R.string.line_page_focus)
        LinePageKind.FLIGHT -> stringResource(R.string.line_page_flight)
        LinePageKind.CAHANGIR -> stringResource(R.string.cahangir_menu_title)
        LinePageKind.PANEL -> lineSideTitle(p.centre)
    }
}

@Composable
internal fun lineSideTitle(s: LineSide): String = stringResource(
    when (s) {
        LineSide.NONE -> R.string.line_none
        LineSide.BOARD -> R.string.line_board
        LineSide.TASKS -> R.string.module_tasks
        LineSide.TODAY -> R.string.glance_today
        LineSide.FOLDERS -> R.string.line_folders
        LineSide.SEARCH -> R.string.line_search
        LineSide.LIMITS -> R.string.line_limits
        LineSide.MODES -> R.string.editor_modes
        LineSide.DEVICES -> R.string.cahangir_devices
        LineSide.AIR -> R.string.line_air
        LineSide.EVERYTHING -> R.string.line_everything
    },
)

/** What the one-line home gets from the launcher, already read there. */
class LineHomeData(
    val config: LauncherConfig,
    val now: Long,
    val focus: FocusState,
    val apps: List<AppEntry>,
    val dockApps: List<AppEntry>,
    val suggestion: AppEntry?,
    val membership: AppMembership,
    val recent: RecentStrip,
    val dayMode: DayModeUi,
    val workspace: WorkspaceUi,
    val planItems: List<PlanItem>,
    /** The editor's open section, or null. */
    val section: EditorSection?,
    /** Nothing lies over the pages. */
    val clear: Boolean,
    /** A folder is open over them. */
    val folder: Boolean = false,
)

/** The day for the dial: today's commitments and sessions, with a lesson's room, and tomorrow's. */
internal fun lineDay(c: LauncherConfig, ws: WorkspaceUi, lessons: List<com.cahangir.launcher.data.cahangir.LessonAt>?, now: Long): Pair<LineDay, List<DialSpan>> {
    val zone = ZoneId.systemDefault()
    val at = Instant.ofEpochMilli(now).atZone(zone)
    val date = at.toLocalDate()
    fun spans(d: DayRibbon?): List<DialSpan> = d?.spans.orEmpty().filter { it.kind != "free" && it.endMin > it.startMin }.map { s ->
        val room = lessons?.firstOrNull { l ->
            val t = Instant.ofEpochMilli(l.start).atZone(zone)
            t.toLocalDate() == d?.date && t.hour * 60 + t.minute == s.startMin
        }?.lesson?.room?.takeIf { it.isNotBlank() }
        DialSpan(s.startMin, s.endMin, s.title, s.kind == "work", room)
    }.sortedBy { it.from }
    val today = ws.today?.takeIf { it.date == date }
    val list = spans(today)
    val tomorrow = spans(ws.tomorrow?.takeIf { it.date == date.plusDays(1) })
    val nowMin = at.hour * 60 + at.minute
    val (from, to) = LineDay.range(c.line.dialWaking, today?.wakeMin ?: 0, today?.sleepMin ?: 0, list, nowMin)
    return LineDay(from, to, list, tomorrow.firstOrNull(), ws.loaded || today != null) to tomorrow
}

/**
 * The one-line home: its pages with everything they show and do. The old home grid ([board]) and the app grid ([grid])
 * are the same screens as before, now standing on pages.
 */
@Composable
internal fun LineHome(
    vm: LauncherViewModel,
    cahangir: CahangirViewModel,
    data: LineHomeData,
    actions: AppActions,
    callbacks: HomeCallbacks,
    /** Cahangir's typed question: shows the answer in the panel. */
    onAsk: (String) -> Unit,
    /** The page in front (Customise changes this one). */
    onFront: (String) -> Unit,
    /** A page asked for from Customise, until it is on its way. */
    wanted: String?,
    onWanted: () -> Unit,
    /** Home or Cahangir's page is in front ("Hey Cahangir" listens there). */
    onListening: (Boolean) -> Unit,
    board: @Composable (active: Boolean) -> Unit,
    grid: @Composable (AppsStage, active: Boolean) -> Unit,
) {
    val c = data.config
    // While home itself is edited the Board must be there, wherever the user put it (or removed it).
    val boardSections = data.section == EditorSection.MODULES || data.section == EditorSection.CLOCK || data.section == EditorSection.APPS_PANEL
    val line = remember(c.line, boardSections) {
        val has = c.line.shown.any { it.left == LineSide.BOARD || it.right == LineSide.BOARD || it.centre == LineSide.BOARD }
        if (boardSections && !has) c.line.update("home") { it.copy(left = LineSide.BOARD) } else c.line
    }
    val scope = rememberCoroutineScope()
    val state = remember { LineState(scope, line, Instant.ofEpochMilli(data.now).atZone(ZoneId.systemDefault()).let { it.hour * 60 + it.minute }).also { it.side(line.startPage).jump(if (line.startPage == "home") line.startSide.toFloat() else 0f) } }
    val lineNow by rememberUpdatedState(line)
    val stage = remember { AppsStage() }
    val context = LocalContext.current
    val screen by vm.screen.collectAsStateWithLifecycle()
    val searching by vm.appsSearch.collectAsStateWithLifecycle()
    val arranging by vm.arranging.collectAsStateWithLifecycle()

    fun home(instant: Boolean = false) = state.go(lineNow, lineNow.startPage, if (lineNow.startPage == "home") lineNow.startSide else 0, instant)

    // --- the launcher's own ways to a page
    val homeKey by vm.homeKey.collectAsStateWithLifecycle()
    LaunchedEffect(homeKey) { if (homeKey.count > 0 && data.section == null) home(homeKey.instant) }
    // Back from an app by the Home key: the page changes at that moment, not after the first frame has shown the old one.
    val sectionNow by rememberUpdatedState(data.section)
    androidx.compose.runtime.DisposableEffect(vm, state) {
        val now = { if (sectionNow == null) home(instant = true) }
        vm.homeNow = now
        onDispose { if (vm.homeNow === now) vm.homeNow = null }
    }
    LaunchedEffect(screen, searching) {
        // Quick swipes: by now the finger may be pages further on, and this must not pull it back.
        if (state.touched || vm.screen.value != screen) return@LaunchedEffect
        val apps = lineNow.shown.first { it.kind == LinePageKind.APPS }
        when {
            screen == Screen.Apps && searching -> {
                val s = if (apps.right == LineSide.SEARCH) 1 else if (apps.left == LineSide.SEARCH) -1 else 0
                state.go(lineNow, apps.id, s)
            }
            screen == Screen.Apps && state.current(lineNow).id != apps.id -> state.go(lineNow, apps.id)
            screen == Screen.Home && data.section == null && state.current(lineNow).id == apps.id -> home()
        }
    }
    LaunchedEffect(arranging) { if (arranging) state.go(lineNow, "apps") }
    LaunchedEffect(data.section) {
        when (data.section) {
            EditorSection.MODULES, EditorSection.CLOCK, EditorSection.APPS_PANEL -> state.find(lineNow, LineSide.BOARD)?.let { (id, s) -> state.go(lineNow, id, s) }
            EditorSection.DOCK -> state.go(lineNow, "home")
            EditorSection.APPLICATIONS, EditorSection.ICONS -> state.go(lineNow, "apps")
            EditorSection.LINE -> state.side(state.current(lineNow).id).to(0f)
            else -> Unit
        }
    }
    LaunchedEffect(wanted) { if (wanted != null) { state.go(lineNow, wanted); onWanted() } }
    val away by remember { derivedStateOf { state.index(lineNow) != lineNow.shown.indexOfFirst { it.id == lineNow.startPage } || state.side(state.current(lineNow).id).target.roundToInt() != 0 } }
    BackHandler(enabled = data.clear && data.section == null && away && !arranging) {
        val here = state.current(lineNow)
        if (state.side(here.id).target.roundToInt() != 0) state.side(here.id).to(0f, stiffness = 190f)
        else { vm.onAppsPage(false); home() }
    }
    val frontId by remember { derivedStateOf { state.current(lineNow).id } }
    // Pages that change places keep the one in front in front.
    val order = line.shown.map { it.id }
    val held = remember { arrayOf(frontId) }
    LaunchedEffect(order) {
        val i = order.indexOf(held[0])
        if (i >= 0 && i != state.page.target.roundToInt()) state.page.jump(i.toFloat())
    }
    LaunchedEffect(frontId) { held[0] = frontId; onFront(frontId) }
    val front by remember { derivedStateOf { state.current(lineNow).kind } }
    LaunchedEffect(front) { onListening(front == LinePageKind.HOME || front == LinePageKind.CAHANGIR) }

    // --- the letters along the line
    stage.edge = if (line.letters) 34.dp else 0.dp
    stage.searchElsewhere = line.shown.any { it.left == LineSide.SEARCH || it.right == LineSide.SEARCH || it.centre == LineSide.SEARCH }
    LaunchedEffect(stage.letters) { state.letters = stage.letters }
    LaunchedEffect(stage.fresh) { state.fresh = stage.fresh }
    remember(state, stage) { stage.lit = state::lit; stage.finger = { if (state.picking) state.letter.value else null }; true }
    stage.title = linePageTitle(line.pages.first { it.kind == LinePageKind.APPS })
    // Turning the pages of apps moves the dot along the letters.
    LaunchedEffect(stage.pageLetter, stage.letters) {
        val i = stage.letters.indexOf(stage.pageLetter ?: return@LaunchedEffect)
        if (i >= 0 && !state.picking) state.letter.to(i.toFloat(), stiffness = 220f)
    }

    // --- the day, Focus and the phone
    val lessons by cahangir.upcomingLessons.collectAsStateWithLifecycle()
    val (day, tomorrow) = remember(c.line.dialWaking, data.workspace, lessons, data.now) { lineDay(c, data.workspace, lessons, data.now) }
    // Tomorrow, once the hand has been held at the end of today.
    val shownDay = if (state.ahead == 0) day else remember(tomorrow, day.from, day.to) {
        val from = minOf(day.from, tomorrow.minOfOrNull { it.from / 60 * 60 } ?: day.from)
        val to = maxOf(day.to, tomorrow.maxOfOrNull { (it.to + 59) / 60 * 60 } ?: day.to)
        LineDay(from, to, tomorrow, null, day.loaded, ahead = true)
    }
    val nowMin = Instant.ofEpochMilli(data.now).atZone(ZoneId.systemDefault()).let { it.hour * 60 + it.minute }
    val h24 = rememberHour24(c.clock.hourFormat)
    val focusLeft = data.focus.takeIf { it.hasSession(data.now) }?.let { it.remainingMillis(data.now) / 60_000f to it.remainingFraction(data.now) }
    val connection by cahangir.connection.collectAsStateWithLifecycle()
    val choices = remember(vm) {
        listOf(
            SignChoice(CahangirIcons.Pulse, R.string.cahangir_status) { vm.openPage(Hub.Status) },
            SignChoice(CahangirIcons.Devices, R.string.cahangir_devices) { vm.openPage(Hub.Devices) },
            SignChoice(CahangirIcons.Memory, R.string.cahangir_memory) { vm.openPage(Hub.Memory) },
            SignChoice(CahangirIcons.Bell, R.string.alarm_settings_title) { vm.openPage(Hub.Alarms) },
            SignChoice(CahangirIcons.Note, R.string.timetable_title) { vm.openPage(Hub.Timetable) },
            SignChoice(CahangirIcons.Target, R.string.plan_title) { vm.openPage(Hub.Plan) },
            SignChoice(CahangirIcons.Checklist, R.string.module_tasks) { vm.openPage(Hub.Tasks) },
            SignChoice(CahangirIcons.Calendar, R.string.cahangir_calendar) { vm.openPage(Hub.Workspace) },
        )
    }
    val evening = data.dayMode.mode == DayMode.EVENING
    val wrap = data.workspace.wrapUp?.takeIf { evening && c.evening.wrapUp && !it.isEmpty }
    val hint = rememberHint(c, data.now, h24, wrap, onWrap = callbacks.planTomorrow, onAlarm = { vm.openPage(Hub.Alarms) }, first = !c.line.swiped, onPlugged = { level -> if (c.line.alive) state.plugged(level) })

    val live = LineLive(shownDay, nowMin, focusLeft, choices.size)
    val gesturesNow by rememberUpdatedState(c.gestures)
    val lockedNow by rememberUpdatedState(c.lockLayout)
    val events = remember(vm, callbacks) {
        LineEvents(
            settled = { p, _ ->
                if (!lineNow.swiped) vm.updateLine { it.copy(swiped = true) }
                vm.onAppsPage(p.kind == LinePageKind.APPS)
            },
            pullDown = { callbacks.gesture(HomeGesture.SWIPE_DOWN) },
            swipeOut = { dir -> if (dir < 0) { if (gesturesNow.swipeRight.active) callbacks.gesture(HomeGesture.SWIPE_RIGHT) } else if (gesturesNow.swipeLeft.active) callbacks.gesture(HomeGesture.SWIPE_LEFT) },
            doubleTap = { if (gesturesNow.doubleTap.active) callbacks.gesture(HomeGesture.DOUBLE_TAP) },
            hold = { if (lockedNow) callbacks.layoutLocked() else vm.openEditor(EditorSection.LINE) },
            choose = { i -> choices.getOrNull(i)?.open?.invoke() },
        )
    }

    // The clock and signal icons follow the page they lie on.
    val view = LocalView.current
    val pages = line.shown
    val lightTop by remember(line) { derivedStateOf { LineTheme.isLight(LineTheme.ground(lineNow, state.current(lineNow))) } }
    LaunchedEffect(lightTop, data.clear) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        val bars = androidx.core.view.WindowCompat.getInsetsController(window, view)
        val on = lightTop && !line.glass && data.clear
        bars.isAppearanceLightStatusBars = on
        bars.isAppearanceLightNavigationBars = on
    }

    // Something new at the time the dial's hand was left on.
    var addAt by remember { mutableStateOf<Int?>(null) }
    var addDay by remember { mutableStateOf(0) }

    LineStage(
        line = line, theme = c.theme, state = state, live = live, events = events,
        enabled = data.clear && !data.folder && data.section == null && addAt == null, editing = data.section?.showsPage == true,
    ) { page, what, side, active, space ->
        if (side == 0 && page.kind != LinePageKind.PANEL) when (page.kind) {
            LinePageKind.HOME -> {
                val next = pages.getOrNull(pages.indexOfFirst { it.id == page.id } + 1)
                val under = if (line.dial != LineDial.ARC || next == null) LineTheme.ground(line, page) else LineTheme.ground(line, next)
                val own = line.pages.first { it.kind == LinePageKind.CAHANGIR }
                DialPage(
                    line, state, space, shownDay, data.now, nowMin, c.clock.hourFormat, data.dockApps.take(9),
                    data.suggestion.takeIf { c.dock.smartSlot }, data.recent.takeIf { c.dock.recentStrip }, data.membership, actions,
                    if (c.lockLayout) null else vm::dropHomeIcon, hint?.first, LineTheme.ink(under), LineTheme.accentOn(LineTheme.accent(own), under),
                    interactive = data.section == null,
                    act = DialActions(
                        plan = vm::openPlan, calendar = vm::openCalendar, alarms = { vm.openPage(Hub.Alarms) },
                        talk = vm::openVoice, type = vm::openAssistant, tools = vm::openTools, hint = { hint?.second?.invoke() },
                        add = { t -> state.holdTime(); addDay = state.ahead; addAt = t },
                    ),
                )
            }
            LinePageKind.APPS -> grid(stage, active)
            LinePageKind.FOCUS -> {
                val pass by vm.guardPass.collectAsStateWithLifecycle()
                val settings by vm.guardSettings.collectAsStateWithLifecycle()
                FocusCentre(
                    state, space, linePageTitle(page), data.focus, data.now, h24, settings.lockFocus, settings.enabled,
                    pass.until.takeIf { pass.active(data.now) }, data.focus.distractingPackages.size,
                    remember(vm) { FocusPageActions({ m, l -> vm.startFocus(m, l) }, vm::pauseFocus, vm::resumeFocus, vm::stopFocus, vm::emergencyExit, vm::endEmergencyExit, vm::openFocusPage) },
                )
            }
            LinePageKind.FLIGHT -> {
                val flight = rememberFlight(active)
                val elapsed by rememberFlightNow(active && flight != null)
                val sim = flight?.simulation != null && flight.link == com.cahangir.launcher.core.flight.CopilotLink.ONLINE
                val tilt = line.tiltHorizon && !sim
                TiltHorizon(state, tilt && active)
                FlightCentre(state, space, linePageTitle(page), flight, elapsed, tilt, onOpen = { vm.openCahangirDestination(CahangirDestination.Flight) })
            }
            LinePageKind.CAHANGIR -> {
                val (headline, about) = whatText(day, nowMin, nowMin, false, h24)
                val planTomorrow = stringResource(R.string.line_plan_tomorrow)
                CahangirCentre(
                    state, space, linePageTitle(page), choices, headline, about, connection is Connection.Paired,
                    onTalk = vm::openVoice, onType = vm::openAssistant, onSend = onAsk, onHeadline = vm::openPlan,
                    chips = if (evening) listOf(planTomorrow to callbacks.planTomorrow) else emptyList(),
                )
            }
            LinePageKind.PANEL -> Unit
        } else when (what) {
            LineSide.NONE -> Unit
            LineSide.BOARD -> board(active)
            LineSide.TASKS -> {
                val tasks by cahangir.tasks.collectAsStateWithLifecycle()
                TasksSide(tasks, data.now, h24, onAdd = cahangir::createTask, onDone = { id, done -> cahangir.setTaskDone(id, done) }, onOpen = { id ->
                    if (id != null) PageRequests.post(Hub.Tasks, PageRequests.Request.Item("tasks", id))
                    vm.openPage(Hub.Tasks)
                })
            }
            LineSide.TODAY -> TodaySide(
                day, nowMin, h24, tomorrow, wrap?.let { stringResource(R.string.line_wrap, it.doneTasks, it.openCount) }, callbacks.planTomorrow, vm::openCalendar,
                startFor = { s -> if (c.modes.startButton && nowMin >= s.from - 10 && nowMin < s.to) ({ vm.startBlock(DayRibbon.Span(s.from, s.to, if (s.planned) "work" else "busy", s.title)) }) else null },
            )
            LineSide.FOLDERS -> {
                val list = remember(c.applications, data.apps) {
                    val by = data.apps.associateBy { it.key }
                    val hidden = c.applications.hiddenApps.toHashSet()
                    c.applications.folders.filter { f -> f.parent == null || c.applications.folder(f.parent) == null }
                        .map { f -> f to f.apps.filter { it !in hidden }.mapNotNull { by[it] } }
                }
                FoldersSide(list)
            }
            LineSide.SEARCH -> SearchSide(active, line.searchKeyboard, data.apps, data.recent.apps, data.membership.hidden, data.membership, actions, c.search, data.planItems, vm::openPlan, vm::say)
            LineSide.LIMITS -> {
                val settings by vm.guardSettings.collectAsStateWithLifecycle()
                val usage by vm.usageToday.collectAsStateWithLifecycle()
                var access by remember { mutableStateOf(true) }
                LifecycleResumeEffect(active) { access = vm.hasUsageAccess(); if (active) vm.refreshUsage(all = true); onPauseOrDispose { } }
                LimitsSide(data.apps, settings, usage, epochDay(data.now), access, vm::openUsageSettings, vm::openFocusPage)
            }
            LineSide.MODES -> ModesSide(data.dayMode, c.modes.enabled, onChoose = vm::chooseMode, onSettings = { vm.openEditor(EditorSection.MODES) })
            LineSide.DEVICES -> {
                val devices by cahangir.devices.collectAsStateWithLifecycle()
                LaunchedEffect(active) { if (active && connection is Connection.Paired) cahangir.loadDevices() }
                val flight = rememberFlight(active)
                val elapsed by rememberFlightNow(active && flight != null)
                val air = flight?.air?.takeIf { com.cahangir.launcher.core.flight.FlightPolling.effectiveLive(it.live, flight.airReceivedElapsedMs, elapsed) }
                DevicesSide(connection, devices, flight?.link, air?.label, data.now, { vm.openPage(Hub.Devices) }, { vm.openPage(Hub.Flight) }, { vm.openPage(Hub.Status) })
            }
            LineSide.AIR -> AirSide(rememberFlight(active), onConnect = { vm.openPage(Hub.Flight) })
            LineSide.EVERYTHING -> EverythingSide(remember(vm) { everything(vm) })
        }
    }
    AddAtPopup(addAt, h24, addAt?.let { shownDay.after(it)?.from }, addDay > 0, onDismiss = { addAt = null; state.releaseTime(soon = true) }, onSave = { title, from, minutes ->
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(data.now).atZone(zone).toLocalDate().plusDays(addDay.toLong()).atStartOfDay(zone).plusMinutes(from.toLong()).toInstant().toEpochMilli()
        cahangir.createEvent(title, start, start + minutes * 60_000L, "", "", false, null)
        addAt = null
        state.releaseTime(soon = true)
    })
}

private fun everything(vm: LauncherViewModel): List<Pair<Int, List<EverythingItem>>> = listOf(
    R.string.line_group_cahangir to listOf(
        EverythingItem(CahangirIcons.Chat, R.string.cahangir_quick_chat) { vm.openAssistant() },
        EverythingItem(CahangirIcons.Mic, R.string.cahangir_quick_voice) { vm.openVoice() },
        EverythingItem(CahangirIcons.Calendar, R.string.cahangir_calendar) { vm.openPage(Hub.Workspace) },
        EverythingItem(CahangirIcons.Target, R.string.plan_title) { vm.openPage(Hub.Plan) },
        EverythingItem(CahangirIcons.Checklist, R.string.module_tasks) { vm.openPage(Hub.Tasks) },
        EverythingItem(CahangirIcons.Note, R.string.timetable_title) { vm.openPage(Hub.Timetable) },
        EverythingItem(CahangirIcons.Bell, R.string.alarm_settings_title) { vm.openPage(Hub.Alarms) },
        EverythingItem(CahangirIcons.Memory, R.string.cahangir_memory) { vm.openPage(Hub.Memory) },
        EverythingItem(CahangirIcons.Timer, R.string.focus_title) { vm.openPage(Hub.Focus) },
        EverythingItem(CahangirIcons.Plane, R.string.cahangir_flight) { vm.openPage(Hub.Flight) },
        EverythingItem(CahangirIcons.Devices, R.string.cahangir_devices) { vm.openPage(Hub.Devices) },
        EverythingItem(CahangirIcons.Pulse, R.string.cahangir_status) { vm.openPage(Hub.Status) },
        EverythingItem(CahangirIcons.Speaker, R.string.wake_title) { vm.openPage(Hub.WakeVoice) },
    ),
    R.string.line_group_launcher to listOf(
        EverythingItem(CahangirIcons.Tune, R.string.line_customise) { vm.openEditor(EditorSection.LINE) },
        EverythingItem(CahangirIcons.Desktop, R.string.line_board) { vm.openEditor(EditorSection.MODULES) },
        EverythingItem(CahangirIcons.Apps, R.string.widgets_title) { vm.openWidgets() },
        EverythingItem(CahangirIcons.Tools, R.string.tools_open) { vm.openTools() },
        EverythingItem(CahangirIcons.Settings, R.string.settings_title) { vm.openSettings() },
    ),
)

/** Copilot's data while [active] and the launcher is in front; null until the first time it is needed. */
@Composable
private fun rememberFlight(active: Boolean): com.cahangir.launcher.core.flight.FlightState? {
    var used by remember { mutableStateOf(false) }
    if (active) used = true
    if (!used) return null
    val app = LocalContext.current.applicationContext as? CahangirApplication ?: return null
    val flight: FlightViewModel = viewModel(factory = FlightViewModel.factory(app.container))
    LifecycleResumeEffect(active) {
        if (active) flight.start()
        onPauseOrDispose { if (active) flight.stop() }
    }
    val s by flight.state.collectAsStateWithLifecycle()
    return s
}

private data class Power(val level: Int, val charging: Boolean, val fullIn: Int)

/** The one quiet line under the clock: only what matters now, most urgent first. */
@Composable
private fun rememberHint(c: LauncherConfig, now: Long, h24: Boolean, wrap: Evening.WrapUp?, onWrap: () -> Unit, onAlarm: () -> Unit, first: Boolean, onPlugged: (Float) -> Unit): Pair<String, () -> Unit>? {
    val context = LocalContext.current
    val power by rememberPower(c.line.showHint || c.line.alive)
    val plug = remember { arrayOf<Boolean?>(null) }
    LaunchedEffect(power?.charging) { power?.let { if (plug[0] == false && it.charging) onPlugged(it.level / 100f); plug[0] = it.charging } }
    if (first) return stringResource(R.string.line_first_hint) to {}
    if (!c.line.showHint) return null
    val battery: () -> Unit = { runCatching { context.startActivity(Intent(Intent.ACTION_POWER_USAGE_SUMMARY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    val p = power
    if (p != null && !p.charging && p.level in 0..20) return stringResource(R.string.line_battery_low, p.level) to battery
    if (wrap != null) return stringResource(R.string.line_wrap, wrap.doneTasks, wrap.openCount) to onWrap
    if (p != null && p.charging) return when {
        p.level >= 100 -> stringResource(R.string.line_charged)
        p.fullIn > 0 -> stringResource(R.string.line_charging_full, p.level, durationText(p.fullIn))
        else -> stringResource(R.string.line_charging, p.level)
    } to battery
    // The phone's next alarm, when it is near enough to matter: the evening before and the night.
    val alarm = remember(now) { runCatching { context.getSystemService(AlarmManager::class.java)?.nextAlarmClock?.triggerTime }.getOrNull() }
    if (alarm != null && alarm - now in 1..12 * 3_600_000L) {
        val at = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).hour
        if (at >= 20 || at < 6) {
            val t = Instant.ofEpochMilli(alarm).atZone(ZoneId.systemDefault())
            return stringResource(R.string.line_alarm, timeOf(t.hour * 60 + t.minute, h24)) to onAlarm
        }
    }
    return null
}

/** Battery state, heard only while the launcher is in front. */
@Composable
private fun rememberPower(on: Boolean): androidx.compose.runtime.State<Power?> {
    val context = LocalContext.current
    val state = remember { mutableStateOf<Power?>(null) }
    LifecycleResumeEffect(on) {
        val manager = context.getSystemService(BatteryManager::class.java)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / scale
                val s = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val charging = s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL
                val left = if (charging) runCatching { (manager?.computeChargeTimeRemaining() ?: -1L) }.getOrDefault(-1L) else -1L
                val next = Power(level, charging, (left / 60_000L).toInt())
                if (next != state.value) state.value = next
            }
        }
        if (on) context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        onPauseOrDispose { if (on) context.unregisterReceiver(receiver) }
    }
    return state
}
