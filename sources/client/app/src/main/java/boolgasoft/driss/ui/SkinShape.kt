package boolgasoft.driss.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import boolgasoft.driss.R
import kotlin.math.max

/**
 * A shape of the skin, for what the main screen draws around the keyboard (touchpad, mouse
 * buttons): a rounded rectangle filled with one colour or a gradient, ringed with the skin's
 * line (drissOutlineWidth), whose colour goes from left to right across the screen as the
 * keyboard's, and with its halo (drissGlow). The halo stays within the bounds: the shape is
 * drawn smaller by it.
 *
 * @param radii the corners: top left, top right, bottom right, bottom left
 */
class SkinShape(context: Context, private val radii: FloatArray) : Drawable() {

    private val mOutlinePx = context.skinDimension(R.attr.drissOutlineWidth)
    private val mGlowPx = if (mOutlinePx > 0f) context.skinDimension(R.attr.drissGlow) else 0f

    /** From the bounds to the inside of the line: the halo, then the line. */
    val insetPx: Float = if (mGlowPx > 0f) mGlowPx + mOutlinePx * 1.5f else mOutlinePx
    private val mOutlineColors = intArrayOf(context.skinColor(R.attr.drissOutlineStart),
        context.skinColor(R.attr.drissOutlineMiddle), context.skinColor(R.attr.drissOutlineEnd))

    private val mFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val mPath = Path()
    private val mInnerPath = Path()
    private val mRect = RectF()
    private var mFillStart = 0
    private var mFillEnd = 0
    private var mSpanLeft = 0f
    private var mSpanWidth = 0f
    private var mDirty = true

    /** The fill: from [start] at the top left to [end] at the bottom right; plain if the same. */
    fun setFill(start: Int, end: Int = start) {
        if (start != mFillStart || end != mFillEnd) {
            mFillStart = start
            mFillEnd = end
            mDirty = true
            invalidateSelf()
        }
    }

    /**
     * Where [view], whose background this is, stands across the window: the part of the line's
     * gradient it takes. To call once laid out.
     */
    fun followPlaceOf(view: View) {
        val lLocation = IntArray(2)
        view.getLocationInWindow(lLocation)
        val lLeft = lLocation[0].toFloat()
        val lWidth = view.rootView.width.toFloat()
        if (lLeft != mSpanLeft || lWidth != mSpanWidth) {
            mSpanLeft = lLeft
            mSpanWidth = lWidth
            mDirty = true
            invalidateSelf()
        }
    }

    override fun onBoundsChange(bounds: Rect) {
        mDirty = true
    }

    private fun rebuild() {
        val lBounds = bounds
        // the halo reaches its width plus half the line's beyond the shape's edge
        val lInset = if (mGlowPx > 0f) mGlowPx + mOutlinePx / 2f else 0f
        mRect.set(lBounds.left + lInset, lBounds.top + lInset, lBounds.right - lInset, lBounds.bottom - lInset)
        mPath.reset()
        mPath.addRoundRect(mRect, cornersOf(0f), Path.Direction.CW)
        // the line inside the edge: a stroke is centred on its path
        val lHalf = mOutlinePx / 2f
        mInnerPath.reset()
        mInnerPath.addRoundRect(RectF(mRect.left + lHalf, mRect.top + lHalf, mRect.right - lHalf, mRect.bottom - lHalf),
            cornersOf(lHalf), Path.Direction.CW)

        if (mFillStart == mFillEnd) {
            mFillPaint.shader = null
            mFillPaint.color = mFillStart
        } else {
            mFillPaint.shader = LinearGradient(mRect.left, mRect.top, mRect.right, mRect.bottom,
                mFillStart, mFillEnd, Shader.TileMode.CLAMP)
        }
        if (mOutlinePx > 0f) {
            // x across the window = mSpanLeft + (x - bounds.left)
            val lSpan = if (mSpanWidth > 0f) mSpanWidth else lBounds.width().toFloat()
            val lStart = lBounds.left - mSpanLeft
            mOutlinePaint.shader = LinearGradient(lStart, 0f, lStart + lSpan, 0f, mOutlineColors, null,
                Shader.TileMode.CLAMP)
        }
        mDirty = false
    }

    private fun cornersOf(inset: Float): FloatArray {
        val lResult = FloatArray(8)
        for (i in 0 until 4) {
            val lRadius = max(0f, radii[i] - inset)
            lResult[i * 2] = lRadius
            lResult[i * 2 + 1] = lRadius
        }
        return lResult
    }

    override fun draw(canvas: Canvas) {
        if (mDirty) {
            rebuild()
        }
        if (mGlowPx > 0f) {
            // lines ever wider and fainter, centred on the edge: the fill covers their inner half
            mOutlinePaint.alpha = GLOW_ALPHA
            for (lStep in GLOW_STEPS downTo 1) {
                mOutlinePaint.strokeWidth = mOutlinePx + mGlowPx * 2f * lStep / GLOW_STEPS
                canvas.drawPath(mPath, mOutlinePaint)
            }
        }
        canvas.drawPath(mPath, mFillPaint)
        if (mOutlinePx > 0f) {
            mOutlinePaint.alpha = 255
            mOutlinePaint.strokeWidth = mOutlinePx
            canvas.drawPath(mInnerPath, mOutlinePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        mFillPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        mFillPaint.colorFilter = colorFilter
        mOutlinePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    private companion object {
        /** The halo: lines ever wider and fainter, as the keyboard's (Funcboard). */
        const val GLOW_STEPS = 4
        const val GLOW_ALPHA = 46
    }
}
