package com.tyraen.voicekeyboard.feature.recognition

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import kotlin.math.roundToInt

/**
 * Bottom sheet container capped at a fraction of the screen. When the content is taller
 * than the cap, the flexible draft viewport shrinks first so the primary controls stay visible.
 */
internal class RecognitionSheetLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    var maxHeightFraction: Float = 0.4f
    var flexibleChildId: Int = View.NO_ID
    var flexibleMinHeight: Int = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val cap = (resources.displayMetrics.heightPixels * maxHeightFraction).roundToInt()
        val parentLimit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            cap
        } else {
            minOf(cap, MeasureSpec.getSize(heightMeasureSpec))
        }
        val exactWidth = MeasureSpec.makeMeasureSpec(widthSize, MeasureSpec.EXACTLY)
        val flexible = findViewById<View>(flexibleChildId)
        val params = flexible?.layoutParams
        // A previous shrink must not stick when the draft card is measured again later.
        if (params != null && params.height != LayoutParams.WRAP_CONTENT) {
            params.height = LayoutParams.WRAP_CONTENT
            flexible.layoutParams = params
        }
        // First learn the natural height, then trim the draft viewport only if the sheet is too tall.
        super.onMeasure(exactWidth, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        if (measuredHeight > parentLimit && flexible != null && params != null) {
            val overflow = measuredHeight - parentLimit
            val reduced = (flexible.measuredHeight - overflow).coerceAtLeast(flexibleMinHeight)
            if (reduced < flexible.measuredHeight) {
                params.height = reduced
                flexible.layoutParams = params
            }
        }
        if (measuredHeight > parentLimit) {
            super.onMeasure(exactWidth, MeasureSpec.makeMeasureSpec(parentLimit, MeasureSpec.AT_MOST))
        }
    }
}
