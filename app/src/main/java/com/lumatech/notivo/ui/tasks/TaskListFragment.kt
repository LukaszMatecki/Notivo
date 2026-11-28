package com.lumatech.notivo.ui.tasks

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.fragment.app.setFragmentResultListener
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.FragmentTaskListBinding
import com.lumatech.notivo.domain.model.AppFontFamily
import com.lumatech.notivo.domain.model.Task
import com.lumatech.notivo.domain.model.TaskPriority
import com.lumatech.notivo.ui.common.BindingFragment
import com.lumatech.notivo.ui.common.ExpandableFabView
import com.lumatech.notivo.ui.common.NotivoAnimations
import com.lumatech.notivo.ui.common.NotivoOptionSheet
import com.lumatech.notivo.ui.common.NotivoSnackbarHelper
import com.lumatech.notivo.ui.common.NotivoViewModelFactory
import com.lumatech.notivo.ui.common.PullToRevealSearchHelper
import com.lumatech.notivo.ui.common.areAnimationsEnabled
import com.lumatech.notivo.ui.common.collectWithLifecycle
import com.lumatech.notivo.ui.common.openSettingsScreen
import com.lumatech.notivo.ui.common.performHapticSafe
import com.lumatech.notivo.ui.common.serviceLocator
import com.lumatech.notivo.util.DateUtils

/**
 * Planner screen showing active, completed, and archived tasks with a pill switcher,
 * animated completion strikethrough, swipe-to-delete, and contextual options.
 */
