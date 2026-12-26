package dev.popcat19.thorutil.apps

import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan

// Purpose: Mark matched characters in an app or task label.
private const val HIGHLIGHT_COLOR = 0xFF60A5FA.toInt()

internal fun highlightLabel(label: String, indices: IntArray, highlightColor: Int = HIGHLIGHT_COLOR): CharSequence {
    if (indices.isEmpty() || label.isEmpty()) return label
    val span = SpannableString(label)
    var i = 0
    while (i < indices.size) {
        val start = indices[i]
        if (start !in label.indices) {
            i++
            continue
        }
        var end = start + 1
        while (i + 1 < indices.size && indices[i + 1] == end && end < label.length) {
            end++
            i++
        }
        span.setSpan(ForegroundColorSpan(highlightColor), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        i++
    }
    return span
}
