package com.cahangir.launcher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cahangir.launcher.R
import com.cahangir.launcher.core.system.CrashGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class SafeApp(val label: String, val open: Intent)

/** The home screen after repeated crashes: every app can be opened, and nothing here uses the user's setup. */
@Composable
internal fun SafeHome(onRetry: () -> Unit, onClassic: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState(emptyList<SafeApp>()) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != context.packageName }
                .map {
                    SafeApp(it.loadLabel(pm).toString(), Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClassName(it.activityInfo.packageName, it.activityInfo.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.sortedBy { it.label.lowercase() }
        }
    }
    val ink = Color(0xFFF1F2F5)
    val quiet = Color(0xFFA3A8B4)
    LazyColumn(
        Modifier.fillMaxSize().background(Color(0xFF0E1014)).systemBarsPadding(),
        contentPadding = PaddingValues(horizontal = 26.dp, vertical = 28.dp),
    ) {
        item {
            Column(Modifier.padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.safe_title), style = TextStyle(ink, 30.sp, FontWeight.Medium))
                Text(stringResource(R.string.safe_body), style = TextStyle(quiet, 16.sp))
            }
        }
        val act = @Composable { text: Int, run: () -> Unit ->
            Text(
                stringResource(text), style = TextStyle(Color(0xFFFFB454), 18.sp, FontWeight.Medium),
                modifier = Modifier.fillMaxWidth().clickable(onClick = run).heightIn(min = 52.dp).padding(vertical = 14.dp),
            )
        }
        item { act(R.string.safe_retry, onRetry) }
        item { act(R.string.safe_classic, onClassic) }
        item {
            act(R.string.safe_copy) {
                CrashGuard.lastError(context)?.let { context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Cahangir", it)) }
            }
        }
        items(apps) { a ->
            Text(
                a.label, style = TextStyle(ink, 19.sp),
                modifier = Modifier.fillMaxWidth().clickable { runCatching { context.startActivity(a.open) } }.heightIn(min = 52.dp).padding(vertical = 14.dp),
            )
        }
    }
}
