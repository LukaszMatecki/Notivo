package com.lumatech.notivo

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.lumatech.notivo.ui.common.ARG_REVEAL_CENTER_X
import com.lumatech.notivo.ui.common.ARG_REVEAL_CENTER_Y
import com.lumatech.notivo.ui.common.ARG_REVEAL_START_RADIUS
import com.lumatech.notivo.ui.common.PullToRevealSearchHelper
import com.lumatech.notivo.ui.common.putRevealOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PullToRevealSearchHelperTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_Notivo)
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    @Test
    fun `search bar starts hidden, reveals on pull-down, clears query, and hides on second clear`() {
        val root = LayoutInflater.from(context)
            .inflate(R.layout.fragment_note_list, null, false)
        val searchContainer = root.findViewById<View>(R.id.searchBarContainer)
        val searchInput = root.findViewById<EditText>(R.id.etSearchNotes)
        val clearButton = root.findViewById<ImageButton>(R.id.btnClearSearch)
        val recyclerView = root.findViewById<RecyclerView>(R.id.rvNotes)
        val emptyView = root.findViewById<View>(R.id.emptyNotesContainer)
        val notesRoot = root.findViewById<ConstraintLayout>(R.id.notesRootContent)

        recyclerView.layoutManager = LinearLayoutManager(context)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        assertEquals(View.GONE, searchContainer.visibility)

        val helper = PullToRevealSearchHelper(
            searchContainer = searchContainer,
            searchInput = searchInput,
            clearButton = clearButton,
            recyclerView = recyclerView,
            emptyView = emptyView,
            rootContainer = notesRoot,
            aboveAnchorView = root.findViewById(R.id.chipsScrollView)
        )

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 500f, 500f, 0)
        val move = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_MOVE, 500f, 700f, 0)
        val up = MotionEvent.obtain(downTime, downTime + 80, MotionEvent.ACTION_UP, 500f, 700f, 0)

        recyclerView.dispatchTouchEvent(down)
        recyclerView.dispatchTouchEvent(move)
        recyclerView.dispatchTouchEvent(up)
        down.recycle()
        move.recycle()
        up.recycle()

        assertEquals(View.VISIBLE, searchContainer.visibility)

        searchInput.setText("zakupy")
        helper.onTextChanged("zakupy")
        clearButton.performClick()
        assertEquals("", searchInput.text.toString())
        assertEquals(View.VISIBLE, searchContainer.visibility)

        clearButton.performClick()
        assertEquals(View.GONE, searchContainer.visibility)

        helper.syncWithQuery(hasQuery = true)
        assertEquals(View.VISIBLE, searchContainer.visibility)

        helper.detach()
    }

    @Test
    fun `task search bar reveals on downward swipe over empty container`() {
        val root = LayoutInflater.from(context)
            .inflate(R.layout.fragment_task_list, null, false)
        val searchContainer = root.findViewById<View>(R.id.taskSearchBarContainer)
        val searchInput = root.findViewById<EditText>(R.id.etSearchTasks)
        val clearButton = root.findViewById<ImageButton>(R.id.btnClearTaskSearch)
        val recyclerView = root.findViewById<RecyclerView>(R.id.rvTasks)
        val emptyView = root.findViewById<View>(R.id.emptyTasksContainer)
        val tasksRoot = root.findViewById<ConstraintLayout>(R.id.tasksRootContent)

        recyclerView.visibility = View.GONE
        emptyView.visibility = View.VISIBLE

        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        assertEquals(View.GONE, searchContainer.visibility)

        val helper = PullToRevealSearchHelper(
            searchContainer = searchContainer,
            searchInput = searchInput,
            clearButton = clearButton,
            recyclerView = recyclerView,
            emptyView = emptyView,
            rootContainer = tasksRoot,
            aboveAnchorView = root.findViewById(R.id.cardTaskTabSwitcher)
        )

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 400f, 800f, 0)
        val move = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_MOVE, 400f, 980f, 0)
        val up = MotionEvent.obtain(downTime, downTime + 80, MotionEvent.ACTION_UP, 400f, 980f, 0)

        emptyView.dispatchTouchEvent(down)
        emptyView.dispatchTouchEvent(move)
        emptyView.dispatchTouchEvent(up)
        down.recycle()
        move.recycle()
        up.recycle()

        assertEquals(View.VISIBLE, searchContainer.visibility)
        helper.detach()
    }

    @Test
    fun `empty state titles stay at identical vertical position across notes, tasks, and archive`() {
        val inflater = LayoutInflater.from(context)
        val notesRoot = inflater.inflate(R.layout.fragment_note_list, null, false)
        val tasksRoot = inflater.inflate(R.layout.fragment_task_list, null, false)
        val trashRoot = inflater.inflate(R.layout.fragment_trash, null, false)

        notesRoot.findViewById<View>(R.id.emptyNotesContainer).visibility = View.VISIBLE
        tasksRoot.findViewById<View>(R.id.emptyTasksContainer).visibility = View.VISIBLE
        trashRoot.findViewById<View>(R.id.emptyTrashContainer).visibility = View.VISIBLE

        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)

        notesRoot.measure(widthSpec, heightSpec)
        notesRoot.layout(0, 0, 1080, 1920)
        tasksRoot.measure(widthSpec, heightSpec)
        tasksRoot.layout(0, 0, 1080, 1920)
        trashRoot.measure(widthSpec, heightSpec)
        trashRoot.layout(0, 0, 1080, 1920)

        val notesEmptyTop = notesRoot.findViewById<View>(R.id.emptyNotesContainer).top
        val tasksEmptyTop = tasksRoot.findViewById<View>(R.id.emptyTasksContainer).top
        val trashEmptyTop = trashRoot.findViewById<View>(R.id.emptyTrashContainer).top
        assertEquals(notesEmptyTop, tasksEmptyTop)
        assertEquals(notesEmptyTop, trashEmptyTop)

        val notesTitleTop = notesRoot.findViewById<View>(R.id.tvEmptyNotesTitle).top
        val tasksTitleTop = tasksRoot.findViewById<View>(R.id.tvEmptyTasksTitle).top
        assertEquals(notesTitleTop, tasksTitleTop)

        tasksRoot.findViewById<View>(R.id.btnEmptyAddTask).visibility = View.GONE
        tasksRoot.measure(widthSpec, heightSpec)
        tasksRoot.layout(0, 0, 1080, 1920)
        assertEquals(tasksTitleTop, tasksRoot.findViewById<View>(R.id.tvEmptyTasksTitle).top)
    }

    @Test
    fun `putRevealOrigin writes center coordinates and radius for laid out attached view`() {
        val activity = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java)
            .setup()
            .get()
        val button = View(activity).apply {
            layoutParams = android.view.ViewGroup.LayoutParams(120, 120)
        }
        activity.setContentView(button)
        button.measure(
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.EXACTLY)
        )
        button.layout(100, 200, 220, 320)

        val bundle = Bundle().putRevealOrigin(button)
        assertTrue(bundle.containsKey(ARG_REVEAL_CENTER_X))
        assertTrue(bundle.containsKey(ARG_REVEAL_CENTER_Y))
        assertEquals(60f, bundle.getFloat(ARG_REVEAL_START_RADIUS), 0.01f)
    }
}
