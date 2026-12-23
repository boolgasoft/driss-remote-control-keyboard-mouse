package boolgasoft.driss.ui.event

import kotlin.math.abs

/**
 * What two fingers do on the touchpad: slid, they turn the wheel; tapped together, they make a
 * right click. Plain numbers, no MotionEvent: tested off a device.
 *
 * From the second finger's landing until the last one lifts, the gesture is this one's
 * ([isActive]): a finger left alone neither moves the pointer nor clicks. But where they do not
 * turn the wheel, a second finger that cannot make a tap (a palm brushing the touchpad) changes
 * nothing for the first one.
 */
class TwoFingerGesture {

    /** How far each finger may move, in pixels, along each axis, in a tap. */
    var motionlessDistance = 5f

    /** Whether they turn the wheel: only without a wheel area. The tap is always there. */
    var turnsWheel = true

    var isActive = false
        private set

    private var mFirstX = 0f
    private var mFirstY = 0f
    private var mSecondX = 0f
    private var mSecondY = 0f
    private var mFirstDownTime = 0L
    private var mBothDown = false
    private var mCanBeTap = false

    /** The first finger lands. */
    fun begin(x: Float, y: Float, time: Long) {
        isActive = false
        mBothDown = false
        mCanBeTap = false
        mFirstX = x
        mFirstY = y
        mFirstDownTime = time
    }

    /**
     * There are now two fingers: the second one has landed, or lands again for more wheel.
     *
     * @return the height the wheel starts from; null when the gesture stays the first finger's
     */
    fun secondDown(firstX: Float, firstY: Float, secondX: Float, secondY: Float, time: Long): Float? {
        mCanBeTap = !isActive && time - mFirstDownTime <= MAX_LANDING_GAP_MS
            && isStill(firstX - mFirstX, firstY - mFirstY)
        if (!mCanBeTap && !turnsWheel && !isActive) {
            return null
        }
        isActive = true
        mBothDown = true
        if (!mCanBeTap) {
            mFirstX = firstX
            mFirstY = firstY
        }
        mSecondX = secondX
        mSecondY = secondY
        return (firstY + secondY) / 2f
    }

    /** @return the height the wheel has come to; null when it does not turn */
    fun move(firstX: Float, firstY: Float, secondX: Float, secondY: Float): Float? {
        if (!mBothDown) {
            return null
        }
        if (mCanBeTap) {
            if (isStill(firstX - mFirstX, firstY - mFirstY) && isStill(secondX - mSecondX, secondY - mSecondY)) {
                return null
            }
            mCanBeTap = false
        }
        return if (turnsWheel) (firstY + secondY) / 2f else null
    }

    /** One of the two lifts: the wheel stops. */
    fun fingerUp() {
        mBothDown = false
    }

    /** A third finger, not a gesture of this app: neither wheel nor click. */
    fun thirdDown() {
        mBothDown = false
        mCanBeTap = false
    }

    /**
     * The last finger lifts.
     *
     * @return whether it was a tap
     */
    fun end(time: Long): Boolean {
        val lTap = isActive && mCanBeTap && time - mFirstDownTime <= MAX_TAP_MS
        cancel()
        return lTap
    }

    fun cancel() {
        isActive = false
        mBothDown = false
        mCanBeTap = false
    }

    private fun isStill(moveX: Float, moveY: Float): Boolean =
        abs(moveX) < motionlessDistance && abs(moveY) < motionlessDistance

    companion object {
        /** Strict, against a thumb resting on the edge: both fingers land nearly together... */
        const val MAX_LANDING_GAP_MS = 150L

        /** ...and are soon gone. From the first landing to the last lift. */
        const val MAX_TAP_MS = 300L
    }
}
