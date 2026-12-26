package boolgasoft.driss.ui.event

class TouchpadEvent(val state: Int, val moveX: Int, val moveY: Int, val wheelAmount: Byte) {

    companion object {
        const val STATE_MOVE = 0
        const val STATE_DOWN = 1
        const val STATE_LONG_DOWN = 2
        const val STATE_UP = 3
        const val STATE_SINGLE_TAP = 4
        const val STATE_SINGLE_TAP_CONFIRMED = 5
        const val STATE_DOUBLE_TAP = 6
        const val STATE_VERTICAL_WHEEL = 7
        /** Two fingers tapped together: a right click. */
        const val STATE_TWO_FINGER_TAP = 8
        /** The wheel turned, and the last finger lifts. */
        const val STATE_WHEEL_END = 9
    }
}
