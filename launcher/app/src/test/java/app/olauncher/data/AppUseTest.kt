package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUseTest {
    private fun open(time: Long, app: String, activity: String = "Main") = UseEvent(1, time, app, activity)
    private fun leave(time: Long, app: String, activity: String = "Main") = UseEvent(2, time, app, activity)
    private fun use(vararg events: UseEvent) = appUse(events.toList(), from = 1000, now = 2000, home = "home")

    @Test
    fun `adds up visits and counts the one that's still going`() {
        val use = use(open(1100, "a"), leave(1200, "a"), open(1200, "b"), leave(1300, "b"), open(1900, "a"))
        assertEquals(mapOf("a" to AppUse(200, true), "b" to AppUse(100, false)), use.apps)
        assertEquals(300, use.total)
    }

    @Test
    fun `only today's part of a visit over midnight counts`() {
        val use = use(open(100, "b"), leave(200, "b"), open(900, "a"), leave(1100, "a"))
        assertEquals(100, use.apps["a"]!!.time)
        assertEquals(0, use.apps["b"]!!.time)
        assertEquals(100, use.total)
    }

    @Test
    fun `moving between an app's own screens doesn't end the visit`() {
        val use = use(open(1100, "a"), leave(1200, "a"), open(1200, "a", "Post"), UseEvent(23, 1250, "a", "Main"), leave(1400, "a", "Post"))
        assertEquals(AppUse(300, false), use.apps["a"])
    }

    @Test
    fun `split screen counts once in the total`() {
        val use = use(open(1100, "a"), open(1150, "b"), leave(1200, "a"), leave(1300, "b"))
        assertEquals(100, use.apps["a"]!!.time)
        assertEquals(150, use.apps["b"]!!.time)
        assertEquals(200, use.total)
    }

    @Test
    fun `apps that never say they closed stop at home, screen off or a restart`() {
        assertEquals(AppUse(100, false), use(open(1100, "a"), open(1200, "home")).apps["a"])
        assertEquals(AppUse(100, false), use(open(1100, "a"), UseEvent(16, 1200, "android")).apps["a"])
        assertNull(use(open(1100, "a"), UseEvent(27, 1200, "android")).apps["a"])
    }

    @Test
    fun `a short break doesn't start a new visit, and a longer one does`() {
        val minute = 60_000L
        fun visit(away: Long, vararg more: UseEvent) = appUse(
            listOf(open(minute, "a"), leave(4 * minute, "a"), open((4 + away) * minute, "a")) + more, from = 3 * minute, now = (6 + away) * minute, home = "home"
        ).visits["a"]
        assertEquals("the time away isn't counted, the time before midnight is", Visit(minute, 5 * minute), visit(4))
        assertEquals(Visit(9 * minute, 2 * minute), visit(5))
        assertEquals("over once it's left", Visit(minute, 4 * minute), visit(4, leave(9 * minute, "a")))
    }

    @Test
    fun `limits survive saving`() {
        val limits = mapOf("a.b|UserHandle{0}" to 30, "c|x y" to 90)
        assertEquals(limits, decodeLimits(encodeLimits(limits)))
        assertEquals(emptyMap<String, Int>(), decodeLimits(setOf("", "x", "0 a", "-5 a", "abc a")))
        assertEquals(listOf("5m", "1h", "1h 30m"), listOf(5, 60, 90).map(::limitLabel))
    }
}
