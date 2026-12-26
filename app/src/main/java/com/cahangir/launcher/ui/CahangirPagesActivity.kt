package com.cahangir.launcher.ui

import com.cahangir.launcher.designsystem.LineTheme
import com.cahangir.launcher.core.config.LinePageKind
import com.cahangir.launcher.core.config.LinePage
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.background
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.R
import com.cahangir.launcher.assistant.AssistantPanel
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.core.system.rememberMinuteClock
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import com.cahangir.launcher.feature.focus.FocusScreen
import com.cahangir.launcher.wake.WakeBus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * One Cahangir page (Calendar, Plan, Timetable, Tasks, Alarms, Focus, the chat, devices, the wake word, Flight) in a
 * window of its own. Home is a HOME activity, which Android never lists in Recents; here every page is a document task
 * (its data URI names the page), so each has its own card there with its own name and picture, and a tap on the card, or
 * on the page again from home, brings that page back exactly where it was left (asked 2026-12-26).
 *
 * Back sends the page behind: the page or home it was opened from is what shows next, and its card stays in Recents.
 */
class CahangirPagesActivity : ComponentActivity() {
    private val container get() = (application as CahangirApplication).container
    private val cahangir: CahangirViewModel by viewModels { CahangirViewModel.factory(container) }
    /** Focus only: sessions, limits and the emergency exit live in the launcher's own view model. */
    private val launcher: LauncherViewModel by viewModels { LauncherViewModel.factory(container) }

    private var page = Hub.Workspace
    /** The command panel over the page: none, typing, or voice. */
    private val assistant = MutableStateFlow(Assistant.NONE)
    /** The saved data as this window last showed it, and when it left the screen. */
    private var seenRevision = -1L
    private var leftAt = 0L

