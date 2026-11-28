package com.lumatech.notivo.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.HorizontalScrollView
import androidx.core.animation.doOnCancel
import androidx.core.animation.doOnEnd
import androidx.recyclerview.widget.RecyclerView
import com.lumatech.notivo.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Horizontal multi-page container that lays out all top-level tabs side by side and tracks
 * finger movement 1:1 with continuous velocity-matched glide physics and hardware-layered pages.
 */
class TabSwipeContainerLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ViewGroup(context, attrs, defStyleAttr) {

    var isSwipeEnabled: () -> Boolean = { false }
    var currentTabIndexProvider: () -> Int = { 0 }
    var tabCountProvider: () -> Int = { 3 }
    var onSwipeToTab: (targetIndex: Int) -> Unit = {}
    var onTabSettled: (settledIndex: Int) -> Unit = {}

    private val density = resources.displayMetrics.density
    private val viewConfig = ViewConfiguration.get(context)
    private val touchSlop = viewConfig.scaledTouchSlop
    private val flingVelocityThreshold = maxOf(
        viewConfig.scaledMinimumFlingVelocity.toFloat(),
        MIN_FLING_VELOCITY_DP * density
    )
    private val maxFlingVelocity = viewConfig.scaledMaximumFlingVelocity.toFloat()
    private val minFlingDistancePx = MIN_FLING_DISTANCE_DP * density
    private val maxEdgeOverscrollPx = MAX_OVERSCROLL_DP * density
    private val linearInterpolator = LinearInterpolator()
    private val tabTapInterpolator = PathInterpolator(0.28f, 0f, 0.12f, 1f)

    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var lastTouchX = 0f
    private var scrollOffsetPx = 0f
    private var dragStartTabIndex = 0
    private var lastDragDeltaX = 0f
    private var recentDirectionDx = 0f
    private var isPointerDown = false
    private var isDraggingHorizontally = false
    private var shouldIgnoreGesture = false
    private var velocityTracker: VelocityTracker? = null
    private var scrollAnimator: ValueAnimator? = null

    init {
        clipChildren = true
        clipToPadding = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val defaultWidth = getDefaultSize(suggestedMinimumWidth, widthMeasureSpec)
        val defaultHeight = getDefaultSize(suggestedMinimumHeight, heightMeasureSpec)
        setMeasuredDimension(defaultWidth, defaultHeight)

        val childWidthSpec = MeasureSpec.makeMeasureSpec(defaultWidth, MeasureSpec.EXACTLY)
        val childHeightSpec = MeasureSpec.makeMeasureSpec(defaultHeight, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.visibility != GONE) {
                child.measure(childWidthSpec, childHeightSpec)
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw && oldw > 0 && w > 0) {
            scrollAnimator?.cancel()
            scrollAnimator = null
            setPagesHardwareLayerEnabled(false)
            applyScrollPosition(targetScrollXForTab(currentTabIndexProvider()).toFloat())
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val pageWidth = r - l
        val pageHeight = b - t
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val childLeft = i * pageWidth
            child.layout(childLeft, 0, childLeft + pageWidth, pageHeight)
        }
        if (!isPointerDown && !isDraggingHorizontally && scrollAnimator?.isRunning != true && pageWidth > 0) {
            val desiredScrollX = targetScrollXForTab(currentTabIndexProvider())
            if (scrollX != desiredScrollX || scrollOffsetPx != desiredScrollX.toFloat()) {
                applyScrollPosition(desiredScrollX.toFloat())
            }
        }
    }

    /**
     * Moves cleanly to [index], either animating along the continuous strip or snapping at once.
     */
    fun setCurrentTab(index: Int, smooth: Boolean = true) {
        val target = index.coerceIn(0, maxTabIndex())
        if (width <= 0) {
            scrollAnimator?.cancel()
            scrollAnimator = null
            setPagesHardwareLayerEnabled(false)
            onTabSettled(target)
            return
        }
        val targetScrollX = targetScrollXForTab(target)
        if (!smooth || !context.areAnimationsEnabled()) {
            scrollAnimator?.cancel()
            scrollAnimator = null
            setPagesHardwareLayerEnabled(false)
            applyScrollPosition(targetScrollX.toFloat())
            onTabSettled(target)
            return
        }
        animateScrollTo(
            targetScrollX = targetScrollX.toFloat(),
            targetIndex = target,
            velocityPxPerSec = 0f,
            matchFingerVelocity = false
        )
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = ev.getPointerId(0)
                downX = ev.x
                downY = ev.y
                lastTouchX = ev.x
                lastDragDeltaX = 0f
                recentDirectionDx = 0f
                isPointerDown = true
                isDraggingHorizontally = false
                val isAtTabRest = scrollAnimator?.isRunning != true && !isOffsetFromCurrentTab()
                shouldIgnoreGesture = !isSwipeEnabled() ||
                    (isAtTabRest && isTouchingExcludedChild(ev.x, ev.y))
                recycleVelocityTracker()
                if (!shouldIgnoreGesture) {
                    if (scrollAnimator?.isRunning == true) {
                        scrollAnimator?.cancel()
                        scrollAnimator = null
                    }
                    dragStartTabIndex = currentTabIndexProvider().coerceIn(0, maxTabIndex())
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
                }
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                onSecondaryPointerDown(ev)
            }

