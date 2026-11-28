package com.lumatech.notivo.ui.notes.list

import android.animation.ValueAnimator
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.content.ContextCompat
import androidx.fragment.app.setFragmentResultListener
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.snackbar.Snackbar
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.FragmentNoteListBinding
import com.lumatech.notivo.domain.model.Folder
import com.lumatech.notivo.domain.model.Note
import com.lumatech.notivo.domain.model.NoteFilter
import com.lumatech.notivo.domain.model.NoteLayoutMode
import com.lumatech.notivo.ui.common.BindingFragment
import com.lumatech.notivo.ui.common.ExpandableFabView
import com.lumatech.notivo.ui.common.NotivoAnimations
import com.lumatech.notivo.ui.common.NotivoOptionSheet
import com.lumatech.notivo.ui.common.NotivoSnackbarHelper
import com.lumatech.notivo.ui.common.NotivoViewModelFactory
import com.lumatech.notivo.ui.common.PullToRevealSearchHelper
import com.lumatech.notivo.ui.common.collectWithLifecycle
import com.lumatech.notivo.ui.common.navigateSafely
import com.lumatech.notivo.ui.common.openSettingsScreen
import com.lumatech.notivo.ui.common.performHapticSafe
import com.lumatech.notivo.ui.common.putRevealOrigin
import com.lumatech.notivo.ui.common.serviceLocator
import com.lumatech.notivo.ui.folders.FolderDialogHelper
import com.lumatech.notivo.ui.folders.FolderManagerFragment
import com.lumatech.notivo.ui.security.AuthGateHelper

/**
 * Primary notes screen featuring pull-to-reveal search, animated folder filter chips,
 * staggered grid/list view, contextual long-press menu, and an expandable FAB.
 */