    private enum class Assistant { NONE, TEXT, VOICE }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        page = pageOf(intent) ?: Hub.Workspace
        @Suppress("DEPRECATION")
        setTaskDescription(ActivityManager.TaskDescription(getString(R.string.pages_task_label, getString(titleOf(page)))))
        OpenWindows.opened(this)
        cahangir.onPageOpened()
        // A page asked for by a command (a new plan, one task to open) does it as soon as it is in front.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { PageRequests.posted.collect { PageRequests.take(page).forEach(::handle) } } }
        lifecycleScope.launch { cahangir.commandEvents.collect { action -> assistant.value = Assistant.NONE; PageRequests.pageFor(action)?.let(::open) } }
        if (page == Hub.Focus) lifecycleScope.launch {
            launcher.messages.collect { m -> Toast.makeText(this@CahangirPagesActivity, if (m.arg != null) getString(m.text, m.arg) else getString(m.text), Toast.LENGTH_SHORT).show() }
        }
        setContent {
            CompositionLocalProvider(LocalIconCache provides container.iconCache) {
                PageWindow()
            }
        }
    }

    /** Opened again from home, another page or a command: the same page, as it was left. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        assistant.value = Assistant.NONE
    }

    override fun onStart() {
        super.onStart()
        OpenWindows.shown(this)
        // Something was changed in another window (or a sync, or a while went by) since this one was last on screen.
        val stale = leftAt > 0 && SystemClock.elapsedRealtime() - leftAt > REFRESH_AFTER_MS
        if (seenRevision >= 0 && (seenRevision != cahangir.revision.value || stale)) cahangir.refreshShown()
    }

    override fun onResume() {
        super.onResume()
        container.cahangir.onForeground()
    }

    override fun onStop() {
        super.onStop()
        seenRevision = cahangir.revision.value
        leftAt = SystemClock.elapsedRealtime()
        if (!isFinishing && !isChangingConfigurations) OpenWindows.hidden(this, canClose = page != Hub.Flight)
    }

    override fun onDestroy() {
        OpenWindows.gone(this)
        super.onDestroy()
    }

    private fun handle(r: PageRequests.Request) {
        when (r) {
            is PageRequests.Request.Day -> cahangir.calendarSelect(r.ms)
            is PageRequests.Request.Replan -> r.change?.let(cahangir::proposeReplan) ?: cahangir.proposePlan()
            is PageRequests.Request.Item -> cahangir.focus(r.entity, r.id)
        }
    }

    private fun open(next: Hub) { if (next != page) open(this, next) }

    /** Behind, not closed: the card stays in Recents and the page as it is. */
    private fun back() { moveTaskToBack(true) }

    /** "WhatsApp-ı aç" said over a page: home opens the app, with the same pauses and limits as a tap there. */
    private fun openAppByWords(text: String): Boolean {
        val apps = container.appRepository.apps.value
        com.cahangir.launcher.core.voice.OpenAppCommand.match(
            text, apps.map { com.cahangir.launcher.core.voice.OpenAppCommand.Target(it.key, it.label) },
        ) ?: return false
        startActivity(Intent(this, MainActivity::class.java).setAction(MainActivity.ACTION_OPEN_BY_WORDS).putExtra(MainActivity.EXTRA_WORDS, text))
        return true
    }

    @Composable
    private fun PageWindow() {
        val config by container.configRepository.config.collectAsState(initial = null)
        val wallpaperPrimary by container.wallpaperPalette.primaryColor.collectAsStateWithLifecycle()
        val wallpaperDarkText by container.wallpaperPalette.supportsDarkText.collectAsStateWithLifecycle()
        val panel by assistant.collectAsStateWithLifecycle()
        val kind = when (page) {
            Hub.Focus -> LinePageKind.FOCUS
            Hub.Flight -> LinePageKind.FLIGHT
            else -> LinePageKind.CAHANGIR
        }
        val line = config?.line?.takeIf { it.enabled }
        // The page's own ground, as on the one-line home; the clock and signal icons stay readable on a light one.
        val ground = line?.takeIf { !it.glass }?.let { l -> LineTheme.ground(l, l.pages.firstOrNull { it.kind == kind } ?: LinePage(kind = kind)) }
        val light = ground != null && LineTheme.isLight(ground)
        LaunchedEffect(light) {
            val bars = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            bars.isAppearanceLightStatusBars = light
            bars.isAppearanceLightNavigationBars = light
        }
        LiquidFrame(config?.theme ?: ThemeConfig(), wallpaperPrimary, wallpaperDarkText, line, kind) {
            // First, so a page's own Back (a dialog, a picker) is asked before this one.
            BackHandler { back() }
            val nav = remember {
                PageNav(
                    back = ::back,
                    open = ::open,
                    command = { assistant.value = Assistant.TEXT },
                    voice = { assistant.value = Assistant.VOICE },
                )
            }
            // "Hey Cahangir" leaves the microphone to a page or panel that listens.
            val listens = panel != Assistant.NONE || page == Hub.Chat || page == Hub.WakeVoice
            LifecycleResumeEffect(listens) {
                WakeBus.pagesUseMic(listens)
                onPauseOrDispose { WakeBus.pagesUseMic(false) }
            }
            Box(Modifier.fillMaxSize().then(if (ground != null) Modifier.background(ground) else Modifier)) {
                when (page) {
                    Hub.Focus -> FocusPage(launcher, onBack = ::back)
                    Hub.Chat -> AssistantPanel(cahangir, onDismiss = ::back, openApp = ::openAppByWords, asPage = true)
                    else -> CahangirPage(page, cahangir, nav)
                }
                when (panel) {
                    Assistant.TEXT -> AssistantPanel(cahangir, onDismiss = { assistant.value = Assistant.NONE }, openApp = ::openAppByWords)
                    Assistant.VOICE -> AssistantPanel(cahangir, onDismiss = { assistant.value = Assistant.NONE }, startWithVoice = true, openApp = ::openAppByWords)
                    Assistant.NONE -> Unit
                }
            }
        }
    }

    companion object {
        /** Until 2026-12-26 one window held every page, listed here; a card left from then still opens its last page. */
        private const val EXTRA_PAGES = "com.cahangir.launcher.extra.PAGES"
        private const val SCHEME = "cahangir-page"
        private const val REFRESH_AFTER_MS = 10 * 60_000L

        /** Opens [page] in its own window, or brings that window back. */
        fun open(context: Context, page: Hub) {
            if (page.opensAway) context.startActivity(intentFor(context, page))
        }

        internal fun intentFor(context: Context, page: Hub): Intent =
            Intent(context, CahangirPagesActivity::class.java)
                // The page's name is the document's identity: Android finds the page's own task by it.
                .setData(Uri.fromParts(SCHEME, page.name, null))
                // RETAIN: a window closed to save memory keeps its card in Recents.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_RETAIN_IN_RECENTS)

        internal fun pageOf(intent: Intent?): Hub? {
            val name = intent?.data?.takeIf { it.scheme == SCHEME }?.schemeSpecificPart ?: intent?.getStringArrayListExtra(EXTRA_PAGES)?.lastOrNull()
            return Hub.entries.firstOrNull { it.name == name }?.takeIf { it.opensAway }
        }

        private fun titleOf(page: Hub): Int = when (page) {
            Hub.Workspace -> R.string.cahangir_calendar
            Hub.Plan -> R.string.plan_title
            Hub.Timetable -> R.string.timetable_title
            Hub.Tasks -> R.string.cahangir_tasks
            Hub.Alarms -> R.string.alarm_settings_title
            Hub.Devices -> R.string.cahangir_devices
            Hub.Status -> R.string.cahangir_status
            Hub.Memory -> R.string.cahangir_memory
            Hub.WakeVoice -> R.string.wake_title
            Hub.Flight -> R.string.pages_flight
            Hub.Focus -> R.string.focus_title
            Hub.Chat -> R.string.command_title
            else -> R.string.app_name
        }
    }
}

