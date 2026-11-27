package com.lumatech.notivo.ui.common

import android.animation.Animator
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.view.View
import android.view.ViewAnimationUtils
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.HorizontalScrollView
import androidx.core.view.doOnPreDraw
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Shared Material-motion helpers for list/grid filter transitions, empty states, and chip pills.
 */
object NotivoAnimations {

    /**
     * Runs a smooth staggered entrance cascade across currently visible [RecyclerView] children.
     * Uses [targetAlphaProvider] so interrupted animations never capture a mid-fade `0f` alpha.
     */
    fun animateRecyclerCascade(
        recyclerView: RecyclerView,
        direction: Int = 0,
        targetAlphaProvider: (View) -> Float = { 1f }
    ) {
        if (!recyclerView.context.areAnimationsEnabled()) {
            resetRecyclerChildren(recyclerView, targetAlphaProvider)
            return
        }
        val density = recyclerView.resources.displayMetrics.density
        val startOffsetY = 16f * density
        val startOffsetX = direction.coerceIn(-1, 1) * 18f * density
        val interpolator = FastOutSlowInInterpolator()

        recyclerView.invalidate()
        recyclerView.doOnPreDraw {
            val childCount = recyclerView.childCount
            if (childCount == 0) return@doOnPreDraw

            val orderedChildren = (0 until childCount)
                .map { recyclerView.getChildAt(it) }
                .sortedWith(compareBy({ it.top }, { it.left }))

            orderedChildren.forEachIndexed { index, child ->
                child.animate().cancel()
                val targetAlpha = targetAlphaProvider(child)
                child.alpha = 0f
                child.translationY = startOffsetY
                child.translationX = startOffsetX
                child.scaleX = 0.96f
                child.scaleY = 0.96f

                child.animate()
                    .alpha(targetAlpha)
                    .translationY(0f)
                    .translationX(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay((index * 24L).coerceAtMost(150L))
                    .setDuration(260L)
                    .setInterpolator(interpolator)
                    .start()
            }
        }
    }

    /**
     * Cancels active transforms on visible [RecyclerView] children and restores resting values.
     */
    fun resetRecyclerChildren(
        recyclerView: RecyclerView,
        targetAlphaProvider: (View) -> Float = { 1f }
    ) {
        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i)
            child.animate().cancel()
            child.alpha = targetAlphaProvider(child)
            child.translationX = 0f
            child.translationY = 0f
            child.scaleX = 1f
            child.scaleY = 1f
        }
    }

    /**
     * Smoothly morphs a filter [Chip]'s background, text, and icon colors while applying a subtle
     * spring pop when selected.
     */
    fun animateChipStyle(
        chip: Chip,
        selected: Boolean,
        targetBgColor: Int,
        targetTextColor: Int,
        animate: Boolean,
        existingAnimator: ValueAnimator?,
        onAnimatorCreated: (ValueAnimator?) -> Unit
    ) {
        existingAnimator?.cancel()

        if (!animate || !chip.context.areAnimationsEnabled()) {
            chip.chipBackgroundColor = ColorStateList.valueOf(targetBgColor)
            chip.setTextColor(targetTextColor)
            if (chip.isChipIconVisible) {
                chip.chipIconTint = ColorStateList.valueOf(targetTextColor)
            }
            chip.scaleX = 1f
            chip.scaleY = 1f
            onAnimatorCreated(null)
            return
        }

        val startBg = chip.chipBackgroundColor?.defaultColor ?: targetBgColor
        val startText = chip.currentTextColor

        if (startBg != targetBgColor || startText != targetTextColor) {
            val evaluator = ArgbEvaluator()
            val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 220L
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { va ->
                    val f = va.animatedValue as Float
                    val bg = evaluator.evaluate(f, startBg, targetBgColor) as Int
                    val fg = evaluator.evaluate(f, startText, targetTextColor) as Int
                    chip.chipBackgroundColor = ColorStateList.valueOf(bg)
                    chip.setTextColor(fg)
                    if (chip.isChipIconVisible) {
                        chip.chipIconTint = ColorStateList.valueOf(fg)
                    }
                }
                start()
            }
            onAnimatorCreated(anim)
        } else {
            onAnimatorCreated(null)
        }

        if (selected) {
            chip.animate().cancel()
            chip.scaleX = 0.93f
            chip.scaleY = 0.93f
            chip.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260L)
                .setInterpolator(OvershootInterpolator(1.8f))
                .start()
        } else if (abs(chip.scaleX - 1f) > 0.001f) {
            chip.animate().cancel()
            chip.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150L)
                .start()
        }
    }

    /**
     * Smoothly centers [chip] horizontally inside [scrollView] when it is near or outside the
     * visible viewport edges.
     */
    fun scrollChipIntoCenter(scrollView: HorizontalScrollView, chip: View) {
        scrollView.post {
            if (scrollView.width <= 0 || chip.width <= 0) return@post
            val targetX = (chip.left - (scrollView.width - chip.width) / 2).coerceAtLeast(0)
            if (scrollView.context.areAnimationsEnabled()) {
                scrollView.smoothScrollTo(targetX, 0)
            } else {
                scrollView.scrollTo(targetX, 0)
            }
        }
    }

    /**
     * Expands [rootView] radially from window coordinates ([revealCenterX], [revealCenterY]) across
     * the full screen while softly fading in [contentViews].
     */
    fun playOriginCircularReveal(
        rootView: View,
        contentViews: List<View>,
        revealCenterX: Int,
        revealCenterY: Int,
        startRadius: Float,
        onAnimatorCreated: (Animator) -> Unit = {}
    ) {
        if (!rootView.context.areAnimationsEnabled()) return

        rootView.doOnPreDraw {
            if (!rootView.isAttachedToWindow || rootView.visibility != View.VISIBLE) {
                return@doOnPreDraw
            }
            val location = IntArray(2)
            rootView.getLocationInWindow(location)
            val localX = (revealCenterX - location[0]).coerceIn(0, rootView.width)
            val localY = (revealCenterY - location[1]).coerceIn(0, rootView.height)
            val maxDx = maxOf(localX, rootView.width - localX).toDouble()
            val maxDy = maxOf(localY, rootView.height - localY).toDouble()
            val endRadius = hypot(maxDx, maxDy).toFloat().coerceAtLeast(startRadius)

            val emphasizedInterpolator = PathInterpolator(0.05f, 0.7f, 0.1f, 1.0f)
            val reveal = ViewAnimationUtils.createCircularReveal(
                rootView,
                localX,
                localY,
                startRadius.coerceAtLeast(1f),
                endRadius
            ).apply {
                duration = 380L
                interpolator = emphasizedInterpolator
            }

            rootView.pivotX = localX.toFloat()
            rootView.pivotY = localY.toFloat()
            rootView.scaleX = 0.94f
            rootView.scaleY = 0.94f
            rootView.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(360L)
                .setInterpolator(emphasizedInterpolator)
                .start()

            contentViews.forEach { child ->
                child.animate().cancel()
                child.alpha = 0f
                child.animate()
                    .alpha(1f)
                    .setStartDelay(70L)
                    .setDuration(240L)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .start()
            }

            onAnimatorCreated(reveal)
            reveal.start()
        }
    }
}
