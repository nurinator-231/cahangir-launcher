package com.cahangir.launcher.feature.editor

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.cahangir.launcher.R
import com.cahangir.launcher.core.config.SearchConfig
import com.cahangir.launcher.core.config.WebEngine
import com.cahangir.launcher.data.search.ContactsSearch
import com.cahangir.launcher.feature.apps.engineLabel

/** Settings → Applications → Search: what the All apps search finds besides apps. */
fun LazyListScope.searchSection(s: SearchConfig, edit: ConfigEdit) {
    val e: ((SearchConfig) -> SearchConfig) -> Unit = { f -> edit(null) { it.copy(search = f(it.search)) } }
    item {
        val context = LocalContext.current
        var denied by remember { mutableStateOf(false) }
        // Contacts go on only once the user allows access (the system asks).
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            denied = !granted
            if (granted) e { it.copy(contacts = true) }
        }
        EditorGroup(stringResource(R.string.search_settings_title)) {
            SwitchRow(stringResource(R.string.search_opt_calculator), s.calculator, { v -> e { it.copy(calculator = v) } }, stringResource(R.string.search_opt_calculator_hint))
            SwitchRow(stringResource(R.string.search_opt_settings), s.settings, { v -> e { it.copy(settings = v) } }, stringResource(R.string.search_opt_settings_hint))
            SwitchRow(stringResource(R.string.search_opt_plan), s.plan, { v -> e { it.copy(plan = v) } }, stringResource(R.string.search_opt_plan_hint))
            SwitchRow(
                stringResource(R.string.search_opt_contacts),
                s.contacts && ContactsSearch.allowed(context),
                { v ->
                    when {
                        !v -> e { it.copy(contacts = false) }
                        ContactsSearch.allowed(context) -> e { it.copy(contacts = true) }
                        else -> ask.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
                stringResource(R.string.search_opt_contacts_hint),
            )
            if (denied) HintText(stringResource(R.string.search_opt_contacts_denied))
            SwitchRow(stringResource(R.string.search_opt_web), s.web, { v -> e { it.copy(web = v) } })
            if (s.web) {
                ChoiceRow(stringResource(R.string.search_opt_engine), WebEngine.entries, s.engine, { stringResource(engineLabel(it)) }) { v -> e { it.copy(engine = v) } }
                SwitchRow(stringResource(R.string.search_opt_enter_web), s.enterSearchesWeb, { v -> e { it.copy(enterSearchesWeb = v) } })
            }
        }
    }
}
