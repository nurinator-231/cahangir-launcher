package com.cahangir.launcher.feature.alarm

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cahangir.launcher.R
import com.cahangir.launcher.core.cahangir.AlarmPolicy
import com.cahangir.launcher.core.cahangir.Ringing
import com.cahangir.launcher.core.config.ThemeConfig
import com.cahangir.launcher.data.cahangir.AlarmPrefs
import com.cahangir.launcher.data.cahangir.AlarmService
import com.cahangir.launcher.designsystem.CahangirColors
import com.cahangir.launcher.designsystem.CahangirTheme
import com.cahangir.launcher.designsystem.CahangirType
import com.cahangir.launcher.designsystem.ChoiceChip
import com.cahangir.launcher.designsystem.OutlinePill
import com.cahangir.launcher.designsystem.OverlaySurface
import com.cahangir.launcher.designsystem.PillButton
import com.cahangir.launcher.designsystem.Spacing
import com.cahangir.launcher.designsystem.StatusChip
import com.cahangir.launcher.designsystem.ThemeResolver
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/**
 * The ringing alarm, full screen and over the lock screen (Part 16). The sound belongs to [AlarmService],
 * so leaving this screen (Home key, screen off) never stops it; only Stop, Snooze or Done do.
 * Back is ignored on purpose: an alarm must not be silenced by accident.
 */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        val snoozeDefault = AlarmPrefs.get(this).settings.value.snoozeMinutes
        setContent {
            CahangirTheme(ThemeResolver.resolve(ThemeConfig(), null)) {
                val ringing by AlarmService.ringing.collectAsStateWithLifecycle()
                // Leave once nothing rings any more (stopped here, from the notification or by another device).
                LaunchedEffect(ringing.isEmpty()) {
                    if (ringing.isEmpty()) { delay(1500); if (AlarmService.ringing.value.isEmpty()) finish() }
                }
                BackHandler { /* ignored: choose Stop, Snooze or Done */ }
                val current = ringing.firstOrNull() ?: AlarmPrefs.get(this).ringing().current
                if (current != null) {
                    AlarmScreen(
                        alarm = current,
                        more = (ringing.size - 1).coerceAtLeast(0),
                        snoozeDefault = snoozeDefault,
                        onStop = { AlarmService.command(this, AlarmService.ACTION_STOP, current.id) },
                        onSnooze = { m -> AlarmService.command(this, AlarmService.ACTION_SNOOZE, current.id, m) },
                        onDone = { AlarmService.command(this, AlarmService.ACTION_DONE, current.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AlarmScreen(alarm: Ringing, more: Int, snoozeDefault: Int, onStop: () -> Unit, onSnooze: (Int) -> Unit, onDone: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000L * (60 - (System.currentTimeMillis() / 1000) % 60)); now = System.currentTimeMillis() } }
    val time = remember(now) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(now)) }
    OverlaySurface {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = Spacing.xl, vertical = Spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.weight(0.6f))
            Text(stringResource(R.string.alarm_eyebrow), style = CahangirType.eyebrow, color = CahangirColors.Accent)
            Text(time, style = MaterialTheme.typography.displayLarge.copy(fontSize = 84.sp, fontWeight = FontWeight.Light), color = CahangirColors.TextPrimary)
            Spacer(Modifier.height(Spacing.l))
            Text(
                alarm.text.ifBlank { stringResource(R.string.alarm_title) },
                style = MaterialTheme.typography.headlineSmall, color = CahangirColors.TextPrimary, textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            if (more > 0) { Spacer(Modifier.height(Spacing.s)); StatusChip(stringResource(R.string.alarm_more, more)) }
            Spacer(Modifier.weight(1f))
            PillButton(stringResource(R.string.alarm_stop), onStop, Modifier.fillMaxWidth().height(64.dp))
            Spacer(Modifier.height(Spacing.l))
            Text(stringResource(R.string.alarm_snooze_label), style = CahangirType.eyebrow, color = CahangirColors.TextSecondary)
            Spacer(Modifier.height(Spacing.s))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                AlarmPolicy.SNOOZE_CHOICES.forEach { m -> ChoiceChip(stringResource(R.string.alarm_minutes, m), m == snoozeDefault, { onSnooze(m) }) }
            }
            Spacer(Modifier.height(Spacing.l))
            OutlinePill(stringResource(R.string.alarm_mark_done), onDone)
            Spacer(Modifier.height(Spacing.m))
        }
    }
}
