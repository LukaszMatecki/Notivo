package com.lumatech.notivo.ui.common

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import androidx.core.animation.doOnEnd
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Coordinates pull-down / scroll-up reveal and scroll-down / close-tap hiding for a collapsible
 * search bar anchored above a [RecyclerView] and its empty-state container.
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
    private val density = searchContainer.resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(searchContainer.context).scaledTouchSlop
    private val pullRevealThresholdPx = 26f * density
    private val pullHideThresholdPx = 32f * density
    private val scrollRevealThresholdPx = 28f * density
    private val scrollHideThresholdPx = 32f * density
    private val maxPullOffsetPx = 10f * density

    private val targetHeightPx: Int
    private val targetTopMarginPx: Int

    private var expandAnimator: ValueAnimator? = null
    private var revealProgress: Float
    private var isSearchVisible: Boolean

    private var upScrollAccum = 0f
    private var downScrollAccum = 0f

    // Shared touch state for pull-down detection on RecyclerView and empty container
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var pullAnchorY: Float? = null
    private var isVerticalDrag = false
    private var gestureHandled = false
    private var trackingEmptyTouch = false

    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
            if (rv.scrollState == RecyclerView.SCROLL_STATE_IDLE) return

            if (dy < 0) {
                downScrollAccum = 0f
                upScrollAccum += -dy
                if (!isSearchVisible && upScrollAccum >= scrollRevealThresholdPx) {
                    upScrollAccum = 0f
                    show(animate = true)
                }
            } else if (dy > 0) {
                upScrollAccum = 0f
                downScrollAccum += dy
                if (isSearchVisible && downScrollAccum >= scrollHideThresholdPx && canAutoHide()) {
                    downScrollAccum = 0f
                    hide(animate = true)
                }
            }
        }

        override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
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
                springResetPullTarget(recyclerView)
                pullAnchorY = null
                isVerticalDrag = false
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
        searchContainer.pivotY = 0f

        expandAnimator = ValueAnimator.ofFloat(revealProgress, 1f).apply {
            duration = 250L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                applyProgress(anim.animatedValue as Float)
            }
            doOnEnd {
                expandAnimator = null
                if (isSearchVisible) {
                    applyProgress(1f)
                }
            }
            start()
        }
    }

    fun hide(animate: Boolean = true) {
        if (!searchInput.text.isNullOrBlank()) return
        if (!isSearchVisible && revealProgress <= 0f && expandAnimator == null) return
        isSearchVisible = false

        if (searchInput.hasFocus()) {
            searchInput.clearFocus()
            searchInput.hideKeyboard()
        }

        expandAnimator?.cancel()

        if (!animate || !searchContainer.context.areAnimationsEnabled()) {
            revealProgress = 0f
            searchContainer.visibility = View.GONE
            restoreTargetLayoutParams()
            return
        }

        searchContainer.pivotY = 0f
        expandAnimator = ValueAnimator.ofFloat(revealProgress, 0f).apply {
            duration = 200L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                applyProgress(anim.animatedValue as Float)
            }
            doOnEnd {
                expandAnimator = null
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
        if (lp != null) {
            lp.height = (targetHeightPx * clamped).roundToInt()
            lp.topMargin = (targetTopMarginPx * clamped).roundToInt()
            searchContainer.layoutParams = lp
        }
        searchContainer.alpha = ((clamped - 0.12f) / 0.88f).coerceIn(0f, 1f)
        searchContainer.scaleY = 0.90f + 0.10f * clamped
    }

    private fun restoreTargetLayoutParams() {
        val lp = searchContainer.layoutParams as? ViewGroup.MarginLayoutParams
        if (lp != null) {
            lp.height = targetHeightPx
            lp.topMargin = targetTopMarginPx
            searchContainer.layoutParams = lp
        }
        searchContainer.alpha = 1f
        searchContainer.scaleY = 1f
    }

    private fun canAutoHide(): Boolean = searchInput.text.isNullOrBlank()

    private fun springResetPullTarget(target: View) {
        if (target.translationY == 0f) return
        if (target.context.areAnimationsEnabled()) {
            target.animate()
                .translationY(0f)
                .setDuration(180L)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        } else {
            target.translationY = 0f
        }
    }

    private fun handleTouchEvent(event: MotionEvent, pullTarget: View, allowScrollCheck: Boolean) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                downX = event.rawX
                downY = event.rawY
                val atTop = !allowScrollCheck || !recyclerView.canScrollVertically(-1)
                pullAnchorY = if (atTop) downY + touchSlop else null
                isVerticalDrag = false
                gestureHandled = false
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

                if (!isSearchVisible && dy > 0f && atTop) {
                    val anchor = pullAnchorY ?: event.rawY.also { pullAnchorY = it }
                    val pullDelta = event.rawY - anchor
                    if (pullDelta > 0f) {
                        if (pullTarget.context.areAnimationsEnabled()) {
                            pullTarget.animate().cancel()
                            pullTarget.translationY = (pullDelta * 0.24f).coerceAtMost(maxPullOffsetPx)
                        }
                        if (pullDelta >= pullRevealThresholdPx) {
                            gestureHandled = true
                            pullAnchorY = null
                            springResetPullTarget(pullTarget)
                            pullTarget.performHapticSafe(HapticFeedbackConstants.KEYBOARD_TAP)
                            show(animate = true)
                        }
                    }
                } else if (isSearchVisible && canAutoHide() && dy < -pullHideThresholdPx && atBottom) {
                    gestureHandled = true
                    pullAnchorY = null
                    springResetPullTarget(pullTarget)
                    hide(animate = true)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                springResetPullTarget(pullTarget)
                activePointerId = MotionEvent.INVALID_POINTER_ID
                pullAnchorY = null
                isVerticalDrag = false
                gestureHandled = false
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
