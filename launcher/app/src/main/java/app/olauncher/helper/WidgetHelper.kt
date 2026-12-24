package app.olauncher.helper

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.UserManager
import app.olauncher.R
import app.olauncher.data.HomeWidget
import app.olauncher.data.Prefs
import kotlin.math.ceil

private const val WIDGET_HOST_ID = 1024

/** Everything about widgets that has to go through Android. The list itself is in [Prefs.widgets]. */
class WidgetHelper(context: Context) {
    // Not the activity: its layout inflater would swap in AppCompat views, which widgets can't use
    private val context = context.applicationContext
    private val prefs = Prefs(context)
    val manager: AppWidgetManager = AppWidgetManager.getInstance(this.context)
    val host = AppWidgetHost(this.context, WIDGET_HOST_ID)

    fun createView(widget: HomeWidget) = manager.getAppWidgetInfo(widget.id)?.let { host.createView(context, widget.id, it) }

    fun remove(widgetId: Int) {
        host.deleteAppWidgetId(widgetId)
        prefs.widgets = prefs.widgets.filter { it.id != widgetId }
    }

    /** Forgets widgets whose app is gone. */
    fun removeUninstalled() = prefs.widgets.filter { manager.getAppWidgetInfo(it.id) == null }.forEach { remove(it.id) }

    /** The widgets that can be added, by the name of their app. */
    fun available(): List<Pair<String, List<AppWidgetProviderInfo>>> {
        val profiles = context.getSystemService(UserManager::class.java).userProfiles
        return profiles
            .flatMap { runCatching { manager.getInstalledProvidersForProfile(it) }.getOrDefault(emptyList()) }
            .filter { it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 && !it.isHidden() }
            .groupBy { it.provider.packageName }
            .map { (packageName, widgets) -> appName(packageName) to widgets.sortedBy { nameOf(it).lowercase() } }
            .sortedBy { (app, _) -> app.lowercase() }
    }

    fun nameOf(info: AppWidgetProviderInfo): String = info.loadLabel(context.packageManager).orEmpty()

    /** In home screen cells, which is how Android describes widget sizes: "4 × 2". */
    fun sizeOf(info: AppWidgetProviderInfo): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0)
            return "${info.targetCellWidth} × ${info.targetCellHeight}"
        fun cells(px: Int) = ceil((px / context.resources.displayMetrics.density + 30) / 70).toInt().coerceAtLeast(1)
        return "${cells(info.minWidth)} × ${cells(info.minHeight)}"
    }

    private fun appName(packageName: String): String = with(context.packageManager) {
        runCatching { getApplicationLabel(getApplicationInfo(packageName, 0)).toString() }.getOrDefault(packageName)
    }

    /** Apps offer some widgets only through their own "Add to home screen" button. */
    private fun AppWidgetProviderInfo.isHidden() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER != 0

    /** The size the app asks for. */
    fun newWidget(id: Int): HomeWidget? {
        val info = manager.getAppWidgetInfo(id) ?: return null
        val density = context.resources.displayMetrics.density
        var height = (info.minHeight / density).toInt()
        // About two of the usual four columns
        var half = info.minWidth / density <= 150
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
            height = maxOf(height, info.targetCellHeight * 85)
            half = info.targetCellWidth <= 2
        }
        return HomeWidget(id, height.coerceIn(HomeWidget.MIN_HEIGHT, HomeWidget.MAX_HEIGHT), half)
    }
}

fun AppWidgetProviderInfo.canReconfigure() = configure != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0

private fun AppWidgetProviderInfo.needsSetup(): Boolean {
    if (configure == null) return false
    val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
    return !(optional && canReconfigure())
}

/**
 * Adds a widget: Android asks for permission the first time, then the widget may show its own setup screen.
 * Both are other apps' screens, so the activity passes their results back to [onActivityResult].
 */
class WidgetSetup(private val activity: Activity, private val onChanged: () -> Unit) {
    private val widgets = WidgetHelper(activity)
    private val prefs = Prefs(activity)

    /** One of those screens is open, so leaving the launcher shouldn't close the widgets page. */
    var isWaiting = false
        private set

    fun add(info: AppWidgetProviderInfo) {
        discardPending()
        val id = widgets.host.allocateAppWidgetId()
        // Saved, as Android may close the launcher while the other screen is open
        prefs.pendingWidgetId = id
        if (widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) return configure(id)
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        open { activity.startActivityForResult(intent, REQUEST_BIND) }
    }

    fun reconfigure(widgetId: Int) = open { openSetupScreen(widgetId, REQUEST_RECONFIGURE) }

    fun onActivityResult(requestCode: Int, resultCode: Int) {
        if (requestCode !in REQUEST_BIND..REQUEST_RECONFIGURE) return
        isWaiting = false
        val id = prefs.pendingWidgetId
        when {
            requestCode == REQUEST_RECONFIGURE || id == 0 -> {}
            resultCode != Activity.RESULT_OK -> discardPending()
            requestCode == REQUEST_BIND -> configure(id)
            else -> finish(id)
        }
    }

    private fun configure(id: Int) {
        if (widgets.manager.getAppWidgetInfo(id)?.needsSetup() == true) open { openSetupScreen(id, REQUEST_CONFIGURE) }
        else finish(id)
    }

    private fun finish(id: Int) {
        val widget = widgets.newWidget(id) ?: return failed()
        prefs.widgets += widget
        prefs.pendingWidgetId = 0
        onChanged()
    }

    private fun open(start: () -> Unit) {
        isWaiting = true
        try {
            start()
        } catch (_: Exception) {
            // The screen is missing, or its app doesn't let others open it
            isWaiting = false
            failed()
        }
    }

    private fun failed() {
        discardPending()
        activity.showToast(R.string.widget_failed)
    }

    private fun discardPending() {
        prefs.pendingWidgetId.takeIf { it != 0 }?.let(widgets.host::deleteAppWidgetId)
        prefs.pendingWidgetId = 0
    }

    private fun openSetupScreen(id: Int, requestCode: Int) =
        widgets.host.startAppWidgetConfigureActivityForResult(activity, id, 0, requestCode, setupOptions())

    // Android 14+ blocks screens opened on another app's behalf unless the visible app agrees
    private fun setupOptions(): Bundle? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) null
        else ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            .toBundle()

    private companion object {
        const val REQUEST_BIND = 701
        const val REQUEST_CONFIGURE = 702
        const val REQUEST_RECONFIGURE = 703
    }
}
