package com.alejobarrios.pinflow.wallpaper.compat

/**
 * Pure JVM policy for detecting OEM families, ordering live wallpaper picker launch attempts,
 * evaluating compatibility issues, and formatting PII-free diagnostic summaries.
 */
object WallpaperCompatibilityPolicy {

    const val ACTION_CHANGE_LIVE_WALLPAPER = "android.service.wallpaper.CHANGE_LIVE_WALLPAPER"
    const val ACTION_LIVE_WALLPAPER_CHOOSER = "android.service.wallpaper.LIVE_WALLPAPER_CHOOSER"
    const val ACTION_SET_WALLPAPER = "android.intent.action.SET_WALLPAPER"

    const val PKG_AOSP_LIVE_PICKER = "com.android.wallpaper.livepicker"
    const val PKG_AOSP_WALLPAPER = "com.android.wallpaper"
    const val PKG_GOOGLE_WALLPAPERS = "com.google.android.apps.wallpaper"
    const val PKG_MOTOROLA_PERSONALIZE = "com.motorola.personalize"
    const val PKG_MOTOROLA_WALLPAPER_CN = "com.motorola.wallpaper.cn"
    const val PKG_SAMSUNG_DRESSROOM = "com.samsung.android.app.dressroom"
    const val PKG_SAMSUNG_THEMESTORE = "com.samsung.android.themestore"
    const val PKG_XIAOMI_THEME_MANAGER = "com.android.thememanager"
    const val PKG_XIAOMI_MIWALLPAPER = "com.miui.miwallpaper"
    const val PKG_OPLUS_WALLPAPERS = "com.oplus.wallpapers"
    const val PKG_HEYTAP_THEMESTORE = "com.heytap.themestore"
    const val PKG_VIVO_LIVE_WALLPAPER = "com.vivo.livewallpaper"
    const val ADB_ENABLE_LIVE_PICKER_CMD = "adb shell pm enable --user 0 $PKG_AOSP_LIVE_PICKER"

    private const val CLS_AOSP_LIVE_CHANGE = "com.android.wallpaper.livepicker.LiveWallpaperChange"
    private const val CLS_AOSP_LIVE_ACTIVITY = "com.android.wallpaper.livepicker.LiveWallpaperActivity"

    internal val directLivePickerPackages: Set<String> = setOf(
        PKG_AOSP_LIVE_PICKER,
        PKG_AOSP_WALLPAPER,
        PKG_GOOGLE_WALLPAPERS,
    )

    /**
     * Single source of truth for known live wallpaper / OEM picker packages declared in
     * `AndroidManifest.xml` `<queries>`.
     */
    fun knownPickerPackages(): List<String> = listOf(
        PKG_AOSP_LIVE_PICKER,
        PKG_AOSP_WALLPAPER,
        PKG_GOOGLE_WALLPAPERS,
        PKG_MOTOROLA_PERSONALIZE,
        PKG_MOTOROLA_WALLPAPER_CN,
        PKG_SAMSUNG_DRESSROOM,
        PKG_SAMSUNG_THEMESTORE,
        PKG_XIAOMI_THEME_MANAGER,
        PKG_XIAOMI_MIWALLPAPER,
        PKG_OPLUS_WALLPAPERS,
        PKG_HEYTAP_THEMESTORE,
        PKG_VIVO_LIVE_WALLPAPER,
    )

    /**
     * Maps device manufacturer/brand strings to a normalized [OemFamily].
     */
    fun detectOemFamily(manufacturer: String, brand: String): OemFamily {
        val m = manufacturer.trim().lowercase()
        val b = brand.trim().lowercase()
        val combined = "$m $b"
        return when {
            "google" in combined || "pixel" in combined -> OemFamily.PIXEL
            "samsung" in combined -> OemFamily.SAMSUNG
            "motorola" in combined || "moto" in combined || "lenovo" in combined -> OemFamily.MOTOROLA
            "xiaomi" in combined || "redmi" in combined || "poco" in combined -> OemFamily.XIAOMI
            "oppo" in combined || "realme" in combined || "oneplus" in combined || "oplus" in combined -> OemFamily.OPLUS
            "vivo" in combined || "iqoo" in combined -> OemFamily.VIVO
            "huawei" in combined || "honor" in combined -> OemFamily.HUAWEI
            else -> OemFamily.GENERIC
        }
    }

