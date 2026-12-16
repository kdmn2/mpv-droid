package dev.kdmn.mpvdroid

import android.content.Context
import android.util.AttributeSet
import android.view.FocusFinder
import android.view.View
import android.widget.FrameLayout

/**
 * Container for a menu drawn over other focusable views. D-pad focus stays
 * inside it: moving past the first or last item does nothing instead of
 * landing on whatever is underneath.
 */
class FocusTrapLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

    override fun focusSearch(focused: View?, direction: Int): View? =
        FocusFinder.getInstance().findNextFocus(this, focused, direction) ?: focused
}
