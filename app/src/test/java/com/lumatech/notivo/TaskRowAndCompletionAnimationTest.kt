package com.lumatech.notivo

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.lumatech.notivo.domain.model.Task
import com.lumatech.notivo.domain.model.TaskPriority
import com.lumatech.notivo.ui.tasks.TaskAdapter
import com.lumatech.notivo.ui.tasks.TaskListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class TaskRowAndCompletionAnimationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_Notivo)
    }

    @Test
    fun `priority indicator is a vertical inset pill with rounded corners`() {
        val card = LayoutInflater.from(context).inflate(R.layout.item_task_row, null, false)
        card.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        card.layout(0, 0, card.measuredWidth, card.measuredHeight)

        val stripe = card.findViewById<View>(R.id.viewPriorityStripe)
        assertTrue("Priority pill should have positive width", stripe.width > 0)
        assertTrue(
            "Priority pill should be vertical (height > width), was ${stripe.width}x${stripe.height}",
            stripe.height > stripe.width
        )
        assertTrue("Priority pill should be inset from card left edge", stripe.left > 0)
        assertTrue("Priority pill should be inset from card top edge", stripe.top > 0)
        assertTrue("Priority pill should be inset from card bottom edge", stripe.bottom < card.height)

        val drawable = stripe.background as GradientDrawable
        assertTrue("Priority pill should have rounded corner radius", drawable.cornerRadius > 0f)
    }

    @Test
    fun `checking active task checkbox slides task off to the right and triggers completion callback`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

        val rv = RecyclerView(context)
        rv.layoutManager = LinearLayoutManager(context)
        val toggled = mutableListOf<Pair<Long, Boolean>>()
        val adapter = TaskAdapter(
            onTaskToggle = { task, completed -> toggled.add(task.id to completed) },
            onTaskClick = {},
            onTaskLongClick = { _, _ -> }
        )
        rv.adapter = adapter

        val activeTask = Task(id = 42L, title = "Sprawdzić raport", priority = TaskPriority.HIGH)
        adapter.submitList(listOf(TaskListItem.TaskRow(activeTask, highlightHighPriority = true)))
        shadowOf(Looper.getMainLooper()).idle()
        measureAndLayout(rv)

        val holder = rv.findViewHolderForAdapterPosition(0)!!
        val card = holder.itemView.findViewById<View>(R.id.taskCardRoot)
        val checkbox = holder.itemView.findViewById<CheckBox>(R.id.cbTaskDone)

        checkbox.performClick()
        assertFalse(checkbox.isClickable)

        // Advance past strikethrough (260ms) + slide-out (240ms)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))

        assertTrue(
            "Expected task card to translate off to the right, translationX=${card.translationX}",
            card.translationX >= rv.width.toFloat()
        )
        assertEquals(0f, card.alpha, 0.01f)
        assertEquals(listOf(42L to true), toggled)
    }

    @Test
    fun `unchecking archived task does not slide right and invokes callback`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)

        val rv = RecyclerView(context)
        rv.layoutManager = LinearLayoutManager(context)
        val toggled = mutableListOf<Pair<Long, Boolean>>()
        val adapter = TaskAdapter(
            onTaskToggle = { task, completed -> toggled.add(task.id to completed) },
            onTaskClick = {},
            onTaskLongClick = { _, _ -> }
        )
        rv.adapter = adapter

        val archivedTask = Task(
            id = 77L,
            title = "Zarchiwizowane",
            isCompleted = true,
            isArchived = true
        )
        adapter.submitList(listOf(TaskListItem.TaskRow(archivedTask, highlightHighPriority = false)))
        shadowOf(Looper.getMainLooper()).idle()
        measureAndLayout(rv)

        val holder = rv.findViewHolderForAdapterPosition(0)!!
        val card = holder.itemView.findViewById<View>(R.id.taskCardRoot)
        val checkbox = holder.itemView.findViewById<CheckBox>(R.id.cbTaskDone)

        checkbox.performClick()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))

        assertEquals(0f, card.translationX, 0.01f)
        assertEquals(listOf(77L to false), toggled)
    }

    @Test
    fun `checking active task with animations disabled still triggers completion callback`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        val rv = RecyclerView(context)
        rv.layoutManager = LinearLayoutManager(context)
        val toggled = mutableListOf<Pair<Long, Boolean>>()
        val adapter = TaskAdapter(
            onTaskToggle = { task, completed -> toggled.add(task.id to completed) },
            onTaskClick = {},
            onTaskLongClick = { _, _ -> }
        )
        rv.adapter = adapter

        val activeTask = Task(id = 99L, title = "Bez animacji")
        adapter.submitList(listOf(TaskListItem.TaskRow(activeTask, highlightHighPriority = false)))
        shadowOf(Looper.getMainLooper()).idle()
        measureAndLayout(rv)

        val checkbox = rv.findViewHolderForAdapterPosition(0)!!
            .itemView.findViewById<CheckBox>(R.id.cbTaskDone)
        checkbox.performClick()

        assertEquals(listOf(99L to true), toggled)
    }

    private fun measureAndLayout(rv: RecyclerView) {
        rv.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        rv.layout(0, 0, 1080, 1920)
    }
}
