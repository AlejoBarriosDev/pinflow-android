package com.alejobarrios.pinflow.data.storage

import com.alejobarrios.pinflow.domain.contract.WallpaperLibraryDataSource
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

class WallpaperLibraryRepository @JvmOverloads constructor(
    private val baseDir: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onItemDeleted: (suspend (String) -> Unit)? = null,
    private val onItemsCleared: (suspend (List<String>) -> Unit)? = null,
) : WallpaperLibraryDataSource {

    private val mutex = Mutex()
    private val libraryFile: File = File(baseDir, LIBRARY_FILE_NAME)
    private val libraryTempFile: File = File(baseDir, LIBRARY_TEMP_FILE_NAME)
    private val wallpapersDir: File = File(baseDir, WALLPAPERS_DIR_NAME)

    @Volatile
    private var isLoaded: Boolean = false

    private val _itemsFlow = MutableStateFlow<List<WallpaperItem>>(emptyList())
    override val itemsFlow: StateFlow<List<WallpaperItem>> = _itemsFlow.asStateFlow()

    init {
        loadFromDiskLocked()
    }

    override suspend fun getAll(): List<WallpaperItem> = withContext(ioDispatcher) {
        mutex.withLock {
            ensureLoadedLocked()
            _itemsFlow.value
        }
    }

    override suspend fun getById(id: String): WallpaperItem? = withContext(ioDispatcher) {
        mutex.withLock {
            ensureLoadedLocked()
            _itemsFlow.value.firstOrNull { it.id == id }
        }
    }

    override suspend fun upsert(item: WallpaperItem) {
        withContext(ioDispatcher) {
            mutex.withLock {
                ensureLoadedLocked()
                val withoutExisting = _itemsFlow.value.filterNot { it.id == item.id }
                val updated = sortItems(withoutExisting + item)
                persistLocked(updated)
                _itemsFlow.value = updated
            }
        }
    }

    override suspend fun delete(id: String): Boolean {
        val removedItem = withContext(ioDispatcher) {
            mutex.withLock {
                ensureLoadedLocked()
                val current = _itemsFlow.value
                val target = current.firstOrNull { it.id == id } ?: return@withLock null
                val updated = sortItems(current.filterNot { it.id == id })
                persistLocked(updated)
                _itemsFlow.value = updated
                deleteItemFiles(target)
                target
            }
        } ?: return false

        onItemDeleted?.invoke(removedItem.id)
        return true
    }

    override suspend fun clearAll() {
        val clearedIds = withContext(ioDispatcher) {
            mutex.withLock {
                ensureLoadedLocked()
                val previousItems = _itemsFlow.value
                persistLocked(emptyList())
                _itemsFlow.value = emptyList()
                previousItems.forEach(::deleteItemFiles)
                clearWallpapersDirectory()
                previousItems.map { it.id }
            }
        }
        if (clearedIds.isNotEmpty()) {
            val clearCallback = onItemsCleared
            if (clearCallback != null) {
                clearCallback.invoke(clearedIds)
            } else {
                val deleteCallback = onItemDeleted
                if (deleteCallback != null) {
                    for (id in clearedIds) {
                        deleteCallback.invoke(id)
                    }
                }
            }
        }
    }

    override suspend fun totalLibrarySizeBytes(): Long = withContext(ioDispatcher) {
        mutex.withLock {
            ensureLoadedLocked()
            val seenPaths = HashSet<String>()
            var total = 0L

            fun addFileIfUnique(file: File) {
                if (!file.exists() || !file.isFile) return
                if (!isInsideBaseDir(file)) return
                val canonical = safeCanonicalPath(file)
                if (seenPaths.add(canonical)) {
                    total += file.length()
                }
            }

            if (wallpapersDir.exists() && wallpapersDir.isDirectory) {
                wallpapersDir.walkTopDown()
                    .filter { it.isFile }
                    .forEach(::addFileIfUnique)
            }

            for (item in _itemsFlow.value) {
                if (item.localFilePath.isNotBlank()) {
                    addFileIfUnique(File(item.localFilePath))
                }
                if (!item.thumbnailPath.isNullOrBlank()) {
                    addFileIfUnique(File(item.thumbnailPath))
                }
            }

            total
        }
    }

    private fun ensureLoadedLocked() {
        if (!isLoaded) {
            loadFromDiskLocked()
        }
    }

    private fun loadFromDiskLocked() {
        val loaded = try {
            if (!libraryFile.exists() || !libraryFile.isFile) {
                emptyList()
            } else {
                val raw = libraryFile.readText(Charsets.UTF_8)
                if (raw.isBlank()) {
                    emptyList()
                } else {
                    val decoded = json.decodeFromString(
                        ListSerializer(WallpaperItem.serializer()),
                        raw,
                    )
                    sortItems(decoded.distinctBy { it.id })
                }
            }
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        } catch (_: IOException) {
            emptyList()
        }
        _itemsFlow.value = loaded
        isLoaded = true
    }

    private fun persistLocked(items: List<WallpaperItem>) {
        if (!baseDir.exists()) {
            baseDir.mkdirs()
        }
        val payload = json.encodeToString(ListSerializer(WallpaperItem.serializer()), items)
        val bytes = payload.toByteArray(Charsets.UTF_8)
        try {
            FileOutputStream(libraryTempFile).use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            if (!libraryTempFile.renameTo(libraryFile)) {
                try {
                    Files.move(
                        libraryTempFile.toPath(),
                        libraryFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE,
                    )
                } catch (_: IOException) {
                    Files.move(
                        libraryTempFile.toPath(),
                        libraryFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                }
            }
        } catch (e: Throwable) {
            libraryTempFile.delete()
            throw e
        }
    }

    private fun deleteItemFiles(item: WallpaperItem) {
        if (item.localFilePath.isNotBlank()) {
            deleteFileSafely(File(item.localFilePath))
        }
        if (!item.thumbnailPath.isNullOrBlank()) {
            deleteFileSafely(File(item.thumbnailPath))
        }
    }

    private fun deleteFileSafely(file: File) {
        if (!file.exists() || !file.isFile) return
        if (!isInsideBaseDir(file)) return
        val canonical = safeCanonicalPath(file)
        if (canonical == safeCanonicalPath(libraryFile) ||
            canonical == safeCanonicalPath(libraryTempFile)
        ) {
            return
        }
        try {
            file.delete()
        } catch (_: SecurityException) {
            // Ignore inability to remove external/protected file path.
        }
    }

    private fun isInsideBaseDir(file: File): Boolean {
        val baseCanonical = safeCanonicalPath(baseDir)
        val fileCanonical = safeCanonicalPath(file)
        val prefix = if (baseCanonical.endsWith(File.separator)) {
            baseCanonical
        } else {
            baseCanonical + File.separator
        }
        return fileCanonical.startsWith(prefix)
    }

    private fun clearWallpapersDirectory() {
        if (!wallpapersDir.exists() || !wallpapersDir.isDirectory) return
        wallpapersDir.listFiles()?.forEach { entry ->
            try {
                if (entry.isDirectory) {
                    entry.deleteRecursively()
                } else {
                    entry.delete()
                }
            } catch (_: SecurityException) {
                // Best-effort cleanup.
            }
        }
    }

    private fun safeCanonicalPath(file: File): String =
        try {
            file.canonicalPath
        } catch (_: IOException) {
            file.absolutePath
        }

    private fun sortItems(items: List<WallpaperItem>): List<WallpaperItem> =
        items.sortedWith(
            compareByDescending<WallpaperItem> { it.createdAtEpochMs }
                .thenBy { it.id },
        )

    companion object {
        const val LIBRARY_FILE_NAME: String = "library.json"
        const val LIBRARY_TEMP_FILE_NAME: String = "library.json.tmp"
        const val WALLPAPERS_DIR_NAME: String = "wallpapers"
    }
}
