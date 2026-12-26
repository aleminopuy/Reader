package app.olauncher.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String = "",
    /** The video call, or empty. */
    val link: String = "",
) {
    fun startDate(zone: ZoneId): LocalDate = dateOf(begin, zone)

    /** Exclusive: an event ending at midnight doesn't reach into the next day. */
    fun lastDate(zone: ZoneId): LocalDate = dateOf(maxOf(begin, end - 1), zone)

    /** Multi-day events with times (trips, on-call weeks) read as background, not as the next thing to do. */
    val spansDays: Boolean get() = allDay || end - begin >= Constants.ONE_DAY_IN_MILLIS

    /** The link is offered from ten minutes before the start until the end. */
    fun canJoin(now: Long): Boolean =
        link.isNotEmpty() && !spansDays && now >= begin - 10 * Constants.ONE_MINUTE_IN_MILLIS && now < end

    // Android stores all-day events as midnight to midnight UTC, whatever zone the phone is in
    private fun dateOf(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(if (allDay) ZoneOffset.UTC else zone).toLocalDate()
}

/**
 * Picks what to show on the home screen: what's on now or coming up today, then today's
 * all-day events, then the same for tomorrow, up to [max] in total.
 */
fun selectHomeEvents(events: List<CalendarEvent>, now: Long, zone: ZoneId, max: Int): List<CalendarEvent> {
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val order = compareBy<CalendarEvent>({ it.begin }, { it.end }, { it.title })

    val current = events
        // The same meeting is often on two synced calendars, and only one may have the link
        .sortedByDescending { it.link.isNotEmpty() }
        .distinctBy { listOf(it.title, it.begin, it.end) }
        .filter { if (it.allDay) !it.lastDate(zone).isBefore(today) else it.end > now }
    val (background, timed) = current.partition { it.spansDays }

    fun coversToday(event: CalendarEvent) = !event.startDate(zone).isAfter(today)
    fun startsTomorrow(event: CalendarEvent) = event.startDate(zone) == today.plusDays(1)

    return listOf(
        timed.filter(::coversToday),
        background.filter(::coversToday),
        timed.filter(::startsTomorrow),
        background.filter(::startsTomorrow),
    ).flatMap { it.sortedWith(order) }.take(max)
}

/** Shortens a calendar location to something that fits on one line; [onlineLabel] stands in for meeting links. */
fun shortLocation(location: String, onlineLabel: String): String {
    val firstLine = location.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return ""
    if (firstLine.startsWith("http://", true) || firstLine.startsWith("https://", true)) return onlineLabel
    return firstLine.substringBefore(",").trim()
}
