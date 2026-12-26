package app.olauncher.listener

import android.content.Context
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Notices swipes to the left and long presses anywhere on the page, even on widgets, which keep touches to
 * themselves. Once it has noticed one, the widget under the finger no longer gets that touch.
 */
class PageGestureLayout(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {
    var onSwipeLeft: () -> Unit = {}

    /** Gets the position on screen, and returns whether there was something there to press. */
    var onLongPress: (x: Int, y: Int) -> Boolean = { _, _ -> false }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minSwipe = 48 * resources.displayMetrics.density
    private var taken = false

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onLongPress(e: MotionEvent) {
            if (taken || !onLongPress(e.rawX.toInt(), e.rawY.toInt())) return
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            takeOver(e)
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            val x = e2.x - (e1 ?: return false).x
            if (!taken && abs(x) > touchSlop * 2 && abs(x) > 2 * abs(e2.y - e1.y)) takeOver(e2)
            return false
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val x = e2.x - (e1 ?: return false).x
            if (x < -minSwipe && velocityX < 0 && abs(x) > abs(e2.y - e1.y)) onSwipeLeft()
            return false
        }
    })

    private fun takeOver(event: MotionEvent) {
        taken = true
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) taken = false
        detector.onTouchEvent(event)
        if (!taken) super.dispatchTouchEvent(event)
        return true
    }
}
