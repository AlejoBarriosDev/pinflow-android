package com.alejobarrios.pinflow.diagnostics

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Uncaught exception handler that synchronously persists crash details to [DiagnosticsLogStore]
 * before delegating to the previous handler. Guarded against recursive crashes.
 */
class PinFlowCrashHandler(
    private val logStore: DiagnosticsLogStore,
    private val previousHandler: Thread.UncaughtExceptionHandler? = Thread.getDefaultUncaughtExceptionHandler(),
) : Thread.UncaughtExceptionHandler {

    private val handlingCrash = AtomicBoolean(false)

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        if (handlingCrash.compareAndSet(false, true)) {
            runCatching {
                logStore.recordCrash(thread.name, throwable)
            }
        }
        previousHandler?.uncaughtException(thread, throwable)
    }

    companion object {
        fun install(logStore: DiagnosticsLogStore) {
            val current = Thread.getDefaultUncaughtExceptionHandler()
            if (current is PinFlowCrashHandler) return
            Thread.setDefaultUncaughtExceptionHandler(PinFlowCrashHandler(logStore, current))
        }
    }
}
