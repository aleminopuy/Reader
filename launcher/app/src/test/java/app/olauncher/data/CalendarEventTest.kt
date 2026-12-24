package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class CalendarEventTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val chicago = ZoneId.of("America/Chicago")
    private val tokyo = ZoneId.of("Asia/Tokyo")

    private fun at(hour: Int, minute: Int = 0, date: LocalDate = today, zone: ZoneId = chicago) =
        LocalDateTime.of(date, java.time.LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun timed(title: String, begin: Long, end: Long) = CalendarEvent(1, title, begin, end, false)

    private fun allDay(title: String, from: LocalDate, days: Long = 1) = CalendarEvent(
        1, title,
        from.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        from.plusDays(days).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        true
    )

    private fun titles(events: List<CalendarEvent>, now: Long, zone: ZoneId = chicago, max: Int = 9) =
        selectHomeEvents(events, now, zone, max).map { it.title }

    @Test
    fun `next up comes first, then all-day, then tomorrow`() {
        val tomorrow = today.plusDays(1)
        val events = listOf(
            allDay("Focused mode", today),
            allDay("Christmas Eve", tomorrow),
            timed("Tomorrow", at(9, date = tomorrow), at(10, date = tomorrow)),
            timed("Lunch", at(12), at(13)),
            timed("Standup", at(9), at(10)),
            timed("Next week", at(9, date = today.plusDays(7)), at(10, date = today.plusDays(7))),
        )
        assertEquals(
            listOf("Standup", "Lunch", "Focused mode", "Tomorrow", "Christmas Eve"),
            titles(events, at(8))
        )
        assertEquals(listOf("Standup", "Lunch"), titles(events, at(8), max = 2))
    }

    @Test
    fun `an event stays until it ends`() {
        val standup = listOf(timed("Standup", at(9), at(10)))
        assertEquals(listOf("Standup"), titles(standup, at(9, 59)))
        assertEquals(emptyList<String>(), titles(standup, at(10)))
    }

    @Test
    fun `all-day events follow the local date on both sides of UTC`() {
        val events = listOf(allDay("Yesterday", today.minusDays(1)), allDay("Today", today))
        // 23:30 in Chicago is already the next day in UTC; 00:30 in Tokyo is still the day before
        assertEquals(listOf("Today"), titles(events, at(23, 30)))
        assertEquals(listOf("Today"), titles(events, at(0, 30, zone = tokyo), zone = tokyo))
    }

    @Test
    fun `a trip that started days ago ranks below today's meeting`() {
        val events = listOf(
            timed("Trip", at(8, date = today.minusDays(2)), at(20, date = today.plusDays(2))),
            timed("Standup", at(9), at(10)),
        )
        assertEquals(listOf("Standup", "Trip"), titles(events, at(8)))
    }

    @Test
    fun `the same meeting on two calendars shows once`() {
        val meeting = timed("Standup", at(9), at(10))
        assertEquals(listOf("Standup"), titles(listOf(meeting, meeting.copy(id = 2)), at(8)))
    }

    @Test
    fun `locations are cut down to one short line`() {
        assertEquals("Online", shortLocation("https://meet.google.com/abc", "Online"))
        assertEquals("Cafe Luna", shortLocation("\nCafe Luna, 12 Main St, Austin\nTX", "Online"))
        assertEquals("", shortLocation("  ", "Online"))
    }
}
