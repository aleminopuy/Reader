package app.olauncher.data

/** How long an app has been in front, and whether it still is. */
data class AppUse(val time: Long, val inFront: Boolean)

/** One go at using an app. Leaving it for less than [BREAK] doesn't end the visit, but the time away doesn't count. */
data class Visit(val start: Long, val time: Long)

const val BREAK = 5 * 60_000L

/**
 * Time by app, and in [total] with at least one app in front, so split screen counts once.
 * [visits] has the last one to each app, including any part before today.
 */
class DayUse(val apps: Map<String, AppUse>, val total: Long, val visits: Map<String, Visit>)

/** One of Android's usage events; [type] is a constant from UsageEvents.Event. */
class UseEvent(val type: Int, val time: Long, val packageName: String, val activity: String? = null)

private const val ACTIVITY_RESUMED = 1
private const val ACTIVITY_PAUSED = 2
private const val SCREEN_OFF = 16
private const val SHUTDOWN = 26
private const val STARTUP = 27

/**
 * Adds up the time each app was in front between [from] and [now]. [events] should start some hours
 * before [from], to catch apps that were already open then.
 */
fun appUse(events: Iterable<UseEvent>, from: Long, now: Long, home: String): DayUse {
    // By app: when it came to the front, and its activities that are still there
    val since = mutableMapOf<String, Long>()
    val open = mutableMapOf<String, MutableSet<String>>()
    val total = mutableMapOf<String, Long>()
    val visits = mutableMapOf<String, Visit>()
    val left = mutableMapOf<String, Long>()
    var anySince: Long? = null
    var anyTotal = 0L

    fun close(app: String, time: Long) {
        open.remove(app)
        val start = since.remove(app) ?: return
        visits[app] = visits.getValue(app).run { copy(time = this.time + time - start) }
        left[app] = time
        total[app] = (total[app] ?: 0) + (time - maxOf(start, from)).coerceAtLeast(0)
        if (since.isEmpty()) {
            anySince?.let { anyTotal += (time - maxOf(it, from)).coerceAtLeast(0) }
            anySince = null
        }
    }

    fun closeAll(time: Long) = since.keys.toList().forEach { close(it, time) }

    for (event in events) when (event.type) {
        ACTIVITY_RESUMED ->
            // An app that crashed never says it left. Seeing the home screen means that it did
            if (event.packageName == home) closeAll(event.time)
            else {
                if (event.packageName !in since) {
                    since[event.packageName] = event.time
                    val leftAt = left[event.packageName]
                    if (leftAt == null || event.time - leftAt >= BREAK) visits[event.packageName] = Visit(event.time, 0)
                }
                if (anySince == null) anySince = event.time
                open.getOrPut(event.packageName) { mutableSetOf() } += event.activity.orEmpty()
            }

        ACTIVITY_PAUSED -> open[event.packageName]?.let {
            it -= event.activity.orEmpty()
            if (it.isEmpty()) close(event.packageName, event.time)
        }

        SCREEN_OFF, SHUTDOWN -> closeAll(event.time)

        // Without a shutdown before it there's no telling when the apps closed
        STARTUP -> {
            since.clear()
            open.clear()
            anySince = null
            visits.clear()
            left.clear()
        }
    }
    val inFront = since.keys.toSet()
    closeAll(now)
    return DayUse(total.mapValues { (app, time) -> AppUse(time, app in inFront) }, anyTotal, visits)
}

/** Minutes for each app, by [appFolderKey]. */
fun encodeLimits(limits: Map<String, Int>): Set<String> = limits.map { (app, minutes) -> "$minutes $app" }.toSet()

fun decodeLimits(limits: Set<String>): Map<String, Int> = limits.mapNotNull {
    val minutes = it.substringBefore(' ').toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
    it.substringAfter(' ') to minutes
}.toMap()

/** "45m", "1h" or "1h 30m". */
fun limitLabel(minutes: Int): String =
    listOfNotNull("${minutes / 60}h".takeIf { minutes >= 60 }, "${minutes % 60}m".takeIf { minutes % 60 > 0 }).joinToString(" ")
