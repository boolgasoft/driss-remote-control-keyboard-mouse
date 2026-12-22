package boolgasoft.driss.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatButton
import androidx.core.content.res.use
import boolgasoft.driss.R
import boolgasoft.driss.ui.SkinShape
import boolgasoft.driss.ui.skinColor
import boolgasoft.driss.ui.skinDimension

/**
 * A button of a banner ([BannerLayout]), drawn as the skin says and not as the system's
 * buttons: as a locked mouse button, what calls for attention, with the keys' corners.
 */
class BannerButton @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    AppCompatButton(context, attrs) {

    private val mRestColor = context.skinColor(R.attr.drissLocked)
    private val mPressedColor = context.skinColor(R.attr.drissPressed)
    private val mRestContent = context.skinColor(R.attr.drissLockedContent)
    private val mPressedContent = context.skinColor(R.attr.drissPressedContent)

    /** A close button: a cross drawn in the text's colour, as thick as the other buttons' text. */
    private val mCross = context.obtainStyledAttributes(attrs, R.styleable.BannerButton).use {
        it.getBoolean(R.styleable.BannerButton_closeCross, false)
    }
    private val mCrossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val mShape = SkinShape(context, FloatArray(4) { context.skinDimension(R.attr.drissKeyCorner) })

    init {
        background = mShape
        // the system's button had its padding from its background: the shape has none
        val lDensity = resources.displayMetrics.density
        setPadding((PADDING_H_DP * lDensity).toInt(), (PADDING_V_DP * lDensity).toInt(),
            (PADDING_H_DP * lDensity).toInt(), (PADDING_V_DP * lDensity).toInt())
        mShape.setFill(mRestColor)
        setTextColor(mRestContent)
        // as wide as their text, not as the system's buttons (88dp): OK and the close cross
        // about the same size
        minWidth = (MIN_WIDTH_DP * lDensity).toInt()
        minimumWidth = minWidth
        // no lift nor shadow when pressed: the colour shows it
        stateListAnimator = null
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        mShape.setFill(if (isPressed) mPressedColor else mRestColor)
        setTextColor(if (isPressed) mPressedContent else mRestContent)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (mCross) {
            // as tall as a capital, centred
            val lHalf = textSize * CROSS_SIZE / 2f
            val lX = width / 2f
            val lY = height / 2f
            mCrossPaint.color = currentTextColor
            mCrossPaint.strokeWidth = textSize * CROSS_STROKE
            canvas.drawLine(lX - lHalf, lY - lHalf, lX + lHalf, lY + lHalf, mCrossPaint)
            canvas.drawLine(lX - lHalf, lY + lHalf, lX + lHalf, lY - lHalf, mCrossPaint)
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        mShape.followPlaceOf(this)
    }

    private companion object {
        const val PADDING_H_DP = 16f
        const val PADDING_V_DP = 8f
        const val MIN_WIDTH_DP = 56f

        /** The cross, against the text's size: as tall as a capital, as thick as its strokes. */
        const val CROSS_SIZE = 0.6f
        const val CROSS_STROKE = 0.11f
    }
}