    /**
     * Builds an ordered list of picker candidates.
     *
     * Priority:
     * 1. Implicit `ACTION_CHANGE_LIVE_WALLPAPER`
     * 2. Explicit AOSP `LiveWallpaperChange` component
     * 3. Package-scoped `ACTION_CHANGE_LIVE_WALLPAPER` (OEM-matching packages prioritized, then
     *    Google/AOSP packages; explicitly disabled/missing packages are skipped)
     * 4. Implicit `ACTION_LIVE_WALLPAPER_CHOOSER`
     * 5. Explicit AOSP `LiveWallpaperActivity` component
     * 6. Known OEM/Google wallpaper apps (flagged as [PickerCandidateKind.OEM_WALLPAPER_APP])
     * 7. Generic `ACTION_SET_WALLPAPER` chooser (strictly last, flagged as
     *    [PickerCandidateKind.STATIC_SET_WALLPAPER_CHOOSER])
     */
    fun buildLaunchPlan(
        oemFamily: OemFamily,
        probeResults: List<PackageProbeResult> = emptyList(),
    ): List<PickerCandidateSpec> {
        val probeMap = probeResults.associateBy { it.packageName }

        fun shouldInclude(pkg: String): Boolean {
            val probe = probeMap[pkg] ?: return true
            return probe.state != PackageProbeState.INSTALLED_DISABLED &&
                probe.state != PackageProbeState.NOT_FOUND
        }

        val candidates = mutableListOf<PickerCandidateSpec>()

        // 1. Standard implicit direct preview
        candidates += PickerCandidateSpec(
            kind = PickerCandidateKind.DIRECT_CHANGE_IMPLICIT,
            action = ACTION_CHANGE_LIVE_WALLPAPER,
            packageName = null,
            className = null,
            description = "Implicit ACTION_CHANGE_LIVE_WALLPAPER",
        )

        // 2. Explicit AOSP LiveWallpaperChange component
        if (shouldInclude(PKG_AOSP_LIVE_PICKER)) {
            candidates += PickerCandidateSpec(
                kind = PickerCandidateKind.DIRECT_CHANGE_EXPLICIT_COMPONENT,
                action = ACTION_CHANGE_LIVE_WALLPAPER,
                packageName = PKG_AOSP_LIVE_PICKER,
                className = CLS_AOSP_LIVE_CHANGE,
                description = "Explicit $PKG_AOSP_LIVE_PICKER/$CLS_AOSP_LIVE_CHANGE",
            )
        }

        // 3. Package-scoped ACTION_CHANGE_LIVE_WALLPAPER (OEM-first, then AOSP/Google)
        val oemDirectPackages = when (oemFamily) {
            OemFamily.SAMSUNG -> listOf(PKG_SAMSUNG_DRESSROOM)
            OemFamily.OPLUS -> listOf(PKG_OPLUS_WALLPAPERS)
            OemFamily.XIAOMI -> listOf(PKG_XIAOMI_THEME_MANAGER, PKG_XIAOMI_MIWALLPAPER)
            OemFamily.MOTOROLA -> listOf(PKG_MOTOROLA_PERSONALIZE)
            OemFamily.VIVO -> listOf(PKG_VIVO_LIVE_WALLPAPER)
            OemFamily.PIXEL, OemFamily.HUAWEI, OemFamily.GENERIC -> emptyList()
        }

        val baseDirectPackages = listOf(
            PKG_AOSP_LIVE_PICKER,
            PKG_GOOGLE_WALLPAPERS,
            PKG_AOSP_WALLPAPER,
            PKG_SAMSUNG_DRESSROOM,
            PKG_OPLUS_WALLPAPERS,
            PKG_XIAOMI_THEME_MANAGER,
        )

        val orderedDirectPackages = (oemDirectPackages + baseDirectPackages).distinct()
        for (pkg in orderedDirectPackages) {
            if (shouldInclude(pkg)) {
                candidates += PickerCandidateSpec(
                    kind = PickerCandidateKind.DIRECT_CHANGE_PACKAGE,
                    action = ACTION_CHANGE_LIVE_WALLPAPER,
                    packageName = pkg,
                    className = null,
                    description = "ACTION_CHANGE_LIVE_WALLPAPER -> $pkg",
                )
            }
        }

        // 4. Implicit ACTION_LIVE_WALLPAPER_CHOOSER
        candidates += PickerCandidateSpec(
            kind = PickerCandidateKind.LIVE_CHOOSER_IMPLICIT,
            action = ACTION_LIVE_WALLPAPER_CHOOSER,
            packageName = null,
            className = null,
            description = "Implicit ACTION_LIVE_WALLPAPER_CHOOSER",
        )

        // 5. Explicit AOSP LiveWallpaperActivity chooser
        if (shouldInclude(PKG_AOSP_LIVE_PICKER)) {
            candidates += PickerCandidateSpec(
                kind = PickerCandidateKind.LIVE_CHOOSER_EXPLICIT_COMPONENT,
                action = ACTION_LIVE_WALLPAPER_CHOOSER,
                packageName = PKG_AOSP_LIVE_PICKER,
                className = CLS_AOSP_LIVE_ACTIVITY,
                description = "Explicit $PKG_AOSP_LIVE_PICKER/$CLS_AOSP_LIVE_ACTIVITY",
            )
        }

        // 6. Launchable OEM/Google wallpaper apps (labeled fallback — NOT direct live picker)
        val oemAppPackages = when (oemFamily) {
            OemFamily.MOTOROLA -> listOf(PKG_GOOGLE_WALLPAPERS, PKG_MOTOROLA_PERSONALIZE)
            OemFamily.SAMSUNG -> listOf(PKG_SAMSUNG_DRESSROOM, PKG_GOOGLE_WALLPAPERS)
            OemFamily.OPLUS -> listOf(PKG_OPLUS_WALLPAPERS, PKG_GOOGLE_WALLPAPERS)
            OemFamily.XIAOMI -> listOf(PKG_XIAOMI_THEME_MANAGER, PKG_GOOGLE_WALLPAPERS)
            OemFamily.PIXEL, OemFamily.VIVO, OemFamily.HUAWEI, OemFamily.GENERIC -> listOf(
                PKG_GOOGLE_WALLPAPERS,
                PKG_MOTOROLA_PERSONALIZE,
                PKG_SAMSUNG_DRESSROOM,
                PKG_OPLUS_WALLPAPERS,
                PKG_XIAOMI_THEME_MANAGER,
            )
        }.distinct()

        for (pkg in oemAppPackages) {
            if (shouldInclude(pkg)) {
                candidates += PickerCandidateSpec(
                    kind = PickerCandidateKind.OEM_WALLPAPER_APP,
                    action = null,
                    packageName = pkg,
                    className = null,
                    description = "Launch wallpaper app: $pkg",
                )
            }
        }

        // 7. Generic static wallpaper chooser — strictly last
        candidates += PickerCandidateSpec(
            kind = PickerCandidateKind.STATIC_SET_WALLPAPER_CHOOSER,
            action = ACTION_SET_WALLPAPER,
            packageName = null,
            className = null,
            description = "Static chooser ACTION_SET_WALLPAPER",
        )

        return candidates
    }

