package boolgasoft.driss.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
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
import boolgasoft.driss.ui.skinColor
import boolgasoft.driss.ui.skinDimension
import boolgasoft.driss.ui.event.OnTouchpadEventListener
import boolgasoft.driss.ui.event.TouchpadEvent
import boolgasoft.driss.ui.event.TouchpadGestureDetector
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

class TouchpadArea @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    AppCompatImageView(context, attrs, defStyleAttr) {

    private var mOnTouchpadEventListener: OnTouchpadEventListener? = null

    private var mWheelDistanceParam = 30f
    private var mWheelAccelerationParam = 2f
    private var mWheelBarWidthParam = 0f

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

    /** Created once, not at each draw. */
    private val mWheelPaint = Paint()
    /** The line and the text of the wheel area, in the skin's colour for what is drawn on the touchpad. */
    private val mMarkColor = context.skinColor(R.attr.drissTouchpadMark)
    private val mTextBounds = Rect()

    /** The skin's line (none at 0): the wheel area's edge is drawn with it. */
    private val mOutlinePx = context.skinDimension(R.attr.drissOutlineWidth)
    private val mGlowPx = if (mOutlinePx > 0f) context.skinDimension(R.attr.drissGlow) else 0f
    private val mOutlineInsetPx = if (mOutlinePx > 0f) mGlowPx + mOutlinePx / 2f else 0f
    private val mCornerPx = context.skinDimension(R.attr.drissTouchpadCorner)
    private val mBottomCornerPx = context.skinDimension(R.attr.drissTouchpadBottomCorner)
    private val mOutlineColors = intArrayOf(context.skinColor(R.attr.drissOutlineStart),
        context.skinColor(R.attr.drissOutlineMiddle), context.skinColor(R.attr.drissOutlineEnd))
    private val mOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    /** The width the line's gradient was made for. */
    private var mOutlineShaderWidth = -1

    /** The touchpad itself, as the skin draws it. */
    private val mShape = SkinShape(context, floatArrayOf(mCornerPx, mCornerPx, mBottomCornerPx, mBottomCornerPx)).apply {
        setFill(context.skinColor(R.attr.drissTouchpad), context.skinColor(R.attr.drissTouchpadEnd))
    }

    init {
        // the skin's shape, the watermark in its middle
        val lMark = AppCompatResources.getDrawable(context, R.drawable.image_gesture)
        background = if (lMark == null) mShape else LayerDrawable(arrayOf(mShape, lMark)).apply {
            setLayerGravity(1, Gravity.CENTER)
        }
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

        // wheel area: its edge; with the skin's line, as thin, in its colour at that place, and
        // short of the touchpad's corners
        if (mOutlinePx > 0f) {
            val lOutline = mOutlinePaint
            if (mOutlineShaderWidth != width) {
                lOutline.shader = LinearGradient(0f, 0f, lViewW, 0f, mOutlineColors, null, Shader.TileMode.CLAMP)
                mOutlineShaderWidth = width
            }
            val lX = lViewW - mWheelBarWidthParam
            // as far from both ends, short of the rounder corners
            val lInset = mOutlineInsetPx + maxOf(mCornerPx, mBottomCornerPx) + mOutlinePx * 2f
            // its halo as the touchpad's: lines ever wider and fainter, round at their ends
            if (mGlowPx > 0f) {
                lOutline.alpha = GLOW_ALPHA
                lOutline.strokeCap = Paint.Cap.ROUND
                for (lStep in GLOW_STEPS downTo 1) {
                    lOutline.strokeWidth = mOutlinePx + mGlowPx * 2f * lStep / GLOW_STEPS
                    canvas.drawLine(lX, lInset, lX, lViewH - lInset, lOutline)
                }
                lOutline.alpha = 255
            }
            lOutline.strokeWidth = mOutlinePx
            canvas.drawLine(lX, lInset, lX, lViewH - lInset, lOutline)
        } else {
            lPaint.color = mMarkColor
            lPaint.style = Paint.Style.FILL
            canvas.drawRect(lViewW - mWheelBarWidthParam, 0f, lViewW - mWheelBarWidthParam + (4 * lDensity), lViewH, lPaint)
        }

        // wheel area text
        lPaint.color = mMarkColor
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
        val lDetector = mGestureDetector ?: object : TouchpadGestureDetector() {
            override fun onMove(event: MotionEvent) {
                if (mIsMouseWheel) {
                    processMouseWheel(event)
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
                    mPrevWheelY = event.rawY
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

        lDetector.onTouchEvent(event)
        // what a click does here goes through the gesture detector; performClick() only tells
        // accessibility services (TalkBack) that the view was clicked
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            performClick()
        }
        return true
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

    private fun processMouseWheel(event: MotionEvent) {
        val lRawY = event.rawY
        val lDistance = lRawY - mPrevWheelY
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

        fireTouchpadEvent(TouchpadEvent.STATE_VERTICAL_WHEEL, wheelAmount = lStep)

        mPrevWheelY = lRawY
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

        mWheelBarWidthParam = lPreferences.getString("wheel_bar_width", null)!!.toFloat() * lMetrics.density

        mWheelDistanceParam = lPreferences.getString("wheel_distance", "0")!!.toInt().toFloat()
        mWheelAccelerationParam = lPreferences.getString("wheel_acceleration", "0")!!.toFloat()

        mGestureDetector?.let {
            it.doubleTapDelay = lPreferences.getString("control_dblclick_delay", "0")!!.toLong()
            it.longPressDelay = lPreferences.getString("control_hold_delay", "0")!!.toLong()
            it.motionlessDistance = lPreferences.getString("control_motionless_distance", "0")!!.toFloat()
        }
    }

    private fun fireTouchpadEvent(state: Int, moveX: Int = 0, moveY: Int = 0, wheelAmount: Byte = 0) {
        try {
            mOnTouchpadEventListener?.onTouchpadEvent(this, TouchpadEvent(state, moveX, moveY, wheelAmount))
        } catch (e: Exception) {
            // noop
        }
    }

    private companion object {
        /** The halo of the wheel area's edge, as SkinShape's. */
        const val GLOW_STEPS = 4
        const val GLOW_ALPHA = 46

        /** No previous position: the first move only records where the finger is. */
        const val NOT_SET = Int.MIN_VALUE.toFloat()

        /** Pointer pixels per millimetre of finger at gain 1, "Pointer speed" at 1 (default: 2). */
        const val PIXELS_PER_MM = 9f

        /**
         * Gain against the finger speed (mm/s), linearly interpolated between the points and
         * constant past the last one. Below 1 at low speed: precision, to aim at a check box.
         * Only the low-speed part for now: under Windows and Linux the OS accelerates the
         * relative moves itself, as for a real mouse; the high-speed part waits
         * for the server to say whether its OS does.
         */
        val CURVE_SPEED = floatArrayOf(0f, 15f, 60f)
        val CURVE_GAIN = floatArrayOf(0.35f, 0.5f, 1f)

        /** Weight of a new speed sample: keeps the finger's tremor out of the gain. */
        const val SPEED_SMOOTHING = 0.5f

        /** Chosen on the phone (seen: 2.2 on a Honor 10): the settings give the same. */
        const val DEFAULT_POINTER_SPEED = 2f

        /** The curve, linearly interpolated; constant past its last point. */
        fun gain(speed: Float): Float {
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
        fun pixelsPerMm(dpi: Float, densityDpi: Int): Float {
            val lDpi = if (dpi <= 0f || abs(dpi - densityDpi) > densityDpi / 3f) densityDpi.toFloat() else dpi
            return lDpi / 25.4f
        }
    }
}
