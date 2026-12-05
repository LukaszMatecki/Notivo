package com.lumatech.notivo.ui.common

import android.content.Context
import android.graphics.Rect
import android.util.AttributeSet
import androidx.core.widget.NestedScrollView

/**
 * Smart [NestedScrollView] for the note editor that prevents unwanted auto-scrolling
 * when focusing or tapping text fields whose active line/cursor is already visible on screen.
 */
class NotivoEditorScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : NestedScrollView(context, attrs, defStyleAttr) {

    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
        if (childCount == 0) return 0

        val viewportHeight = height - paddingTop - paddingBottom
        val screenTop = scrollY
        val screenBottom = screenTop + viewportHeight

        return when {
            // 1. If the top edge of the focused rect is visible inside the current viewport, do not scroll.
            rect.top in screenTop until screenBottom -> 0

            // 2. If the focused element is above the current viewport, scroll up so its top edge is visible.
            rect.top < screenTop -> rect.top - screenTop

            // 3. If the focused element is below the current viewport, scroll down just enough to bring its top edge into view.
            else -> rect.top - screenBottom + (36 * resources.displayMetrics.density).toInt()
        }
    }
}
