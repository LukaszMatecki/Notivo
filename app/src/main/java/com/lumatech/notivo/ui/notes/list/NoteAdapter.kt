package com.lumatech.notivo.ui.notes.list

import android.content.res.ColorStateList
import android.graphics.Color
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.ItemNoteCardBinding
import com.lumatech.notivo.domain.model.Folder
import com.lumatech.notivo.domain.model.FontSizeOption
import com.lumatech.notivo.domain.model.Note
import com.lumatech.notivo.ui.common.NoteContentFormatter
import com.lumatech.notivo.ui.common.NoteImageStorage
import com.lumatech.notivo.util.DateUtils
import com.lumatech.notivo.util.NoteColorPalette

/**
 * RecyclerView adapter rendering notes in grid, list, or compact horizontal dashboard mode.
 */
class NoteAdapter(
    private val compactHorizontal: Boolean = false,
    private val onNoteClick: (Note, View) -> Unit,
    private val onNoteLongClick: (Note, View) -> Unit = { _, _ -> }
) : ListAdapter<Note, NoteAdapter.NoteViewHolder>(DiffCallback) {

    private var folderMap: Map<Long, Folder> = emptyMap()
    private var fontSizeOption: FontSizeOption = FontSizeOption.MEDIUM

    fun updateMetadata(folders: List<Folder>, fontSize: FontSizeOption) {
        val nextMap = folders.associateBy { it.id }
        val changed = nextMap != folderMap || fontSize != fontSizeOption
        folderMap = nextMap
        fontSizeOption = fontSize
        if (changed && itemCount > 0) {
            notifyItemRangeChanged(0, itemCount)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): NoteViewHolder {
        val binding = ItemNoteCardBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        if (compactHorizontal) {
            val density = parent.resources.displayMetrics.density
            val widthPx = (182 * density).toInt()
            binding.root.layoutParams = RecyclerView.LayoutParams(
                widthPx,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                val marginPx = (5 * density).toInt()
                setMargins(marginPx, marginPx, marginPx, marginPx)
            }
        }
        return NoteViewHolder(binding)
    }

    override fun onBindViewHolder(holder: NoteViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: NoteViewHolder) {
        super.onViewRecycled(holder)
        holder.resetTransformState()
    }

    inner class NoteViewHolder(
        private val binding: ItemNoteCardBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun resetTransformState() {
            binding.noteCardRoot.animate().cancel()
            binding.noteCardRoot.alpha = 1f
            binding.noteCardRoot.translationX = 0f
            binding.noteCardRoot.translationY = 0f
            binding.noteCardRoot.scaleX = 1f
            binding.noteCardRoot.scaleY = 1f
        }

        fun bind(note: Note) {
            resetTransformState()

            val context = binding.root.context
            val scale = fontSizeOption.scaleFactor

            val displayTitle = note.title.ifBlank { context.getString(R.string.note_untitled) }
            binding.tvCardTitle.text = displayTitle
            binding.tvCardTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f * scale)
            binding.tvCardPreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f * scale)
            binding.tvCardDate.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * scale)

            binding.ivCardPin.visibility = if (note.isPinned) View.VISIBLE else View.GONE
            binding.tvCardDate.text = DateUtils.formatCardTimestamp(note.updatedAt)

            val folder = note.folderId?.let { folderMap[it] }

            val defaultSurfaceColor = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorSurfaceContainer
            )
            val defaultPrimaryTextColor = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorOnSurface
            )
            val defaultSecondaryTextColor = MaterialColors.getColor(
                binding.root,
                com.google.android.material.R.attr.colorOnSurfaceVariant
            )
            val defaultPinColor = MaterialColors.getColor(
                binding.root,
                androidx.appcompat.R.attr.colorPrimary
            )

            if (note.isLocked) {
                binding.cardImageContainer.visibility = View.GONE
                binding.ivCardImage.setImageDrawable(null)
                binding.tvCardPreview.visibility = View.GONE
                binding.lockedPlaceholder.visibility = View.VISIBLE
                binding.noteCardRoot.setCardBackgroundColor(defaultSurfaceColor)
                binding.tvCardTitle.setTextColor(defaultPrimaryTextColor)
                binding.tvCardPreview.setTextColor(defaultSecondaryTextColor)
                binding.tvCardDate.setTextColor(defaultSecondaryTextColor)
                binding.ivCardPin.imageTintList = ColorStateList.valueOf(defaultPinColor)
            } else {
                binding.lockedPlaceholder.visibility = View.GONE
                val customBg = NoteColorPalette.resolveBackgroundColor(context, note.colorHex)
                val isDarkCustomNote = customBg != null && NoteColorPalette.isDarkThemeActive(context)
                val primaryTextColor = if (isDarkCustomNote) Color.WHITE else defaultPrimaryTextColor
                val secondaryTextColor = if (isDarkCustomNote) {
                    ColorUtils.setAlphaComponent(Color.WHITE, 212)
                } else {
                    defaultSecondaryTextColor
                }
                val pinTintColor = if (isDarkCustomNote) Color.WHITE else defaultPinColor

                binding.noteCardRoot.setCardBackgroundColor(customBg ?: defaultSurfaceColor)
                binding.tvCardTitle.setTextColor(primaryTextColor)
                binding.tvCardPreview.setTextColor(secondaryTextColor)
                binding.tvCardDate.setTextColor(secondaryTextColor)
                binding.ivCardPin.imageTintList = ColorStateList.valueOf(pinTintColor)

                if (note.imagePaths.isNotEmpty()) {
                    binding.cardImageContainer.visibility = View.VISIBLE
                    NoteImageStorage.loadInto(binding.ivCardImage, note.imagePaths.first(), 540, 360)
                    val extraCount = note.imagePaths.size - 1
                    if (extraCount > 0) {
                        binding.tvCardImageCountBadge.visibility = View.VISIBLE
                        binding.tvCardImageCountBadge.text =
                            context.getString(R.string.card_extra_images_badge, extraCount)
                    } else {
                        binding.tvCardImageCountBadge.visibility = View.GONE
                    }
                } else {
                    binding.cardImageContainer.visibility = View.GONE
                    binding.ivCardImage.setImageDrawable(null)
                }

                when {
                    note.content.isBlank() && note.imagePaths.isNotEmpty() -> {
                        binding.tvCardPreview.visibility = View.GONE
                    }
                    note.content.isBlank() -> {
                        binding.tvCardPreview.visibility = View.VISIBLE
                        binding.tvCardPreview.setText(R.string.note_empty_preview)
                    }
                    else -> {
                        binding.tvCardPreview.visibility = View.VISIBLE
                        binding.tvCardPreview.text =
                            NoteContentFormatter.formatPreview(note.content, secondaryTextColor)
                    }
                }
            }

            binding.root.contentDescription = buildAccessibilitySummary(displayTitle, note, folder)

            binding.noteCardRoot.setOnClickListener { v -> onNoteClick(note, v) }
            binding.noteCardRoot.setOnLongClickListener { v ->
                onNoteLongClick(note, v)
                true
            }
        }

        private fun buildAccessibilitySummary(
            title: String,
            note: Note,
            folder: Folder?
        ): String {
            val context = binding.root.context
            val lockLabel = if (note.isLocked) {
                context.getString(R.string.note_locked_preview)
            } else {
                ""
            }
            val folderLabel = folder?.name.orEmpty()
            return listOf(title, DateUtils.formatCardTimestamp(note.updatedAt), folderLabel, lockLabel)
                .filter { it.isNotBlank() }
                .joinToString(", ")
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<Note>() {
        override fun areItemsTheSame(oldItem: Note, newItem: Note): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: Note, newItem: Note): Boolean =
            oldItem == newItem
    }
}
