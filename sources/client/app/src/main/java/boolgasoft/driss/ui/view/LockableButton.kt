package boolgasoft.driss.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.ContextCompat
import androidx.core.content.res.use
import boolgasoft.driss.App
import boolgasoft.driss.R
import boolgasoft.driss.ui.SkinShape
import boolgasoft.driss.ui.skinColor
import boolgasoft.driss.ui.skinDimension
import boolgasoft.driss.ui.event.OnTouchpadEventListener
import boolgasoft.driss.ui.event.TouchpadEvent
import boolgasoft.driss.ui.event.TouchpadGestureDetector
import kotlin.math.roundToInt

class LockableButton @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppCompatButton(context, attrs) {

    /** At rest, pressed, locked: the skin's colours. */
    private val mRestColor = context.skinColor(R.attr.drissMouseButton)
    private val mPressedColor = context.skinColor(R.attr.drissPressed)
    private val mLockedColor = context.skinColor(R.attr.drissLocked)

    /**
     * The button as the skin draws it. Its corners: the skin's, top and bottom, but the outer top
     * one of the left and right buttons, the screen's edge, has its own.
     */
    private val mShape: SkinShape = run {
        val lPosition = context.obtainStyledAttributes(attrs, R.styleable.LockableButton).use {
            it.getInt(R.styleable.LockableButton_mouseButtonPosition, POSITION_MIDDLE)
        }
        val lCorner = context.skinDimension(R.attr.drissMouseButtonCorner)
        val lBottom = context.skinDimension(R.attr.drissMouseButtonBottomCorner)
        val lOuter = context.skinDimension(R.attr.drissMouseButtonOuterCorner)
        SkinShape(context, floatArrayOf(
            if (lPosition == POSITION_LEFT) lOuter else lCorner,
            if (lPosition == POSITION_RIGHT) lOuter else lCorner,
            lBottom, lBottom))
    }

    init {
        background = mShape
        mShape.setFill(mRestColor)
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        // locked (long press, for drag and drop) whatever the other states
        mShape.setFill(if (isActivated) mLockedColor else if (isPressed) mPressedColor else mRestColor)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        mShape.followPlaceOf(this)
    }

    private var mOnTouchpadEventListener: OnTouchpadEventListener? = null
    private var mIsLocked = false

    /** Held down on the computer (long press). */
    val isLocked: Boolean get() = mIsLocked
    private var mGestureDetector: TouchpadGestureDetector? = null

    /** Padlock shown while the button is locked: the colour never carries it alone. */
    private val mLockIcon: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_mouse_locked)?.mutate()?.apply {
        setTint(context.skinColor(R.attr.drissLockedContent))
    }

    /**
     * Locked (long press, for drag and drop): the button stays pressed for the PC, and
     * shows it in orange with a padlock, where a press is violet.
     */
    private fun setLocked(locked: Boolean) {
        mIsLocked = locked
        isActivated = locked
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val lIcon = mLockIcon
        if (mIsLocked && lIcon != null) {
            val lSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, LOCK_ICON_DP,
                resources.displayMetrics).roundToInt()
            val lLeft = (width - lSize) / 2
            val lTop = (height - lSize) / 2
            lIcon.setBounds(lLeft, lTop, lLeft + lSize, lTop + lSize)
            lIcon.draw(canvas)
        }
    }

    fun setOnTouchpadEventListener(listener: OnTouchpadEventListener?) {
        mOnTouchpadEventListener = listener
    }

    fun setUnlocked() {
        setLocked(false)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val lDetector = mGestureDetector ?: object : TouchpadGestureDetector() {
            override fun onMove(event: MotionEvent) {
                // noop
            }

            override fun onDown(event: MotionEvent) {
                if (!mIsLocked) {
                    isPressed = true
                }
                fireOnTouchpadEvent(TouchpadEvent.STATE_DOWN)
            }

            override fun onLongPress(event: MotionEvent) {
                if (mIsLocked) {
                    setLocked(false)
                    fireOnTouchpadEvent(TouchpadEvent.STATE_SINGLE_TAP_CONFIRMED)
                } else {
                    setLocked(true)
                    fireOnTouchpadEvent(TouchpadEvent.STATE_LONG_DOWN)
                }
            }

            override fun onUp(event: MotionEvent) {
                if (!mIsLocked) {
                    isPressed = false
                }
                fireOnTouchpadEvent(TouchpadEvent.STATE_UP)
            }

            override fun onSingleTap(event: MotionEvent) {
                // noop
            }

            override fun onSingleTapConfirmed(event: MotionEvent) {
                setLocked(false)
                fireOnTouchpadEvent(TouchpadEvent.STATE_SINGLE_TAP_CONFIRMED)
            }

            override fun onDoubleTap(event: MotionEvent) {
                setLocked(false)
                fireOnTouchpadEvent(TouchpadEvent.STATE_DOUBLE_TAP)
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

    private fun fireOnTouchpadEvent(state: Int) {
        try {
            mOnTouchpadEventListener?.onTouchpadEvent(this, TouchpadEvent(state, 0, 0, 0))
        } catch (e: Exception) {
            // noop
        }
    }

    fun reloadPreferences() {
        val lDetector = mGestureDetector ?: return
        val lPreferences = App.getPreferences()
        lDetector.doubleTapDelay = lPreferences.getString("control_dblclick_delay", "0")!!.toLong()
        lDetector.longPressDelay = lPreferences.getString("control_hold_delay", "0")!!.toLong()
        lDetector.motionlessDistance = lPreferences.getString("control_motionless_distance", "0")!!.toFloat()
    }

    private companion object {
        /** Padlock size, in dp: the size of the keyboard's icons. */
        const val LOCK_ICON_DP = 20f

        /** Where the button is in its row (attrs.xml, mouseButtonPosition). */
        const val POSITION_LEFT = 0
        const val POSITION_MIDDLE = 1
        const val POSITION_RIGHT = 2
    }
}
