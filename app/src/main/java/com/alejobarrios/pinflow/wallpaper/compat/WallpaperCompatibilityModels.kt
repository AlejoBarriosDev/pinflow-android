package com.alejobarrios.pinflow.wallpaper.compat

/**
 * High-level OEM families with known live wallpaper picker behaviors or quirks.
 */
enum class OemFamily {
    PIXEL,
    SAMSUNG,
    MOTOROLA,
    XIAOMI,
    OPLUS,
    VIVO,
    HUAWEI,
    GENERIC,
}

/**
 * Strategy classification for each intent candidate attempted when opening a wallpaper picker.
 */
enum class PickerCandidateKind {
    DIRECT_CHANGE_IMPLICIT,
    DIRECT_CHANGE_EXPLICIT_COMPONENT,
    DIRECT_CHANGE_PACKAGE,
    LIVE_CHOOSER_IMPLICIT,
    LIVE_CHOOSER_EXPLICIT_COMPONENT,
    OEM_WALLPAPER_APP,
    STATIC_SET_WALLPAPER_CHOOSER,
}

/**
 * Pure JVM specification of a picker intent candidate.
 */
data class PickerCandidateSpec(
    val kind: PickerCandidateKind,
    val action: String?,
    val packageName: String?,
    val className: String?,
    val description: String,
) {
    val isLiveWallpaperCandidate: Boolean
        get() = kind != PickerCandidateKind.OEM_WALLPAPER_APP &&
            kind != PickerCandidateKind.STATIC_SET_WALLPAPER_CHOOSER
}

/**
 * Outcome recorded for a single attempted picker launch.
 */
data class PickerAttemptRecord(
    val candidate: PickerCandidateSpec,
    val launched: Boolean,
    val errorClass: String? = null,
    val errorMessage: String? = null,
)

/**
 * Detailed outcome of launching the system live wallpaper picker.
 */
sealed interface PickerLaunchOutcome {
    data class LaunchedLivePicker(
        val candidate: PickerCandidateSpec,
        val attempts: List<PickerAttemptRecord>,
    ) : PickerLaunchOutcome

    data class LaunchedFallbackChooser(
        val candidate: PickerCandidateSpec,
        val attempts: List<PickerAttemptRecord>,
    ) : PickerLaunchOutcome

    data class BlockedBySystem(
        val reason: CompatibilityIssueKind,
        val attempts: List<PickerAttemptRecord>,
    ) : PickerLaunchOutcome

    data class NoPickerAvailable(
        val attempts: List<PickerAttemptRecord>,
    ) : PickerLaunchOutcome
}

/**
 * Installation/enabled state of a known wallpaper picker package.
 */
enum class PackageProbeState {
    INSTALLED_ENABLED,
    INSTALLED_DISABLED,
    NOT_FOUND,
    ERROR,
}

/**
 * Result of inspecting a single package with PackageManager.
 */
data class PackageProbeResult(
    val packageName: String,
    val state: PackageProbeState,
    val versionName: String? = null,
    val error: String? = null,
)

/**
 * Categories of live wallpaper compatibility/requirement issues detected on a device.
 */
enum class CompatibilityIssueKind {
    LIVE_WALLPAPER_FEATURE_MISSING,
    WALLPAPER_NOT_SUPPORTED,
    SET_WALLPAPER_DISALLOWED,
    NO_LIVE_WALLPAPER_PICKER,
    LIVE_WALLPAPER_PICKER_DISABLED,
    BATTERY_OPTIMIZATION_ACTIVE,
    OEM_PICKER_QUIRK,
}

enum class IssueSeverity {
    BLOCKER,
    WARNING,
    INFO,
}

data class CompatibilityIssue(
    val kind: CompatibilityIssueKind,
    val severity: IssueSeverity,
    val oemFamily: OemFamily,
)

/**
 * Snapshot of live wallpaper capabilities, package visibility, and resolved handlers for a device.
 */
data class LiveWallpaperCompatibilityReport(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val sdkInt: Int,
    val release: String,
    val oemFamily: OemFamily,
    val hasLiveWallpaperFeature: Boolean,
    val isWallpaperSupported: Boolean,
    val isSetWallpaperAllowed: Boolean,
    val isPinFlowActive: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val resolvedChangeLiveWallpaperActivities: List<String>,
    val resolvedLiveChooserActivities: List<String>,
    val resolvedSetWallpaperActivities: List<String>,
    val probedPackages: List<PackageProbeResult>,
    val issues: List<CompatibilityIssue>,
    val timestampEpochMs: Long,
) {
    val hasBlocker: Boolean
        get() = issues.any { it.severity == IssueSeverity.BLOCKER }

    val hasLivePickerAvailable: Boolean
        get() = resolvedChangeLiveWallpaperActivities.isNotEmpty() ||
            resolvedLiveChooserActivities.isNotEmpty() ||
            probedPackages.any {
                it.state == PackageProbeState.INSTALLED_ENABLED &&
                    it.packageName in WallpaperCompatibilityPolicy.directLivePickerPackages
            }
}
