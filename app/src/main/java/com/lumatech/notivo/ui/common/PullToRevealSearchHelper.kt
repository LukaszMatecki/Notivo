package com.lumatech.notivo.ui.common

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.ImageButton
import androidx.core.animation.doOnEnd
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Coordinates interactive pull-down reveal/collapse and scroll-triggered expand/collapse for a
 * collapsible search bar anchored above a [RecyclerView] and its empty-state container without
 * layout jitter while a finger is held down.
 */
class PullToRevealSearchHelper(
    private val searchContainer: View,
    private val searchInput: EditText,
    private val clearButton: ImageButton,
    private val recyclerView: RecyclerView,
    private val emptyView: View,
    private val rootContainer: View? = null,
    private val aboveAnchorView: View? = null
) {
    private enum class DragMode {
        NONE,
        PULL_TO_REVEAL,
        PULL_TO_HIDE
    }

    private enum class ScrollAction {
        SHOW,
        HIDE
    }

    private val density = searchContainer.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(searchContainer.context).scaledTouchSlop
    private val pullRevealDistancePx = 56f * density
    private val pullHideDistancePx = 56f * density
    private val scrollRevealThresholdPx = 24f * density
    private val scrollHideThresholdPx = 28f * density
    private val smoothInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    private val targetHeightPx: Int
    private val targetTopMarginPx: Int

    private var expandAnimator: ValueAnimator? = null
    private var revealProgress: Float
    private var isSearchVisible: Boolean

    private var upScrollAccum = 0f
    private var downScrollAccum = 0f
    private var suppressScrollAccumUntilMs = 0L

    // Shared touch state for pull-down/up detection on RecyclerView and empty container
    private var isPointerDown = false
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var atTopOnDown = false
    private var atBottomOnDown = false
    private var pullStartRawY = 0f
    private var pullStartProgress = 0f
    private var activeDragMode = DragMode.NONE
    private var isVerticalDrag = false
    private var gestureHandled = false
    private var trackingEmptyTouch = false
    private var didTriggerPullHaptic = false
    private var pendingScrollAction: ScrollAction? = null

    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
            if (rv.scrollState == RecyclerView.SCROLL_STATE_IDLE) return
            if (expandAnimator?.isRunning == true ||
                activeDragMode != DragMode.NONE ||
                SystemClock.uptimeMillis() < suppressScrollAccumUntilMs
            ) {
                return
            }

            if (dy < 0) {
                downScrollAccum = 0f
                upScrollAccum += -dy
                if (pendingScrollAction == ScrollAction.HIDE) {
                    pendingScrollAction = null
                }
                if (!isSearchVisible && upScrollAccum >= scrollRevealThresholdPx) {
                    upScrollAccum = 0f
                    if (isPointerDown) {
                        pendingScrollAction = ScrollAction.SHOW
                    } else {
                        show(animate = true)
                    }
                }
            } else if (dy > 0) {
                upScrollAccum = 0f
                downScrollAccum += dy
                if (pendingScrollAction == ScrollAction.SHOW) {
                    pendingScrollAction = null
                }
                if (isSearchVisible && canAutoHide() && downScrollAccum >= scrollHideThresholdPx) {
                    downScrollAccum = 0f
                    if (isPointerDown) {
                        pendingScrollAction = ScrollAction.HIDE
                    } else {
                        hide(animate = true)
                    }
                }
            }
        }

        override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
            if (newState == RecyclerView.SCROLL_STATE_SETTLING ||
                newState == RecyclerView.SCROLL_STATE_IDLE
            ) {
                if (!isPointerDown) {
                    consumePendingScrollAction()
                }
            }
            if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                upScrollAccum = 0f
                downScrollAccum = 0f
            }
        }
    }

    private val itemTouchListener = object : RecyclerView.OnItemTouchListener {
        override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
            handleTouchEvent(e, pullTarget = rv, allowScrollCheck = true)
            return false
        }

        override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) = Unit

        override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
            if (disallowIntercept) {
                resetTouchTracking(settlePull = true)
                gestureHandled = true
            }
        }
    }

    init {
        val lp = searchContainer.layoutParams as? ViewGroup.MarginLayoutParams
        targetHeightPx = lp?.height?.takeIf { it > 0 } ?: (50f * density).roundToInt()
        targetTopMarginPx = lp?.topMargin?.takeIf { it > 0 } ?: (14f * density).roundToInt()

        isSearchVisible = searchContainer.visibility == View.VISIBLE
        revealProgress = if (isSearchVisible) 1f else 0f

        updateClearButtonState()
        attachListeners()
    }

    /**
     * Ensures the search bar is visible immediately if an active query already exists (e.g. after
     * returning from another screen or restoring state).
     */
    fun syncWithQuery(hasQuery: Boolean) {
        if (hasQuery && !isSearchVisible) {
            show(animate = false)
        }
        updateClearButtonState()
    }

    fun onTextChanged(text: String) {
        if (text.isNotEmpty() && !isSearchVisible) {
            show(animate = false)
        }
        updateClearButtonState()
    }

    fun show(animate: Boolean = true) {
        if (isSearchVisible && revealProgress >= 1f && expandAnimator == null) return
        isSearchVisible = true
        pendingScrollAction = null
        updateClearButtonState()

        expandAnimator?.cancel()

        if (!animate || !searchContainer.context.areAnimationsEnabled()) {
            applyProgress(1f)
            searchContainer.visibility = View.VISIBLE
            return
        }

        if (searchContainer.visibility != View.VISIBLE) {
            applyProgress(revealProgress)
            searchContainer.visibility = View.VISIBLE
        }

        val remainingFraction = (1f - revealProgress).coerceIn(0.15f, 1f)
        val durationMs = (280f * remainingFraction).roundToInt().toLong().coerceAtLeast(140L)
        suppressScrollAccumUntilMs = SystemClock.uptimeMillis() + durationMs + 100L

        expandAnimator = ValueAnimator.ofFloat(revealProgress, 1f).apply {
            duration = durationMs
            interpolator = smoothInterpolator
            addUpdateListener { anim ->
                applyProgress(anim.animatedValue as Float)
            }
            doOnEnd {
                expandAnimator = null
                suppressScrollAccumUntilMs = SystemClock.uptimeMillis() + 80L
                if (isSearchVisible) {
                    applyProgress(1f)
                }
            }
            start()
        }
    }

    fun hide(animate: Boolean = true) {
        if (!searchInput.text.isNullOrBlank()) return
        if (!isSearchVisible &&
            revealProgress <= 0f &&
            expandAnimator == null &&
            searchContainer.visibility == View.GONE
        ) {
            return
        }
        isSearchVisible = false
        pendingScrollAction = null

        if (searchInput.hasFocus()) {
            searchInput.clearFocus()
            searchInput.hideKeyboard()
        }

        expandAnimator?.cancel()

        if (!animate || !searchContainer.context.areAnimationsEnabled() || revealProgress <= 0f) {
            revealProgress = 0f
            searchContainer.visibility = View.GONE
            restoreTargetLayoutParams()
            return
        }

        val remainingFraction = revealProgress.coerceIn(0.15f, 1f)
        val durationMs = (250f * remainingFraction).roundToInt().toLong().coerceAtLeast(130L)
        suppressScrollAccumUntilMs = SystemClock.uptimeMillis() + durationMs + 100L

        expandAnimator = ValueAnimator.ofFloat(revealProgress, 0f).apply {
            duration = durationMs
            interpolator = smoothInterpolator
            addUpdateListener { anim ->
                applyProgress(anim.animatedValue as Float)
            }
            doOnEnd {
                expandAnimator = null
                suppressScrollAccumUntilMs = SystemClock.uptimeMillis() + 80L
                if (!isSearchVisible) {
                    searchContainer.visibility = View.GONE
                    restoreTargetLayoutParams()
                }
            }
            start()
        }
    }

    fun detach() {
        expandAnimator?.cancel()
        expandAnimator = null
        recyclerView.removeOnScrollListener(scrollListener)
        recyclerView.removeOnItemTouchListener(itemTouchListener)
        emptyView.setOnTouchListener(null)
        rootContainer?.setOnTouchListener(null)
        clearButton.setOnClickListener(null)
    }

    private fun updateClearButtonState() {
        clearButton.visibility = View.VISIBLE
        val hasText = !searchInput.text.isNullOrEmpty()
        clearButton.alpha = if (hasText) 1f else 0.55f
        clearButton.contentDescription = searchContainer.context.getString(
            if (hasText) com.lumatech.notivo.R.string.action_clear_search
            else com.lumatech.notivo.R.string.action_close
        )
    }

    private fun applyProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        revealProgress = clamped
        val lp = searchContainer.layoutParams as? ViewGroup.MarginLayoutParams
        val nextHeight = (targetHeightPx * clamped).roundToInt()
        if (lp != null) {
            val nextTopMargin = (targetTopMarginPx * clamped).roundToInt()
            if (lp.height != nextHeight || lp.topMargin != nextTopMargin) {
                lp.height = nextHeight
                lp.topMargin = nextTopMargin
                searchContainer.layoutParams = lp
            }
        }
        searchContainer.pivotX = searchContainer.width / 2f
        searchContainer.pivotY = if (lp != null) nextHeight.toFloat() else searchContainer.height.toFloat()
        searchContainer.alpha = ((clamped - 0.08f) / 0.92f).coerceIn(0f, 1f)
        searchContainer.scaleX = 0.96f + 0.04f * clamped
        searchContainer.scaleY = 0.86f + 0.14f * clamped
        searchContainer.translationY = (1f - clamped) * (10f * density)

        val childAlpha = ((clamped - 0.22f) / 0.78f).coerceIn(0f, 1f)
        if (searchContainer is ViewGroup) {
            for (i in 0 until searchContainer.childCount) {
                searchContainer.getChildAt(i).alpha = childAlpha
            }
        }
    }

    private fun restoreTargetLayoutParams() {
        val lp = searchContainer.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp != null) {
            lp.height = targetHeightPx
            lp.topMargin = targetTopMarginPx
            searchContainer.layoutParams = lp
        }
        searchContainer.alpha = 1f
        searchContainer.scaleX = 1f
        searchContainer.scaleY = 1f
        searchContainer.translationY = 0f
        if (searchContainer is ViewGroup) {
            for (i in 0 until searchContainer.childCount) {
                searchContainer.getChildAt(i).alpha = 1f
            }
        }
    }

    private fun canAutoHide(): Boolean = searchInput.text.isNullOrBlank()

    private fun consumePendingScrollAction() {
        val action = pendingScrollAction ?: return
        pendingScrollAction = null
        when (action) {
            ScrollAction.SHOW -> show(animate = true)
            ScrollAction.HIDE -> hide(animate = true)
        }
    }

    private fun settleInteractivePull() {
        val mode = activeDragMode
        activeDragMode = DragMode.NONE
        when (mode) {
            DragMode.PULL_TO_REVEAL -> {
                if (revealProgress >= 0.38f) {
                    show(animate = true)
                } else {
                    hide(animate = true)
                }
            }
            DragMode.PULL_TO_HIDE -> {
                if (revealProgress <= 0.62f) {
                    hide(animate = true)
                } else {
                    show(animate = true)
                }
            }
            DragMode.NONE -> Unit
        }
    }

    private fun resetTouchTracking(settlePull: Boolean) {
        if (settlePull) {
            settleInteractivePull()
        } else {
            activeDragMode = DragMode.NONE
        }
        isPointerDown = false
        activePointerId = MotionEvent.INVALID_POINTER_ID
        isVerticalDrag = false
        gestureHandled = false
        didTriggerPullHaptic = false
    }

    private fun handleTouchEvent(event: MotionEvent, pullTarget: View, allowScrollCheck: Boolean) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPointerDown = true
                activePointerId = event.getPointerId(0)
                downX = event.rawX
                downY = event.rawY
                atTopOnDown = !allowScrollCheck || !recyclerView.canScrollVertically(-1)
                atBottomOnDown = !allowScrollCheck || !recyclerView.canScrollVertically(1)
                activeDragMode = DragMode.NONE
                isVerticalDrag = false
                gestureHandled = false
                didTriggerPullHaptic = revealProgress >= 1f
                pendingScrollAction = null
                upScrollAccum = 0f
                downScrollAccum = 0f
            }

            MotionEvent.ACTION_MOVE -> {
                if (gestureHandled) return
                val dx = event.rawX - downX
                val dy = event.rawY - downY

                if (!isVerticalDrag) {
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.15f) {
                        isVerticalDrag = true
                    } else if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                        gestureHandled = true
                        return
                    } else {
                        return
                    }
                }

                val atTop = !allowScrollCheck || !recyclerView.canScrollVertically(-1)
                val atBottom = !allowScrollCheck || !recyclerView.canScrollVertically(1)

                if (activeDragMode == DragMode.NONE) {
                    if (atTop && dy > 0f && (!isSearchVisible || revealProgress < 1f)) {
                        expandAnimator?.cancel()
                        expandAnimator = null
                        activeDragMode = DragMode.PULL_TO_REVEAL
                        pullStartProgress = revealProgress
                        pullStartRawY = if (atTopOnDown) downY + touchSlop else event.rawY
                        pendingScrollAction = null
                    } else if (atBottom && dy < 0f && canAutoHide() && (isSearchVisible || revealProgress > 0f)) {
                        expandAnimator?.cancel()
                        expandAnimator = null
                        activeDragMode = DragMode.PULL_TO_HIDE
                        pullStartProgress = revealProgress
                        pullStartRawY = if (atBottomOnDown) downY - touchSlop else event.rawY
                        pendingScrollAction = null
                    }
                }

                when (activeDragMode) {
                    DragMode.PULL_TO_REVEAL -> {
                        val pullDelta = (event.rawY - pullStartRawY).coerceAtLeast(0f)
                        val nextProgress = (pullStartProgress + pullDelta / pullRevealDistancePx)
                            .coerceIn(0f, 1f)
                        suppressScrollAccumUntilMs = SystemClock.uptimeMillis() + 120L
                        if (searchContainer.visibility != View.VISIBLE) {
                            searchContainer.visibility = View.VISIBLE
                        }
                        applyProgress(nextProgress)
                        if (nextProgress >= 1f) {
                            isSearchVisible = true
                            updateClearButtonState()
                            if (!didTriggerPullHaptic) {
                                didTriggerPullHaptic = true
                                pullTarget.performHapticSafe(HapticFeedbackConstants.KEYBOARD_TAP)
                            }
                        }
                    }

                    DragMode.PULL_TO_HIDE -> {
                        val pushDelta = (pullStartRawY - event.rawY).coerceAtLeast(0f)
                        val nextProgress = (pullStartProgress - pushDelta / pullHideDistancePx)
                            .coerceIn(0f, 1f)
                        suppressScrollAccumUntilMs = SystemClock.uptimeMillis() + 120L
                        applyProgress(nextProgress)
                        if (nextProgress <= 0f) {
                            isSearchVisible = false
                        }
                    }

                    DragMode.NONE -> Unit
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val hadPullMode = activeDragMode != DragMode.NONE
                resetTouchTracking(settlePull = true)
                if (!hadPullMode) {
                    consumePendingScrollAction()
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachListeners() {
        recyclerView.addOnScrollListener(scrollListener)
        recyclerView.addOnItemTouchListener(itemTouchListener)

        emptyView.setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                trackingEmptyTouch = true
            }
            handleTouchEvent(event, pullTarget = view, allowScrollCheck = false)
            val keepHandling = trackingEmptyTouch
            if (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                trackingEmptyTouch = false
            }
            keepHandling
        }

        rootContainer?.setOnTouchListener { _, event ->
            val minActiveY = aboveAnchorView?.bottom ?: emptyView.top
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (recyclerView.visibility == View.VISIBLE || event.y < minActiveY) {
                    trackingEmptyTouch = false
                    return@setOnTouchListener false
                }
                trackingEmptyTouch = true
            } else if (!trackingEmptyTouch) {
                return@setOnTouchListener false
            }

            handleTouchEvent(event, pullTarget = emptyView, allowScrollCheck = false)
            if (event.actionMasked == MotionEvent.ACTION_UP ||
                event.actionMasked == MotionEvent.ACTION_CANCEL
            ) {
                trackingEmptyTouch = false
            }
            true
        }

        clearButton.setOnClickListener {
            if (!searchInput.text.isNullOrEmpty()) {
                searchInput.setText("")
                searchInput.requestFocus()
            } else {
                hide(animate = true)
            }
        }
    }
}
