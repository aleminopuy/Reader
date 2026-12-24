package app.olauncher.helper

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.text.format.DateFormat
import app.olauncher.R
import app.olauncher.data.CalendarEvent
import app.olauncher.data.Constants
import app.olauncher.data.Prefs
import app.olauncher.data.meetingLinkIn
import app.olauncher.data.selectHomeEvents
import app.olauncher.data.shortLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

data class CalendarInfo(val id: Long, val name: String, val account: String)

fun Context.hasCalendarPermission(): Boolean =
    checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

suspend fun getHomeEvents(context: Context, prefs: Prefs): List<CalendarEvent> = withContext(Dispatchers.IO) {
    if (prefs.calendarEventsNum == 0 || !context.hasCalendarPermission()) return@withContext emptyList()
    val now = System.currentTimeMillis()
    // Reach a day further each way than needed, since all-day events are stored in UTC
    val events = queryEvents(
        context,
        from = now - Constants.ONE_DAY_IN_MILLIS,
        to = now + 3 * Constants.ONE_DAY_IN_MILLIS,
        hiddenCalendars = prefs.hiddenCalendars,
    )
    withStoredLinks(context, selectHomeEvents(events, now, ZoneId.systemDefault(), prefs.calendarEventsNum))
}

private fun queryEvents(context: Context, from: Long, to: Long, hiddenCalendars: Set<String>): List<CalendarEvent> {
    val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().let {
        ContentUris.appendId(it, from)
        ContentUris.appendId(it, to)
        it.build()
    }
    val projection = arrayOf(
        CalendarContract.Instances.EVENT_ID,
        CalendarContract.Instances.TITLE,
        CalendarContract.Instances.BEGIN,
        CalendarContract.Instances.END,
        CalendarContract.Instances.ALL_DAY,
        CalendarContract.Instances.EVENT_LOCATION,
        CalendarContract.Instances.CALENDAR_ID,
        CalendarContract.Instances.STATUS,
        CalendarContract.Instances.SELF_ATTENDEE_STATUS,
        CalendarContract.Instances.DESCRIPTION,
        CalendarContract.Instances.CUSTOM_APP_URI,
    )
    val events = mutableListOf<CalendarEvent>()
    try {
        context.contentResolver.query(
            uri, projection, "${CalendarContract.Instances.VISIBLE} = 1", null, "${CalendarContract.Instances.BEGIN} ASC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                if (cursor.getString(6) in hiddenCalendars) continue
                // Status is null for plenty of events, which getInt would read as 0 (tentative)
                if (!cursor.isNull(7) && cursor.getInt(7) == CalendarContract.Events.STATUS_CANCELED) continue
                if (cursor.getInt(8) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                events += CalendarEvent(
                    id = cursor.getLong(0),
                    title = cursor.getString(1)?.trim().orEmpty().ifEmpty { context.getString(R.string.untitled_event) },
                    begin = cursor.getLong(2),
                    end = cursor.getLong(3),
                    allDay = cursor.getInt(4) == 1,
                    location = cursor.getString(5).orEmpty(),
                    link = meetingLinkIn(cursor.getString(5), cursor.getString(10), cursor.getString(9)),
                )
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return events
}

/** Calendar apps can keep the call's link out of the event's text, in extra properties of their own. */
private fun withStoredLinks(context: Context, events: List<CalendarEvent>): List<CalendarEvent> {
    val missing = events.filter { it.link.isEmpty() && !it.spansDays }.map { it.id }.distinct()
    if (missing.isEmpty()) return events
    val links = mutableMapOf<Long, String>()
    try {
        context.contentResolver.query(
            CalendarContract.ExtendedProperties.CONTENT_URI,
            arrayOf(CalendarContract.ExtendedProperties.EVENT_ID, CalendarContract.ExtendedProperties.VALUE),
            "${CalendarContract.ExtendedProperties.EVENT_ID} IN (${missing.joinToString()})", null, null
        )?.use { cursor ->
            while (cursor.moveToNext())
                meetingLinkIn(cursor.getString(1)).takeIf { it.isNotEmpty() }?.let { links.putIfAbsent(cursor.getLong(0), it) }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return events.map { event -> links[event.id]?.let { event.copy(link = it) } ?: event }
}

/** The calendars that are switched on in the user's calendar app. */
suspend fun getCalendars(context: Context): List<CalendarInfo> = withContext(Dispatchers.IO) {
    val calendars = mutableListOf<CalendarInfo>()
    try {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
            ),
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            "${CalendarContract.Calendars.ACCOUNT_NAME}, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME}"
        )?.use { cursor ->
            while (cursor.moveToNext())
                calendars += CalendarInfo(cursor.getLong(0), cursor.getString(1).orEmpty(), cursor.getString(2).orEmpty())
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    calendars
}

/** "9:30 Standup" today, "Thu 9:30 Standup" tomorrow, "Wed. Focused mode" for all-day events. */
fun Context.eventTitle(event: CalendarEvent, now: Long): String {
    val zone = ZoneId.systemDefault()
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val start = event.startDate(zone)
    val day = (if (start.isAfter(today)) start else today)
        .format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())).removeSuffix(".")
    return when {
        event.spansDays -> "$day. ${event.title}"
        event.begin <= now -> getString(R.string.event_now, event.title)
        start == today -> "${shortTime(event.begin)} ${event.title}"
        else -> "$day ${shortTime(event.begin)} ${event.title}"
    }
}

/** "in 25 min, until 10:00 · Room 4". Empty when there's nothing worth a second line. */
fun Context.eventDetails(event: CalendarEvent, now: Long): String {
    val location = shortLocation(event.location, getString(R.string.online))
    if (event.spansDays) return location

    val minutesAway = (event.begin - now + Constants.ONE_MINUTE_IN_MILLIS - 1) / Constants.ONE_MINUTE_IN_MILLIS
    val until = getString(R.string.event_until, shortTime(event.end))
    val timing = when {
        event.begin > now && minutesAway <= 60 -> getString(R.string.event_in_minutes, minutesAway.toInt()) + ", " + until
        else -> until
    }
    return listOf(timing, location).filter { it.isNotEmpty() }.joinToString(" · ")
}

private fun Context.shortTime(millis: Long): String =
    // Leaves out AM/PM, like the clock above it
    if (DateFormat.is24HourFormat(this)) DateFormat.format("HH:mm", Date(millis)).toString()
    else DateFormat.format("h:mm", Date(millis)).toString()

fun Context.openCalendarEvent(event: CalendarEvent) {
    try {
        startActivity(
            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end)
        )
    } catch (_: Exception) {
        openCalendar(this)
    }
}
