package com.lumatech.notivo.ui.tasks

import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.ItemTaskRowBinding
import com.lumatech.notivo.databinding.ItemTaskSectionHeaderBinding
import com.lumatech.notivo.domain.model.FontSizeOption
import com.lumatech.notivo.domain.model.Task
import com.lumatech.notivo.domain.model.TaskPriority
import com.lumatech.notivo.ui.common.NotivoAnimations
import com.lumatech.notivo.ui.common.colorRes
import com.lumatech.notivo.ui.common.performConfirmHaptic
import com.lumatech.notivo.ui.common.performHapticSafe
import com.lumatech.notivo.util.DateUtils

/**
 * Grouped task list adapter rendering section headers and task items with priority indicators
 * and animated completion strikethrough.
 */
class TaskAdapter(
    private val onTaskToggle: (Task, Boolean) -> Unit,
    private val onTaskClick: (Task) -> Unit,
    private val onTaskLongClick: (Task, View) -> Unit
) : ListAdapter<TaskListItem, RecyclerView.ViewHolder>(DiffCallback) {

    private var fontScale: Float = FontSizeOption.MEDIUM.scaleFactor
    private val pendingToggleIds = mutableSetOf<Long>()

    fun isAnimatingToggle(holder: RecyclerView.ViewHolder): Boolean {
        val taskHolder = holder as? TaskViewHolder ?: return false
        return taskHolder.boundTaskId in pendingToggleIds
    }

    fun updateFontSize(option: FontSizeOption) {
        if (fontScale != option.scaleFactor) {
            fontScale = option.scaleFactor
            if (itemCount > 0) {
                notifyItemRangeChanged(0, itemCount)
            }
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        super.onViewRecycled(holder)
        if (holder is TaskViewHolder) {
            pendingToggleIds.remove(holder.boundTaskId)
            holder.boundTaskId = RecyclerView.NO_ID
            holder.clearAnimations()
        }
    }

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is TaskListItem.SectionHeader -> TYPE_HEADER
        is TaskListItem.TaskRow -> TYPE_TASK
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(
                ItemTaskSectionHeaderBinding.inflate(inflater, parent, false)
            )
            TYPE_TASK -> TaskViewHolder(
                ItemTaskRowBinding.inflate(inflater, parent, false)
            )
            else -> throw IllegalArgumentException("Unknown viewType: $viewType")
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is TaskListItem.SectionHeader -> (holder as HeaderViewHolder).bind(item)
            is TaskListItem.TaskRow -> (holder as TaskViewHolder).bind(item)
        }
    }

    inner class HeaderViewHolder(
        private val binding: ItemTaskSectionHeaderBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(header: TaskListItem.SectionHeader) {
            binding.tvTaskSectionTitle.setText(header.titleRes)
            binding.tvTaskSectionCount.text = header.count.toString()
        }
    }

    inner class TaskViewHolder(
        private val binding: ItemTaskRowBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        var boundTaskId: Long = RecyclerView.NO_ID

        fun clearAnimations() {
            binding.taskCardRoot.animate().setListener(null).cancel()
            binding.tvTaskTitle.setStruck(false)
            binding.taskCardRoot.translationX = 0f
            binding.taskCardRoot.translationY = 0f
            binding.taskCardRoot.scaleX = 1f
            binding.taskCardRoot.scaleY = 1f
            binding.taskCardRoot.isClickable = true
            binding.cbTaskDone.isClickable = true
        }

        fun bind(row: TaskListItem.TaskRow) {
            val task = row.task
            val context = binding.root.context

            boundTaskId = task.id
            pendingToggleIds.remove(task.id)
            clearAnimations()
            binding.cbTaskDone.setOnCheckedChangeListener(null)
            binding.cbTaskDone.isChecked = task.isCompleted
            binding.tvTaskTitle.text = task.title
            binding.tvTaskTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f * fontScale)
            binding.tvTaskMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f * fontScale)
            binding.tvTaskTitle.setStruck(task.isCompleted)

            binding.taskCardRoot.alpha = if (task.isCompleted) 0.62f else 1f

            val metaParts = buildList {
                task.dueDate?.let { add(DateUtils.formatTaskDueDate(it)) }
                task.description?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            if (metaParts.isNotEmpty()) {
                binding.tvTaskMeta.visibility = View.VISIBLE
                binding.tvTaskMeta.text = metaParts.joinToString(" · ")
                val isOverdue = !task.isCompleted &&
                    task.dueDate != null &&
                    DateUtils.isOverdue(task.dueDate)
                val metaColor = if (isOverdue) {
                    MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorError)
                } else {
                    MaterialColors.getColor(
                        binding.root,
                        com.google.android.material.R.attr.colorOnSurfaceVariant
                    )
                }
                binding.tvTaskMeta.setTextColor(metaColor)
            } else {
                binding.tvTaskMeta.visibility = View.GONE
            }

            binding.viewPriorityStripe.backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, task.priority.colorRes())
            )

            binding.cbTaskDone.setOnCheckedChangeListener { buttonView, isChecked ->
                if (!pendingToggleIds.add(task.id)) return@setOnCheckedChangeListener
                val slideOutRight = isChecked && !task.isArchived
                binding.cbTaskDone.isClickable = false
                binding.taskCardRoot.isClickable = false
                buttonView.performConfirmHaptic()
                NotivoAnimations.animateTaskCheckOff(
                    cardView = binding.taskCardRoot,
                    titleView = binding.tvTaskTitle,
                    checked = isChecked,
                    slideOutRight = slideOutRight
                ) {
                    pendingToggleIds.remove(task.id)
                    if (!slideOutRight) {
                        binding.cbTaskDone.isClickable = true
                        binding.taskCardRoot.isClickable = true
                    }
                    onTaskToggle(task, isChecked)
                }
            }
            binding.taskCardRoot.setOnClickListener {
                if (!pendingToggleIds.contains(task.id)) {
                    onTaskClick(task)
                }
            }
            binding.taskCardRoot.setOnLongClickListener { view ->
                view.performHapticSafe(HapticFeedbackConstants.LONG_PRESS)
                onTaskLongClick(task, view)
                true
            }
        }
    }

    private object DiffCallback : DiffUtil.ItemCallback<TaskListItem>() {
        override fun areItemsTheSame(oldItem: TaskListItem, newItem: TaskListItem): Boolean {
            return when {
                oldItem is TaskListItem.SectionHeader && newItem is TaskListItem.SectionHeader ->
                    oldItem.titleRes == newItem.titleRes
                oldItem is TaskListItem.TaskRow && newItem is TaskListItem.TaskRow ->
                    oldItem.task.id == newItem.task.id
                else -> false
            }
        }

        override fun areContentsTheSame(oldItem: TaskListItem, newItem: TaskListItem): Boolean =
            oldItem == newItem
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_TASK = 1
    }
}