class NoteListFragment : BindingFragment<FragmentNoteListBinding>(
    FragmentNoteListBinding::inflate
) {
    private val viewModel: NoteListViewModel by viewModels {
        NotivoViewModelFactory(serviceLocator)
    }

    private data class ChipEntry(
        val filter: NoteFilter,
        val showLock: Boolean,
        val chip: Chip,
        var colorAnimator: ValueAnimator? = null
    )

    private lateinit var noteAdapter: NoteAdapter
    private var currentLayoutMode: NoteLayoutMode? = null
    private var renderedFoldersSignature: String = ""
    private var lastChipFilter: NoteFilter? = null
    private var lastCommittedFilter: NoteFilter? = null
    private var filterAnimGeneration: Int = 0
    private val chipEntries = mutableListOf<ChipEntry>()
    private var searchHelper: PullToRevealSearchHelper? = null
    private var defaultItemAnimator: RecyclerView.ItemAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setFragmentResultListener(REQ_OPEN_LOCKED_NOTE) { _, bundle ->
            if (bundle.getBoolean(AuthGateHelper.EXTRA_AUTHORIZED, false)) {
                val payload = bundle.getBundle(AuthGateHelper.EXTRA_PAYLOAD)
                val noteId = payload?.getLong(EXTRA_NOTE_ID, 0L) ?: 0L
                if (noteId > 0L) {
                    openEditor(noteId = noteId, authorized = true)
                }
            }
        }

        setFragmentResultListener(REQ_UNLOCK_FOLDER) { _, bundle ->
            if (bundle.getBoolean(AuthGateHelper.EXTRA_AUTHORIZED, false)) {
                val payload = bundle.getBundle(AuthGateHelper.EXTRA_PAYLOAD)
                val folderId = payload?.getLong(FolderManagerFragment.EXTRA_FOLDER_ID, -1L) ?: -1L
                if (folderId > 0L) {
                    viewModel.authorizePrivateFolder(folderId)
                }
            }
        }

        setFragmentResultListener(FolderManagerFragment.REQ_SELECT_FOLDER) { _, bundle ->
            val folderId = bundle.getLong(FolderManagerFragment.EXTRA_FOLDER_ID, -1L)
            val authorized = bundle.getBoolean(AuthGateHelper.EXTRA_AUTHORIZED, false)
            if (folderId > 0L) {
                if (authorized) {
                    viewModel.authorizePrivateFolder(folderId)
                } else {
                    viewModel.selectFilter(NoteFilter.ByFolder(folderId))
                }
            }
        }

        setFragmentResultListener(REQ_PIN_CREATE_PRIVATE_FOLDER) { _, bundle ->
            if (bundle.getBoolean(AuthGateHelper.EXTRA_AUTHORIZED, false)) {
                val payload = bundle.getBundle(AuthGateHelper.EXTRA_PAYLOAD) ?: return@setFragmentResultListener
                val name = payload.getString(EXTRA_FOLDER_NAME).orEmpty()
                val colorHex = payload.getString(EXTRA_FOLDER_COLOR).orEmpty()
                if (name.isNotBlank() && colorHex.isNotBlank()) {
                    viewModel.createFolder(name = name, colorHex = colorHex, isPrivate = true)
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        currentLayoutMode = null
        renderedFoldersSignature = ""
        lastChipFilter = null
        lastCommittedFilter = null
        filterAnimGeneration = 0
        chipEntries.clear()

        setupRecyclerView()
        setupSearchBar()
        setupToolbarAndControls()
        setupExpandableFab()
        observeViewModel()
    }

    override fun onResume() {
        super.onResume()
        binding.btnSettings.animate().cancel()
        binding.btnSettings.rotation = 0f
    }

    override fun onDestroyView() {
        binding.btnSettings.animate().cancel()
        chipEntries.forEach { it.colorAnimator?.cancel() }
        chipEntries.clear()
        searchHelper?.detach()
        searchHelper = null
        defaultItemAnimator = null
        super.onDestroyView()
    }

    private fun setupRecyclerView() {
        noteAdapter = NoteAdapter(
            compactHorizontal = false,
            onNoteClick = { note, card -> handleNoteClicked(note, card) },
            onNoteLongClick = { note, anchor -> showNoteContextMenu(note, anchor) }
        )
        defaultItemAnimator = binding.rvNotes.itemAnimator
        binding.rvNotes.adapter = noteAdapter
    }

    private fun setupSearchBar() {
        searchHelper = PullToRevealSearchHelper(
            searchContainer = binding.searchBarContainer,
            searchInput = binding.etSearchNotes,
            clearButton = binding.btnClearSearch,
            recyclerView = binding.rvNotes,
            emptyView = binding.emptyNotesContainer,
            rootContainer = binding.notesRootContent,
            aboveAnchorView = binding.chipsScrollView
        )

        binding.etSearchNotes.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val text = s?.toString().orEmpty()
                searchHelper?.onTextChanged(text)
                viewModel.onSearchQueryChanged(text)
            }
        })
    }

    private fun setupToolbarAndControls() {
        binding.btnFolders.setOnClickListener {
            navigateSafely(R.id.folderManagerFragment)
        }
        binding.btnSettings.setOnClickListener { button ->
            openSettingsScreen(button)
        }
        binding.btnEmptyCreateNote.setOnClickListener { view ->
            val lockedFolder = viewModel.uiState.value.lockedActiveFolder
            if (lockedFolder != null) {
                requestPrivateFolderUnlock(lockedFolder)
            } else {
                createNewNoteInActiveFolder(view)
            }
        }
    }

    private fun setupExpandableFab() {
        binding.expandableFabNotes.setActions(
            listOf(
                ExpandableFabView.FabAction(
                    labelRes = R.string.fab_new_note,
                    iconRes = R.drawable.ic_note_add,
                    onClickWithAnchor = { anchor -> createNewNoteInActiveFolder(anchor) }
                ),
                ExpandableFabView.FabAction(
                    labelRes = R.string.fab_new_folder,
                    iconRes = R.drawable.ic_folder_add,
                    onClick = { showCreateFolderDialog() }
                )
            )
        )
    }

    private fun observeViewModel() {
        collectWithLifecycle(viewModel.uiState) { state ->
            applyLayoutModeIfNeeded(state.layoutMode)
            renderFilterChips(state.folders, state.activeFilter)
            searchHelper?.syncWithQuery(state.searchQuery.isNotBlank())

            val isNotesSynced = state.notesFilter == state.activeFilter || state.isCurrentFolderLocked
            if (!isNotesSynced) return@collectWithLifecycle

            val filterChanged = lastCommittedFilter != null && lastCommittedFilter != state.activeFilter
            val direction = if (filterChanged) {
                computeFilterDirection(lastCommittedFilter, state.activeFilter)
            } else {
                0
            }
            lastCommittedFilter = state.activeFilter

            noteAdapter.updateMetadata(state.folders, state.fontSizeOption)

            renderEmptyState(state)

            if (filterChanged && state.notes.isNotEmpty()) {
                val generation = ++filterAnimGeneration
                binding.rvNotes.itemAnimator?.endAnimations()
                binding.rvNotes.itemAnimator = null
                noteAdapter.submitList(state.notes) {
                    if (!isAdded || view == null || generation != filterAnimGeneration) {
                        return@submitList
                    }
                    NotivoAnimations.resetRecyclerChildren(binding.rvNotes) { 1f }
                    resetGridSpanAlignment(scrollToTop = true, layoutMode = state.layoutMode)
                    NotivoAnimations.animateRecyclerCascade(
                        recyclerView = binding.rvNotes,
                        direction = direction,
                        onPreDrawDispatched = {
                            if (isAdded && view != null && generation == filterAnimGeneration) {
                                binding.rvNotes.itemAnimator = defaultItemAnimator
                            }
                        }
                    ) { 1f }
                }
            } else {
                val generation = ++filterAnimGeneration
                binding.rvNotes.itemAnimator?.endAnimations()
                if (binding.rvNotes.itemAnimator == null) {
                    binding.rvNotes.itemAnimator = defaultItemAnimator
                }
                noteAdapter.submitList(state.notes) {
                    if (!isAdded || view == null || generation != filterAnimGeneration) {
                        return@submitList
                    }
                    resetGridSpanAlignment(scrollToTop = false, layoutMode = state.layoutMode)
                    NotivoAnimations.resetRecyclerChildren(binding.rvNotes) { 1f }
                }
            }
        }

        collectWithLifecycle(viewModel.events) { event ->
            when (event) {
                is NoteListEvent.ShowUndoDelete -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        messageRes = R.string.note_moved_to_trash,
                        iconRes = R.drawable.ic_delete,
                        duration = Snackbar.LENGTH_LONG,
                        actionLabelRes = R.string.action_undo,
                        onAction = { viewModel.restoreDeletedNote(event.noteId) }
                    )
                }
                is NoteListEvent.ShowMessage -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        message = event.message,
                        iconRes = R.drawable.ic_info
                    )
                }
                NoteListEvent.NotePinned -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        messageRes = R.string.note_pinned,
                        iconRes = R.drawable.ic_pin
                    )
                }
                NoteListEvent.NoteUnpinned -> {
                    NotivoSnackbarHelper.show(
                        view = binding.root,
                        messageRes = R.string.note_unpinned,
                        iconRes = R.drawable.ic_pin
                    )
                }
            }
        }
    }

    private fun resetGridSpanAlignment(scrollToTop: Boolean, layoutMode: NoteLayoutMode) {
        if (scrollToTop) {
            // Recreating the LayoutManager clears detached/removed children and span lookups
            // before layout, preventing StaggeredGridLayoutManager from anchoring on a removed
            // position-0 view and dropping remaining items when scrollToPositionWithOffset runs.
            currentLayoutMode = layoutMode
            binding.rvNotes.layoutManager = createLayoutManager(layoutMode)
            return
        }
        val staggered = binding.rvNotes.layoutManager as? StaggeredGridLayoutManager
        if (staggered != null) {
            staggered.invalidateSpanAssignments()
            binding.rvNotes.requestLayout()
        }
    }

    private fun applyLayoutModeIfNeeded(mode: NoteLayoutMode) {
        if (currentLayoutMode == mode) return
        currentLayoutMode = mode
        binding.rvNotes.layoutManager = createLayoutManager(mode)
    }

    private fun createLayoutManager(mode: NoteLayoutMode): RecyclerView.LayoutManager {
        val spanCount = resources.getInteger(R.integer.notes_grid_span_count)
        return when (mode) {
            NoteLayoutMode.GRID -> StaggeredGridLayoutManager(
                spanCount,
                StaggeredGridLayoutManager.VERTICAL
            ).apply {
                gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS
            }
            NoteLayoutMode.LIST -> LinearLayoutManager(requireContext())
        }
    }

    private fun computeFilterDirection(oldFilter: NoteFilter?, newFilter: NoteFilter): Int {
        if (oldFilter == null) return 0
        val oldIndex = chipEntries.indexOfFirst { it.filter == oldFilter }
        val newIndex = chipEntries.indexOfFirst { it.filter == newFilter }
        if (oldIndex == -1 || newIndex == -1 || oldIndex == newIndex) return 0
        return if (newIndex > oldIndex) 1 else -1
    }

    private fun renderFilterChips(folders: List<Folder>, activeFilter: NoteFilter) {
        val foldersSignature = buildString {
            folders.forEach { append("|${it.id}:${it.name}:${it.isPrivate}") }
        }
        val chipGroup = binding.chipGroupFilters

        if (foldersSignature != renderedFoldersSignature) {
            renderedFoldersSignature = foldersSignature
            chipEntries.forEach { it.colorAnimator?.cancel() }
            chipEntries.clear()
            chipGroup.removeAllViews()

            val allChip = createFilterChip(
                text = getString(R.string.filter_all),
                checked = activeFilter is NoteFilter.All,
                showLock = false
            ) { chip ->
                chip.performHapticSafe(HapticFeedbackConstants.KEYBOARD_TAP)
                viewModel.selectFilter(NoteFilter.All)
            }
            chipEntries.add(ChipEntry(NoteFilter.All, showLock = false, chip = allChip))
            chipGroup.addView(allChip)

            folders.forEach { folder ->
                val filter = NoteFilter.ByFolder(folder.id)
                val isSelected = activeFilter == filter
                val folderChip = createFilterChip(
                    text = folder.name,
                    checked = isSelected,
                    showLock = folder.isPrivate
                ) { chip ->
                    chip.performHapticSafe(HapticFeedbackConstants.KEYBOARD_TAP)
                    if (viewModel.isFolderUnlocked(folder)) {
                        viewModel.selectFilter(filter)
                    } else {
                        syncChipCheckedStates(viewModel.uiState.value.activeFilter)
                        requestPrivateFolderUnlock(folder)
                    }
                }
                chipEntries.add(ChipEntry(filter, showLock = folder.isPrivate, chip = folderChip))
                chipGroup.addView(folderChip)
            }

            lastChipFilter = activeFilter
            applyChipStyles(activeFilter = activeFilter, animate = false)
            return
        }

        if (lastChipFilter != activeFilter) {
            val shouldAnimate = lastChipFilter != null
            lastChipFilter = activeFilter
            applyChipStyles(activeFilter = activeFilter, animate = shouldAnimate)
        }
    }

    private fun syncChipCheckedStates(activeFilter: NoteFilter) {
        chipEntries.forEach { entry ->
            entry.chip.isChecked = (entry.filter == activeFilter)
        }
    }

    private fun applyChipStyles(activeFilter: NoteFilter, animate: Boolean) {
        val context = requireContext()
        val selectedBg = ContextCompat.getColor(context, R.color.notivo_primary_container)
        val unselectedBg = ContextCompat.getColor(context, R.color.notivo_surface_container)
        val selectedFg = ContextCompat.getColor(context, R.color.notivo_on_primary_container)
        val unselectedFg = ContextCompat.getColor(context, R.color.notivo_on_surface_variant)

        chipEntries.forEach { entry ->
            val isSelected = entry.filter == activeFilter
            entry.chip.isChecked = isSelected
            NotivoAnimations.animateChipStyle(
                chip = entry.chip,
                selected = isSelected,
                targetBgColor = if (isSelected) selectedBg else unselectedBg,
                targetTextColor = if (isSelected) selectedFg else unselectedFg,
                animate = animate,
                existingAnimator = entry.colorAnimator,
                onAnimatorCreated = { entry.colorAnimator = it }
            )
            if (isSelected) {
                NotivoAnimations.scrollChipIntoCenter(binding.chipsScrollView, entry.chip)
            }
        }
    }

    private fun createFilterChip(
        text: String,
        checked: Boolean,
        showLock: Boolean,
        onClick: (Chip) -> Unit
    ): Chip {
        return Chip(requireContext()).apply {
            id = View.generateViewId()
            this.text = text
            isCheckable = true
            isChecked = checked
            applyNotivoPillBaseStyle()
            if (showLock) {
                setChipIconResource(R.drawable.ic_lock)
                isChipIconVisible = true
                chipIconSize = resources.displayMetrics.density * 14f
            }
            setOnClickListener { onClick(this) }
        }
    }

    private fun Chip.applyNotivoPillBaseStyle() {
        val density = resources.displayMetrics.density
        chipStrokeWidth = 0f
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCornerSizes(19f * density)
            .build()
        chipMinHeight = 38f * density
        chipStartPadding = 12f * density
        chipEndPadding = 12f * density
        setEnsureMinTouchTargetSize(false)
    }

    private fun renderEmptyState(state: NoteListUiState) {
        if (state.isLoading) {
            binding.emptyNotesContainer.visibility = View.GONE
            return
        }
        if (state.notes.isNotEmpty()) {
            binding.emptyNotesContainer.visibility = View.GONE
            binding.rvNotes.visibility = View.VISIBLE
            return
        }

        binding.rvNotes.visibility = View.GONE
        binding.emptyNotesContainer.visibility = View.VISIBLE

        val lockedFolder = state.lockedActiveFolder
        when {
            state.isCurrentFolderLocked && lockedFolder != null -> {
                binding.ivEmptyNotesIcon.setImageResource(R.drawable.ic_lock)
                binding.tvEmptyNotesTitle.setText(R.string.private_folder_locked_title)
                binding.tvEmptyNotesSubtitle.setText(R.string.private_folder_locked_subtitle)
                binding.btnEmptyCreateNote.setText(R.string.private_folder_unlock_cta)
                binding.btnEmptyCreateNote.visibility = View.VISIBLE
            }
            state.searchQuery.isNotBlank() -> {
                binding.ivEmptyNotesIcon.setImageResource(R.drawable.ic_search)
                binding.tvEmptyNotesTitle.setText(R.string.search_empty_title)
                binding.tvEmptyNotesSubtitle.text =
                    getString(R.string.search_empty_subtitle, state.searchQuery.trim())
                binding.btnEmptyCreateNote.visibility = View.GONE
            }
            else -> {
                binding.ivEmptyNotesIcon.setImageResource(R.drawable.ic_notes)
                binding.tvEmptyNotesTitle.setText(R.string.notes_empty_title)
                binding.tvEmptyNotesSubtitle.setText(R.string.notes_empty_subtitle)
                binding.btnEmptyCreateNote.setText(R.string.notes_empty_cta)
                binding.btnEmptyCreateNote.visibility = View.VISIBLE
            }
        }
    }

    private fun handleNoteClicked(note: Note, anchor: View? = null) {
        if (!note.isLocked) {
            openEditor(noteId = note.id, authorized = false, revealAnchor = anchor)
            return
        }

        val subtitle = note.title.ifBlank { getString(R.string.note_locked_preview) }
        AuthGateHelper.requestUnlock(
            fragment = this,
            requestKey = REQ_OPEN_LOCKED_NOTE,
            subtitle = subtitle,
            payload = Bundle().apply { putLong(EXTRA_NOTE_ID, note.id) },
            onBiometricSuccess = {
                openEditor(noteId = note.id, authorized = true)
            }
        )
    }

    private fun requestPrivateFolderUnlock(folder: Folder) {
        AuthGateHelper.requestUnlock(
            fragment = this,
            requestKey = REQ_UNLOCK_FOLDER,
            subtitle = folder.name,
            payload = Bundle().apply { putLong(FolderManagerFragment.EXTRA_FOLDER_ID, folder.id) },
            onBiometricSuccess = {
                viewModel.authorizePrivateFolder(folder.id)
            }
        )
    }

    private fun showNoteContextMenu(note: Note, @Suppress("UNUSED_PARAMETER") anchor: View) {
        val noteTitle = note.title.ifBlank { getString(R.string.note_untitled) }
        NotivoOptionSheet.show(
            context = requireContext(),
            title = noteTitle,
            subtitle = getString(R.string.note_options_title),
            options = listOf(
                NotivoOptionSheet.OptionItem(
                    id = MENU_PIN,
                    title = getString(if (note.isPinned) R.string.note_unpinned else R.string.editor_action_pin),
                    iconRes = R.drawable.ic_pin
                ),
                NotivoOptionSheet.OptionItem(
                    id = MENU_DELETE,
                    title = getString(R.string.editor_menu_delete),
                    iconRes = R.drawable.ic_delete,
                    isDestructive = true
                )
            )
        ) { selected ->
            when (selected.id) {
                MENU_PIN -> viewModel.togglePin(note)
                MENU_DELETE -> viewModel.softDeleteNote(note.id)
            }
        }
    }

    private fun showCreateFolderDialog() {
        FolderDialogHelper.show(requireContext()) { name, colorHex, isPrivate ->
            if (!isPrivate) {
                viewModel.createFolder(name, colorHex, false)
            } else {
                AuthGateHelper.ensurePinConfiguredThenProceed(
                    fragment = this,
                    requestKey = REQ_PIN_CREATE_PRIVATE_FOLDER,
                    payload = Bundle().apply {
                        putString(EXTRA_FOLDER_NAME, name)
                        putString(EXTRA_FOLDER_COLOR, colorHex)
                    },
                    onAlreadyConfigured = {
                        viewModel.createFolder(name, colorHex, true)
                    }
                )
            }
        }
    }

    private fun createNewNoteInActiveFolder(revealAnchor: View? = null) {
        val state = viewModel.uiState.value
        val lockedFolder = state.lockedActiveFolder
        if (lockedFolder != null) {
            requestPrivateFolderUnlock(lockedFolder)
            return
        }
        val folderId = (state.activeFilter as? NoteFilter.ByFolder)?.folderId ?: -1L
        val isPrivateUnlocked = folderId > 0L &&
            state.folders.any { it.id == folderId && it.isPrivate }
        openEditor(
            noteId = 0L,
            folderId = folderId,
            authorized = isPrivateUnlocked,
            revealAnchor = revealAnchor
        )
    }

    private fun openEditor(
        noteId: Long,
        folderId: Long = -1L,
        authorized: Boolean,
        revealAnchor: View? = null
    ) {
        val hasRevealOrigin = revealAnchor != null &&
            revealAnchor.isAttachedToWindow &&
            revealAnchor.width > 0 &&
            revealAnchor.height > 0
        navigateSafely(
            destinationId = R.id.noteEditorFragment,
            args = Bundle().apply {
                putLong("noteId", noteId)
                putLong("folderId", folderId)
                putBoolean("authorized", authorized)
                if (hasRevealOrigin) {
                    putRevealOrigin(revealAnchor)
                }
            },
            useRevealTransition = hasRevealOrigin
        )
    }

    companion object {
        internal const val REQ_OPEN_LOCKED_NOTE = "req_open_locked_note"
        internal const val REQ_UNLOCK_FOLDER = "req_unlock_folder"
        internal const val REQ_PIN_CREATE_PRIVATE_FOLDER = "req_pin_create_private_folder"
        private const val EXTRA_NOTE_ID = "extra_note_id"
        private const val EXTRA_FOLDER_NAME = "extra_folder_name"
        private const val EXTRA_FOLDER_COLOR = "extra_folder_color"
        private const val MENU_PIN = 1
        private const val MENU_DELETE = 2
    }
}
