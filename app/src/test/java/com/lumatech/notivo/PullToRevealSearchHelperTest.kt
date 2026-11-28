package com.lumatech.notivo

import android.content.Context
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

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

    @Test
    fun `search bar animates both expand and collapse without layout margin jump`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val root = LayoutInflater.from(context)
            .inflate(R.layout.fragment_note_list, null, false)
        val searchContainer = root.findViewById<View>(R.id.searchBarContainer)
        val searchInput = root.findViewById<EditText>(R.id.etSearchNotes)
        val clearButton = root.findViewById<ImageButton>(R.id.btnClearSearch)
        val recyclerView = root.findViewById<RecyclerView>(R.id.rvNotes)
        val emptyView = root.findViewById<View>(R.id.emptyNotesContainer)
        val notesRoot = root.findViewById<ConstraintLayout>(R.id.notesRootContent)
        val chipsScroll = root.findViewById<View>(R.id.chipsScrollView)

        val chipsLp = chipsScroll.layoutParams as ConstraintLayout.LayoutParams
        assertEquals(chipsLp.topMargin, chipsLp.goneTopMargin)

        recyclerView.layoutManager = LinearLayoutManager(context)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        val helper = PullToRevealSearchHelper(
            searchContainer = searchContainer,
            searchInput = searchInput,
            clearButton = clearButton,
            recyclerView = recyclerView,
            emptyView = emptyView,
            rootContainer = notesRoot,
            aboveAnchorView = chipsScroll
        )

        val density = context.resources.displayMetrics.density
        val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 500f, 500f, 0)
        val halfPullY = 500f + touchSlop + 28f * density
        val halfPull = MotionEvent.obtain(downTime, downTime + 40, MotionEvent.ACTION_MOVE, 500f, halfPullY, 0)
        val up = MotionEvent.obtain(downTime, downTime + 80, MotionEvent.ACTION_UP, 500f, halfPullY, 0)

        recyclerView.dispatchTouchEvent(down)
        recyclerView.dispatchTouchEvent(halfPull)
        assertEquals(View.VISIBLE, searchContainer.visibility)
        assertTrue(searchContainer.pivotY > 0f)
        assertTrue(searchContainer.translationY > 0f)
        assertTrue(searchContainer.scaleY < 1f)

        recyclerView.dispatchTouchEvent(up)
        down.recycle()
        halfPull.recycle()
        up.recycle()

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550))
        assertEquals(1f, searchContainer.alpha, 0.01f)
        assertEquals(1f, searchContainer.scaleY, 0.01f)
        assertEquals(0f, searchContainer.translationY, 0.01f)

        helper.hide(animate = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550))
        assertEquals(View.GONE, searchContainer.visibility)

        helper.show(animate = true)
        assertEquals(View.VISIBLE, searchContainer.visibility)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550))
        assertEquals(1f, searchContainer.alpha, 0.01f)
        assertEquals(1f, searchContainer.scaleY, 0.01f)
        assertEquals(0f, searchContainer.translationY, 0.01f)

        helper.hide(animate = true)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550))
        assertEquals(View.GONE, searchContainer.visibility)
        val restoredLp = searchContainer.layoutParams as ViewGroup.MarginLayoutParams
        assertTrue(restoredLp.height > 0)

        helper.detach()
    }

    @Test
    fun `partial pull canceled back to top restores GONE cleanly`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val root = LayoutInflater.from(context)
            .inflate(R.layout.fragment_task_list, null, false)
        val searchContainer = root.findViewById<View>(R.id.taskSearchBarContainer)
        val searchInput = root.findViewById<EditText>(R.id.etSearchTasks)
        val clearButton = root.findViewById<ImageButton>(R.id.btnClearTaskSearch)
        val recyclerView = root.findViewById<RecyclerView>(R.id.rvTasks)
        val emptyView = root.findViewById<View>(R.id.emptyTasksContainer)
        val tasksRoot = root.findViewById<ConstraintLayout>(R.id.tasksRootContent)
        val tabCard = root.findViewById<View>(R.id.cardTaskTabSwitcher)

        val tabLp = tabCard.layoutParams as ConstraintLayout.LayoutParams
        assertEquals(tabLp.topMargin, tabLp.goneTopMargin)

        recyclerView.layoutManager = LinearLayoutManager(context)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        val helper = PullToRevealSearchHelper(
            searchContainer = searchContainer,
            searchInput = searchInput,
            clearButton = clearButton,
            recyclerView = recyclerView,
            emptyView = emptyView,
            rootContainer = tasksRoot,
            aboveAnchorView = tabCard
        )

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 500f, 500f, 0)
        val pullSlightly = MotionEvent.obtain(downTime, downTime + 30, MotionEvent.ACTION_MOVE, 500f, 520f, 0)
        val pushBack = MotionEvent.obtain(downTime, downTime + 60, MotionEvent.ACTION_MOVE, 500f, 500f, 0)
        val up = MotionEvent.obtain(downTime, downTime + 90, MotionEvent.ACTION_UP, 500f, 500f, 0)

        recyclerView.dispatchTouchEvent(down)
        recyclerView.dispatchTouchEvent(pullSlightly)
        recyclerView.dispatchTouchEvent(pushBack)
        recyclerView.dispatchTouchEvent(up)
        down.recycle()
        pullSlightly.recycle()
        pushBack.recycle()
        up.recycle()

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550))
        assertEquals(View.GONE, searchContainer.visibility)
        helper.detach()
    }

    @Test
    fun `search bar hides immediately on downward finger scroll without waiting for touch release`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val root = LayoutInflater.from(context)
            .inflate(R.layout.fragment_note_list, null, false)
        val searchContainer = root.findViewById<View>(R.id.searchBarContainer)
        val searchInput = root.findViewById<EditText>(R.id.etSearchNotes)
        val clearButton = root.findViewById<ImageButton>(R.id.btnClearSearch)
        val recyclerView = root.findViewById<RecyclerView>(R.id.rvNotes)
        val emptyView = root.findViewById<View>(R.id.emptyNotesContainer)
        val notesRoot = root.findViewById<ConstraintLayout>(R.id.notesRootContent)

        recyclerView.layoutManager = LinearLayoutManager(context)
        recyclerView.adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val item = View(parent.context).apply {
                    layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 400)
                }
                return object : RecyclerView.ViewHolder(item) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
            override fun getItemCount(): Int = 15
        }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 1920)

        val helper = PullToRevealSearchHelper(
            searchContainer = searchContainer,
            searchInput = searchInput,
            clearButton = clearButton,
            recyclerView = recyclerView,
            emptyView = emptyView,
            rootContainer = notesRoot,
            aboveAnchorView = root.findViewById(R.id.chipsScrollView)
        )

        helper.show(animate = false)
        assertEquals(View.VISIBLE, searchContainer.visibility)

        val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        val t0 = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 500f, 1000f, 0)
        val scrollDownMove = MotionEvent.obtain(
            t0,
            t0 + 40,
            MotionEvent.ACTION_MOVE,
            500f,
            1000f - touchSlop - 40f,
            0
        )
        val up = MotionEvent.obtain(
            t0,
            t0 + 80,
            MotionEvent.ACTION_UP,
            500f,
            1000f - touchSlop - 40f,
            0
        )

        val observedAlphas = mutableListOf<Float>()
        lateinit var sampler: android.view.Choreographer.FrameCallback
        sampler = android.view.Choreographer.FrameCallback {
            observedAlphas.add(searchContainer.alpha)
            if (searchContainer.visibility == View.VISIBLE && observedAlphas.size < 60) {
                android.view.Choreographer.getInstance().postFrameCallback(sampler)
            }
        }
        android.view.Choreographer.getInstance().postFrameCallback(sampler)

        recyclerView.dispatchTouchEvent(down)
        recyclerView.dispatchTouchEvent(scrollDownMove)

        // Collapse progresses gradually over multiple frames before touch release
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertEquals(View.GONE, searchContainer.visibility)
        assertTrue(
            "Expected slow, smooth multi-frame gradual collapse, observed alphas=$observedAlphas",
            observedAlphas.count { it in 0.1f..0.95f } >= 14
        )

        recyclerView.dispatchTouchEvent(up)
        down.recycle()
        scrollDownMove.recycle()
        up.recycle()

        // Active non-blank query must remain visible on downward scroll
        searchInput.setText("notatka")
        helper.onTextChanged("notatka")
        assertEquals(View.VISIBLE, searchContainer.visibility)
        val t1 = SystemClock.uptimeMillis()
        val down2 = MotionEvent.obtain(t1, t1, MotionEvent.ACTION_DOWN, 500f, 1000f, 0)
        val move2 = MotionEvent.obtain(t1, t1 + 40, MotionEvent.ACTION_MOVE, 500f, 700f, 0)
        val up2 = MotionEvent.obtain(t1, t1 + 80, MotionEvent.ACTION_UP, 500f, 700f, 0)
        recyclerView.dispatchTouchEvent(down2)
        recyclerView.dispatchTouchEvent(move2)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550))
        assertEquals(View.VISIBLE, searchContainer.visibility)
        recyclerView.dispatchTouchEvent(up2)
        down2.recycle()
        move2.recycle()
        up2.recycle()

        helper.detach()
    }
}
