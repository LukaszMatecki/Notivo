package com.lumatech.notivo.ui.common

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.StrikethroughSpan
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.annotation.IdRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.lumatech.notivo.NotivoApplication
import com.lumatech.notivo.R
import com.lumatech.notivo.di.ServiceLocator
import com.lumatech.notivo.domain.model.TaskPriority
import com.lumatech.notivo.util.BulletListHelper
import com.lumatech.notivo.util.NoteColorPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Provides access to the application-level [ServiceLocator] from any Fragment.
 */
val Fragment.serviceLocator: ServiceLocator
    get() = (requireActivity().application as NotivoApplication).serviceLocator

/**
 * Lifecycle-aware Flow collection active only while the Fragment's view is STARTED.
 */
inline fun <T> Fragment.collectWithLifecycle(
    flow: Flow<T>,
    crossinline onCollect: suspend (T) -> Unit
) {
    viewLifecycleOwner.lifecycleScope.launch {
        viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            flow.collect { value -> onCollect(value) }
        }
    }
}

const val ARG_REVEAL_CENTER_X = "revealCenterX"
const val ARG_REVEAL_CENTER_Y = "revealCenterY"
const val ARG_REVEAL_START_RADIUS = "revealStartRadius"

fun Bundle.putRevealOrigin(anchor: View?): Bundle = apply {
    if (anchor != null && anchor.isAttachedToWindow && anchor.width > 0 && anchor.height > 0) {
        val location = IntArray(2)
        anchor.getLocationInWindow(location)
        putInt(ARG_REVEAL_CENTER_X, location[0] + anchor.width / 2)
        putInt(ARG_REVEAL_CENTER_Y, location[1] + anchor.height / 2)
        putFloat(ARG_REVEAL_START_RADIUS, minOf(anchor.width, anchor.height) / 2f)
    }
}

/**
 * Navigates only if the Fragment is currently attached and at a different destination,
 * preventing duplicate-tap IllegalArgumentException crashes in NavController.
 */
fun Fragment.navigateSafely(
    @IdRes destinationId: Int,
    args: Bundle? = null,
    useRevealTransition: Boolean = false
) {
    if (!isAdded) return
    val navController = runCatching { findNavController() }.getOrNull() ?: return
    if (navController.currentDestination?.id != destinationId) {
        val options = if (requireContext().areAnimationsEnabled()) {
            val builder = NavOptions.Builder()
            if (useRevealTransition) {
                builder
                    .setEnterAnim(R.anim.notivo_reveal_enter_hold)
                    .setExitAnim(R.anim.notivo_reveal_exit_bg)
                    .setPopEnterAnim(R.anim.notivo_reveal_pop_enter_bg)
                    .setPopExitAnim(R.anim.notivo_reveal_pop_exit)
            } else {
                builder
                    .setEnterAnim(R.anim.notivo_enter)
                    .setExitAnim(R.anim.notivo_exit)
                    .setPopEnterAnim(R.anim.notivo_pop_enter)
                    .setPopExitAnim(R.anim.notivo_pop_exit)
            }
            builder.build()
        } else {
            null
        }
        runCatching { navController.navigate(destinationId, args, options) }
    }
}

/**
 * Opens [SettingsFragment] with a circular reveal anchored at [anchor] and a subtle rotation on
 * the settings icon, collapsing back toward the top-right corner when popped.
 */
fun Fragment.openSettingsScreen(anchor: View? = null) {
    if (!isAdded) return
    val navController = runCatching { findNavController() }.getOrNull() ?: return
    if (navController.currentDestination?.id == R.id.settingsFragment) return

    val hasRevealOrigin = anchor != null &&
        anchor.isAttachedToWindow &&
        anchor.width > 0 &&
        anchor.height > 0
    val animationsEnabled = requireContext().areAnimationsEnabled()

    if (hasRevealOrigin && animationsEnabled) {
        anchor.performHapticSafe(HapticFeedbackConstants.KEYBOARD_TAP)
        anchor.animate().cancel()
        anchor.rotation = 0f
        anchor.animate()
            .rotationBy(60f)
            .setDuration(440L)
            .setInterpolator(PathInterpolator(0.28f, 0f, 0.12f, 1f))
            .start()
    }

    val args = if (hasRevealOrigin) Bundle().putRevealOrigin(anchor) else null
    val options = if (animationsEnabled) {
        NavOptions.Builder()
            .setEnterAnim(
                if (hasRevealOrigin) R.anim.notivo_settings_enter_hold else R.anim.notivo_settings_enter
            )
            .setExitAnim(R.anim.notivo_settings_exit_bg)
            .setPopEnterAnim(R.anim.notivo_settings_pop_enter_bg)
            .setPopExitAnim(R.anim.notivo_settings_pop_exit)
            .build()
    } else {
        null
    }
    runCatching { navController.navigate(R.id.settingsFragment, args, options) }
}

