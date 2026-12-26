package app.olauncher.listener

import android.content.Context
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.MotionEvent
import android.view.View
import android.view.View.OnTouchListener
import android.view.ViewConfiguration
import app.olauncher.data.Constants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal open class ViewSwipeTouchListener(c: Context?, v: View) : OnTouchListener {
    private var longPressOn = false
    private val gestureDetector: GestureDetector

    // Held by a long press: moving the finger drags it, and letting go without that is a long click
    private var held: RowDrag? = null
    private var isDragging = false
    private var heldAtY = 0f
    private var lastY = 0f
    private val touchSlop = ViewConfiguration.get(v.context).scaledTouchSlop

    override fun onTouch(view: View, motionEvent: MotionEvent): Boolean {
        when (motionEvent.action) {
            MotionEvent.ACTION_DOWN -> view.isPressed = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.isPressed = false
        }
        val drag = held
        if (drag == null || motionEvent.actionMasked == MotionEvent.ACTION_DOWN) {
            lastY = motionEvent.rawY
            return gestureDetector.onTouchEvent(motionEvent)
        }
        when (motionEvent.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                // From the screen's top, because the view itself moves along
                val distance = motionEvent.rawY - heldAtY
                if (abs(distance) > touchSlop) isDragging = true
                if (isDragging) drag.moveBy(distance)
            }

            MotionEvent.ACTION_UP -> {
                letGo(motionEvent)
                if (isDragging) drag.drop()
                else {
                    drag.putBack()
                    onLongClick(view)
                }
            }

            // Also a second finger, which would otherwise pull it elsewhere
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                letGo(motionEvent)
                drag.putBack()
            }
        }
        return true
    }

    private fun letGo(event: MotionEvent) {
        held = null
        // The rest of this touch is not a swipe or a tap
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        gestureDetector.onTouchEvent(cancel)
        cancel.recycle()
    }

    private inner class GestureListener(private val view: View) : SimpleOnGestureListener() {
        private val SWIPE_THRESHOLD: Int = 100
        private val SWIPE_VELOCITY_THRESHOLD: Int = 100

        override fun onDown(e: MotionEvent): Boolean {
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onClick(view)
            return super.onSingleTapUp(e)
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            onDoubleClick()
            return super.onDoubleTap(e)
        }

        override fun onLongPress(e: MotionEvent) {
            held = startDrag(view)
            held?.let {
                isDragging = false
                heldAtY = lastY
                it.pickUp()
                return
            }
            longPressOn = true
            GlobalScope.launch {
                delay(Constants.LONG_PRESS_DELAY_MS)
                withContext(Dispatchers.Main) {
                    if (isActive && longPressOn)
                        onLongClick(view)
                }
            }
            super.onLongPress(e)
        }

        override fun onFling(
            event1: MotionEvent?,
            event2: MotionEvent,
            velocityX: Float,
            velocityY: Float,
        ): Boolean {
            try {
                val diffY = event2.y - (event1?.y ?: 0F)
                val diffX = event2.x - (event1?.x ?: 0F)
                if (abs(diffX) > abs(diffY)) {
                    if (abs(diffX) > SWIPE_THRESHOLD && abs(velocityX) > SWIPE_VELOCITY_THRESHOLD) {
                        if (diffX > 0) onSwipeRight() else onSwipeLeft()
                    }
                } else {
                    if (abs(diffY) > SWIPE_THRESHOLD && abs(velocityY) > SWIPE_VELOCITY_THRESHOLD) {
                        if (diffY < 0) onSwipeUp() else onSwipeDown()
                    }
                }
            } catch (exception: Exception) {
                exception.printStackTrace()
            }
            return false
        }
    }

    open fun onSwipeRight() {}
    open fun onSwipeLeft() {}
    open fun onSwipeUp() {}
    open fun onSwipeDown() {}
    open fun onLongClick(view: View) {}

    /** What a long press picks up, or null for a view that stays where it is. */
    open fun startDrag(view: View): RowDrag? = null
    private fun onDoubleClick() {}
    open fun onClick(view: View) {}

    init {
        gestureDetector = GestureDetector(c, GestureListener(v))
    }
}