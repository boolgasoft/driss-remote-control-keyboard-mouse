package boolgasoft.driss.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.LayerDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import androidx.appcompat.content.res.AppCompatResources
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.edit
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.ui.SkinShape
import boolgasoft.driss.ui.event.OnTouchpadEventListener
import boolgasoft.driss.ui.event.TouchpadEvent
import boolgasoft.driss.ui.event.TouchpadGestureDetector
import boolgasoft.driss.ui.event.TwoFingerGesture
import boolgasoft.driss.ui.skinColor
import boolgasoft.driss.ui.skinDimension
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

class TouchpadArea @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    AppCompatImageView(context, attrs, defStyleAttr) {

    private var mOnTouchpadEventListener: OnTouchpadEventListener? = null

    private var mWheelDistanceParam = 30f
    private var mWheelAccelerationParam = 2f
    private var mWheelBarWidthParam = 0f
    /** The setting, in pixels; what is used never passes a third of the view (applyWheelWidth). */
    private var mWheelBarWidthWanted = 0f

    /** The "Pointer speed" setting: stretches the curve. */
    private var mPointerSpeed = 0f

    /** Screen pixels per millimetre, from the physical density of each axis. */
    private var mPixelsPerMmX = 0f
    private var mPixelsPerMmY = 0f

    private var mIsMouseWheel = false

    /** NOT_SET: no move since the finger came down. */
    private var mPrevMoveX = 0f
    private var mPrevMoveY = 0f
    private var mPrevWheelY = 0f
    private var mPrevMoveTime = 0L

    /** Smoothed finger speed, mm/s. */
    private var mSpeed = 0f

    /** What the rounding has not sent yet: carried over, never lost. */
    private var mRemainderX = 0f
    private var mRemainderY = 0f

    private var mGestureDetector: TouchpadGestureDetector? = null
    private val mTwoFingers = TwoFingerGesture()

    /** Created once, not at each draw. */
    private val mWheelPaint = Paint()
    private val mWheelTextColor = context.skinColor(R.attr.drissWheelText)
    private val mVeilColor = context.skinColor(R.attr.drissWheelVeil)
    private val mVeilPath = Path()
    private val mTextBounds = Rect()

    private val mCornerPx = context.skinDimension(R.attr.drissTouchpadCorner)
    private val mBottomCornerPx = context.skinDimension(R.attr.drissTouchpadBottomCorner)

    /** The touchpad itself, as the skin draws it. */
    private val mShape = SkinShape(context, floatArrayOf(mCornerPx, mCornerPx, mBottomCornerPx, mBottomCornerPx)).apply {
        setFill(context.skinColor(R.attr.drissTouchpad), context.skinColor(R.attr.drissTouchpadEnd))
    }

