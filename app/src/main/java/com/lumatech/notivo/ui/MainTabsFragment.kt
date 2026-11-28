package com.lumatech.notivo.ui

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import com.lumatech.notivo.R
import com.lumatech.notivo.databinding.FragmentMainTabsBinding
import com.lumatech.notivo.ui.common.BindingFragment
import com.lumatech.notivo.ui.common.ExpandableFabView
import com.lumatech.notivo.ui.dashboard.DashboardFragment
import com.lumatech.notivo.ui.folders.FolderManagerFragment
import com.lumatech.notivo.ui.notes.list.NoteListFragment
import com.lumatech.notivo.ui.tasks.TaskListFragment

/**
 * Hosts the three primary tabs side-by-side inside [TabSwipeContainerLayout] so horizontal
 * swipes and bottom-bar tab switches glide across one continuous canvas.
 */
class MainTabsFragment : BindingFragment<FragmentMainTabsBinding>(
    FragmentMainTabsBinding::inflate
) {

    private var selectedTabIndex: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTabIndex = savedInstanceState?.getInt(KEY_SELECTED_TAB_INDEX)
            ?: (activity as? MainActivity)?.currentTopLevelTabIndex
            ?: 0

        listOf(
            NoteListFragment.REQ_OPEN_LOCKED_NOTE,
            NoteListFragment.REQ_UNLOCK_FOLDER,
            NoteListFragment.REQ_PIN_CREATE_PRIVATE_FOLDER,
            FolderManagerFragment.REQ_SELECT_FOLDER,
            DashboardFragment.REQ_OPEN_DASHBOARD_LOCKED_NOTE
        ).forEach { requestKey ->
            parentFragmentManager.setFragmentResultListener(requestKey, this) { key, bundle ->
                childFragmentManager.setFragmentResult(key, bundle)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (childFragmentManager.findFragmentById(R.id.tabNotesContainer) == null) {
            childFragmentManager.beginTransaction()
                .setReorderingAllowed(true)
                .add(R.id.tabNotesContainer, NoteListFragment())
                .add(R.id.tabTasksContainer, TaskListFragment())
                .add(R.id.tabDashboardContainer, DashboardFragment())
                .commit()
        }

        val initialIndex = (activity as? MainActivity)?.currentTopLevelTabIndex ?: selectedTabIndex
        selectedTabIndex = initialIndex.coerceIn(0, TAB_COUNT - 1)

        binding.mainTabsPager.apply {
            isSwipeEnabled = {
                isAdded && findActiveExpandedFab() == null
            }
            currentTabIndexProvider = { selectedTabIndex }
            tabCountProvider = { TAB_COUNT }
            onSwipeToTab = { targetIndex ->
                selectedTabIndex = targetIndex.coerceIn(0, TAB_COUNT - 1)
                (activity as? MainActivity)?.onPagerTabSelected(selectedTabIndex)
            }
            onTabSettled = { settledIndex ->
                (activity as? MainActivity)?.onPagerTabSettled(settledIndex)
            }
            setCurrentTab(selectedTabIndex, smooth = false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_SELECTED_TAB_INDEX, selectedTabIndex)
    }

    fun selectTab(index: Int, smooth: Boolean = true) {
        val target = index.coerceIn(0, TAB_COUNT - 1)
        findActiveExpandedFab()?.collapse()
        selectedTabIndex = target
        if (view != null) {
            binding.mainTabsPager.setCurrentTab(target, smooth = smooth)
        }
    }

    fun findActiveExpandedFab(): ExpandableFabView? {
        if (view == null) return null
        val container: View = when (selectedTabIndex) {
            0 -> binding.tabNotesContainer
            1 -> binding.tabTasksContainer
            2 -> binding.tabDashboardContainer
            else -> return null
        }
        return findExpandedFab(container)
    }

    private fun findExpandedFab(root: View): ExpandableFabView? {
        if (root is ExpandableFabView && root.isExpanded) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findExpandedFab(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    companion object {
        private const val KEY_SELECTED_TAB_INDEX = "key_selected_tab_index"
        private const val TAB_COUNT = 3
    }
}