/**
 * The page windows alive now, the one left longest ago first. Each holds a whole page in memory, so only the last
 * [KEEP] hidden ones stay alive; an older one is closed and opens fresh from its card.
 */
private object OpenWindows {
    private const val KEEP = 4
    private val hidden = ArrayList<CahangirPagesActivity>()

    fun opened(a: CahangirPagesActivity) { hidden.remove(a) }
    fun shown(a: CahangirPagesActivity) { hidden.remove(a) }
    fun gone(a: CahangirPagesActivity) { hidden.remove(a) }
    fun hidden(a: CahangirPagesActivity, canClose: Boolean) {
        hidden.remove(a)
        if (canClose) hidden.add(a)
        while (hidden.size > KEEP) hidden.removeAt(0).finish()
    }
}

/** The Focus page: the session, daily limits, the chats that may still notify, and the emergency exit. */
@Composable
private fun FocusPage(vm: LauncherViewModel, onBack: () -> Unit) {
    val focus by vm.focus.collectAsStateWithLifecycle()
    val apps by vm.apps.collectAsStateWithLifecycle()
    val now by rememberMinuteClock()
    val guardSettings by vm.guardSettings.collectAsStateWithLifecycle()
    val guardPass by vm.guardPass.collectAsStateWithLifecycle()
    val usageToday by vm.usageToday.collectAsStateWithLifecycle()
    val saved by vm.savedConfig.collectAsStateWithLifecycle()
    // The app icons as home draws them (shape, pack, colours).
    val colors = com.cahangir.launcher.core.icons.IconRenderer.Colors(accent = CahangirColors.Accent.toArgb(), plate = CahangirColors.SurfaceRaised.copy(alpha = 1f).toArgb())
    val icons = saved?.icons ?: com.cahangir.launcher.core.config.IconsConfig()
    val style = remember(icons, colors) { com.cahangir.launcher.data.apps.IconStyle(icons, colors) }
    CompositionLocalProvider(LocalIconStyle provides style) {
        FocusScreen(
            focus = focus,
            nowMillis = now,
            apps = apps,
            guard = com.cahangir.launcher.feature.focus.FocusGuardState(guardSettings, guardPass, usageToday, remember(guardPass) { vm.passesToday() }),
            actions = remember(vm) {
                com.cahangir.launcher.feature.focus.FocusActions(
                    onStart = { m, lock -> vm.startFocus(m, lock) },
                    onPause = vm::pauseFocus,
                    onResume = vm::resumeFocus,
                    onStop = vm::stopFocus,
                    onToggleDistracting = vm::toggleDistracting,
                    onEmergency = vm::emergencyExit,
                    onEndPass = vm::endEmergencyExit,
                    onSetLimit = vm::setAppLimit,
                    onAddChat = vm::addAllowedChat,
                    onRemoveChat = vm::removeAllowedChat,
                    onHoldNotifications = vm::setHoldNotifications,
                    onPassMinutes = vm::setPassMinutes,
                    onGuardEnabled = vm::setGuardEnabled,
                    loadChats = vm::chatCandidates,
                    onRefreshUsage = vm::refreshUsage,
                    onBack = onBack,
                )
            },
        )
    }
}

