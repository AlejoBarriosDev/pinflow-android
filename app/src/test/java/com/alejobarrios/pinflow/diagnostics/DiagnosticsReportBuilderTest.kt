package com.alejobarrios.pinflow.diagnostics

import com.alejobarrios.pinflow.wallpaper.compat.CompatibilityIssue
import com.alejobarrios.pinflow.wallpaper.compat.CompatibilityIssueKind
import com.alejobarrios.pinflow.wallpaper.compat.IssueSeverity
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityReport
import com.alejobarrios.pinflow.wallpaper.compat.OemFamily
import com.alejobarrios.pinflow.wallpaper.compat.PackageProbeResult
import com.alejobarrios.pinflow.wallpaper.compat.PackageProbeState
import com.alejobarrios.pinflow.wallpaper.compat.PickerAttemptRecord
import com.alejobarrios.pinflow.wallpaper.compat.PickerCandidateKind
import com.alejobarrios.pinflow.wallpaper.compat.PickerCandidateSpec
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

class DiagnosticsReportBuilderTest {

    @Test
    fun formatReport_includesDeviceCompatCrashAndLogs() {
        val compat = LiveWallpaperCompatibilityReport(
            manufacturer = "motorola",
            brand = "motorola",
            model = "moto g47 5G",
            sdkInt = 36,
            release = "16",
            oemFamily = OemFamily.MOTOROLA,
            hasLiveWallpaperFeature = true,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            isPinFlowActive = false,
            isIgnoringBatteryOptimizations = false,
            resolvedChangeLiveWallpaperActivities = emptyList(),
            resolvedLiveChooserActivities = emptyList(),
            resolvedSetWallpaperActivities = listOf("com.motorola.personalize/.Picker"),
            probedPackages = listOf(
                PackageProbeResult("com.google.android.apps.wallpaper", PackageProbeState.INSTALLED_ENABLED, "2.5"),
                PackageProbeResult("com.android.wallpaper.livepicker", PackageProbeState.NOT_FOUND),
            ),
            issues = listOf(
                CompatibilityIssue(CompatibilityIssueKind.NO_LIVE_WALLPAPER_PICKER, IssueSeverity.WARNING, OemFamily.MOTOROLA),
            ),
            timestampEpochMs = 1_700_000_000_000L,
        )
        val attempt = PickerAttemptRecord(
            candidate = PickerCandidateSpec(
                kind = PickerCandidateKind.DIRECT_CHANGE_IMPLICIT,
                action = "android.service.wallpaper.CHANGE_LIVE_WALLPAPER",
                packageName = null,
                className = null,
                description = "Implicit ACTION_CHANGE_LIVE_WALLPAPER",
            ),
            launched = false,
            errorClass = "ActivityNotFoundException",
            errorMessage = "No Activity found",
        )

        val report = DiagnosticsReportBuilder.formatReport(
            DiagnosticsReportInput(
                appVersionName = "1.0.3",
                appVersionCode = 4,
                packageName = "com.alejobarrios.pinflow",
                manufacturer = "motorola",
                brand = "motorola",
                model = "moto g47 5G",
                device = "fogo",
                product = "fogo_g",
                androidRelease = "16",
                sdkInt = 36,
                buildDisplay = "W1U36.1",
                compatibilityReport = compat,
                lastPickerAttempts = listOf(attempt),
                pendingCrash = "IllegalArgumentException: test crash",
                recentLogs = "2026-12-28 [WARN] WallpaperCompat: test warning",
            ),
        )

        assertTrue(report.contains("App: 1.0.3 (code 4)"))
        assertTrue(report.contains("motorola / motorola / moto g47 5G"))
        assertTrue(report.contains("OEM Family: MOTOROLA"))
        assertTrue(report.contains("com.google.android.apps.wallpaper: INSTALLED_ENABLED v2.5"))
        assertTrue(report.contains("ActivityNotFoundException: No Activity found"))
        assertTrue(report.contains("IllegalArgumentException: test crash"))
        assertTrue(report.contains("test warning"))
    }

    @Test
    fun buildGitHubIssueUrl_encodesAndTruncatesLongReportsKeepingHeadAndTail() {
        val longReport = buildString {
            appendLine("PinFlow Diagnostic Report")
            appendLine("Device: motorola / moto g47 5G")
            repeat(200) { appendLine("noise line $it padding padding padding") }
            appendLine("TAIL_ERROR_MARKER: SecurityException")
        }

        val url = DiagnosticsReportBuilder.buildGitHubIssueUrl(
            report = longReport,
            title = "Moto G47 & picker issue",
            maxBodyChars = 500,
        )

        assertTrue(url.startsWith("${DiagnosticsReportBuilder.GITHUB_ISSUES_NEW_URL}?title="))
        assertFalse(url.contains(" "))
        val decoded = URLDecoder.decode(url, Charsets.UTF_8.name())
        assertTrue(decoded.contains("title=Moto G47 & picker issue"))
        assertTrue(decoded.contains("PinFlow Diagnostic Report"))
        assertTrue(decoded.contains("Device: motorola / moto g47 5G"))
        assertTrue(decoded.contains("TAIL_ERROR_MARKER: SecurityException"))
        assertTrue(decoded.contains("truncated"))
    }

    @Test
    fun truncateForIssueBody_shortReportReturnedUnchanged() {
        val short = "PinFlow Diagnostic Report\nAll good."
        assertTrue(DiagnosticsReportBuilder.truncateForIssueBody(short, 500) == short)
    }
}
