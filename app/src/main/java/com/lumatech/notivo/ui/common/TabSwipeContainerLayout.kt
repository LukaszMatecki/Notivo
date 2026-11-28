package com.lumatech.notivo.ui.common

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import androidx.recyclerview.widget.RecyclerView
import com.lumatech.notivo.R
import kotlin.math.abs

/**
 * Intercepts horizontal swipes across the top-level tabs while yielding to horizontally
 * scrollable chip strips and swipeable task rows.
 */
class TabSwipeContainerLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var isSwipeEnabled: () -> Boolean = { false }
    var currentTabIndexProvider: () -> Int = { 0 }
    var tabCountProvider: () -> Int = { 3 }
    var onSwipeToTab: (targetIndex: Int) -> Unit = {}

    private val density = resources.displayMetrics.density
    private val viewConfig = ViewConfiguration.get(context)
    private val touchSlop = viewConfig.scaledTouchSlop
    private val minFlingVelocity = viewConfig.scaledMinimumFlingVelocity.toFloat()
    private val maxEdgeOverscrollPx = 20f * density
    private val minSwipeDistancePx = 76f * density
    private val minFlingDistancePx = 28f * density

    private var downX = 0f
    private var downY = 0f
    private var isDraggingHorizontally = false
    private var shouldIgnoreGesture = false
    private var velocityTracker: VelocityTracker? = null

    private fun contentView(): View? = if (childCount > 0) getChildAt(0) else null

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                isDraggingHorizontally = false
                shouldIgnoreGesture = !isSwipeEnabled() || isTouchingExcludedChild(ev.x, ev.y)
                resetVelocityTracker()
                if (!shouldIgnoreGesture) {
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                if (shouldIgnoreGesture) return false
                velocityTracker?.addMovement(ev)

                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dy) > touchSlop && abs(dy) > abs(dx)) {
                    shouldIgnoreGesture = true
                    recycleVelocityTracker()
                    return false
                }
                if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.4f) {
                    if (hasScrollableHorizontalChildUnder(this, ev.x, ev.y, -dx.toInt())) {
                        shouldIgnoreGesture = true
                        recycleVelocityTracker()
                        return false
                    }
                    isDraggingHorizontally = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDraggingHorizontally = false
                shouldIgnoreGesture = false
                recycleVelocityTracker()
            }
        }
        return isDraggingHorizontally
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (shouldIgnoreGesture) return false
        velocityTracker?.addMovement(event)

        val content = contentView() ?: return false
        val currentIdx = currentTabIndexProvider()
        val tabCount = tabCountProvider()

        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val canMoveRightToPrev = currentIdx > 0 && dx > 0f
                val canMoveLeftToNext = currentIdx < tabCount - 1 && dx < 0f
                if (canMoveRightToPrev || canMoveLeftToNext) {
                    content.animate().cancel()
                    content.translationX = dx * 0.55f
                    val progress = (abs(dx) / width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    content.alpha = (1f - progress * 0.14f).coerceIn(0.86f, 1f)
                } else {
                    content.animate().cancel()
                    content.translationX = (dx * 0.14f)
                        .coerceIn(-maxEdgeOverscrollPx, maxEdgeOverscrollPx)
                    content.alpha = 1f
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val dx = event.x - downX
                val tracker = velocityTracker
                tracker?.computeCurrentVelocity(1000)
                val vx = tracker?.xVelocity ?: 0f
                recycleVelocityTracker()
                isDraggingHorizontally = false

                val swipeThreshold = minOf(width * 0.22f, minSwipeDistancePx)
                val isFlingLeft = vx < -minFlingVelocity && dx < -minFlingDistancePx
                val isFlingRight = vx > minFlingVelocity && dx > minFlingDistancePx
                val targetIndex = when {
                    (dx <= -swipeThreshold || isFlingLeft) && currentIdx < tabCount - 1 -> currentIdx + 1
                    (dx >= swipeThreshold || isFlingRight) && currentIdx > 0 -> currentIdx - 1
                    else -> currentIdx
                }

                if (targetIndex != currentIdx) {
                    onSwipeToTab(targetIndex)
                    content.animate().cancel()
                    content.animate()
                        .translationX(0f)
                        .alpha(1f)
                        .setDuration(300L)
                        .setInterpolator(DecelerateInterpolator(2.0f))
                        .start()
                } else {
                    springBackContent(content)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                isDraggingHorizontally = false
                recycleVelocityTracker()
                springBackContent(content)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        recycleVelocityTracker()
        super.onDetachedFromWindow()
    }

    private fun springBackContent(content: View) {
        if (!context.areAnimationsEnabled()) {
            content.translationX = 0f
            content.alpha = 1f
            return
        }
        content.animate().cancel()
        content.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
    }

    private fun isTouchingExcludedChild(x: Float, y: Float): Boolean {
        val tasksRv = findViewById<RecyclerView>(R.id.rvTasks) ?: return false
        if (!isPointInsideView(this, tasksRv, x, y)) return false
        val local = mapPointToChild(this, tasksRv, x, y)
        val child = tasksRv.findChildViewUnder(local[0], local[1]) ?: return false
        return child.findViewById<View>(R.id.taskCardRoot) != null
    }

    private fun hasScrollableHorizontalChildUnder(
        root: ViewGroup,
        x: Float,
        y: Float,
        direction: Int
    ): Boolean {
        for (i in root.childCount - 1 downTo 0) {
            val child = root.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            if (!isPointInsideView(this, child, x, y)) continue
            if (child is HorizontalScrollView && child.canScrollHorizontally(direction)) {
                return true
            }
            if (child is ViewGroup && hasScrollableHorizontalChildUnder(child, x, y, direction)) {
                return true
            }
        }
        return false
    }

    private fun isPointInsideView(ancestor: ViewGroup, target: View, x: Float, y: Float): Boolean {
        if (!target.isShown) return false
        val local = mapPointToChild(ancestor, target, x, y)
        return local[0] >= 0f && local[0] <= target.width &&
            local[1] >= 0f && local[1] <= target.height
    }

    private fun mapPointToChild(ancestor: ViewGroup, target: View, x: Float, y: Float): FloatArray {
        var offsetX = 0f
        var offsetY = 0f
        var current: View? = target
        while (current != null && current !== ancestor) {
            offsetX += current.left - current.scrollX + current.translationX
            offsetY += current.top - current.scrollY + current.translationY
            current = current.parent as? View
        }
        return floatArrayOf(x - offsetX, y - offsetY)
    }

    private fun resetVelocityTracker() {
        recycleVelocityTracker()
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
