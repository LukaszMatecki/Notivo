package com.lumatech.notivo.ui.common

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewAnimationUtils
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.doOnPreDraw
import com.lumatech.notivo.R
import com.lumatech.notivo.domain.model.ThemeMode
import com.lumatech.notivo.util.NoteColorPalette
import kotlin.math.hypot

/**
 * Coordinates a seamless Telegram-style Circular Reveal when switching between Light and Dark themes.
 * Captures the pre-recreate window snapshot cleanly and reveals the recreated Activity radially.
 */
object ThemeTransitionController {

    private const val REVEAL_DURATION_MS = 650L
    private const val SNAPSHOT_TTL_MS = 1500L

    private data class PendingReveal(
        val token: Long,
        val bitmap: Bitmap,
        val centerX: Int,
        val centerY: Int,
        val createdAtElapsedMs: Long
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var nextToken = 0L
    private var pendingReveal: PendingReveal? = null

    /**
     * Captures the current window snapshot if [targetMode] changes effective dark/light state
     * and animations are enabled. Suppresses OS relaunch flicker for the upcoming recreate.
     */
    fun prepareReveal(
        activity: Activity,
        anchorView: View?,
        targetMode: ThemeMode
    ): Boolean {
        if (!activity.areAnimationsEnabled()) {
            clear()
            return false
        }
        if (!wouldNightModeDiffer(activity, targetMode)) {
            clear()
            return false
        }

        val decorView = activity.window?.decorView ?: return false
        if (decorView.width <= 0 || decorView.height <= 0) return false

        val snapshot = runCatching {
            Bitmap.createBitmap(decorView.width, decorView.height, Bitmap.Config.ARGB_8888).also { bmp ->
                decorView.draw(Canvas(bmp))
            }
        }.getOrNull() ?: return false

        val (cx, cy) = resolveWindowCenter(decorView, anchorView)
        clear()
        val token = ++nextToken
        pendingReveal = PendingReveal(
            token = token,
            bitmap = snapshot,
            centerX = cx,
            centerY = cy,
            createdAtElapsedMs = SystemClock.elapsedRealtime()
        )
        activity.window?.setWindowAnimations(R.style.Notivo_WindowAnimation_ThemeReveal)
        mainHandler.postDelayed({ clearToken(token) }, SNAPSHOT_TTL_MS)
        return true
    }

    /** Returns true if a non-expired reveal snapshot is queued for an incoming recreated Activity. */
    fun hasFreshReveal(): Boolean {
        val current = pendingReveal ?: return false
        val age = SystemClock.elapsedRealtime() - current.createdAtElapsedMs
        if (age > SNAPSHOT_TTL_MS || current.bitmap.isRecycled) {
            clear()
            return false
        }
        return true
    }

    /**
     * Attaches the captured previous-theme snapshot underneath [contentRoot] and radially expands
     * the new theme outward from the stored origin. Returns a cleanup lambda for `onDestroy()`.
     */
    fun attachRevealIfPending(
        activity: Activity,
        contentRoot: View
    ): (() -> Unit)? {
        val revealData = consumeFresh() ?: return null
        if (!activity.areAnimationsEnabled()) {
            recycleSafely(revealData.bitmap)
            return null
        }

        val decorGroup = activity.window?.decorView as? ViewGroup
        if (decorGroup == null) {
            recycleSafely(revealData.bitmap)
            return null
        }

        activity.window?.setWindowAnimations(R.style.Notivo_WindowAnimation_ThemeReveal)
        val revealTarget = decorGroup.getChildAt(0) ?: contentRoot

        val oldOverlayView = ImageView(activity).apply {
            setImageBitmap(revealData.bitmap)
            scaleType = ImageView.ScaleType.FIT_XY
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        decorGroup.addView(
            oldOverlayView,
            0,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        var animator: Animator? = null
        var cleaned = false
        val cleanup = {
            if (!cleaned) {
                cleaned = true
                animator?.cancel()
                animator = null
                decorGroup.removeView(oldOverlayView)
                oldOverlayView.setImageDrawable(null)
                recycleSafely(revealData.bitmap)
                activity.window?.setWindowAnimations(0)
            }
        }

        revealTarget.doOnPreDraw {
            if (cleaned || !revealTarget.isAttachedToWindow || revealTarget.width <= 0 || revealTarget.height <= 0) {
                cleanup()
                return@doOnPreDraw
            }
            val location = IntArray(2)
            revealTarget.getLocationInWindow(location)
            val localX = (revealData.centerX - location[0]).coerceIn(0, revealTarget.width)
            val localY = (revealData.centerY - location[1]).coerceIn(0, revealTarget.height)
            val maxDx = maxOf(localX, revealTarget.width - localX).toDouble()
            val maxDy = maxOf(localY, revealTarget.height - localY).toDouble()
            val endRadius = hypot(maxDx, maxDy).toFloat().coerceAtLeast(1f)

            val created = runCatching {
                ViewAnimationUtils.createCircularReveal(
                    revealTarget,
                    localX,
                    localY,
                    1f,
                    endRadius
                ).apply {
                    duration = REVEAL_DURATION_MS
                    interpolator = PathInterpolator(0.32f, 0f, 0.16f, 1f)
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) = cleanup()
                        override fun onAnimationCancel(animation: Animator) = cleanup()
                    })
                }
            }.getOrNull()

            if (created == null) {
                cleanup()
            } else {
                animator = created
                created.start()
            }
        }

        return cleanup
    }

    /** Clears and recycles any queued theme reveal snapshot. */
    fun clear() {
        val current = pendingReveal
        pendingReveal = null
        if (current != null) {
            recycleSafely(current.bitmap)
        }
    }

    internal fun wouldNightModeDiffer(context: Context, targetMode: ThemeMode): Boolean {
        val currentlyDark = NoteColorPalette.isDarkThemeActive(context)
        val targetDark = when (targetMode) {
            ThemeMode.DARK -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> {
                val sysNight = Resources.getSystem().configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                when (sysNight) {
                    Configuration.UI_MODE_NIGHT_YES -> true
                    Configuration.UI_MODE_NIGHT_NO -> false
                    else -> return true
                }
            }
        }
        return targetDark != currentlyDark
    }

    private fun resolveWindowCenter(decorView: View, anchorView: View?): Pair<Int, Int> {
        if (anchorView != null && anchorView.isAttachedToWindow && anchorView.width > 0 && anchorView.height > 0) {
            val loc = IntArray(2)
            anchorView.getLocationInWindow(loc)
            return (loc[0] + anchorView.width / 2) to (loc[1] + anchorView.height / 2)
        }
        return (decorView.width / 2) to (decorView.height / 2)
    }

    private fun consumeFresh(): PendingReveal? {
        val current = pendingReveal ?: return null
        pendingReveal = null
        val age = SystemClock.elapsedRealtime() - current.createdAtElapsedMs
        if (age > SNAPSHOT_TTL_MS || current.bitmap.isRecycled) {
            recycleSafely(current.bitmap)
            return null
        }
        return current
    }

    private fun clearToken(token: Long) {
        val current = pendingReveal ?: return
        if (current.token == token) {
            clear()
        }
    }

    private fun recycleSafely(bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
