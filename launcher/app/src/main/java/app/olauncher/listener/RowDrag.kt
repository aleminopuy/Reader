package app.olauncher.listener

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Moves one of [rows], stacked from top to bottom, to another place among them.
 * The others make room on the way. [onMoved] gets the old and new index, and gives back the row now at the new one.
 */
internal class RowDrag(private val rows: List<View>, private val row: View, private val onMoved: (Int, Int) -> View?) {
    private val from = rows.indexOf(row)
    private var to = from

    fun pickUp() {
        row.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        others { it.animate().alpha(DIMMED).setDuration(DURATION_MS) }
    }

    fun moveBy(distance: Float) {
        // No further than the first and last place
        val moved = distance.coerceIn((rows.first().top - row.top).toFloat(), (rows.last().bottom - row.bottom).toFloat())
        row.translationY = moved
        val goal = rows.indices.count { i ->
            val middle = (rows[i].top + rows[i].bottom) / 2f
            if (i < from) row.top + moved >= middle else i > from && row.bottom + moved > middle
        }
        if (goal == to) return
        to = goal
        row.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        rows.forEachIndexed { i, other ->
            val shift = if (i in (from + 1)..to) -row.height else if (i in to until from) row.height else 0
            if (i != from) other.animate().translationY(shift.toFloat()).setDuration(DURATION_MS)
        }
    }

    fun drop() {
        val droppedAt = row.top + row.translationY
        val place = rows[to]
        val top = if (to > from) place.bottom - row.height else place.top
        putBack()
        val landed = (if (to == from) row else onMoved(from, to)) ?: return
        landed.translationY = droppedAt - top
        landed.animate().translationY(0f).setDuration(DURATION_MS)
    }

    /** Leaves everything as it was. */
    fun putBack() = rows.forEach {
        it.animate().cancel()
        it.translationY = 0f
        it.alpha = 1f
    }

    private fun others(action: (View) -> Unit) = rows.filter { it !== row }.forEach(action)

    private companion object {
        const val DIMMED = 0.5f
        const val DURATION_MS = 150L
    }
}
