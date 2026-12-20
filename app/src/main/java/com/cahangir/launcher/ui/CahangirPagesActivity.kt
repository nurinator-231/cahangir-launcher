package com.cahangir.launcher.ui

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.cahangir.launcher.CahangirApplication
import com.cahangir.launcher.MainActivity
import com.cahangir.launcher.R
import com.cahangir.launcher.assistant.AssistantPanel
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.feature.cahangir.CahangirViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The Cahangir pages (Calendar, Plan, Timetable, Tasks, Alarms, devices, the wake word, Flight) in a task of their own.
 * Home is a HOME activity, which Android never lists in Recents; here the pages show there as "Cahangir" with the open
 * page's name, and a tap on that card (or on the page again from home) brings them back exactly where they were left.
 * Back on the first page sends the task behind (it stays in Recents, nothing is lost); Home goes home as usual.
 */
class CahangirPagesActivity : ComponentActivity() {
    private val container get() = (application as CahangirApplication).container
    private val cahangir: CahangirViewModel by viewModels { CahangirViewModel.factory(container) }

    /** The open pages, the visible one last. */
    private val stack = MutableStateFlow<List<Hub>>(emptyList())
    /** The command panel over the pages: none, typing, or voice. */
    private val assistant = MutableStateFlow(Assistant.NONE)

    private enum class Assistant { NONE, TEXT, VOICE }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val fromHistory = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        stack.value = decode(savedInstanceState?.getStringArrayList(KEY_PAGES))
            ?: (if (fromHistory) lastPages(this) else null)
            ?: pagesOf(intent)
            ?: lastPages(this)
            ?: listOf(Hub.Workspace)
        lifecycleScope.launch {
            stack.collect { pages ->
                if (pages.isEmpty()) return@collect
                saveLast(this@CahangirPagesActivity, pages)
                @Suppress("DEPRECATION")
                setTaskDescription(ActivityManager.TaskDescription(getString(R.string.pages_task_label, getString(titleOf(pages.last())))))
            }
        }
        setContent {
            CompositionLocalProvider(LocalIconCache provides container.iconCache) {
                PagesApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Opened again from home (or a command): that page, fresh. From Recents: as it was.
        pagesOf(intent)?.let { stack.value = it; assistant.value = Assistant.NONE }
    }

    override fun onResume() {
        super.onResume()
        container.cahangir.onForeground()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(KEY_PAGES, ArrayList(stack.value.map { it.name }))
    }

    private fun open(page: Hub) {
        if (stack.value.lastOrNull() != page) stack.value = stack.value + page
    }

    private fun back() {
        if (stack.value.size > 1) stack.value = stack.value.dropLast(1)
        else moveTaskToBack(true) // stays in Recents, as left
    }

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
    private fun PagesApp() {
        val config by container.configRepository.config.collectAsState(initial = null)
        val wallpaperPrimary by container.wallpaperPalette.primaryColor.collectAsStateWithLifecycle()
        val wallpaperDarkText by container.wallpaperPalette.supportsDarkText.collectAsStateWithLifecycle()
        val pages by stack.collectAsStateWithLifecycle()
        val panel by assistant.collectAsStateWithLifecycle()
        LiquidFrame(config?.theme ?: ThemeConfig(), wallpaperPrimary, wallpaperDarkText) {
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
            Box(Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = pages.lastOrNull() ?: Hub.Workspace,
                    transitionSpec = { enterPanel togetherWith exitPanel },
                    label = "page",
                ) { page -> CahangirPage(page, cahangir, nav) }
                when (panel) {
                    Assistant.TEXT -> AssistantPanel(cahangir, onDismiss = { assistant.value = Assistant.NONE }, openApp = ::openAppByWords)
                    Assistant.VOICE -> AssistantPanel(cahangir, onDismiss = { assistant.value = Assistant.NONE }, startWithVoice = true, openApp = ::openAppByWords)
                    Assistant.NONE -> Unit
                }
            }
        }
    }

    companion object {
        private const val EXTRA_PAGES = "com.cahangir.launcher.extra.PAGES"
        private const val KEY_PAGES = "pages"
        private const val PREFS = "cahangir_pages"

        /** Opens [pages] (the visible one last) in the pages' own task. */
        fun open(context: Context, pages: List<Hub>) {
            val list = pages.filter { it.opensAway }
            if (list.isEmpty()) return
            context.startActivity(
                Intent(context, CahangirPagesActivity::class.java)
                    .putStringArrayListExtra(EXTRA_PAGES, ArrayList(list.map { it.name }))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }

        private fun pagesOf(intent: Intent?): List<Hub>? = decode(intent?.getStringArrayListExtra(EXTRA_PAGES))

        private fun decode(names: List<String>?): List<Hub>? =
            names?.mapNotNull { n -> Hub.entries.firstOrNull { it.name == n }?.takeIf { it.opensAway } }?.takeIf { it.isNotEmpty() }

        /** The pages as last left, kept so a restart from Recents (after Android closed the app) opens them again. */
        private fun lastPages(context: Context): List<Hub>? =
            decode(context.getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_PAGES, null)?.split(',')?.filter { it.isNotBlank() })

        private fun saveLast(context: Context, pages: List<Hub>) {
            context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_PAGES, pages.joinToString(",") { it.name }).apply()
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
            else -> R.string.app_name
        }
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