    init {
        // the skin's shape, the watermark in its middle, whatever the wheel area takes
        val lMark = AppCompatResources.getDrawable(context, R.drawable.image_gesture)
        background = if (lMark == null) mShape else LayerDrawable(arrayOf(mShape, lMark)).apply {
            setLayerGravity(1, Gravity.CENTER)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyWheelWidth()
    }

    /**
     * A third of the touchpad at most: DrissSettings keeps the setting within it, for the whole
     * screen; the window may be narrower (split screen).
     */
    private fun applyWheelWidth() {
        mWheelBarWidthParam = if (width > 0) min(mWheelBarWidthWanted, width * MAX_WHEEL_SHARE) else mWheelBarWidthWanted
        placeVeil()
        invalidate()
    }

    /** Over the wheel area, within the skin's line and the touchpad's right corners. */
    private fun placeVeil() {
        val lInset = mShape.insetPx
        val lTop = max(0f, mCornerPx - context.skinDimension(R.attr.drissOutlineWidth))
        val lBottom = max(0f, mBottomCornerPx - context.skinDimension(R.attr.drissOutlineWidth))
        mVeilPath.reset()
        mVeilPath.addRoundRect(RectF(width - mWheelBarWidthParam, lInset, width - lInset, height - lInset),
            floatArrayOf(0f, 0f, lTop, lTop, lBottom, lBottom, 0f, 0f), Path.Direction.CW)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        mShape.followPlaceOf(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (mWheelBarWidthParam <= 0) {
            return
        }

        val lPaint = mWheelPaint
        lPaint.reset()
        // reset() clears the anti-aliasing: the text, turned a quarter, came out jagged on
        // low-density screens (a 10" tablet)
        lPaint.isAntiAlias = true
        val lViewW = width.toFloat()
        val lViewH = height.toFloat()
        val lDensity = resources.displayMetrics.density

        // the wheel area: a veil laid over the touchpad, not a line between two areas, as a finger
        // that comes from the touchpad still moves the pointer there
        lPaint.color = mVeilColor
        canvas.drawPath(mVeilPath, lPaint)

        // wheel area text
        lPaint.color = mWheelTextColor
        lPaint.textAlign = Paint.Align.LEFT
        val lText = context.getString(R.string.txt_mouse_wheel_area)
        val lBounds = mTextBounds

        var lTextSize = 4f
        val lMargin = 64 * lDensity
        var lTrySize = lTextSize
        while (true) {
            lPaint.textSize = lTrySize
            lPaint.getTextBounds(lText, 0, lText.length, lBounds)
            // the text is drawn turned a quarter: its length runs along the view's height, its
            // height across the wheel bar -- a longer translation (French) overflowed
            if (lBounds.width() > (lViewH - lMargin) || lBounds.height() > (mWheelBarWidthParam * 0.8f)) {
                break
            }
            lTextSize = lTrySize
            lTrySize += 1
        }

        if (lTextSize > 4) {
            lPaint.textSize = lTextSize
            lPaint.getTextBounds(lText, 0, lText.length, lBounds)
            canvas.rotate(270f, 0f, 0f)
            canvas.translate(0 - lViewH, 0f)
            canvas.drawText(lText, (lViewH - lBounds.width()) / 2,
                lViewW - mWheelBarWidthParam + ((mWheelBarWidthParam + lBounds.height()) / 2), lPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val lHandled = handleTouch(event)
        val lAction = event.actionMasked
        if (mWheelTurned && (lAction == MotionEvent.ACTION_UP || lAction == MotionEvent.ACTION_CANCEL)) {
            mWheelTurned = false
            fireTouchpadEvent(TouchpadEvent.STATE_WHEEL_END)
        }
        return lHandled
    }

    /** The wheel has turned since the first finger landed. */
    private var mWheelTurned = false

    private fun handleTouch(event: MotionEvent): Boolean {
        val lDetector = mGestureDetector ?: object : TouchpadGestureDetector() {
            override fun onMove(event: MotionEvent) {
                if (mIsMouseWheel) {
                    processMouseWheel(event.y)
                } else {
                    processMouseMove(event)
                }
            }

            override fun onLongPress(event: MotionEvent) {
                // noop
            }

            override fun onDown(event: MotionEvent) {
                if (event.x < (width - mWheelBarWidthParam)) {
                    mIsMouseWheel = false
                    mPrevMoveX = NOT_SET
                    mPrevMoveY = NOT_SET
                } else {
                    mIsMouseWheel = true
                    mPrevWheelY = event.y
                }
            }

            override fun onUp(event: MotionEvent) {
                mIsMouseWheel = false
            }

            override fun onSingleTap(event: MotionEvent) {
                fireTouchpadEvent(TouchpadEvent.STATE_SINGLE_TAP)
            }

            override fun onSingleTapConfirmed(event: MotionEvent) {
                mIsMouseWheel = false
                fireTouchpadEvent(TouchpadEvent.STATE_SINGLE_TAP_CONFIRMED)
            }

            override fun onDoubleTap(event: MotionEvent) {
                mIsMouseWheel = false
                fireTouchpadEvent(TouchpadEvent.STATE_DOUBLE_TAP)
            }
        }.also {
            mGestureDetector = it
            reloadPreferences()
        }

        if (onTwoFingers(event, lDetector)) {
            return true
        }
        lDetector.onTouchEvent(event)
        // what a click does here goes through the gesture detector; performClick() only tells
        // accessibility services (TalkBack) that the view was clicked
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            performClick()
        }
        return true
    }

    /**
     * Two fingers, anywhere on the touchpad: a right click when tapped, and the wheel when there is
     * no wheel area.
     *
     * @return whether the event is theirs, not the one finger's
     */
    private fun onTwoFingers(event: MotionEvent, detector: TouchpadGestureDetector): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> mTwoFingers.begin(event.x, event.y, event.eventTime)

            MotionEvent.ACTION_POINTER_DOWN -> if (event.pointerCount == 2) {
                mTwoFingers.secondDown(event.getX(0), event.getY(0), event.getX(1), event.getY(1), event.eventTime)
                    ?.let {
                        detector.cancel()
                        mPrevWheelY = it
                    }
            } else {
                mTwoFingers.thirdDown()
            }

            MotionEvent.ACTION_MOVE -> if (mTwoFingers.isActive && event.pointerCount == 2) {
                mTwoFingers.move(event.getX(0), event.getY(0), event.getX(1), event.getY(1))
                    ?.let { processMouseWheel(it) }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                mTwoFingers.fingerUp()
                // the finger followed may now be another one: from where it is, without a jump
                mPrevMoveX = NOT_SET
                mPrevWheelY = event.getY(if (event.actionIndex == 0) 1 else 0)
            }

            MotionEvent.ACTION_UP -> {
                val lWasTheirs = mTwoFingers.isActive
                if (mTwoFingers.end(event.eventTime)) {
                    fireTouchpadEvent(TouchpadEvent.STATE_TWO_FINGER_TAP)
                }
                return lWasTheirs
            }

            MotionEvent.ACTION_CANCEL -> {
                mTwoFingers.cancel()
                detector.cancel()
            }
        }
        return mTwoFingers.isActive
    }

    override fun performClick(): Boolean = super.performClick()

    /**
     * The finger's move in millimetres, times a gain that depends on the finger's SPEED
     * (distance over time, so the same gesture gives the same move whatever the touch event
     * rate), applied to the whole vector (the direction is kept). The rounding remainder is
     * carried over to the next event: no dead zone at low speed, no drift.
     *
     * Before: each axis raised to a power per event, which shrank the
     * moves below one pixel to nothing, then jumped, and dropped the rounding remainders.
     */
    private fun processMouseMove(event: MotionEvent) {
        if (mPrevMoveX == NOT_SET) {
            mPrevMoveX = event.rawX
            mPrevMoveY = event.rawY
            mPrevMoveTime = event.eventTime
            mSpeed = 0f
            mRemainderX = 0f
            mRemainderY = 0f
            return
        }
        val lMmX = (event.rawX - mPrevMoveX) / mPixelsPerMmX
        val lMmY = (event.rawY - mPrevMoveY) / mPixelsPerMmY
        val lElapsed = event.eventTime - mPrevMoveTime
        mPrevMoveX = event.rawX
        mPrevMoveY = event.rawY
        mPrevMoveTime = event.eventTime

        if (lElapsed > 0) {
            val lInstant = hypot(lMmX, lMmY) * 1000f / lElapsed
            mSpeed += SPEED_SMOOTHING * (lInstant - mSpeed)
        }
        val lFactor = PIXELS_PER_MM * mPointerSpeed * gain(mSpeed)
        mRemainderX += lMmX * lFactor
        mRemainderY += lMmY * lFactor

        val lMoveX = mRemainderX.roundToInt()
        val lMoveY = mRemainderY.roundToInt()
        if (lMoveX != 0 || lMoveY != 0) {
            fireTouchpadEvent(TouchpadEvent.STATE_MOVE, lMoveX, lMoveY)
            mRemainderX -= lMoveX
            mRemainderY -= lMoveY
        }
    }

    /** @param y where the wheel has come to: the finger in its area, or the middle of two */
    private fun processMouseWheel(y: Float) {
        val lDistance = y - mPrevWheelY
        if (lDistance.roundToInt() == 0) {
            return
        }

        val lAmount = (abs(lDistance) / mWheelDistanceParam).pow(mWheelAccelerationParam)
        var lStep = lAmount.roundToInt().toByte()
        if (lStep.toInt() == 0) {
            return
        }
        if (lDistance < 0) {
            lStep = (-lStep).toByte()
        }

        mWheelTurned = true
        fireTouchpadEvent(TouchpadEvent.STATE_VERTICAL_WHEEL, wheelAmount = lStep)

        mPrevWheelY = y
    }

    fun setOnTouchpadEventListener(listener: OnTouchpadEventListener?) {
        mOnTouchpadEventListener = listener
    }

    fun reloadPreferences() {
        val lPreferences = App.getPreferences()

        // remove old params not in use any more
        lPreferences.edit {
            remove("wheel_step")
            // replaced by pointer_speed
            remove("control_sensitivity")
            remove("control_acceleration")
        }

        val lMetrics = resources.displayMetrics
        mPixelsPerMmX = pixelsPerMm(lMetrics.xdpi, lMetrics.densityDpi)
        mPixelsPerMmY = pixelsPerMm(lMetrics.ydpi, lMetrics.densityDpi)

        mPointerSpeed = lPreferences.getString("pointer_speed", "2")?.toFloatOrNull()
            ?.takeIf { it > 0f } ?: DEFAULT_POINTER_SPEED

        mWheelBarWidthWanted = lPreferences.getString("wheel_bar_width", null)!!.toFloat() * lMetrics.density
        applyWheelWidth()
        mTwoFingers.turnsWheel = mWheelBarWidthWanted <= 0f

        mWheelDistanceParam = lPreferences.getString("wheel_distance", "0")!!.toInt().toFloat()
        mWheelAccelerationParam = lPreferences.getString("wheel_acceleration", "0")!!.toFloat()

        mGestureDetector?.let {
            it.doubleTapDelay = lPreferences.getString("control_dblclick_delay", "0")!!.toLong()
            it.longPressDelay = lPreferences.getString("control_hold_delay", "0")!!.toLong()
            it.motionlessDistance = lPreferences.getString("control_motionless_distance", "0")!!.toFloat()
            mTwoFingers.motionlessDistance = it.motionlessDistance
        }
    }

    private fun fireTouchpadEvent(state: Int, moveX: Int = 0, moveY: Int = 0, wheelAmount: Byte = 0) {
        try {
            mOnTouchpadEventListener?.onTouchpadEvent(this, TouchpadEvent(state, moveX, moveY, wheelAmount))
        } catch (e: Exception) {
            // noop
        }
    }

    companion object {
        /** The most the wheel area takes of the touchpad's width. */
        const val MAX_WHEEL_SHARE = 1f / 3f

        /** No previous position: the first move only records where the finger is. */
        private const val NOT_SET = Int.MIN_VALUE.toFloat()

        /** Pointer pixels per millimetre of finger at gain 1, "Pointer speed" at 1 (default: 2). */
        private const val PIXELS_PER_MM = 9f

        /**
         * Gain against the finger speed (mm/s), linearly interpolated between the points and
         * constant past the last one. Below 1 at low speed: precision, to aim at a check box.
         * Only the low-speed part for now: under Windows and Linux the OS accelerates the
         * relative moves itself, as for a real mouse; the high-speed part waits
         * for the server to say whether its OS does.
         */
        private val CURVE_SPEED = floatArrayOf(0f, 15f, 60f)
        private val CURVE_GAIN = floatArrayOf(0.35f, 0.5f, 1f)

        /** Weight of a new speed sample: keeps the finger's tremor out of the gain. */
        private const val SPEED_SMOOTHING = 0.5f

        /** Chosen on the phone (seen: 2.2 on a Honor 10): the settings give the same. */
        private const val DEFAULT_POINTER_SPEED = 2f

        /** The curve, linearly interpolated; constant past its last point. */
        private fun gain(speed: Float): Float {
            val lLast = CURVE_SPEED.size - 1
            if (speed >= CURVE_SPEED[lLast]) {
                return CURVE_GAIN[lLast]
            }
            for (lIdx in 1..lLast) {
                if (speed < CURVE_SPEED[lIdx]) {
                    val lT = (speed - CURVE_SPEED[lIdx - 1]) / (CURVE_SPEED[lIdx] - CURVE_SPEED[lIdx - 1])
                    return CURVE_GAIN[lIdx - 1] + lT * (CURVE_GAIN[lIdx] - CURVE_GAIN[lIdx - 1])
                }
            }
            return CURVE_GAIN[lLast]
        }

        /**
         * Pixels per millimetre from the physical dots per inch of an axis. Some phones report a
         * wrong xdpi / ydpi: far from the density bucket (more than a third off), the bucket is
         * used instead.
         */
        private fun pixelsPerMm(dpi: Float, densityDpi: Int): Float {
            val lDpi = if (dpi <= 0f || abs(dpi - densityDpi) > densityDpi / 3f) densityDpi.toFloat() else dpi
            return lDpi / 25.4f
        }
    }
}
