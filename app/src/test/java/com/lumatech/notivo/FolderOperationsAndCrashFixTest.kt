package com.lumatech.notivo

import android.content.Context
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
import com.lumatech.notivo.domain.security.PrivateFolderSession
import com.lumatech.notivo.domain.usecase.folder.GetFoldersUseCase
import com.lumatech.notivo.domain.usecase.folder.SaveFolderUseCase
import com.lumatech.notivo.domain.usecase.note.DeleteNoteUseCase
import com.lumatech.notivo.domain.usecase.note.GetNoteByIdUseCase
import com.lumatech.notivo.domain.usecase.note.GetNotesUseCase
import com.lumatech.notivo.domain.usecase.note.SaveNoteUseCase
import com.lumatech.notivo.domain.usecase.note.TogglePinNoteUseCase
import com.lumatech.notivo.domain.usecase.note.UnlockNoteUseCase
import com.lumatech.notivo.ui.notes.editor.NoteEditorViewModel
import com.lumatech.notivo.ui.notes.list.NoteListViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.charset.StandardCharsets

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FolderOperationsAndCrashFixTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var context: Context
    private lateinit var database: NotivoDatabase
    private lateinit var folderRepository: FolderRepositoryImpl
    private lateinit var noteRepository: NoteRepositoryImpl
    private lateinit var preferencesManager: PreferencesManager
    private lateinit var privateFolderSession: PrivateFolderSession

    private class TestCryptoEngine : CryptoEngine {
        override fun encrypt(plainText: String): EncryptedPayload {
            return EncryptedPayload(
                cipherText = plainText.toByteArray(StandardCharsets.UTF_8),
                iv = ByteArray(12) { 1 }
            )
        }

        override fun decrypt(cipherText: ByteArray, iv: ByteArray): String {
            return String(cipherText, StandardCharsets.UTF_8)
        }

        override fun getSecurityLevel(): KeySecurityLevel = KeySecurityLevel.TEE
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(
            context,
            NotivoDatabase::class.java
        )
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .setTransactionExecutor { it.run() }
            .build()

        folderRepository = FolderRepositoryImpl(
            folderDao = database.folderDao(),
            ioDispatcher = testDispatcher,
            noteDao = database.noteDao()
        )
        noteRepository = NoteRepositoryImpl(
            noteDao = database.noteDao(),
            cryptoEngine = TestCryptoEngine(),
            cpuDispatcher = testDispatcher,
            ioDispatcher = testDispatcher
        )
        preferencesManager = PreferencesManager(context)
        privateFolderSession = PrivateFolderSession()
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun testDeletingFolderUnassignsNotesInDatabase() = testScope.runTest {
        val folderId = folderRepository.saveFolder(
            Folder(name = "Projekt", colorHex = "#123456")
        ).getOrThrow()

        val noteId = noteRepository.saveNote(
            Note(title = "Ważne zadanie", content = "Treść", folderId = folderId)
        ).getOrThrow()

        val noteBefore = database.noteDao().getById(noteId)
        assertEquals(folderId, noteBefore?.folderId)

        folderRepository.deleteFolder(folderId).getOrThrow()

        val noteAfter = database.noteDao().getById(noteId)
        assertNotNull(noteAfter)
        assertNull("Folder ID must be cleared (null) after folder is deleted", noteAfter?.folderId)
        assertNull("Folder must no longer exist in DB", database.folderDao().getById(folderId))
    }

    @Test
    fun testRenamingFolderDoesNotUnassignNotes() = testScope.runTest {
        val folderId = folderRepository.saveFolder(
            Folder(name = "Original Name", colorHex = "#123456")
        ).getOrThrow()

        val noteId = noteRepository.saveNote(
            Note(title = "Note in folder", content = "Content", folderId = folderId)
        ).getOrThrow()

        folderRepository.saveFolder(
            Folder(id = folderId, name = "New Name", colorHex = "#654321")
        ).getOrThrow()

        val note = database.noteDao().getById(noteId)
        assertEquals("Note must remain in folder after renaming", folderId, note?.folderId)

        val updatedFolder = database.folderDao().getById(folderId)
        assertEquals("New Name", updatedFolder?.name)
    }

    @Test
    fun testNoteEditorSanitizesInvalidFolderId() = testScope.runTest {
        val viewModel = NoteEditorViewModel(
            getNoteByIdUseCase = GetNoteByIdUseCase(noteRepository),
            saveNoteUseCase = SaveNoteUseCase(noteRepository),
            unlockNoteUseCase = UnlockNoteUseCase(noteRepository),
            deleteNoteUseCase = DeleteNoteUseCase(noteRepository),
            getFoldersUseCase = GetFoldersUseCase(folderRepository),
            saveFolderUseCase = SaveFolderUseCase(folderRepository),
            saveTaskUseCase = com.lumatech.notivo.domain.usecase.task.SaveTaskUseCase(
                com.lumatech.notivo.data.repository.TaskRepositoryImpl(database.taskDao())
            ),
            preferencesRepository = preferencesManager,
            privateFolderSession = privateFolderSession
        )

        viewModel.loadNote(noteId = 0L, initialFolderId = -1L, isAlreadyAuthorized = false)
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals("Invalid initial folder ID -1L must be sanitized to null", null, viewModel.uiState.value.folderId)

        viewModel.updateFolder(-5L)
        assertEquals("Invalid updated folder ID -5L must be sanitized to null", null, viewModel.uiState.value.folderId)
    }

    @Test
    fun testNoteListResetsFilterWhenFolderIsDeleted() = testScope.runTest {
        val folderId = folderRepository.saveFolder(
            Folder(name = "Tymczasowy", colorHex = "#FF0000")
        ).getOrThrow()

        val viewModel = NoteListViewModel(
            getNotesUseCase = GetNotesUseCase(noteRepository),
            getFoldersUseCase = GetFoldersUseCase(folderRepository),
            saveFolderUseCase = SaveFolderUseCase(folderRepository),
            deleteNoteUseCase = DeleteNoteUseCase(noteRepository),
            togglePinNoteUseCase = TogglePinNoteUseCase(noteRepository),
            preferencesRepository = preferencesManager,
            privateFolderSession = privateFolderSession
        )

        backgroundScope.launch { viewModel.uiState.collect {} }
        testDispatcher.scheduler.advanceUntilIdle()

        viewModel.selectFilter(NoteFilter.ByFolder(folderId))
        testDispatcher.scheduler.advanceUntilIdle()

        assertEquals(NoteFilter.ByFolder(folderId), viewModel.uiState.value.activeFilter)

        folderRepository.deleteFolder(folderId).getOrThrow()
        testDispatcher.scheduler.advanceUntilIdle()

        val currentFilter = viewModel.uiState.value.activeFilter
        assertEquals("Active filter should reset to NoteFilter.All when active folder is deleted", NoteFilter.All, currentFilter)
    }
}
