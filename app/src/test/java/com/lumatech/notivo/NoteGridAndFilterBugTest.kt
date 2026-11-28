package com.lumatech.notivo

import android.content.Context
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.lumatech.notivo.data.db.NotivoDatabase
import com.lumatech.notivo.data.preferences.PreferencesManager
import com.lumatech.notivo.data.repository.FolderRepositoryImpl
import com.lumatech.notivo.data.repository.NoteRepositoryImpl
import com.lumatech.notivo.data.security.CryptoEngine
import com.lumatech.notivo.data.security.EncryptedPayload
import com.lumatech.notivo.data.security.KeySecurityLevel
import com.lumatech.notivo.domain.model.Folder
import com.lumatech.notivo.domain.model.Note
import com.lumatech.notivo.domain.model.NoteFilter
import com.lumatech.notivo.domain.model.SortOrder
import com.lumatech.notivo.domain.repository.NoteRepository
import com.lumatech.notivo.domain.security.PrivateFolderSession
import com.lumatech.notivo.domain.usecase.folder.GetFoldersUseCase
import com.lumatech.notivo.domain.usecase.folder.SaveFolderUseCase
import com.lumatech.notivo.domain.usecase.note.DeleteNoteUseCase
import com.lumatech.notivo.domain.usecase.note.GetNotesUseCase
import com.lumatech.notivo.domain.usecase.note.TogglePinNoteUseCase
import com.lumatech.notivo.ui.common.NotivoAnimations
import com.lumatech.notivo.ui.notes.list.NoteAdapter
import com.lumatech.notivo.ui.notes.list.NoteListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets
import java.time.Duration
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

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

    @Test
    fun `filtering with DefaultItemAnimator and cascade keeps locked note visible in left column`() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Notivo)

        val root = FrameLayout(activity)
        val rv = RecyclerView(activity)
        fun newGridLayoutManager() = StaggeredGridLayoutManager(2, StaggeredGridLayoutManager.VERTICAL).apply {
            gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_MOVE_ITEMS_BETWEEN_SPANS
        }
        val defaultAnimator = DefaultItemAnimator()
        val adapter = NoteAdapter(onNoteClick = { _, _ -> })
        rv.layoutManager = newGridLayoutManager()
        rv.itemAnimator = defaultAnimator
        rv.adapter = adapter
        root.addView(rv, FrameLayout.LayoutParams(1080, 1920))
        activity.setContentView(root)

        val unlockedNote = Note(
            id = 1L,
            title = "Studia",
            content = "Długi opis notatki w innym folderze\nlinia 2\nlinia 3",
            isLocked = false,
            folderId = 2L
        )
        val lockedNote = Note(
            id = 2L,
            title = "Sekret",
            content = "",
            isLocked = true,
            folderId = 1L
        )

        adapter.submitList(listOf(unlockedNote, lockedNote))
        shadowOf(Looper.getMainLooper()).idle()
        measureAndLayout(rv)

        val rightBefore = rv.findViewHolderForAdapterPosition(1)!!
        assertTrue(rightBefore.itemView.left >= rv.width / 2)

        var committed = false
        var itemAnimatorDuringPreDraw: RecyclerView.ItemAnimator? = defaultAnimator
        rv.itemAnimator?.endAnimations()
        rv.itemAnimator = null
        adapter.submitList(listOf(lockedNote)) {
            committed = true
            NotivoAnimations.resetRecyclerChildren(rv) { 1f }
            rv.layoutManager = newGridLayoutManager()
            rv.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    rv.viewTreeObserver.removeOnPreDrawListener(this)
                    itemAnimatorDuringPreDraw = rv.itemAnimator
                    return true
                }
            })
            NotivoAnimations.animateRecyclerCascade(
                recyclerView = rv,
                direction = 1,
                onPreDrawDispatched = { rv.itemAnimator = defaultAnimator }
            ) { 1f }
        }

        val deadline = System.currentTimeMillis() + 2000L
        while (!committed && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!committed) Thread.sleep(10)
        }
        assertTrue("Expected AsyncListDiffer commit callback to run", committed)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(650))

        val soleHolder = rv.findViewHolderForAdapterPosition(0)!!
        assertEquals(null, itemAnimatorDuringPreDraw)
        assertTrue(
            "Filtered locked note should sit in left column, was left=${soleHolder.itemView.left}",
            soleHolder.itemView.left < rv.width / 2
        )
        assertEquals(1f, soleHolder.itemView.alpha, 0.01f)
        assertEquals(0f, soleHolder.itemView.translationX, 0.5f)
        assertEquals(0f, soleHolder.itemView.translationY, 0.5f)
        assertEquals(
            View.VISIBLE,
            soleHolder.itemView.findViewById<View>(R.id.lockedPlaceholder).visibility
        )
        assertTrue(rv.itemAnimator === defaultAnimator)

        // Transition via empty GONE state -> unprotected folder containing locked note
        rv.visibility = View.GONE
        var emptyCommitted = false
        adapter.submitList(emptyList()) { emptyCommitted = true }
        val emptyDeadline = System.currentTimeMillis() + 2000L
        while (!emptyCommitted && System.currentTimeMillis() < emptyDeadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!emptyCommitted) Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()

        rv.visibility = View.VISIBLE
        var reboundCommitted = false
        rv.itemAnimator?.endAnimations()
        rv.itemAnimator = null
        adapter.submitList(listOf(lockedNote)) {
            reboundCommitted = true
            NotivoAnimations.resetRecyclerChildren(rv) { 1f }
            rv.layoutManager = newGridLayoutManager()
            NotivoAnimations.animateRecyclerCascade(
                recyclerView = rv,
                direction = -1,
                onPreDrawDispatched = { rv.itemAnimator = defaultAnimator }
            ) { 1f }
        }
        val reboundDeadline = System.currentTimeMillis() + 2000L
        while (!reboundCommitted && System.currentTimeMillis() < reboundDeadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!reboundCommitted) Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(650))

        val reboundHolder = rv.findViewHolderForAdapterPosition(0)!!
        assertEquals(1f, reboundHolder.itemView.alpha, 0.01f)
        assertEquals(
            View.VISIBLE,
            reboundHolder.itemView.findViewById<View>(R.id.lockedPlaceholder).visibility
        )
        assertTrue(reboundHolder.itemView.left < rv.width / 2)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `NoteListViewModel retains locked notes when filtering by unprotected folder`() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        try {
            val db = Room.inMemoryDatabaseBuilder(context, NotivoDatabase::class.java)
                .allowMainThreadQueries()
                .setQueryExecutor { it.run() }
                .setTransactionExecutor { it.run() }
                .build()
            try {
                val crypto = object : CryptoEngine {
                    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
                    override fun encrypt(plainText: String): EncryptedPayload {
                        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                        cipher.init(Cipher.ENCRYPT_MODE, key)
                        return EncryptedPayload(cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8)), cipher.iv)
                    }
                    override fun decrypt(cipherText: ByteArray, iv: ByteArray): String {
                        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                        return String(cipher.doFinal(cipherText), StandardCharsets.UTF_8)
                    }
                    override fun getSecurityLevel(): KeySecurityLevel = KeySecurityLevel.TEE
                }
                val noteRepo = NoteRepositoryImpl(db.noteDao(), crypto, testDispatcher, testDispatcher)
                val folderRepo = FolderRepositoryImpl(db.folderDao(), testDispatcher)
                val prefsRepo = PreferencesManager(context)
                val session = PrivateFolderSession()

                val osobisteId = folderRepo.saveFolder(
                    Folder(name = "Osobiste", colorHex = "#4285F4", isPrivate = false)
                ).getOrThrow()
                val studiaId = folderRepo.saveFolder(
                    Folder(name = "Studia", colorHex = "#34A853", isPrivate = false)
                ).getOrThrow()
                val prywatneId = folderRepo.saveFolder(
                    Folder(name = "Prywatne", colorHex = "#EA4335", isPrivate = true)
                ).getOrThrow()

                noteRepo.saveNote(Note(title = "Wyklad", content = "Notatka", folderId = studiaId))
                val lockedId = noteRepo.saveNote(
                    Note(title = "PINy", content = "1234", isLocked = true, folderId = osobisteId)
                ).getOrThrow()
                noteRepo.saveNote(Note(title = "Tajna w prywatnym", content = "abc", folderId = prywatneId))

                val vm = NoteListViewModel(
                    getNotesUseCase = GetNotesUseCase(noteRepo),
                    getFoldersUseCase = GetFoldersUseCase(folderRepo),
                    saveFolderUseCase = SaveFolderUseCase(folderRepo),
                    deleteNoteUseCase = DeleteNoteUseCase(noteRepo),
                    togglePinNoteUseCase = TogglePinNoteUseCase(noteRepo),
                    preferencesRepository = prefsRepo,
                    privateFolderSession = session
                )

                val collectJob = backgroundScope.launch { vm.uiState.collect {} }
                advanceUntilIdle()

                vm.selectFilter(NoteFilter.ByFolder(osobisteId))
                advanceUntilIdle()
                shadowOf(Looper.getMainLooper()).idle()
                advanceUntilIdle()

                val state = vm.uiState.value
                assertEquals(NoteFilter.ByFolder(osobisteId), state.activeFilter)
                assertEquals(NoteFilter.ByFolder(osobisteId), state.notesFilter)
                assertFalse(state.isCurrentFolderLocked)
                assertEquals(listOf(lockedId), state.notes.map { it.id })
                assertTrue(state.notes.single().isLocked)
                collectJob.cancel()
            } finally {
                db.close()
                shadowOf(Looper.getMainLooper()).idle()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun measureAndLayout(rv: RecyclerView) {
        rv.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        rv.layout(0, 0, 1080, 1920)
    }
}
