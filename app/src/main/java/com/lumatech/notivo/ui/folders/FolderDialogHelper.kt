package com.lumatech.notivo.ui.folders

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.DialogFolderEditorBinding
import com.lumatech.notivo.domain.model.Folder
import com.lumatech.notivo.ui.common.applyNotivoSheetStyle
import com.lumatech.notivo.ui.common.performConfirmHaptic
import com.lumatech.notivo.ui.common.styleColorSwatch
import com.lumatech.notivo.util.Constants

/**
 * Shared rounded bottom-sheet helper for creating or editing folders across screens.
 */
object FolderDialogHelper {

    fun show(
        context: Context,
        existingFolder: Folder? = null,
        onSave: (name: String, colorHex: String, isPrivate: Boolean) -> Unit
    ) {
        val dialog = BottomSheetDialog(context)
        val sheetBinding = DialogFolderEditorBinding.inflate(LayoutInflater.from(context))
        val initialColor = existingFolder?.colorHex ?: Constants.FOLDER_COLORS.first().hex
        var selectedColorHex = initialColor

        val titleRes = if (existingFolder == null) R.string.folder_new else R.string.folder_edit
        sheetBinding.tvFolderSheetTitle.setText(titleRes)

        if (existingFolder != null) {
            sheetBinding.etFolderName.setText(existingFolder.name)
            sheetBinding.switchFolderPrivate.isChecked = existingFolder.isPrivate
        }

        val swatchViews = mutableListOf<Triple<String, Int, ImageView>>()
        val density = context.resources.displayMetrics.density
        val sizePx = (40 * density).toInt()
        val paddingPx = (9 * density).toInt()

        Constants.FOLDER_COLORS.forEach { option ->
            val fillColor = Color.parseColor(option.hex)
            val cell = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            }
            val swatch = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER)
                styleColorSwatch(fillColor)
                setImageResource(R.drawable.ic_check)
                imageTintList = ColorStateList.valueOf(Color.WHITE)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = option.name
                setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
            }
            cell.addView(swatch)
            swatchViews.add(Triple(option.hex, fillColor, swatch))
            sheetBinding.folderColorsContainer.addView(cell)
        }

        fun refreshSwatches() {
            swatchViews.forEach { (hex, fillColor, view) ->
                val isSelected = hex.equals(selectedColorHex, ignoreCase = true)
                view.styleColorSwatch(fillColor)
                view.setImageResource(if (isSelected) R.drawable.ic_check else 0)
            }
        }

        swatchViews.forEach { (hex, _, view) ->
            view.setOnClickListener {
                it.performConfirmHaptic()
                selectedColorHex = hex
                refreshSwatches()
            }
        }
        refreshSwatches()

        sheetBinding.etFolderName.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                if (!s.isNullOrBlank()) {
                    sheetBinding.tilFolderName.error = null
                }
            }
        })

        sheetBinding.btnCancelFolder.setOnClickListener { dialog.dismiss() }
        sheetBinding.btnSaveFolder.setOnClickListener {
            val name = sheetBinding.etFolderName.text?.toString()?.trim().orEmpty()
            if (name.isEmpty()) {
                sheetBinding.tilFolderName.error = context.getString(R.string.folder_name_hint)
                sheetBinding.etFolderName.requestFocus()
                sheetBinding.tilFolderName.animate()
                    .translationX(12f)
                    .setDuration(45)
                    .withEndAction {
                        sheetBinding.tilFolderName.animate()
                            .translationX(-12f)
                            .setDuration(45)
                            .withEndAction {
                                sheetBinding.tilFolderName.animate().translationX(0f).setDuration(45).start()
                            }.start()
                    }.start()
                return@setOnClickListener
            }
            dialog.dismiss()
            onSave(name, selectedColorHex, sheetBinding.switchFolderPrivate.isChecked)
        }

        dialog.setContentView(sheetBinding.root)
        dialog.applyNotivoSheetStyle(sheetBinding.root)
        dialog.show()
    }
}
