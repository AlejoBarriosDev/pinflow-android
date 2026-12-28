package com.alejobarrios.pinflow.diagnostics

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe rotating internal log store with a separate unread-crash marker file.
 *
 * Accepts a [baseDir] so unit tests can run cleanly against JUnit `TemporaryFolder` without
 * requiring an Android runtime.
 */
class DiagnosticsLogStore(
    baseDir: File,
    private val maxLogBytes: Long = DEFAULT_MAX_LOG_BYTES,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {

    private val lock = Any()
    private val diagnosticsDir = File(baseDir, DIAGNOSTICS_DIR_NAME)
    private val logFile = File(diagnosticsDir, LOG_FILE_NAME)
    private val backupLogFile = File(diagnosticsDir, BACKUP_LOG_FILE_NAME)
    private val pendingCrashFile = File(diagnosticsDir, PENDING_CRASH_FILE_NAME)

    fun log(
        level: String,
        tag: String,
        message: String,
        throwable: Throwable? = null,
    ) {
        val entry = buildString {
            append(formatTimestamp(clockEpochMs()))
            append(" [").append(level.uppercase(Locale.US)).append("] ")
            append(tag).append(": ").append(message)
            if (throwable != null) {
                append('\n').append(throwable.stackTraceToString().trimEnd())
            }
            append('\n')
        }
        synchronized(lock) {
            runCatching {
                ensureDir()
                rotateIfNeeded(entry.toByteArray(Charsets.UTF_8).size.toLong())
                logFile.appendText(entry, Charsets.UTF_8)
            }
        }
    }

    fun recordCrash(threadName: String, throwable: Throwable) {
        val timestamp = formatTimestamp(clockEpochMs())
        val content = buildString {
            appendLine("=== Uncaught Exception ===")
            appendLine("Time: $timestamp")
            appendLine("Thread: $threadName")
            appendLine("Type: ${throwable.javaClass.name}")
            appendLine("Message: ${throwable.message ?: "(none)"}")
            appendLine()
            append(throwable.stackTraceToString().trimEnd())
            appendLine()
        }
        synchronized(lock) {
            runCatching {
                ensureDir()
                pendingCrashFile.writeText(content, Charsets.UTF_8)
                rotateIfNeeded(content.toByteArray(Charsets.UTF_8).size.toLong())
                logFile.appendText("$timestamp [FATAL] UncaughtException($threadName): ${throwable.javaClass.simpleName}: ${throwable.message}\n", Charsets.UTF_8)
            }
        }
    }

    fun readRecentLogs(maxChars: Int = DEFAULT_MAX_READ_CHARS): String = synchronized(lock) {
        val parts = mutableListOf<String>()
        if (backupLogFile.exists()) {
            parts += runCatching { backupLogFile.readText(Charsets.UTF_8) }.getOrDefault("")
        }
        if (logFile.exists()) {
            parts += runCatching { logFile.readText(Charsets.UTF_8) }.getOrDefault("")
        }
        val combined = parts.joinToString(separator = "").trim()
        if (combined.length <= maxChars) {
            combined
        } else {
            "…\n" + combined.takeLast(maxChars)
        }
    }

    fun hasPendingCrash(): Boolean = synchronized(lock) {
        pendingCrashFile.exists() && pendingCrashFile.length() > 0L
    }

    fun readPendingCrash(): String? = synchronized(lock) {
        if (!pendingCrashFile.exists() || pendingCrashFile.length() == 0L) {
            return null
        }
        runCatching { pendingCrashFile.readText(Charsets.UTF_8).trim() }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    fun clearPendingCrash() {
        synchronized(lock) {
            if (pendingCrashFile.exists()) {
                pendingCrashFile.delete()
            }
        }
    }

    fun clearAll() {
        synchronized(lock) {
            if (logFile.exists()) logFile.delete()
            if (backupLogFile.exists()) backupLogFile.delete()
            if (pendingCrashFile.exists()) pendingCrashFile.delete()
        }
    }

    private fun ensureDir() {
        if (!diagnosticsDir.exists()) {
            diagnosticsDir.mkdirs()
        }
    }

    private fun rotateIfNeeded(incomingBytes: Long) {
        if (!logFile.exists()) return
        if (logFile.length() + incomingBytes <= maxLogBytes) return
        if (backupLogFile.exists()) {
            backupLogFile.delete()
        }
        logFile.renameTo(backupLogFile)
        // If rename failed on some filesystems, truncate the oldest half in place.
        if (logFile.exists() && logFile.length() + incomingBytes > maxLogBytes) {
            val content = runCatching { logFile.readText(Charsets.UTF_8) }.getOrDefault("")
            val keepChars = (maxLogBytes / 2).toInt().coerceAtLeast(256)
            logFile.writeText(content.takeLast(keepChars), Charsets.UTF_8)
        }
    }

    private fun formatTimestamp(epochMs: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        return formatter.format(Date(epochMs))
    }

    companion object {
        const val DIAGNOSTICS_DIR_NAME = "diagnostics"
        const val LOG_FILE_NAME = "pinflow.log"
        const val BACKUP_LOG_FILE_NAME = "pinflow.log.1"
        const val PENDING_CRASH_FILE_NAME = "last_crash.txt"
        const val DEFAULT_MAX_LOG_BYTES = 64L * 1024L
        const val DEFAULT_MAX_READ_CHARS = 16_000
    }
}
