package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeetingLinkTest {
    @Test
    fun `finds the link in the texts calendars use`() {
        mapOf(
            "Join with Google Meet: https://meet.google.com/abc-defg-hij\nOr dial" to "https://meet.google.com/abc-defg-hij",
            "<a href=\"https://us02web.zoom.us/j/123?pwd=a.b&amp;x=1\">Zoom</a>" to "https://us02web.zoom.us/j/123?pwd=a.b&x=1",
            "Teams (https://teams.microsoft.com/l/meetup-join/19%3a/0?context=%7b%7d)." to
                    "https://teams.microsoft.com/l/meetup-join/19%3a/0?context=%7b%7d",
            "<https://teams.microsoft.com/meet/123?p=x>" to "https://teams.microsoft.com/meet/123?p=x",
            "{\"uri\":\"https://meet.google.com/abc-defg-hij\"}" to "https://meet.google.com/abc-defg-hij",
        ).forEach { (text, link) -> assertEquals(link, meetingLinkIn(null, "Room 4", text)) }
    }

    @Test
    fun `other links aren't calls`() {
        listOf(null, "", "https://docs.google.com/x", "https://zoom.us/pricing", "https://evilzoom.us/j/1", "http://meet.google.com/abc")
            .forEach { assertEquals("$it", "", meetingLinkIn(it)) }
    }

    @Test
    fun `joining is offered from ten minutes before until the end`() {
        val minute = 60_000L
        val call = CalendarEvent(1, "Call", 100 * minute, 130 * minute, false, link = "https://meet.google.com/abc")
        assertFalse(call.canJoin(89 * minute))
        assertTrue(call.canJoin(90 * minute))
        assertTrue(call.canJoin(129 * minute))
        assertFalse(call.canJoin(130 * minute))
        assertFalse(call.copy(link = "").canJoin(100 * minute))
    }

    @Test
    fun `of two copies of a meeting the one with a link is shown`() {
        val plain = CalendarEvent(1, "Call", 1000, 2000, false)
        val events = selectHomeEvents(listOf(plain, plain.copy(id = 2, link = "https://x")), 0, java.time.ZoneOffset.UTC, 3)
        assertEquals(listOf(2L), events.map { it.id })
    }
}