/** How a Cahangir page moves: back, to another page, or to the command panel. */
class PageNav(
    val back: () -> Unit,
    val open: (Hub) -> Unit,
    val command: () -> Unit,
    val voice: () -> Unit,
)

/** One Cahangir page, as the pages' task shows it. */
@Composable
internal fun CahangirPage(page: Hub, cahangir: CahangirViewModel, nav: PageNav) {
    when (page) {
        Hub.Workspace -> com.cahangir.launcher.feature.cahangir.WorkspacePage(
            cahangir,
            onBack = nav.back,
            links = com.cahangir.launcher.feature.cahangir.WorkspaceLinks(
                tasks = { nav.open(Hub.Tasks) },
                plan = { nav.open(Hub.Plan) },
                timetable = { nav.open(Hub.Timetable) },
                alarms = { nav.open(Hub.Alarms) },
                devices = { nav.open(Hub.Devices) },
                command = nav.command,
                voice = nav.voice,
            ),
        )
        Hub.Tasks -> com.cahangir.launcher.feature.cahangir.TasksPage(
            cahangir, onBack = nav.back,
            onOpenPlan = { nav.open(Hub.Plan) }, onOpenAlarms = { nav.open(Hub.Alarms) }, onOpenTimetable = { nav.open(Hub.Timetable) },
        )
        Hub.Plan -> com.cahangir.launcher.feature.cahangir.PlanPage(cahangir, onBack = nav.back, onOpenTimetable = { nav.open(Hub.Timetable) }, onAdd = nav.command)
        Hub.Timetable -> com.cahangir.launcher.feature.cahangir.TimetablePage(cahangir, onBack = nav.back)
        Hub.Alarms -> com.cahangir.launcher.feature.alarm.AlarmSettingsPage(cahangir, onBack = nav.back)
        Hub.Devices -> com.cahangir.launcher.feature.cahangir.DevicesPage(cahangir, onBack = nav.back)
        Hub.Status -> com.cahangir.launcher.feature.cahangir.StatusPage(cahangir, onBack = nav.back)
        Hub.Memory -> com.cahangir.launcher.feature.cahangir.MemoryPage(cahangir, onBack = nav.back)
        Hub.WakeVoice -> com.cahangir.launcher.feature.wake.WakeSetupPage(onBack = nav.back)
        Hub.Flight -> {
            val container = (LocalContext.current.applicationContext as CahangirApplication).container
            com.cahangir.launcher.feature.flight.FlightModeScreen(
                androidx.lifecycle.viewmodel.compose.viewModel(factory = com.cahangir.launcher.feature.flight.FlightViewModel.factory(container)),
                onClose = nav.back,
            )
        }
        else -> Unit
    }
}
