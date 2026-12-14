package com.cahangir.launcher.data.widgets

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager

/**
 * Native app widgets on home, through the platform [AppWidgetHost] (no extra dependency). Binding goes through
 * the system's own permission dialog (ACTION_APPWIDGET_BIND) unless the user already allowed this launcher;
 * configuration uses the provider's own configuration activity. Ids are released when a widget is removed or
 * an add is cancelled, so none leak.
 */
class WidgetHost(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    private val host = AppWidgetHost(context, HOST_ID)

    /** Widgets of every profile (personal and work), sorted by app and label. */
    fun providers(): List<AppWidgetProviderInfo> {
        val profiles = context.getSystemService(UserManager::class.java)?.userProfiles.orEmpty()
        val all = if (profiles.isEmpty()) manager.installedProviders else profiles.flatMap { manager.getInstalledProvidersForProfile(it) }
        val pm = context.packageManager
        return all.distinctBy { it.provider to it.profile }.sortedWith(compareBy({ appLabel(it) }, { it.loadLabel(pm) }))
    }

    fun appLabel(info: AppWidgetProviderInfo): String =
        runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(info.provider.packageName, 0)).toString() }
            .getOrDefault(info.provider.packageName)

    fun info(id: Int): AppWidgetProviderInfo? = runCatching { manager.getAppWidgetInfo(id) }.getOrNull()

    fun find(provider: String): AppWidgetProviderInfo? {
        val c = ComponentName.unflattenFromString(provider) ?: return null
        return providers().firstOrNull { it.provider == c }
    }

    /**
     * The sizes [info]'s app allows, in cells of a [columns]×[rows] home grid. Provider sizes are in px (the system
     * converts the app's dp); the cell size is this screen's width per column and the home grid's share of its height.
     */
    fun spans(info: AppWidgetProviderInfo, columns: Int, rows: Int): com.cahangir.launcher.core.config.SpanSpec {
        val dm = context.resources.displayMetrics
        fun dp(px: Int) = if (px <= 0) 0 else (px / dm.density).toInt()
        val cellW = dm.widthPixels / dm.density / columns
        val cellH = dm.heightPixels / dm.density * GRID_SHARE / rows
        val api31 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return com.cahangir.launcher.core.config.WidgetSpans.compute(
            minWidthDp = dp(info.minWidth), minHeightDp = dp(info.minHeight),
            minResizeWidthDp = dp(info.minResizeWidth), minResizeHeightDp = dp(info.minResizeHeight),
            maxResizeWidthDp = if (api31) dp(info.maxResizeWidth) else 0, maxResizeHeightDp = if (api31) dp(info.maxResizeHeight) else 0,
            targetCols = if (api31) info.targetCellWidth else 0, targetRows = if (api31) info.targetCellHeight else 0,
            resizeHorizontal = info.resizeMode and AppWidgetProviderInfo.RESIZE_HORIZONTAL != 0,
            resizeVertical = info.resizeMode and AppWidgetProviderInfo.RESIZE_VERTICAL != 0,
            cellWidthDp = cellW, cellHeightDp = cellH, columns = columns, rows = rows,
        )
    }

    fun allocate(): Int = host.allocateAppWidgetId()

    fun bindIfAllowed(id: Int, info: AppWidgetProviderInfo): Boolean =
        runCatching { manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)

    /** The system dialog that asks the user to allow this launcher to show [info]. */
    fun bindIntent(id: Int, info: AppWidgetProviderInfo): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)

    fun needsConfiguration(info: AppWidgetProviderInfo): Boolean {
        if (info.configure == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0 &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
        ) return false
        return true
    }

    /** Result arrives in the Activity's onActivityResult with [REQUEST_CONFIGURE]. */
    fun startConfiguration(activity: Activity, id: Int): Boolean =
        runCatching { host.startAppWidgetConfigureActivityForResult(activity, id, 0, REQUEST_CONFIGURE, null); true }.getOrDefault(false)

    fun delete(id: Int) { runCatching { host.deleteAppWidgetId(id) } }

    fun createView(context: Context, id: Int, info: AppWidgetProviderInfo): AppWidgetHostView = host.createView(context, id, info)

    fun startListening() { runCatching { host.startListening() } }
    fun stopListening() { runCatching { host.stopListening() } }

    companion object {
        const val HOST_ID = 0xCA11
        const val REQUEST_CONFIGURE = 0xCA12
        /** The home grid's share of the screen height (above it the top bar, below it the dock). */
        const val GRID_SHARE = 0.68f
    }
}
