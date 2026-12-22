package boolgasoft.driss.ui.view

import android.content.Context
import android.util.AttributeSet
import android.widget.LinearLayout
import boolgasoft.driss.R
import boolgasoft.driss.ui.SkinShape
import boolgasoft.driss.ui.skinColor
import boolgasoft.driss.ui.skinDimension

/**
 * A banner of the main screen (layout, update, network): drawn as the touchpad, whose room it
 * takes, with its fill, corners and line.
 */
class BannerLayout @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private val mShape = run {
        val lTop = context.skinDimension(R.attr.drissTouchpadCorner)
        val lBottom = context.skinDimension(R.attr.drissTouchpadBottomCorner)
        SkinShape(context, floatArrayOf(lTop, lTop, lBottom, lBottom)).apply {
            setFill(context.skinColor(R.attr.drissTouchpad), context.skinColor(R.attr.drissTouchpadEnd))
        }
    }

    init {
        background = mShape
        // the layout's padding, from the inside of the line and its halo, not from the edge
        val lInset = mShape.insetPx.toInt()
        setPadding(paddingLeft + lInset, paddingTop + lInset, paddingRight + lInset, paddingBottom + lInset)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        mShape.followPlaceOf(this)
    }
}
