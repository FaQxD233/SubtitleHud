package com.faqxd.subhud.player

import android.graphics.Paint
import android.util.TypedValue
import android.view.View
import android.widget.TextView
import com.faqxd.subhud.R
import kotlin.math.roundToInt

/**
 * A subtitle drawn in video-caption style (layout/subtitle_box.xml under
 * [root]): the same over other apps and in the launch page's preview.
 * The outline and the fill are two text views with identical layout, so
 * they line up exactly; the outline one strokes the glyphs.
 */
class SubtitleStyle(root: View) {

    /** The box behind the text, which the opacity setting applies to. */
    val box: View = root.findViewById(R.id.subtitleBox)
    private val outline: TextView = root.findViewById(R.id.subtitleOutline)
    private val text: TextView = root.findViewById(R.id.subtitleText)

    init {
        outline.paint.style = Paint.Style.STROKE
        outline.paint.strokeJoin = Paint.Join.ROUND
    }

    fun setText(content: CharSequence) {
        outline.text = content
        text.text = content
    }

    /** Text [sizeSp] large, on a box [opacity] (0..1) opaque. */
    fun apply(sizeSp: Int, opacity: Float) {
        outline.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.toFloat())
        outline.paint.strokeWidth = outline.textSize * OUTLINE_WIDTH_RATIO
        outline.invalidate()
        box.background?.mutate()?.alpha = (opacity.coerceIn(0f, 1f) * 255).roundToInt()
    }

    private companion object {
        /** Stroke width relative to the text size; half of it shows around the glyphs. */
        const val OUTLINE_WIDTH_RATIO = 0.12f
    }
}