fun View.performHapticSafe(feedbackConstant: Int = HapticFeedbackConstants.KEYBOARD_TAP) {
    performHapticFeedback(feedbackConstant)
}

fun View.performConfirmHaptic() {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.CONFIRM
    } else {
        HapticFeedbackConstants.KEYBOARD_TAP
    }
    performHapticFeedback(constant)
}

fun View.performRejectHaptic() {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.REJECT
    } else {
        HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(constant)
}

fun View.hideKeyboard() {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.hideSoftInputFromWindow(windowToken, 0)
}

fun Context.areAnimationsEnabled(): Boolean {
    val scale = Settings.Global.getFloat(
        contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    return scale > 0f
}

/**
 * Formats bullet lists (`• `) and legacy checklist markers (`- [ ]` / `- [x]`) into styled
 * note card previews.
 */
object NoteContentFormatter {
    fun formatPreview(rawContent: String, @ColorInt completedColor: Int): CharSequence {
        val lines = rawContent.lines()
        val builder = SpannableStringBuilder()
        lines.forEachIndexed { index, line ->
            val trimmed = line.trimStart()
            val start = builder.length
            val parsedBullet = BulletListHelper.parseLine(line)
            when {
                parsedBullet.hasBullet -> {
                    val indentLevel = (parsedBullet.indentSpaces / BulletListHelper.INDENT_UNIT.length)
                        .coerceAtMost(3)
                    val firstMargin = indentLevel * 18
                    val restMargin = firstMargin + 16
                    builder.append("${BulletListHelper.BULLET_PREFIX}${parsedBullet.body}")
                    builder.setSpan(
                        LeadingMarginSpan.Standard(firstMargin, restMargin),
                        start,
                        builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                trimmed.startsWith("- [x] ", ignoreCase = true) -> {
                    val itemText = trimmed.drop(6)
                    builder.append("☑ ").append(itemText)
                    builder.setSpan(
                        StrikethroughSpan(),
                        start + 2,
                        builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                    builder.setSpan(
                        ForegroundColorSpan(completedColor),
                        start,
                        builder.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
                trimmed.startsWith("- [ ] ") -> {
                    val itemText = trimmed.drop(6)
                    builder.append("☐ ").append(itemText)
                }
                else -> builder.append(line)
            }
            if (index < lines.lastIndex) {
                builder.append('\n')
            }
        }
        return builder
    }
}

fun TextView.setStrikethrough(enabled: Boolean) {
    paintFlags = if (enabled) {
        paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
    } else {
        paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
    }
}

@ColorRes
fun TaskPriority.colorRes(): Int = when (this) {
    TaskPriority.HIGH -> R.color.priority_high
    TaskPriority.MEDIUM -> R.color.priority_medium
    TaskPriority.LOW -> R.color.priority_low
}

/**
 * Configures a flat circular color swatch without drop shadows or border strokes by default.
 */
fun ImageView.styleColorSwatch(
    @ColorInt fillColor: Int,
    @ColorInt strokeColor: Int = Color.TRANSPARENT,
    strokeWidthDp: Float = 0f
) {
    val density = resources.displayMetrics.density
    background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
        if (strokeWidthDp > 0f && strokeColor != Color.TRANSPARENT) {
            setStroke((strokeWidthDp * density).toInt().coerceAtLeast(1), strokeColor)
        }
    }
    elevation = 0f
}

/**
 * Configures a [BottomSheetDialog] with clipped 28dp rounded corners, expanded initial state,
 * smooth dismiss animation, and system navigation bar light/dark icon matching.
 */
fun BottomSheetDialog.applyNotivoSheetStyle(@Suppress("UNUSED_PARAMETER") contentView: View) {
    dismissWithAnimation = true
    window?.let { win ->
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val isLightBg = !NoteColorPalette.isDarkThemeActive(context)
        val controller = WindowCompat.getInsetsController(win, win.decorView)
        controller.isAppearanceLightStatusBars = isLightBg
        controller.isAppearanceLightNavigationBars = isLightBg
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            win.isNavigationBarContrastEnforced = false
        }
    }

    val configureSheet = {
        findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
            sheet.clipToOutline = true
            (sheet.background as? com.google.android.material.shape.MaterialShapeDrawable)?.let {
                it.strokeWidth = 0f
            }
            BottomSheetBehavior.from(sheet).apply {
                skipCollapsed = true
                isFitToContents = true
                state = BottomSheetBehavior.STATE_EXPANDED
            }
        }
    }
    if (isShowing) {
        configureSheet()
    } else {
        setOnShowListener { configureSheet() }
    }
}

fun BottomSheetDialogFragment.applyNotivoSheetStyle(contentView: View) {
    (dialog as? BottomSheetDialog)?.applyNotivoSheetStyle(contentView)
}
