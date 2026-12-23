package boolgasoft.driss.ui.event

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import kotlin.math.abs

abstract class TouchpadGestureDetector {

    var doubleTapDelay = 350L
    var longPressDelay = 500L
    var motionlessDistance = 5f

    private var mFirstDownTime = NOT_SET
    private var mFirstUpTime = NOT_SET
    private var mSecondDownTime = NOT_SET
    private var mSecondUpTime = NOT_SET

    private var mPrevRawX = 0f
    private var mPrevRawY = 0f

    private val mSingleTapConfirmedHandler = Handler(Looper.getMainLooper())
    private val mLongPressHandler = Handler(Looper.getMainLooper())

    abstract fun onMove(event: MotionEvent)
    abstract fun onDown(event: MotionEvent)
    abstract fun onLongPress(event: MotionEvent)
    abstract fun onUp(event: MotionEvent)
    abstract fun onSingleTap(event: MotionEvent)
    abstract fun onSingleTapConfirmed(event: MotionEvent)
    abstract fun onDoubleTap(event: MotionEvent)

    fun onTouchEvent(event: MotionEvent) {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> onActionDown(event)
            MotionEvent.ACTION_UP -> onActionUp(event)
            MotionEvent.ACTION_MOVE -> onActionMove(event)
        }
    }

    /** The gesture is no longer this one's (a second finger, or taken by Android): no click. */
    fun cancel() {
        mSingleTapConfirmedHandler.removeCallbacksAndMessages(null)
        mLongPressHandler.removeCallbacksAndMessages(null)
        resetTimes()
    }

    private fun resetTimes() {
        mFirstDownTime = NOT_SET
        mFirstUpTime = NOT_SET
        mSecondDownTime = NOT_SET
        mSecondUpTime = NOT_SET
    }

    /** A listener's failure does not stop the gesture. */
    private inline fun quietly(call: () -> Unit) {
        try {
            call()
        } catch (e: Exception) {
            // noop
        }
    }

    private fun onActionDown(event: MotionEvent) {
        mSingleTapConfirmedHandler.removeCallbacksAndMessages(null)
        mLongPressHandler.removeCallbacksAndMessages(null)

        mPrevRawX = event.rawX
        mPrevRawY = event.rawY

        if (mFirstDownTime == NOT_SET) {
            mFirstDownTime = event.eventTime
            mFirstUpTime = NOT_SET
            mSecondDownTime = NOT_SET
            mSecondUpTime = NOT_SET
        } else {
            mSecondDownTime = event.eventTime
            mSecondUpTime = NOT_SET
        }

        quietly { onDown(event) }
        mLongPressHandler.postDelayed({
            if (mFirstDownTime != NOT_SET) {
                resetTimes()
                quietly { onLongPress(event) }
            }
        }, longPressDelay)
    }

    private fun onActionUp(event: MotionEvent) {
        mLongPressHandler.removeCallbacksAndMessages(null)

        quietly { onUp(event) }

        if (mFirstDownTime == NOT_SET) {
            // up event after move event or long press event
            mSingleTapConfirmedHandler.removeCallbacksAndMessages(null)
            mFirstUpTime = NOT_SET
            mSecondDownTime = NOT_SET
            mSecondUpTime = NOT_SET
            return
        }
        quietly { onSingleTap(event) }

        if (mFirstUpTime == NOT_SET) {
            mFirstUpTime = event.eventTime
            mSecondDownTime = NOT_SET
            mSecondUpTime = NOT_SET
            if ((mFirstUpTime - mFirstDownTime) > doubleTapDelay) {
                resetTimes()
                quietly { onSingleTapConfirmed(event) }
            } else {
                // possible single tap or double tap
                mSingleTapConfirmedHandler.postDelayed({
                    if (mFirstDownTime != NOT_SET && mFirstUpTime != NOT_SET && mSecondDownTime == NOT_SET) {
                        // Reset, as every other path does: otherwise the next tap, even
                        // seconds later, is taken for the second tap of a double tap and its
                        // click goes out at once, without the delay.
                        resetTimes()
                        quietly { onSingleTapConfirmed(event) }
                    }
                }, doubleTapDelay - mFirstUpTime + mFirstDownTime)
            }
        } else {
            mSecondUpTime = event.eventTime
            val lDouble = (mSecondUpTime - mFirstDownTime) <= doubleTapDelay
            resetTimes()
            quietly { if (lDouble) onDoubleTap(event) else onSingleTapConfirmed(event) }
        }
    }

    private fun onActionMove(event: MotionEvent) {
        // During a tap, the finger counts as still while it stays within the distance on
        // BOTH axes: a move along one axis only must not be taken for a tap.
        if (mFirstDownTime != NOT_SET
            && abs(event.rawX - mPrevRawX) < motionlessDistance
            && abs(event.rawY - mPrevRawY) < motionlessDistance) {
            return
        }

        mSingleTapConfirmedHandler.removeCallbacksAndMessages(null)
        mLongPressHandler.removeCallbacksAndMessages(null)

        mPrevRawX = event.rawX
        mPrevRawY = event.rawY

        resetTimes()

        quietly { onMove(event) }
    }

    private companion object {
        const val NOT_SET = Long.MIN_VALUE
    }
}
