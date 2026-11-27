package com.lumatech.notivo

import android.content.Context
import android.provider.Settings
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import androidx.test.core.app.ApplicationProvider
import com.lumatech.notivo.domain.model.Note
import com.lumatech.notivo.domain.model.NoteFilter
import com.lumatech.notivo.domain.model.SortOrder
import com.lumatech.notivo.domain.repository.NoteRepository
import com.lumatech.notivo.domain.usecase.note.GetNotesUseCase
import com.lumatech.notivo.ui.common.NotivoAnimations
import com.lumatech.notivo.ui.notes.list.NoteAdapter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteGridAndFilterBugTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_Notivo)
    }

    @Test
    fun `filtering staggered grid to item previously in right column aligns it to left edge`() {
        val rv = RecyclerView(context)
        val layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL).apply {
            gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS
        }
        val adapter = NoteAdapter(onNoteClick = { _, _ -> })
        rv.layoutManager = layoutManager
        rv.adapter = adapter

        val noteLeft = Note(id = 1L, title = "Notatka A", content = "abc", folderId = 2L)
        val noteRight = Note(id = 2L, title = "Zabezpieczona", content = "", isLocked = true, folderId = 1L)

        adapter.submitList(listOf(noteLeft, noteRight))
        shadowOf(Looper.getMainLooper()).idle()
        measureAndLayout(rv)

        val rightHolderBefore = rv.findViewHolderForAdapterPosition(1)!!
        assertTrue(
            "Expected second note to start in right column",
            rightHolderBefore.itemView.left >= rv.width / 2
        )

        adapter.submitList(listOf(noteRight))
        shadowOf(Looper.getMainLooper()).idle()
        layoutManager.invalidateSpanAssignments()
        layoutManager.scrollToPositionWithOffset(0, 0)
        measureAndLayout(rv)

        val soleHolderAfter = rv.findViewHolderForAdapterPosition(0)!!
        assertTrue(
            "Filtered single note should align to left column, was left=${soleHolderAfter.itemView.left}",
            soleHolderAfter.itemView.left < rv.width / 2
        )
    }

    @Test
    fun `resetRecyclerChildren and cascade restore full alpha even when interrupted at zero alpha`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val rv = RecyclerView(context)
        rv.layoutManager = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL)
        val adapter = NoteAdapter(onNoteClick = { _, _ -> })
        rv.adapter = adapter

        val lockedNote = Note(id = 10L, title = "Tajna", content = "", isLocked = true, folderId = 1L)
        adapter.submitList(listOf(lockedNote))
        shadowOf(Looper.getMainLooper()).idle()
        measureAndLayout(rv)

        val child = rv.getChildAt(0)!!
        child.alpha = 0f

        NotivoAnimations.resetRecyclerChildren(rv) { 1f }
        assertEquals(1f, child.alpha, 0.001f)
    }

    @Test
    fun `GetNotesUseCase always includes locked notes assigned to Osobiste folder`() = runTest {
        val notes = listOf(
            Note(id = 1L, title = "Zwykla", content = "tekst", folderId = 2L),
            Note(id = 2L, title = "Sekret w osobistych", content = "", isLocked = true, folderId = 1L)
        )
        val repo = object : NoteRepository {
            private val flow = MutableStateFlow(notes)
            override fun observeActiveNotes(): Flow<List<Note>> = flow
            override fun observeDeletedNotes(): Flow<List<Note>> = MutableStateFlow(emptyList())
            override fun searchActiveNotes(query: String): Flow<List<Note>> = flow
            override fun observeActiveNoteCount(): Flow<Int> = MutableStateFlow(notes.size)
            override fun observeLockedNoteCount(): Flow<Int> = MutableStateFlow(1)
            override suspend fun getNoteById(id: Long, decrypt: Boolean) = Result.success(null)
            override suspend fun saveNote(note: Note) = Result.success(1L)
            override suspend fun lockNote(noteId: Long) = Result.success(Unit)
            override suspend fun unlockNotePermanently(noteId: Long) = Result.failure<Note>(NotImplementedError())
            override suspend fun togglePin(noteId: Long, isPinned: Boolean) = Result.success(Unit)
            override suspend fun softDeleteNote(noteId: Long) = Result.success(Unit)
            override suspend fun restoreNote(noteId: Long) = Result.success(Unit)
            override suspend fun deleteNotePermanently(noteId: Long) = Result.success(Unit)
            override suspend fun emptyTrash() = Result.success(Unit)
            override suspend fun getAllActiveNotesSnapshot() = Result.success(notes)
        }

        val result = GetNotesUseCase(repo)(
            query = "",
            filter = NoteFilter.ByFolder(1L),
            sortOrder = SortOrder.UPDATED_DESC
        ).first()

        assertEquals(listOf(2L), result.map { it.id })
    }

    private fun measureAndLayout(rv: RecyclerView) {
        rv.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        rv.layout(0, 0, 1080, 1920)
    }
}
