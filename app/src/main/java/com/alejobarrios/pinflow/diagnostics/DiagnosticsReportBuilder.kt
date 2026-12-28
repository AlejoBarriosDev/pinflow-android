package com.alejobarrios.pinflow.diagnostics

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.alejobarrios.pinflow.BuildConfig
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityReport
import com.alejobarrios.pinflow.wallpaper.compat.PickerAttemptRecord
import com.alejobarrios.pinflow.wallpaper.compat.WallpaperCompatibilityPolicy
import java.net.URLEncoder

/**
 * Pure data snapshot used to assemble a shareable plain-text diagnostic report.
 */
data class DiagnosticsReportInput(
    val appVersionName: String,
    val appVersionCode: Int,
    val packageName: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val androidRelease: String,
    val sdkInt: Int,
    val buildDisplay: String,
    val compatibilityReport: LiveWallpaperCompatibilityReport?,
    val lastPickerAttempts: List<PickerAttemptRecord>,
    val pendingCrash: String?,
    val recentLogs: String,
)

/**
 * Builds plain-text diagnostic reports and helpers for copying, sharing, and filing pre-filled
 * GitHub issues against `AlejoBarriosDev/pinflow-android`.
 */
object DiagnosticsReportBuilder {

    const val GITHUB_ISSUES_NEW_URL = "https://github.com/AlejoBarriosDev/pinflow-android/issues/new"
    const val MAX_ISSUE_BODY_CHARS = 2_200

    fun buildReport(
        compatibilityReport: LiveWallpaperCompatibilityReport?,
        lastPickerAttempts: List<PickerAttemptRecord>,
        logStore: DiagnosticsLogStore,
    ): String {
        val input = DiagnosticsReportInput(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            packageName = BuildConfig.APPLICATION_ID,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            buildDisplay = Build.DISPLAY.orEmpty(),
            compatibilityReport = compatibilityReport,
            lastPickerAttempts = lastPickerAttempts,
            pendingCrash = logStore.readPendingCrash(),
            recentLogs = logStore.readRecentLogs(),
        )
        return formatReport(input)
    }

    fun formatReport(input: DiagnosticsReportInput): String = buildString {
        appendLine("PinFlow Diagnostic Report")
        appendLine("=========================")
        appendLine("App: ${input.appVersionName} (code ${input.appVersionCode}) [${input.packageName}]")
        appendLine("Device: ${input.manufacturer} / ${input.brand} / ${input.model}")
        appendLine("Hardware: device=${input.device}, product=${input.product}")
        appendLine("Android: ${input.androidRelease} (SDK ${input.sdkInt})")
        appendLine("Build: ${input.buildDisplay}")

        appendLine()
        if (input.compatibilityReport != null) {
            appendLine(
                WallpaperCompatibilityPolicy.formatDiagnosticSummary(
                    report = input.compatibilityReport,
                    attempts = input.lastPickerAttempts,
                ),
            )
        } else {
            appendLine("=== Live Wallpaper Compatibility ===")
            appendLine("(unavailable)")
        }

        if (!input.pendingCrash.isNullOrBlank()) {
            appendLine()
            appendLine("=== Pending Crash ===")
            appendLine(input.pendingCrash.trim())
        }

        appendLine()
        appendLine("=== Recent Logs ===")
        if (input.recentLogs.isBlank()) {
            appendLine("(no recent logs)")
        } else {
            appendLine(input.recentLogs.trim())
        }
    }.trimEnd()

    /**
     * Builds a safe GitHub Issues URL with URL-encoded title and truncated body preserving the
     * header/device summary and the tail of the report (where crashes/picker errors appear).
     */
    fun buildGitHubIssueUrl(
        report: String,
        title: String = "Live Wallpaper compatibility / error report",
        maxBodyChars: Int = MAX_ISSUE_BODY_CHARS,
    ): String {
        val safeBody = truncateForIssueBody(report, maxBodyChars)
        val encodedTitle = encodeQueryValue(title)
        val encodedBody = encodeQueryValue(
            buildString {
                appendLine("```text")
                appendLine(safeBody)
                append("```")
            },
        )
        return "$GITHUB_ISSUES_NEW_URL?title=$encodedTitle&body=$encodedBody"
    }

    internal fun truncateForIssueBody(report: String, maxChars: Int): String {
        if (report.length <= maxChars) return report
        val marker = "\n... [truncated — paste full report if needed] ...\n"
        val budget = (maxChars - marker.length).coerceAtLeast(100)
        val headChars = (budget * 2) / 3
        val tailChars = budget - headChars
        return report.take(headChars).trimEnd() + marker + report.takeLast(tailChars).trimStart()
    }

    fun createShareIntent(report: String, chooserTitle: String? = null): Intent {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "PinFlow Diagnostic Report")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        return Intent.createChooser(sendIntent, chooserTitle)
    }

    fun copyToClipboard(context: Context, report: String): Boolean = runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText("PinFlow Diagnostics", report))
        true
    }.getOrDefault(false)

    fun openGitHubIssue(context: Context, report: String, title: String): Boolean {
        val url = buildGitHubIssueUrl(report = report, title = title)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun encodeQueryValue(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}
