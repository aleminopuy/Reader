package app.olauncher.data

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class HomeWidgetTest {
    private fun full(id: Int) = HomeWidget(id, 100)
    private fun half(id: Int) = HomeWidget(id, 100, halfWidth = true)

    @Test
    fun `only neighbouring half widgets share a line`() {
        assertEquals(
            listOf(listOf(1, 2), listOf(3), listOf(4), listOf(5)),
            listOf(half(1), half(2), half(3), full(4), half(5)).toRows().map { row -> row.map { it.id } }
        )
    }

    @Test
    fun `moving stops at the ends`() {
        val list = listOf(full(1), full(2), full(3))
        assertEquals(listOf(2, 1, 3), list.moved(2, -1).map { it.id })
        assertEquals(list, list.moved(1, -1))
        assertEquals(list, list.moved(3, 1))
        assertEquals(list, list.moved(9, 1))
    }

    @Test
    fun `saved widgets read back`() {
        val list = listOf(half(1), HomeWidget(2, 340))
        assertEquals(list, decodeWidgets(encodeWidgets(list)))
        assertEquals(emptyList<HomeWidget>(), decodeWidgets("broken"))
    }
}
