package app.olauncher.helper

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import app.olauncher.R
import app.olauncher.data.DayUse
import app.olauncher.data.Prefs
import app.olauncher.data.UseEvent
import app.olauncher.data.appFolderKey
import app.olauncher.data.appUse
import app.olauncher.data.limitLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

const val EXTRA_MINUTES = 5
private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE

/** Tests can move this along. */
internal var clock: () -> Long = System::currentTimeMillis

/** An app whose time for today is used up. [open] opens it anyway. */
class TimeUp(val appName: String, val app: String, val limit: Int, val used: Long, val open: () -> Unit)

fun Context.canSeeAppUse() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && appUsagePermissionGranted()

/** Android only tells about apps of the user's own profile, so not about work apps. */
fun myAppKey(packageName: String) = appFolderKey(packageName, Process.myUserHandle().toString())

/** Today's use or null without access to it. */
suspend fun Context.useToday(): DayUse? = withContext(Dispatchers.IO) {
    if (!canSeeAppUse()) return@withContext null
    val now = clock()
    val from = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).run { toLocalDate().atStartOfDay(zone) }.toInstant().toEpochMilli()
    runCatching {
        val log = getSystemService(UsageStatsManager::class.java).queryEvents(from - 6 * HOUR, now)
        val event = UsageEvents.Event()
        val events = buildList {
            while (log.hasNextEvent()) {
                log.getNextEvent(event)
                add(UseEvent(event.eventType, event.timeStamp, event.packageName.orEmpty(), event.className))
            }
        }
        appUse(events, from, now, home = packageName)
    }.getOrNull()
}

/** Whether another app came to the front, or the screen went off, after [time]. */
suspend fun Context.hasLeft(app: String, time: Long): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val log = getSystemService(UsageStatsManager::class.java).queryEvents(time, clock())
        val event = UsageEvents.Event()
        var left = false
        while (log.hasNextEvent()) {
            log.getNextEvent(event)
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> left = event.packageName != app
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> left = true
            }
        }
        left
    }.getOrDefault(true)
}

/** How long [app] may be used today, in milliseconds. Null when it has no limit. */
fun Prefs.timeAllowed(app: String): Long? {
    val limit = appLimits[app] ?: return null
    return maxOf(limit * MINUTE, extraTime[app] ?: 0)
}

/** Lets the app be used for a little longer, once a day. */
fun Prefs.allowExtraTime(timeUp: TimeUp) {
    extraTime = extraTime + (timeUp.app to timeUp.used + EXTRA_MINUTES * MINUTE)
}

fun Context.showTimeUpDialog(prefs: Prefs, timeUp: TimeUp): OlDialog {
    val dialog = createDialog(
        title = 0,
        titleText = timeUp.appName,
        messageText = getString(R.string.time_is_up, limitLabel(timeUp.limit)),
        action = R.string.okay,
        neutral = if (timeUp.app in prefs.extraTime) 0 else R.string.extra_time,
        neutralText = getString(R.string.extra_time, EXTRA_MINUTES),
        onNeutral = {
            prefs.allowExtraTime(timeUp)
            timeUp.open()
        },
    )
    dialog.showRespectingStatusBar()
    return dialog
}