            MotionEvent.ACTION_POINTER_UP -> {
                onSecondaryPointerUp(ev)
            }

            MotionEvent.ACTION_MOVE -> {
                if (shouldIgnoreGesture) return false
                val pointerIndex = resolveActivePointerIndex(ev) ?: return false
                val x = ev.getX(pointerIndex)
                val y = ev.getY(pointerIndex)
                velocityTracker?.addMovement(ev)

                val dx = x - downX
                val dy = y - downY
                if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) {
                    shouldIgnoreGesture = true
                    recycleVelocityTracker()
                    settleBackIfOffset()
                    return false
                }
                if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                    if (hasScrollableHorizontalChildUnder(this, x, y, -dx.toInt())) {
                        shouldIgnoreGesture = true
                        recycleVelocityTracker()
                        settleBackIfOffset()
                        return false
                    }
                    startHorizontalDrag(x, dx)
                    return true
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isPointerDown = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                if (!isDraggingHorizontally) {
                    settleBackIfOffset()
                }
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

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPointerDown = true
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                onSecondaryPointerDown(event)
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                onSecondaryPointerUp(event)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val pointerIndex = resolveActivePointerIndex(event) ?: return true
                val x = event.getX(pointerIndex)
                val y = event.getY(pointerIndex)
                if (!isDraggingHorizontally) {
                    val dx = x - downX
                    val dy = y - downY
                    if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) {
                        shouldIgnoreGesture = true
                        isPointerDown = false
                        recycleVelocityTracker()
                        settleBackIfOffset()
                        return false
                    }
                    if (abs(dx) <= touchSlop) return true
                    startHorizontalDrag(x, dx)
                } else {
                    val stepDx = x - lastTouchX
                    lastTouchX = x
                    applyDragStep(stepDx)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                isPointerDown = false
                val tracker = velocityTracker
                tracker?.computeCurrentVelocity(1000, maxFlingVelocity)
                val vx = if (tracker != null && activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    tracker.getXVelocity(activePointerId)
                } else {
                    tracker?.xVelocity ?: 0f
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID
                recycleVelocityTracker()

                if (isDraggingHorizontally) {
                    isDraggingHorizontally = false
                    finishDragWithSettle(vx)
                } else {
                    settleBackIfOffset()
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                isPointerDown = false
                isDraggingHorizontally = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                recycleVelocityTracker()
                val currentIdx = currentTabIndexProvider().coerceIn(0, maxTabIndex())
                animateScrollTo(
                    targetScrollX = targetScrollXForTab(currentIdx).toFloat(),
                    targetIndex = currentIdx,
                    velocityPxPerSec = 0f,
                    matchFingerVelocity = false
                )
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        scrollAnimator?.cancel()
        scrollAnimator = null
        setPagesHardwareLayerEnabled(false)
        recycleVelocityTracker()
        super.onDetachedFromWindow()
    }

    private fun startHorizontalDrag(currentX: Float, dxSinceDown: Float) {
        isDraggingHorizontally = true
        parent?.requestDisallowInterceptTouchEvent(true)
        setPagesHardwareLayerEnabled(true)
        val initialDelta = dxSinceDown - if (dxSinceDown > 0f) touchSlop else -touchSlop
        lastTouchX = currentX
        lastDragDeltaX = 0f
        recentDirectionDx = initialDelta
        applyDragStep(initialDelta)
    }

    private fun applyDragStep(stepDx: Float) {
        lastDragDeltaX += stepDx
        if (abs(stepDx) >= 2f * density) {
            recentDirectionDx = stepDx
        }
        val pageWidth = width.coerceAtLeast(1)
        val maxScroll = (maxTabIndex() * pageWidth).toFloat()
        val current = scrollOffsetPx
        val next = when {
            current < 0f && stepDx > 0f -> current - stepDx * OVERSCROLL_DAMPING
            current > maxScroll && stepDx < 0f -> current - stepDx * OVERSCROLL_DAMPING
            else -> {
                val raw = current - stepDx
                when {
                    raw < 0f -> raw * OVERSCROLL_DAMPING
                    raw > maxScroll -> maxScroll + (raw - maxScroll) * OVERSCROLL_DAMPING
                    else -> raw
                }
            }
        }.coerceIn(-maxEdgeOverscrollPx, maxScroll + maxEdgeOverscrollPx)
        applyScrollPosition(next)
    }

    private fun finishDragWithSettle(velocityX: Float) {
        val pageWidth = width.coerceAtLeast(1)
        val tabMax = maxTabIndex()
        val currentIdx = currentTabIndexProvider().coerceIn(0, tabMax)
        val baseIndex = dragStartTabIndex.coerceIn(0, tabMax)
        val deltaFromBase = scrollOffsetPx - baseIndex * pageWidth

        val isFling = abs(velocityX) >= flingVelocityThreshold &&
            abs(lastDragDeltaX) >= minFlingDistancePx

        val targetIndex = when {
            isFling && velocityX < 0f && recentDirectionDx <= 0f -> {
                if (lastDragDeltaX < 0f && baseIndex < tabMax) baseIndex + 1 else baseIndex
            }
            isFling && velocityX > 0f && recentDirectionDx >= 0f -> {
                if (lastDragDeltaX > 0f && baseIndex > 0) baseIndex - 1 else baseIndex
            }
            childCount <= 1 -> when {
                -lastDragDeltaX >= pageWidth * SWIPE_COMMIT_FRACTION && baseIndex < tabMax ->
                    baseIndex + 1
                lastDragDeltaX >= pageWidth * SWIPE_COMMIT_FRACTION && baseIndex > 0 ->
                    baseIndex - 1
                else -> baseIndex
            }
            deltaFromBase >= pageWidth * SWIPE_COMMIT_FRACTION &&
                lastDragDeltaX < 0f && baseIndex < tabMax ->
                baseIndex + 1
            -deltaFromBase >= pageWidth * SWIPE_COMMIT_FRACTION &&
                lastDragDeltaX > 0f && baseIndex > 0 ->
                baseIndex - 1
            else -> baseIndex
        }

        if (targetIndex != currentIdx) {
            onSwipeToTab(targetIndex)
        }
        val settleX = targetScrollXForTab(targetIndex).toFloat()
        if (!context.areAnimationsEnabled()) {
            applyScrollPosition(settleX)
            setPagesHardwareLayerEnabled(false)
            onTabSettled(targetIndex)
        } else {
            animateScrollTo(
                targetScrollX = settleX,
                targetIndex = targetIndex,
                velocityPxPerSec = velocityX,
                matchFingerVelocity = true
            )
        }
    }

    private fun settleBackIfOffset() {
        val pageWidth = width
        if (pageWidth <= 0) return
        val currentIdx = currentTabIndexProvider().coerceIn(0, maxTabIndex())
        val expectedX = targetScrollXForTab(currentIdx).toFloat()
        if (abs(scrollOffsetPx - expectedX) > 0.5f && scrollAnimator?.isRunning != true) {
            if (!context.areAnimationsEnabled()) {
                applyScrollPosition(expectedX)
                setPagesHardwareLayerEnabled(false)
                onTabSettled(currentIdx)
            } else {
                animateScrollTo(
                    targetScrollX = expectedX,
                    targetIndex = currentIdx,
                    velocityPxPerSec = 0f,
                    matchFingerVelocity = true
                )
            }
        } else if (scrollAnimator?.isRunning != true) {
            setPagesHardwareLayerEnabled(false)
        }
    }

    private fun animateScrollTo(
        targetScrollX: Float,
        targetIndex: Int,
        velocityPxPerSec: Float,
        matchFingerVelocity: Boolean
    ) {
        val startX = scrollOffsetPx
        scrollAnimator?.cancel()
        val dx = targetScrollX - startX
        if (abs(dx) < 0.5f) {
            scrollAnimator = null
            applyScrollPosition(targetScrollX)
            setPagesHardwareLayerEnabled(false)
            onTabSettled(targetIndex)
            return
        }

        setPagesHardwareLayerEnabled(true)
        val pageWidth = width.coerceAtLeast(1)
        val distancePages = abs(dx) / pageWidth

        var canceled = false
        if (matchFingerVelocity) {
            val scrollVelocity = -velocityPxPerSec
            val alignedVelocity = if (dx * scrollVelocity > 0f) abs(scrollVelocity) else 0f
            val durationSec = if (alignedVelocity >= flingVelocityThreshold) {
                ((2.1f * abs(dx)) / alignedVelocity).coerceIn(0.22f, 0.42f)
            } else {
                (0.24f + 0.10f * distancePages.coerceAtMost(1.5f)).coerceIn(0.24f, 0.38f)
            }
            val durationMs = (durationSec * 1000f).roundToInt().toLong()
            val s0 = ((alignedVelocity * durationSec) / abs(dx)).coerceIn(0f, 2.95f)

            scrollAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = durationMs
                interpolator = linearInterpolator
                addUpdateListener { anim ->
                    val t = anim.animatedValue as Float
                    val t2 = t * t
                    val t3 = t2 * t
                    val progress = (s0 - 2f) * t3 + (3f - 2f * s0) * t2 + s0 * t
                    applyScrollPosition(startX + dx * progress)
                }
                doOnCancel { canceled = true }
                doOnEnd {
                    scrollAnimator = null
                    if (!canceled) {
                        applyScrollPosition(targetScrollX)
                        setPagesHardwareLayerEnabled(false)
                        onTabSettled(targetIndex)
                    }
                }
                start()
            }
        } else {
            val durationMs = (300f + 90f * (distancePages - 1f).coerceAtLeast(0f))
                .roundToInt()
                .toLong()
                .coerceIn(300L, 420L)
            scrollAnimator = ValueAnimator.ofFloat(startX, targetScrollX).apply {
                duration = durationMs
                interpolator = tabTapInterpolator
                addUpdateListener { anim ->
                    applyScrollPosition(anim.animatedValue as Float)
                }
                doOnCancel { canceled = true }
                doOnEnd {
                    scrollAnimator = null
                    if (!canceled) {
                        applyScrollPosition(targetScrollX)
                        setPagesHardwareLayerEnabled(false)
                        onTabSettled(targetIndex)
                    }
                }
                start()
            }
        }
    }

    private fun applyScrollPosition(offsetPx: Float) {
        scrollOffsetPx = offsetPx
        val intX = offsetPx.roundToInt()
        if (scrollX != intX) {
            scrollTo(intX, 0)
        }
        val subpixel = intX - offsetPx
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.translationX != subpixel) {
                child.translationX = subpixel
            }
        }
    }

    private fun setPagesHardwareLayerEnabled(enabled: Boolean) {
        if (enabled && !isHardwareAccelerated) return
        val targetLayer = if (enabled) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            if (child.layerType != targetLayer) {
                child.setLayerType(targetLayer, null)
            }
        }
    }

    private fun isOffsetFromCurrentTab(): Boolean {
        if (width <= 0) return false
        val currentIdx = currentTabIndexProvider().coerceIn(0, maxTabIndex())
        return abs(scrollOffsetPx - targetScrollXForTab(currentIdx)) > 1f
    }

    private fun resolveActivePointerIndex(ev: MotionEvent): Int? {
        if (activePointerId == MotionEvent.INVALID_POINTER_ID) return null
        val index = ev.findPointerIndex(activePointerId)
        return if (index >= 0) index else null
    }

    private fun onSecondaryPointerDown(ev: MotionEvent) {
        val index = ev.actionIndex
        activePointerId = ev.getPointerId(index)
        lastTouchX = ev.getX(index)
        if (!isDraggingHorizontally) {
            downX = lastTouchX
            downY = ev.getY(index)
        }
        velocityTracker?.clear()
        velocityTracker?.addMovement(ev)
    }

    private fun onSecondaryPointerUp(ev: MotionEvent) {
        val pointerIndex = ev.actionIndex
        val pointerId = ev.getPointerId(pointerIndex)
        if (pointerId == activePointerId) {
            val newIndex = if (pointerIndex == 0) 1 else 0
            if (newIndex < ev.pointerCount) {
                activePointerId = ev.getPointerId(newIndex)
                lastTouchX = ev.getX(newIndex)
                if (!isDraggingHorizontally) {
                    downX = lastTouchX
                    downY = ev.getY(newIndex)
                }
                velocityTracker?.clear()
                velocityTracker?.addMovement(ev)
            } else {
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
    }

    private fun targetScrollXForTab(tabIndex: Int): Int {
        if (width <= 0) return 0
        val effectiveIndex = if (childCount <= 1) 0 else tabIndex.coerceIn(0, childCount - 1)
        return effectiveIndex * width
    }

    private fun maxTabIndex(): Int = (maxOf(childCount, tabCountProvider()) - 1).coerceAtLeast(0)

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
            if (child.visibility != VISIBLE) continue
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
        var offsetX = -ancestor.scrollX.toFloat()
        var offsetY = -ancestor.scrollY.toFloat()
        var current: View? = target
        while (current != null && current !== ancestor) {
            offsetX += current.left - current.scrollX + current.translationX
            offsetY += current.top - current.scrollY + current.translationY
            current = current.parent as? View
        }
        return floatArrayOf(x - offsetX, y - offsetY)
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    companion object {
        private const val MIN_FLING_VELOCITY_DP = 320f
        private const val MIN_FLING_DISTANCE_DP = 24f
        private const val MAX_OVERSCROLL_DP = 36f
        private const val OVERSCROLL_DAMPING = 0.22f
        private const val SWIPE_COMMIT_FRACTION = 0.28f
    }
}
