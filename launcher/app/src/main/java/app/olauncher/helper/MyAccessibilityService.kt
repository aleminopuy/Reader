package app.olauncher.helper

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import app.olauncher.MainActivity
import app.olauncher.R
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.Visit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Locks the screen on a double tap, and steps in when an app has been used for long enough. */
class MyAccessibilityService : AccessibilityService() {
    private val prefs by lazy { Prefs(applicationContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val watches = mutableMapOf<String, Job>()

    /** Time allowed by the user past a limit at a time, for the visit that started at [visit]. Null when there's no end to it. */
    private class MoreTime(val visit: Long, val allowed: Long?)

    private val moreTime = mutableMapOf<String, MoreTime>()
    private var onLeft: (() -> Unit)? = null

    /** The message over an app that has been used for long enough. */
    internal var message: View? = null
        private set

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

    private fun limitedPackages() = prefs.limitedApps.map { it.substringBefore('|') }.filter { myAppKey(it) in prefs.limitedApps }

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
        if (key !in prefs.limitedApps || watches[app]?.isActive == true) return
        watches[app] = scope.launch {
            // Android can take a moment to note down that an app was opened
            delay(500)
            var closed = false
            while (true) {
                val use = useToday() ?: break
                if (use.apps[app]?.inFront != true) break
                val left = prefs.timeAllowed(key)?.let { it - use.apps.getValue(app).time }
                if (left == null || left > 0) {
                    closed = false
                    val visit = use.visits.getValue(app)
                    val visitLeft = visitAllowed(key, visit)?.let { it - visit.time }
                    if (visitLeft != null && visitLeft <= 0)
                        // The day's limit can run out while the message is showing
                        withTimeoutOrNull(left ?: Long.MAX_VALUE) { askToStop(app, visit) }
                    else delay((listOfNotNull(left, visitLeft).minOrNull() ?: break) + 100)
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

    /** Null when nothing needs to be said during this visit. */
    private fun visitAllowed(key: String, visit: Visit): Long? {
        val limit = prefs.visitLimits[key] ?: return null
        val more = moreTime[key]?.takeIf { it.visit == visit.start } ?: return limit * 60_000L
        return more.allowed?.let { maxOf(it, limit * 60_000L) }
    }

    /** Shows a message over the app until something is picked or the app is left. */
    private suspend fun askToStop(app: String, visit: Visit) {
        val shownAt = clock()
        val answer = CompletableDeferred<VisitAnswer?>()
        val name = runCatching { packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault(app)
        val view = createVisitMessage(prefs, name, (visit.time / 60_000).toInt().coerceAtLeast(1)) { answer.complete(it) }
        val windows = getSystemService(WindowManager::class.java)
        try {
            windows.addView(view, visitMessageWindow())
        } catch (_: WindowManager.BadTokenException) {
            delay(2000)
            return
        }
        message = view
        onLeft = { answer.complete(null) }
        val timers = scope.launch {
            launch { view.countDownToIgnore() }
            while (true) {
                delay(1000)
                if (hasLeft(app, shownAt)) answer.complete(null)
            }
        }
        try {
            when (answer.await()) {
                VisitAnswer.CLOSE -> performGlobalAction(GLOBAL_ACTION_HOME)
                VisitAnswer.MORE ->
                    moreTime[myAppKey(app)] = MoreTime(visit.start, visit.time + clock() - shownAt + 60_000)
                VisitAnswer.IGNORE -> moreTime[myAppKey(app)] = MoreTime(visit.start, null)
                null -> {}
            }
        } finally {
            timers.cancel()
            onLeft = null
            message = null
            runCatching { windows.removeViewImmediate(view) }
        }
        // Time for Android to note down that the app was left
        delay(1000)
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

        /** The home screen is showing, so no other app is. */
        fun onHome() {
            running?.onLeft?.invoke()
        }

        fun limitsChanged() {
            running?.listenToLimitedApps()
        }
    }
}
