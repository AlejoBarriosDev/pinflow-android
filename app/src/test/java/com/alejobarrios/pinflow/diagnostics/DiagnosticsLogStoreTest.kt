package com.alejobarrios.pinflow.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class DiagnosticsLogStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun log_and_readRecentLogs_preservesEntries() {
        val store = DiagnosticsLogStore(baseDir = tempFolder.root, clockEpochMs = { 1_700_000_000_000L })

        store.log("INFO", "WallpaperPicker", "Attempt 1 failed")
        store.log("ERROR", "WallpaperPlayer", "Codec failure", IllegalStateException("boom"))

        val logs = store.readRecentLogs()
        assertTrue(logs.contains("[INFO] WallpaperPicker: Attempt 1 failed"))
        assertTrue(logs.contains("[ERROR] WallpaperPlayer: Codec failure"))
        assertTrue(logs.contains("IllegalStateException: boom"))
    }

    @Test
    fun rotation_createsBackupAndTrimsOldestWhenExceedingMaxBytes() {
        val store = DiagnosticsLogStore(
            baseDir = tempFolder.root,
            maxLogBytes = 300L,
            clockEpochMs = { 1_700_000_000_000L },
        )

        repeat(20) { index ->
            store.log("INFO", "Tag", "entry-$index-" + "x".repeat(40))
        }

        val dir = File(tempFolder.root, DiagnosticsLogStore.DIAGNOSTICS_DIR_NAME)
        val active = File(dir, DiagnosticsLogStore.LOG_FILE_NAME)
        val backup = File(dir, DiagnosticsLogStore.BACKUP_LOG_FILE_NAME)

        assertTrue(active.exists())
        assertTrue(backup.exists())
        assertTrue(store.readRecentLogs().contains("entry-19-"))
    }

    @Test
    fun recordCrash_persistsPendingCrashMarkerAndClearsCleanly() {
        val store = DiagnosticsLogStore(baseDir = tempFolder.root, clockEpochMs = { 1_700_000_000_000L })

        assertFalse(store.hasPendingCrash())
        assertNull(store.readPendingCrash())

        store.recordCrash("main", IllegalArgumentException("color overflow"))

        assertTrue(store.hasPendingCrash())
        val crash = store.readPendingCrash()
        assertNotNull(crash)
        assertTrue(crash!!.contains("Thread: main"))
        assertTrue(crash.contains("IllegalArgumentException"))
        assertTrue(crash.contains("color overflow"))
        assertTrue(store.readRecentLogs().contains("[FATAL] UncaughtException(main)"))

        store.clearPendingCrash()
        assertFalse(store.hasPendingCrash())
        assertNull(store.readPendingCrash())
        // Regular log remains after clearing crash marker
        assertTrue(store.readRecentLogs().contains("UncaughtException(main)"))
    }

    @Test
    fun clearAll_removesLogsBackupAndPendingCrash() {
        val store = DiagnosticsLogStore(baseDir = tempFolder.root, maxLogBytes = 200L)
        repeat(10) { store.log("INFO", "Test", "msg-$it-" + "y".repeat(30)) }
        store.recordCrash("worker", RuntimeException("fatal"))

        store.clearAll()

        assertEquals("", store.readRecentLogs())
        assertFalse(store.hasPendingCrash())
        assertNull(store.readPendingCrash())
    }

    @Test
    fun concurrentLogging_isThreadSafeAndDoesNotLoseWrites() {
        val store = DiagnosticsLogStore(baseDir = tempFolder.root, maxLogBytes = 64L * 1024L)
        val threads = 6
        val perThread = 25
        val executor = Executors.newFixedThreadPool(threads)
        val latch = CountDownLatch(threads)

        repeat(threads) { t ->
            executor.submit {
                try {
                    repeat(perThread) { i ->
                        store.log("INFO", "T$t", "msg-$t-$i")
                    }
                } finally {
                    latch.countDown()
                }
            }
        }

        assertTrue(latch.await(10, TimeUnit.SECONDS))
        executor.shutdown()

        val logs = store.readRecentLogs(maxChars = 100_000)
        repeat(threads) { t ->
            repeat(perThread) { i ->
                assertTrue("Missing msg-$t-$i", logs.contains("msg-$t-$i"))
            }
        }
    }

    @Test
    fun log_and_recordCrash_doNotThrowWhenBaseDirIsRegularFile() {
        val regularFile = tempFolder.newFile("not_a_dir")
        val store = DiagnosticsLogStore(baseDir = regularFile, clockEpochMs = { 1_700_000_000_000L })

        store.log("ERROR", "Diagnostics", "should not throw", IllegalStateException("disk error"))
        store.recordCrash("main", RuntimeException("crash while unwritable"))

        assertEquals("", store.readRecentLogs())
        assertFalse(store.hasPendingCrash())
    }
}