class TaskListFragment : BindingFragment<FragmentTaskListBinding>(
    FragmentTaskListBinding::inflate
) {
    private val viewModel: TaskListViewModel by viewModels {
        NotivoViewModelFactory(serviceLocator)
    }

    private lateinit var taskAdapter: TaskAdapter
    private var currentTab: TaskViewTab = TaskViewTab.ACTIVE
    private var hasRenderedInitialTab: Boolean = false
    private var lastCommittedTab: TaskViewTab? = null
    private var tabAnimGeneration: Int = 0
    private var isTabCascadePending: Boolean = false
    private var searchHelper: PullToRevealSearchHelper? = null
    private var defaultItemAnimator: RecyclerView.ItemAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFragmentResultListener(TaskEditorBottomSheet.REQ_TASK_SAVED) { _, bundle ->
            val existingId = bundle.getLong(TaskEditorBottomSheet.EXTRA_TASK_ID, 0L)
            if (existingId == 0L) {
                viewModel.onTabSelected(TaskViewTab.ACTIVE)
            }
            viewModel.saveTask(
                existingId = existingId,
                title = bundle.getString(TaskEditorBottomSheet.EXTRA_TASK_TITLE).orEmpty(),
                description = bundle.getString(TaskEditorBottomSheet.EXTRA_TASK_DESC),
                dueDate = bundle.getLong(TaskEditorBottomSheet.EXTRA_TASK_DUE_DATE, -1L)
                    .takeIf { it > 0L },
                priority = TaskPriority.fromLevel(
                    bundle.getInt(TaskEditorBottomSheet.EXTRA_TASK_PRIORITY, TaskPriority.MEDIUM.level)
                ),
                noteId = bundle.getLong(TaskEditorBottomSheet.EXTRA_LINKED_NOTE_ID, -1L)
                    .takeIf { it > 0L }
            )
        }
        setFragmentResultListener(TaskEditorBottomSheet.REQ_TASK_ARCHIVE_TOGGLED) { _, bundle ->
            val taskId = bundle.getLong(TaskEditorBottomSheet.EXTRA_TASK_ID, 0L)
            val archived = bundle.getBoolean(TaskEditorBottomSheet.EXTRA_IS_ARCHIVED, false)
            if (taskId > 0L) {
                viewModel.setTaskArchivedById(taskId, archived)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        lastCommittedTab = null
        tabAnimGeneration = 0
        isTabCascadePending = false

        setupTabSwitcher()
        setupRecyclerView()
        setupSearchAndButtons()
        setupFab()
        observeViewModel()
    }

    override fun onResume() {
        super.onResume()
        binding.btnTasksSettings.animate().cancel()
        binding.btnTasksSettings.rotation = 0f
    }

    override fun onDestroyView() {
        binding.btnTasksSettings.animate().cancel()
        NotivoAnimations.resetRecyclerChildren(binding.rvTasks) { taskTargetAlpha(it) }
        searchHelper?.detach()
        searchHelper = null
        defaultItemAnimator = null
        hasRenderedInitialTab = false
        isTabCascadePending = false
        super.onDestroyView()
    }

    private fun setupTabSwitcher() {
        applyTabChipTypeface()
        binding.tabTasksActive.setOnClickListener {
            it.performHapticSafe(HapticFeedbackConstants.KEYBOARD_TAP)
            viewModel.onTabSelected(TaskViewTab.ACTIVE)
        }
        binding.tabTasksArchived.setOnClickListener {
            it.performHapticSafe(HapticFeedbackConstants.KEYBOARD_TAP)
            viewModel.onTabSelected(TaskViewTab.ARCHIVED)
        }
        binding.taskTabInnerContainer.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            positionTabIndicator(currentTab, animate = false)
        }
    }

    /** Matches filter Chip weight in notes when custom XML font families lack true bold faces. */
    private fun applyTabChipTypeface() {
        val context = requireContext()
        val fontFamily = serviceLocator.preferencesRepository.getCurrentPreferences().fontFamily
        val (typeface, style) = when (fontFamily) {
            AppFontFamily.MISANS -> ResourcesCompat.getFont(context, R.font.misans) to Typeface.BOLD
            AppFontFamily.SYSTEM -> Typeface.create("sans-serif-medium", Typeface.NORMAL) to Typeface.NORMAL
            AppFontFamily.OUTFIT -> ResourcesCompat.getFont(context, R.font.outfit_semibold) to Typeface.NORMAL
        }
        tabViews().forEach { (_, textView) ->
            textView.setTypeface(typeface, style)
        }
    }

    private fun setupRecyclerView() {
        taskAdapter = TaskAdapter(
            onTaskToggle = { task, isCompleted ->
                viewModel.setTaskCompletion(task, isCompleted)
            },
            onTaskClick = { task ->
                if (isTaskInArchive(task)) {
                    showTaskOptionsSheet(task)
                } else {
                    TaskEditorBottomSheet.newInstance(task)
                        .show(parentFragmentManager, TaskEditorBottomSheet.TAG)
                }
            },
            onTaskLongClick = { task, _ -> showTaskOptionsSheet(task) }
        )

        defaultItemAnimator = binding.rvTasks.itemAnimator
        binding.rvTasks.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = taskAdapter
        }

        val swipeCallback = object : ItemTouchHelper.SimpleCallback(
            0,
            ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT
        ) {
            override fun getSwipeDirs(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder
            ): Int {
                return if (viewHolder is TaskAdapter.TaskViewHolder) {
                    super.getSwipeDirs(recyclerView, viewHolder)
                } else {
                    0
                }
            }

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION) return
                val row = taskAdapter.currentList.getOrNull(pos) as? TaskListItem.TaskRow ?: return
                binding.rvTasks.performHapticSafe(HapticFeedbackConstants.LONG_PRESS)
                viewModel.deleteTask(row.task)
            }
        }
        ItemTouchHelper(swipeCallback).attachToRecyclerView(binding.rvTasks)
    }

    private fun setupSearchAndButtons() {
        binding.btnTasksSettings.setOnClickListener { button ->
            openSettingsScreen(button)
        }

        searchHelper = PullToRevealSearchHelper(
            searchContainer = binding.taskSearchBarContainer,
            searchInput = binding.etSearchTasks,
            clearButton = binding.btnClearTaskSearch,
            recyclerView = binding.rvTasks,
            emptyView = binding.emptyTasksContainer,
            rootContainer = binding.tasksRootContent,
            aboveAnchorView = binding.cardTaskTabSwitcher
        )

        binding.etSearchTasks.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString().orEmpty()
                searchHelper?.onTextChanged(text)
                viewModel.onSearchQueryChanged(text)
            }
        })

        binding.btnEmptyAddTask.setOnClickListener { openNewTaskSheet() }
    }

    private fun setupFab() {
        binding.expandableFabTasks.setActions(
            listOf(
                ExpandableFabView.FabAction(
                    labelRes = R.string.fab_new_task,
                    iconRes = R.drawable.ic_tasks,
                    onClick = { openNewTaskSheet() }
                )
            )
        )
    }

    private fun observeViewModel() {
        collectWithLifecycle(viewModel.uiState) { state ->
            updateTabSwitcherUi(state.selectedTab)
            searchHelper?.syncWithQuery(state.searchQuery.isNotBlank())
            taskAdapter.updateFontSize(state.fontSizeOption)

            val tabChanged = lastCommittedTab != null && lastCommittedTab != state.selectedTab
            val direction = when {
                !tabChanged -> 0
                state.selectedTab == TaskViewTab.ARCHIVED -> 1
                else -> -1
            }
            lastCommittedTab = state.selectedTab

            renderEmptyState(state)

            if (tabChanged && state.items.isNotEmpty()) {
                val generation = ++tabAnimGeneration
                isTabCascadePending = true
                binding.rvTasks.itemAnimator?.endAnimations()
                binding.rvTasks.itemAnimator = null
                taskAdapter.submitList(state.items) {
                    if (!isAdded || view == null || generation != tabAnimGeneration) {
                        return@submitList
                    }
                    binding.rvTasks.scrollToPosition(0)
                    NotivoAnimations.animateRecyclerCascade(
                        recyclerView = binding.rvTasks,
                        direction = direction,
                        onPreDrawDispatched = {
                            if (isAdded && view != null && generation == tabAnimGeneration) {
                                binding.rvTasks.itemAnimator = defaultItemAnimator
                            }
                        }
                    ) { child ->
                        taskTargetAlpha(child)
                    }
                }
            } else {
                val generation = ++tabAnimGeneration
                if (binding.rvTasks.itemAnimator == null) {
                    binding.rvTasks.itemAnimator = defaultItemAnimator
                }
                taskAdapter.submitList(state.items) {
                    if (!isAdded || view == null || generation != tabAnimGeneration) {
                        return@submitList
                    }
                    if (isTabCascadePending) {
                        resetNonAnimatingChildren()
                        isTabCascadePending = false
                    }
                }
            }
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is TaskListEvent.ShowUndoDelete -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        messageRes = R.string.task_deleted_msg,
                        iconRes = R.drawable.ic_delete,
                        duration = Snackbar.LENGTH_LONG,
                        actionLabelRes = R.string.action_undo,
                        onAction = { viewModel.restoreTask(event.deletedTask) }
                    )
                }
                is TaskListEvent.ShowUndoArchive -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        messageRes = if (event.archived) {
                            R.string.task_archived_msg
                        } else {
                            R.string.task_unarchived_msg
                        },
                        iconRes = if (event.archived) R.drawable.folder_icon else R.drawable.ic_restore,
                        duration = Snackbar.LENGTH_LONG,
                        actionLabelRes = R.string.action_undo,
                        onAction = {
                            viewModel.setTaskArchived(event.task, !event.archived, emitUndo = false)
                        }
                    )
                }
                is TaskListEvent.ShowError -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        message = event.message,
                        isError = true
                    )
                }
            }
        }
    }

    private fun resetNonAnimatingChildren() {
        for (i in 0 until binding.rvTasks.childCount) {
            val child = binding.rvTasks.getChildAt(i)
            val pos = binding.rvTasks.getChildAdapterPosition(child)
            if (pos == RecyclerView.NO_POSITION) continue
            val holder = binding.rvTasks.getChildViewHolder(child)
            if (taskAdapter.isAnimatingToggle(holder)) continue
            child.animate().cancel()
            child.alpha = taskTargetAlpha(child)
            child.translationX = 0f
            child.translationY = 0f
            child.scaleX = 1f
            child.scaleY = 1f
        }
    }

    private fun taskTargetAlpha(child: View): Float {
        val pos = binding.rvTasks.getChildAdapterPosition(child)
        val item = taskAdapter.currentList.getOrNull(pos) as? TaskListItem.TaskRow
        return if (item?.task?.isCompleted == true) 0.62f else 1f
    }

    private fun updateTabSwitcherUi(selectedTab: TaskViewTab) {
        val tabChanged = hasRenderedInitialTab && currentTab != selectedTab
        currentTab = selectedTab
        hasRenderedInitialTab = true

        val selectedColor = ContextCompat.getColor(requireContext(), R.color.notivo_on_primary_container)
        val unselectedColor = MaterialColors.getColor(
            binding.root,
            com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        tabViews().forEach { (tab, textView) ->
            textView.setTextColor(if (tab == selectedTab) selectedColor else unselectedColor)
        }
        positionTabIndicator(selectedTab, animate = tabChanged)
    }

    private fun positionTabIndicator(tab: TaskViewTab, animate: Boolean) {
        val targetView = tabViews().first { it.first == tab }.second
        val targetWidth = targetView.width
        if (targetWidth <= 0) return

        val lp = binding.viewTaskTabIndicator.layoutParams
        if (lp.width != targetWidth) {
            lp.width = targetWidth
            binding.viewTaskTabIndicator.layoutParams = lp
        }
        val targetX = targetView.left.toFloat()
        val indicator = binding.viewTaskTabIndicator
        indicator.animate().cancel()
        if (animate && requireContext().areAnimationsEnabled()) {
            indicator.animate()
                .translationX(targetX)
                .setDuration(320L)
                .setInterpolator(PathInterpolator(0.28f, 0f, 0.12f, 1f))
                .start()
        } else {
            indicator.translationX = targetX
        }
    }

    private fun tabViews() = listOf(
        TaskViewTab.ACTIVE to binding.tabTasksActive,
        TaskViewTab.ARCHIVED to binding.tabTasksArchived
    )

    private fun renderEmptyState(state: TaskListUiState) {
        val showEmpty = !state.isLoading && state.items.isEmpty()
        binding.emptyTasksContainer.visibility = if (showEmpty) View.VISIBLE else View.GONE
        binding.rvTasks.visibility = if (showEmpty) View.GONE else View.VISIBLE
        if (!showEmpty) return

        when (state.selectedTab) {
            TaskViewTab.ACTIVE -> {
                binding.tvEmptyTasksTitle.setText(R.string.tasks_empty_title)
                binding.tvEmptyTasksSubtitle.setText(R.string.tasks_empty_subtitle)
                binding.btnEmptyAddTask.visibility =
                    if (state.searchQuery.isBlank()) View.VISIBLE else View.GONE
            }
            TaskViewTab.ARCHIVED -> {
                binding.tvEmptyTasksTitle.setText(R.string.tasks_archived_empty_title)
                binding.tvEmptyTasksSubtitle.setText(R.string.tasks_archived_empty_subtitle)
                binding.btnEmptyAddTask.visibility = View.GONE
            }
        }
    }

    private fun isTaskInArchive(task: Task): Boolean =
        currentTab == TaskViewTab.ARCHIVED || task.isCompleted || task.isArchived

    private fun showTaskOptionsSheet(task: Task) {
        val isInArchive = isTaskInArchive(task)

        NotivoOptionSheet.show(
            context = requireContext(),
            title = task.title.ifBlank { getString(R.string.task_options_title) },
            subtitle = task.dueDate?.let { DateUtils.formatTaskDueDate(it) },
            options = buildTaskSheetOptions(requireContext(), isInArchive)
        ) { selected ->
            when (selected.id) {
                OPTION_EDIT -> TaskEditorBottomSheet.newInstance(task)
                    .show(parentFragmentManager, TaskEditorBottomSheet.TAG)
                OPTION_TOGGLE_DONE -> if (isInArchive) {
                    viewModel.restoreToActive(task)
                } else {
                    viewModel.setTaskCompletion(task, true)
                }
                OPTION_DELETE -> viewModel.deleteTask(task)
            }
        }
    }

    private fun openNewTaskSheet() {
        TaskEditorBottomSheet.newInstance(null)
            .show(parentFragmentManager, TaskEditorBottomSheet.TAG)
    }

    companion object {
        internal const val OPTION_EDIT = 1
        internal const val OPTION_TOGGLE_DONE = 2
        internal const val OPTION_DELETE = 3

        internal fun buildTaskSheetOptions(
            context: Context,
            isInArchive: Boolean
        ): List<NotivoOptionSheet.OptionItem> {
            val statusTitle = context.getString(
                if (isInArchive) R.string.action_restore else R.string.task_action_complete
            )
            val statusIcon = if (isInArchive) R.drawable.ic_restore else R.drawable.ic_check
            val actions = mutableListOf<NotivoOptionSheet.OptionItem>()
            if (!isInArchive) {
                actions += NotivoOptionSheet.OptionItem(
                    id = OPTION_EDIT,
                    title = context.getString(R.string.task_edit_title),
                    iconRes = R.drawable.ic_notes
                )
            }
            actions += NotivoOptionSheet.OptionItem(
                id = OPTION_TOGGLE_DONE,
                title = statusTitle,
                iconRes = statusIcon
            )
            actions += NotivoOptionSheet.OptionItem(
                id = OPTION_DELETE,
                title = context.getString(R.string.action_delete),
                iconRes = R.drawable.ic_delete,
                isDestructive = true
            )
            return actions
        }
    }
}