    /**
     * Evaluates device capabilities and policy flags into prioritized [CompatibilityIssue] entries.
     */
    fun evaluateIssues(
        hasLiveWallpaperFeature: Boolean,
        isWallpaperSupported: Boolean,
        isSetWallpaperAllowed: Boolean,
        hasDirectLivePicker: Boolean,
        hasLiveChooser: Boolean,
        isIgnoringBatteryOptimizations: Boolean,
        oemFamily: OemFamily,
        isLivePickerDisabled: Boolean = false,
    ): List<CompatibilityIssue> {
        val issues = mutableListOf<CompatibilityIssue>()

        if (!hasLiveWallpaperFeature) {
            issues += CompatibilityIssue(
                kind = CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING,
                severity = if (hasDirectLivePicker || hasLiveChooser) {
                    IssueSeverity.INFO
                } else {
                    IssueSeverity.BLOCKER
                },
                oemFamily = oemFamily,
            )
        }
        if (!isWallpaperSupported) {
            issues += CompatibilityIssue(
                kind = CompatibilityIssueKind.WALLPAPER_NOT_SUPPORTED,
                severity = IssueSeverity.BLOCKER,
                oemFamily = oemFamily,
            )
        }
        if (!isSetWallpaperAllowed) {
            issues += CompatibilityIssue(
                kind = CompatibilityIssueKind.SET_WALLPAPER_DISALLOWED,
                severity = IssueSeverity.BLOCKER,
                oemFamily = oemFamily,
            )
        }
        if (isLivePickerDisabled) {
            issues += CompatibilityIssue(
                kind = CompatibilityIssueKind.LIVE_WALLPAPER_PICKER_DISABLED,
                severity = IssueSeverity.WARNING,
                oemFamily = oemFamily,
            )
        }
        if (!hasDirectLivePicker && !hasLiveChooser) {
            issues += CompatibilityIssue(
                kind = CompatibilityIssueKind.NO_LIVE_WALLPAPER_PICKER,
                severity = IssueSeverity.WARNING,
                oemFamily = oemFamily,
            )
        }
        if (!isIgnoringBatteryOptimizations) {
            issues += CompatibilityIssue(
                kind = CompatibilityIssueKind.BATTERY_OPTIMIZATION_ACTIVE,
                severity = IssueSeverity.INFO,
                oemFamily = oemFamily,
            )
        }
        if (
            oemFamily in setOf(OemFamily.MOTOROLA, OemFamily.XIAOMI, OemFamily.OPLUS, OemFamily.VIVO) &&
            !hasDirectLivePicker
        ) {
            issues += CompatibilityIssue(
                kind = CompatibilityIssueKind.OEM_PICKER_QUIRK,
                severity = IssueSeverity.INFO,
                oemFamily = oemFamily,
            )
        }

        return issues
    }

