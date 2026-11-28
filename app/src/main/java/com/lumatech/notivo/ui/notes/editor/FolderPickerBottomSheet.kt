package com.lumatech.notivo.ui.notes.editor

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.BottomSheetFolderPickerBinding
import com.lumatech.notivo.databinding.ItemOptionSheetBinding
import com.lumatech.notivo.domain.model.Folder
import com.lumatech.notivo.ui.common.applyNotivoSheetStyle
import com.lumatech.notivo.ui.common.performConfirmHaptic
import com.lumatech.notivo.ui.common.serviceLocator
import kotlinx.coroutines.launch

/**
 * Bottom sheet allowing the user to assign a note to an existing folder or create a new one.
 */
class FolderPickerBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetFolderPickerBinding? = null
    private val binding get() = checkNotNull(_binding)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetFolderPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        applyNotivoSheetStyle(binding.root)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val currentFolderId = arguments?.getLong(ARG_CURRENT_FOLDER_ID, -1L) ?: -1L

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                serviceLocator.provideGetFoldersUseCase()().collect { folders ->
                    renderFolderList(folders, currentFolderId)
                }
            }
        }

        binding.btnCreateFolderFromSheet.setOnClickListener {
            setFragmentResult(REQ_NEW_FOLDER_FROM_PICKER, Bundle.EMPTY)
            dismiss()
        }
    }

    private fun renderFolderList(folders: List<Folder>, currentFolderId: Long) {
        binding.folderPickerList.removeAllViews()
        binding.folderPickerList.addView(
            buildRow(
                label = getString(R.string.folder_none),
                colorHex = null,
                isPrivate = false,
                isSelected = currentFolderId <= 0L
            ) {
                deliverSelection(-1L)
            }
        )

        folders.forEach { folder ->
            binding.folderPickerList.addView(
                buildRow(
                    label = folder.name,
                    colorHex = folder.colorHex,
                    isPrivate = folder.isPrivate,
                    isSelected = folder.id == currentFolderId
                ) {
                    deliverSelection(folder.id)
                }
            )
        }
    }

    private fun buildRow(
        label: String,
        colorHex: String?,
        isPrivate: Boolean,
        isSelected: Boolean,
        onClick: () -> Unit
    ): View {
        val context = requireContext()
        val row = ItemOptionSheetBinding.inflate(layoutInflater, binding.folderPickerList, false)

        val surfaceColor = ContextCompat.getColor(context, R.color.notivo_surface)
        val selectedContainer = ContextCompat.getColor(context, R.color.notivo_primary_container)
        val selectedContent = ContextCompat.getColor(context, R.color.notivo_on_primary_container)
        val normalTitle = ContextCompat.getColor(context, R.color.notivo_on_surface)
        val normalVariant = ContextCompat.getColor(context, R.color.notivo_on_surface_variant)

        row.cardOptionItem.setCardBackgroundColor(if (isSelected) selectedContainer else surfaceColor)
        row.cardOptionItem.strokeWidth = 0

        row.ivOptionIcon.isVisible = true
        row.ivOptionIcon.setImageResource(R.drawable.folder_icon)
        val iconColor = colorHex?.let { runCatching { Color.parseColor(it) }.getOrNull() }
            ?: if (isSelected) selectedContent else normalVariant
        row.ivOptionIcon.imageTintList = ColorStateList.valueOf(iconColor)

        row.tvOptionTitle.text = label
        row.tvOptionTitle.setTextColor(if (isSelected) selectedContent else normalTitle)

        row.ivOptionTrailingLock.isVisible = isPrivate
        row.ivOptionTrailingLock.imageTintList = ColorStateList.valueOf(
            if (isSelected) selectedContent else normalVariant
        )

        row.ivOptionCheck.isVisible = isSelected
        row.ivOptionCheck.imageTintList = ColorStateList.valueOf(selectedContent)

        row.cardOptionItem.setOnClickListener {
            it.performConfirmHaptic()
            onClick()
        }
        return row.root
    }

    private fun deliverSelection(folderId: Long) {
        setFragmentResult(
            REQ_FOLDER_PICKED,
            Bundle().apply { putLong(EXTRA_FOLDER_ID, folderId) }
        )
        dismiss()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "FolderPickerBottomSheet"
        const val REQ_FOLDER_PICKED = "req_folder_picked"
        const val REQ_NEW_FOLDER_FROM_PICKER = "req_new_folder_from_picker"
        const val EXTRA_FOLDER_ID = "extra_folder_id"
        private const val ARG_CURRENT_FOLDER_ID = "arg_current_folder_id"

        fun newInstance(currentFolderId: Long?): FolderPickerBottomSheet =
            FolderPickerBottomSheet().apply {
                arguments = Bundle().apply { putLong(ARG_CURRENT_FOLDER_ID, currentFolderId ?: -1L) }
            }
    }
}
