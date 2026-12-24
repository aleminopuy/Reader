package app.olauncher.helper

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Locks the screen on a double tap, and closes apps when their time for the day is up. */
class MyAccessibilityService : AccessibilityService() {
    private val prefs by lazy { Prefs(applicationContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val watches = mutableMapOf<String, Job>()

    /** Unlocking the phone can bring an app back without any other sign of it. */
    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = limitedPackages().forEach(::watch)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (prefs.lockWhenAllowed) {
            prefs.lockWhenAllowed = false
            prefs.lockModeOn = true
            if (prefs.noteGesture == Constants.NoteGesture.DOUBLE_TAP) prefs.noteGesture = Constants.NoteGesture.OFF
        }
        running = this
        registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))
        listenToLimitedApps()
    }

    private fun limitedPackages() = prefs.appLimits.keys.map { it.substringBefore('|') }.filter { myAppKey(it) in prefs.appLimits }

    /** Android sends nothing about any other app. */
    private fun listenToLimitedApps() {
        serviceInfo = (serviceInfo ?: return).apply { packageNames = (limitedPackages() + packageName).toTypedArray() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val app = event.packageName?.toString() ?: return
        if (app != packageName) return watch(app)
        try {
            if (event.eventType != AccessibilityEvent.TYPE_VIEW_CLICKED) return
            val source = event.source ?: return
            if (source.className != "android.widget.FrameLayout") return
            if (source.contentDescription == getString(R.string.lock_layout_description) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } catch (e: Exception) {
            return
        }
    }

    /** Waits for as long as the app has left, and closes it if it's still in front then. */
    private fun watch(app: String) {
        val key = myAppKey(app)
        if (key !in prefs.appLimits || watches[app]?.isActive == true) return
        watches[app] = scope.launch {
            // Android can take a moment to note down that an app was opened
            delay(500)
            var closed = false
            while (true) {
                val allowed = prefs.timeAllowed(key) ?: break
                val use = useToday()?.apps?.get(app) ?: break
                if (!use.inFront) break
                val left = allowed - use.time
                if (left > 0) {
                    closed = false
                    delay(left + 100)
                    continue
                }
                if (closed) performGlobalAction(GLOBAL_ACTION_HOME)
                else startActivity(
                    Intent(this@MyAccessibilityService, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra(Constants.Key.TIME_UP, key)
                )
                closed = true
                delay(2000)
            }
        }
    }

    override fun onInterrupt() {

    }

    override fun onDestroy() {
        if (running == this) {
            running = null
            unregisterReceiver(unlocked)
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private var running: MyAccessibilityService? = null

        fun limitsChanged() {
            running?.listenToLimitedApps()
        }
    }
}