    /**
     * Returns the first system-level blocker that must stop picker launches, ignoring
     * [CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING] because some OEMs omit the
     * feature flag while still exposing a working picker.
     */
    fun firstSystemBlocker(issues: List<CompatibilityIssue>): CompatibilityIssue? =
        issues.firstOrNull {
            it.severity == IssueSeverity.BLOCKER &&
                it.kind != CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING
        }

    /**
     * Produces a clean, PII-free plain-text summary of compatibility checks and launch attempts.
     */
    fun formatDiagnosticSummary(
        report: LiveWallpaperCompatibilityReport,
        attempts: List<PickerAttemptRecord> = emptyList(),
    ): String = buildString {
        appendLine("=== Live Wallpaper Compatibility ===")
        appendLine("OEM Family: ${report.oemFamily}")
        appendLine("FEATURE_LIVE_WALLPAPER: ${report.hasLiveWallpaperFeature}")
        appendLine("isWallpaperSupported: ${report.isWallpaperSupported}")
        appendLine("isSetWallpaperAllowed: ${report.isSetWallpaperAllowed}")
        appendLine("isPinFlowActive: ${report.isPinFlowActive}")
        appendLine("isIgnoringBatteryOptimizations: ${report.isIgnoringBatteryOptimizations}")

        appendLine()
        appendLine("--- Resolved Activities ---")
        appendLine("CHANGE_LIVE_WALLPAPER: ${formatList(report.resolvedChangeLiveWallpaperActivities)}")
        appendLine("LIVE_WALLPAPER_CHOOSER: ${formatList(report.resolvedLiveChooserActivities)}")
        appendLine("ACTION_SET_WALLPAPER: ${formatList(report.resolvedSetWallpaperActivities)}")

        appendLine()
        appendLine("--- Probed Packages ---")
        if (report.probedPackages.isEmpty()) {
            appendLine("(none)")
        } else {
            for (pkg in report.probedPackages) {
                val versionSuffix = pkg.versionName?.let { " v$it" }.orEmpty()
                val errorSuffix = pkg.error?.let { " ($it)" }.orEmpty()
                appendLine("- ${pkg.packageName}: ${pkg.state}$versionSuffix$errorSuffix")
            }
        }

        appendLine()
        appendLine("--- Issues ---")
        if (report.issues.isEmpty()) {
            appendLine("(none)")
        } else {
            for (issue in report.issues) {
                appendLine("- [${issue.severity}] ${issue.kind} (${issue.oemFamily})")
            }
        }

        if (attempts.isNotEmpty()) {
            appendLine()
            appendLine("--- Last Picker Launch Trace ---")
            for ((index, attempt) in attempts.withIndex()) {
                val status = if (attempt.launched) "OK" else "FAIL"
                val detail = if (attempt.errorClass != null) {
                    " -> ${attempt.errorClass}: ${attempt.errorMessage.orEmpty()}"
                } else {
                    ""
                }
                appendLine("${index + 1}. [$status] ${attempt.candidate.description}$detail")
            }
        }
    }.trimEnd()

    private fun formatList(items: List<String>): String =
        if (items.isEmpty()) "(none)" else items.joinToString(", ")
}
