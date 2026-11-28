package com.lumatech.notivo.ui.common

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.lumatech.notivo.databinding.ItemFabActionBinding
import com.lumatech.notivo.databinding.ViewExpandableFabBinding

/**
 * Expandable floating action button supporting context-specific mini-actions (e.g., New Note / New Folder).
 */
class ExpandableFabView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    data class FabAction(
        @param:StringRes val labelRes: Int,
        @param:DrawableRes val iconRes: Int,
        val onClickWithAnchor: ((View) -> Unit)? = null,
        val onClick: () -> Unit = {}
    )

    private val binding: ViewExpandableFabBinding =
        ViewExpandableFabBinding.inflate(LayoutInflater.from(context), this)

    private var actions: List<FabAction> = emptyList()
    private val actionRows = mutableListOf<View>()
    var isExpanded: Boolean = false
        private set

    init {
        binding.fabPrimary.outlineProvider = null
        binding.fabPrimary.elevation = 0f
        binding.fabPrimary.compatElevation = 0f
        binding.fabPrimary.stateListAnimator = null
        binding.fabPrimary.setOnClickListener {
            if (actions.size <= 1) {
                it.performHapticSafe(HapticFeedbackConstants.CONTEXT_CLICK)
                val single = actions.firstOrNull()
                single?.onClickWithAnchor?.invoke(it) ?: single?.onClick?.invoke()
            } else {
                toggle()
            }
        }
        binding.fabScrim.setOnClickListener {
            collapse()
        }
    }

    fun setActions(newActions: List<FabAction>) {
        if (isExpanded) collapse(immediate = true)
        actions = newActions
        actionRows.clear()
        binding.fabActionsList.removeAllViews()

        val inflater = LayoutInflater.from(context)
        newActions.forEach { action ->
            val rowBinding = ItemFabActionBinding.inflate(inflater, binding.fabActionsList, false)
            rowBinding.miniFabLabel.setText(action.labelRes)
            rowBinding.miniFabButton.setImageResource(action.iconRes)
            rowBinding.miniFabButton.contentDescription = context.getString(action.labelRes)
            rowBinding.miniFabButton.outlineProvider = null
            rowBinding.miniFabButton.elevation = 0f
            rowBinding.miniFabButton.compatElevation = 0f
            rowBinding.miniFabButton.stateListAnimator = null

            val clickHandler = OnClickListener { v ->
                v.performHapticSafe(HapticFeedbackConstants.CONTEXT_CLICK)
                action.onClickWithAnchor?.invoke(rowBinding.miniFabButton) ?: action.onClick()
                collapse()
            }
            rowBinding.miniFabButton.setOnClickListener(clickHandler)
            rowBinding.miniFabLabelCard.setOnClickListener(clickHandler)

            binding.fabActionsList.addView(rowBinding.root)
            actionRows.add(rowBinding.root)
        }
    }

    fun setBottomMargin(bottomPx: Int) {
        val params = binding.fabMenuContainer.layoutParams as? LayoutParams ?: return
        if (params.bottomMargin != bottomPx) {
            params.bottomMargin = bottomPx
            binding.fabMenuContainer.layoutParams = params
        }
    }

    fun toggle() {
        if (isExpanded) collapse() else expand()
    }

    fun expand() {
        if (isExpanded || actions.size <= 1) return
        isExpanded = true
        binding.fabPrimary.performHapticSafe(HapticFeedbackConstants.CONTEXT_CLICK)

        val animated = context.areAnimationsEnabled()
        binding.fabScrim.visibility = View.VISIBLE
        binding.fabActionsList.visibility = View.VISIBLE

        if (!animated) {
            binding.fabScrim.alpha = 1f
            binding.fabPrimary.rotation = 45f
            actionRows.forEach { row ->
                row.alpha = 1f
                row.translationY = 0f
                row.scaleX = 1f
                row.scaleY = 1f
            }
            return
        }

        val smoothFabCurve = PathInterpolator(0.28f, 0f, 0.12f, 1f)
        binding.fabScrim.animate()
            .alpha(1f)
            .setDuration(280L)
            .setInterpolator(smoothFabCurve)
            .start()

        binding.fabPrimary.animate()
            .rotation(45f)
            .setDuration(240L)
            .setInterpolator(smoothFabCurve)
            .start()

        actionRows.reversed().forEachIndexed { index, row ->
            row.alpha = 0f
            row.translationY = 24f
            row.scaleX = 0.88f
            row.scaleY = 0.88f
            row.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(index * 55L)
                .setDuration(300L)
                .setInterpolator(OvershootInterpolator(1.08f))
                .start()
        }
    }

    fun collapse(immediate: Boolean = false) {
        if (!isExpanded) return
        isExpanded = false

        if (immediate || !context.areAnimationsEnabled()) {
            binding.fabScrim.alpha = 0f
            binding.fabScrim.visibility = View.GONE
            binding.fabActionsList.visibility = View.GONE
            binding.fabPrimary.rotation = 0f
            return
        }

        val smoothFabCurve = PathInterpolator(0.28f, 0f, 0.12f, 1f)
        binding.fabPrimary.animate()
            .rotation(0f)
            .setDuration(240L)
            .setInterpolator(smoothFabCurve)
            .start()

        binding.fabScrim.animate()
            .alpha(0f)
            .setDuration(260L)
            .setInterpolator(smoothFabCurve)
            .withEndAction {
                if (!isExpanded) {
                    binding.fabScrim.visibility = View.GONE
                }
            }
            .start()

        actionRows.forEach { row ->
            row.animate()
                .alpha(0f)
                .translationY(16f)
                .setDuration(220L)
                .setInterpolator(smoothFabCurve)
                .withEndAction {
                    if (!isExpanded) {
                        binding.fabActionsList.visibility = View.GONE
                    }
                }
                .start()
        }
    }
}
