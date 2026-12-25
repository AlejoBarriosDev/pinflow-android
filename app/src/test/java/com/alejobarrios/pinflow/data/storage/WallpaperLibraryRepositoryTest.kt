package com.alejobarrios.pinflow.data.storage

import com.alejobarrios.pinflow.domain.model.MediaSource
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class WallpaperLibraryRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleItem(
        id: String,
        createdAtEpochMs: Long,
        localFilePath: String = "",
        thumbnailPath: String? = null,
        title: String = "Item $id",
        mediaType: MediaType = MediaType.VIDEO_MP4,
        source: MediaSource = MediaSource.PINTEREST,
    ): WallpaperItem = WallpaperItem(
        id = id,
        title = title,
        sourceUrl = "https://pinterest.com/pin/$id",
        resolvedMediaUrl = "https://v1.pinimg.com/videos/$id.mp4",
        localFilePath = localFilePath,
        thumbnailPath = thumbnailPath,
        mediaType = mediaType,
        source = source,
        width = 1080,
        height = 1920,
        fileSizeBytes = 1024L,
        createdAtEpochMs = createdAtEpochMs,
    )

    @Test
    fun emptyInit_returnsEmptyListAndZeroSize() = runTest {
        val baseDir = tempFolder.newFolder("empty_repo")
        val repo = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))

        assertTrue(repo.itemsFlow.value.isEmpty())
        assertTrue(repo.getAll().isEmpty())
        assertNull(repo.getById("missing"))
        assertEquals(0L, repo.totalLibrarySizeBytes())
    }

    @Test
    fun upsert_sortsNewestFirstWithDeterministicIdTieBreak() = runTest {
        val baseDir = tempFolder.newFolder("sort_repo")
        val repo = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))

        repo.upsert(sampleItem(id = "old", createdAtEpochMs = 1_000L))
        repo.upsert(sampleItem(id = "b_tie", createdAtEpochMs = 2_000L))
        repo.upsert(sampleItem(id = "a_tie", createdAtEpochMs = 2_000L))
        repo.upsert(sampleItem(id = "newest", createdAtEpochMs = 3_000L))

        val ids = repo.getAll().map { it.id }
        assertEquals(listOf("newest", "a_tie", "b_tie", "old"), ids)
        assertEquals(ids, repo.itemsFlow.value.map { it.id })
    }

    @Test
    fun upsert_duplicateIdReplacesExistingItem() = runTest {
        val baseDir = tempFolder.newFolder("dup_repo")
        val repo = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))

        repo.upsert(sampleItem(id = "w1", createdAtEpochMs = 1_000L, title = "Original"))
        repo.upsert(sampleItem(id = "w1", createdAtEpochMs = 5_000L, title = "Updated", mediaType = MediaType.VIDEO_HLS))

        val all = repo.getAll()
        assertEquals(1, all.size)
        val updated = repo.getById("w1")
        assertNotNull(updated)
        assertEquals("Updated", updated?.title)
        assertEquals(MediaType.VIDEO_HLS, updated?.mediaType)
        assertEquals(5_000L, updated?.createdAtEpochMs)
    }

    @Test
    fun atomicPersistence_survivesFreshRepositoryInstanceWithoutLeftoverTempFile() = runTest {
        val baseDir = tempFolder.newFolder("persist_repo")
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo1 = WallpaperLibraryRepository(baseDir, ioDispatcher = dispatcher)

        repo1.upsert(sampleItem(id = "p1", createdAtEpochMs = 100L))
        repo1.upsert(sampleItem(id = "p2", createdAtEpochMs = 200L))

        val libraryFile = File(baseDir, WallpaperLibraryRepository.LIBRARY_FILE_NAME)
        val tempFile = File(baseDir, WallpaperLibraryRepository.LIBRARY_TEMP_FILE_NAME)
        assertTrue(libraryFile.exists())
        assertFalse(tempFile.exists())

        val repo2 = WallpaperLibraryRepository(baseDir, ioDispatcher = dispatcher)
        assertEquals(listOf("p2", "p1"), repo2.itemsFlow.value.map { it.id })
        assertEquals(listOf("p2", "p1"), repo2.getAll().map { it.id })
    }

    @Test
    fun corruptOrBlankLibraryJson_recoversToEmptyList() = runTest {
        val baseDir = tempFolder.newFolder("corrupt_repo")
        val libraryFile = File(baseDir, WallpaperLibraryRepository.LIBRARY_FILE_NAME)
        libraryFile.writeText("{corrupted-json", Charsets.UTF_8)

        val repo1 = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))
        assertTrue(repo1.getAll().isEmpty())

        // Verify subsequent writes overwrite corrupt catalog cleanly.
        repo1.upsert(sampleItem(id = "fresh", createdAtEpochMs = 999L))
        assertEquals(listOf("fresh"), repo1.getAll().map { it.id })

        // Verify blank file also recovers cleanly.
        libraryFile.writeText("   \n  ", Charsets.UTF_8)
        val repo2 = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))
        assertTrue(repo2.getAll().isEmpty())
    }

    @Test
    fun delete_removesJsonEntryAndFilesAndInvokesCallback() = runTest {
        val baseDir = tempFolder.newFolder("delete_repo")
        val wallpapersDir = File(baseDir, WallpaperLibraryRepository.WALLPAPERS_DIR_NAME).apply { mkdirs() }
        val mediaFile = File(wallpapersDir, "w1.mp4").apply { writeBytes(ByteArray(256) { 1 }) }
        val thumbFile = File(wallpapersDir, "w1_thumb.jpg").apply { writeBytes(ByteArray(64) { 2 }) }
        val deletedIds = mutableListOf<String>()

        val repo = WallpaperLibraryRepository(
            baseDir = baseDir,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            onItemDeleted = { id -> deletedIds.add(id) },
        )

        repo.upsert(
            sampleItem(
                id = "w1",
                createdAtEpochMs = 1_000L,
                localFilePath = mediaFile.absolutePath,
                thumbnailPath = thumbFile.absolutePath,
            ),
        )

        assertFalse(repo.delete("nonexistent"))
        assertTrue(deletedIds.isEmpty())

        assertTrue(repo.delete("w1"))
        assertNull(repo.getById("w1"))
        assertTrue(repo.getAll().isEmpty())
        assertFalse(mediaFile.exists())
        assertFalse(thumbFile.exists())
        assertEquals(listOf("w1"), deletedIds)
    }

    @Test
    fun clearAll_removesAllFilesAndResetsSizeToZero() = runTest {
        val baseDir = tempFolder.newFolder("clear_repo")
        val wallpapersDir = File(baseDir, WallpaperLibraryRepository.WALLPAPERS_DIR_NAME).apply { mkdirs() }
        val media1 = File(wallpapersDir, "a.mp4").apply { writeBytes(ByteArray(500)) }
        val thumb1 = File(wallpapersDir, "a_thumb.jpg").apply { writeBytes(ByteArray(100)) }
        val orphan = File(wallpapersDir, "orphan.tmp").apply { writeBytes(ByteArray(40)) }
        val externalMedia = tempFolder.newFile("external.gif").apply { writeBytes(ByteArray(60)) }

        val repo = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))
        repo.upsert(
            sampleItem(
                id = "a",
                createdAtEpochMs = 1_000L,
                localFilePath = media1.absolutePath,
                thumbnailPath = thumb1.absolutePath,
            ),
        )
        repo.upsert(
            sampleItem(
                id = "b",
                createdAtEpochMs = 2_000L,
                localFilePath = externalMedia.absolutePath,
                thumbnailPath = null,
                mediaType = MediaType.ANIMATED_GIF,
            ),
        )

        assertEquals(640L, repo.totalLibrarySizeBytes())

        repo.clearAll()

        assertTrue(repo.getAll().isEmpty())
        assertTrue(repo.itemsFlow.value.isEmpty())
        assertFalse(media1.exists())
        assertFalse(thumb1.exists())
        assertFalse(orphan.exists())
        assertTrue(externalMedia.exists())
        assertEquals(0L, repo.totalLibrarySizeBytes())
    }

    @Test
    fun delete_refusesToDeleteFileOutsideBaseDir() = runTest {
        val baseDir = tempFolder.newFolder("confined_repo")
        val externalDir = tempFolder.newFolder("databases")
        val victimDb = File(externalDir, "victim.db").apply { writeBytes(ByteArray(128) { 9 }) }

        val repo = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))
        repo.upsert(
            sampleItem(
                id = "evil-id",
                createdAtEpochMs = 1_000L,
                localFilePath = victimDb.absolutePath,
            ),
        )

        assertEquals(0L, repo.totalLibrarySizeBytes())
        assertTrue(repo.delete("evil-id"))
        assertTrue("External file must never be deleted", victimDb.exists())
    }

    @Test
    fun clearAll_invokesOnItemsClearedCallback() = runTest {
        val baseDir = tempFolder.newFolder("clear_cb_repo")
        val clearedBatches = mutableListOf<List<String>>()
        val deletedIds = mutableListOf<String>()

        val repo = WallpaperLibraryRepository(
            baseDir = baseDir,
            ioDispatcher = StandardTestDispatcher(testScheduler),
            onItemDeleted = { deletedIds.add(it) },
            onItemsCleared = { clearedBatches.add(it) },
        )
        repo.upsert(sampleItem(id = "c1", createdAtEpochMs = 1_000L))
        repo.upsert(sampleItem(id = "c2", createdAtEpochMs = 2_000L))

        repo.clearAll()

        assertEquals(listOf(listOf("c2", "c1")), clearedBatches)
        assertTrue(deletedIds.isEmpty())

        // Fallback to onItemDeleted when onItemsCleared is omitted.
        val fallbackDeleted = mutableListOf<String>()
        val fallbackRepo = WallpaperLibraryRepository(
            baseDir = tempFolder.newFolder("clear_fallback_repo"),
            ioDispatcher = StandardTestDispatcher(testScheduler),
            onItemDeleted = { fallbackDeleted.add(it) },
        )
        fallbackRepo.upsert(sampleItem(id = "f1", createdAtEpochMs = 1_000L))
        fallbackRepo.clearAll()
        assertEquals(listOf("f1"), fallbackDeleted)
    }

    @Test
    fun persistFailure_cleansUpTempFile() = runTest {
        val baseDir = tempFolder.newFolder("tmp_leak_repo")
        val libraryFile = File(baseDir, WallpaperLibraryRepository.LIBRARY_FILE_NAME)
        val tempFile = File(baseDir, WallpaperLibraryRepository.LIBRARY_TEMP_FILE_NAME)
        // Make target library.json a non-empty directory so renameTo/Files.move fails.
        libraryFile.mkdirs()
        File(libraryFile, "blocker").writeText("block")

        val repo = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))
        var threw = false
        try {
            repo.upsert(sampleItem(id = "boom", createdAtEpochMs = 1_000L))
        } catch (_: Throwable) {
            threw = true
        }

        assertTrue(threw)
        assertFalse("library.json.tmp must be deleted on persist failure", tempFile.exists())
    }

    @Test
    fun totalLibrarySizeBytes_doesNotDoubleCountSameCanonicalFile() = runTest {
        val baseDir = tempFolder.newFolder("size_repo")
        val wallpapersDir = File(baseDir, WallpaperLibraryRepository.WALLPAPERS_DIR_NAME).apply { mkdirs() }
        val sharedImage = File(wallpapersDir, "img.jpg").apply { writeBytes(ByteArray(333)) }
        val missingFile = File(wallpapersDir, "missing.mp4")

        val repo = WallpaperLibraryRepository(baseDir, ioDispatcher = StandardTestDispatcher(testScheduler))
        repo.upsert(
            sampleItem(
                id = "img1",
                createdAtEpochMs = 1_000L,
                localFilePath = sharedImage.absolutePath,
                thumbnailPath = sharedImage.absolutePath,
                mediaType = MediaType.STATIC_IMAGE,
            ),
        )
        repo.upsert(
            sampleItem(
                id = "gone",
                createdAtEpochMs = 2_000L,
                localFilePath = missingFile.absolutePath,
                thumbnailPath = null,
            ),
        )

        assertEquals(333L, repo.totalLibrarySizeBytes())
    }
}
