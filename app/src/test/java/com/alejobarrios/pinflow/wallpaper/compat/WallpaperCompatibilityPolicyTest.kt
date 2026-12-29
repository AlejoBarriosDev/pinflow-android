package com.alejobarrios.pinflow.wallpaper.compat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperCompatibilityPolicyTest {

    @Test
    fun detectOemFamily_mapsKnownManufacturersAndBrands() {
        assertEquals(OemFamily.MOTOROLA, WallpaperCompatibilityPolicy.detectOemFamily("motorola", "motorola"))
        assertEquals(OemFamily.MOTOROLA, WallpaperCompatibilityPolicy.detectOemFamily("LENOVO", "moto"))
        assertEquals(OemFamily.SAMSUNG, WallpaperCompatibilityPolicy.detectOemFamily("samsung", "samsung"))
        assertEquals(OemFamily.XIAOMI, WallpaperCompatibilityPolicy.detectOemFamily("Xiaomi", "Redmi"))
        assertEquals(OemFamily.XIAOMI, WallpaperCompatibilityPolicy.detectOemFamily("Xiaomi", "POCO"))
        assertEquals(OemFamily.OPLUS, WallpaperCompatibilityPolicy.detectOemFamily("OPPO", "realme"))
        assertEquals(OemFamily.OPLUS, WallpaperCompatibilityPolicy.detectOemFamily("OnePlus", "OnePlus"))
        assertEquals(OemFamily.VIVO, WallpaperCompatibilityPolicy.detectOemFamily("vivo", "iQOO"))
        assertEquals(OemFamily.PIXEL, WallpaperCompatibilityPolicy.detectOemFamily("Google", "google"))
        assertEquals(OemFamily.HUAWEI, WallpaperCompatibilityPolicy.detectOemFamily("HUAWEI", "HONOR"))
        assertEquals(OemFamily.GENERIC, WallpaperCompatibilityPolicy.detectOemFamily("Nokia", "HMD"))
    }

    @Test
    fun buildLaunchPlan_prioritizesDirectAndOemAndPlacesStaticFallbackLast() {
        val plan = WallpaperCompatibilityPolicy.buildLaunchPlan(
            oemFamily = OemFamily.MOTOROLA,
            probeResults = listOf(
                PackageProbeResult(WallpaperCompatibilityPolicy.PKG_AOSP_LIVE_PICKER, PackageProbeState.INSTALLED_DISABLED),
                PackageProbeResult(WallpaperCompatibilityPolicy.PKG_SAMSUNG_DRESSROOM, PackageProbeState.NOT_FOUND),
                PackageProbeResult(WallpaperCompatibilityPolicy.PKG_GOOGLE_WALLPAPERS, PackageProbeState.INSTALLED_ENABLED),
                PackageProbeResult(WallpaperCompatibilityPolicy.PKG_MOTOROLA_PERSONALIZE, PackageProbeState.INSTALLED_ENABLED),
            ),
        )

        assertEquals(PickerCandidateKind.DIRECT_CHANGE_IMPLICIT, plan.first().kind)
        assertEquals(PickerCandidateKind.STATIC_SET_WALLPAPER_CHOOSER, plan.last().kind)
        assertFalse(plan.last().isLiveWallpaperCandidate)

        // Disabled AOSP livepicker and missing Samsung dressroom must be skipped
        assertFalse(plan.any { it.packageName == WallpaperCompatibilityPolicy.PKG_AOSP_LIVE_PICKER })
        assertFalse(plan.any { it.packageName == WallpaperCompatibilityPolicy.PKG_SAMSUNG_DRESSROOM })

        // Motorola direct package should appear before generic Google Wallpapers direct package
        val motoDirectIndex = plan.indexOfFirst {
            it.kind == PickerCandidateKind.DIRECT_CHANGE_PACKAGE &&
                it.packageName == WallpaperCompatibilityPolicy.PKG_MOTOROLA_PERSONALIZE
        }
        val googleDirectIndex = plan.indexOfFirst {
            it.kind == PickerCandidateKind.DIRECT_CHANGE_PACKAGE &&
                it.packageName == WallpaperCompatibilityPolicy.PKG_GOOGLE_WALLPAPERS
        }
        assertTrue(motoDirectIndex in 0 until googleDirectIndex)
    }

    @Test
    fun evaluateIssues_classifiesBlockersWarningsAndInfo() {
        val issues = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = false,
            isWallpaperSupported = false,
            isSetWallpaperAllowed = false,
            hasDirectLivePicker = false,
            hasLiveChooser = false,
            isIgnoringBatteryOptimizations = false,
            oemFamily = OemFamily.MOTOROLA,
        )

        val byKind = issues.associateBy { it.kind }
        assertEquals(IssueSeverity.BLOCKER, byKind[CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING]?.severity)
        assertEquals(IssueSeverity.BLOCKER, byKind[CompatibilityIssueKind.WALLPAPER_NOT_SUPPORTED]?.severity)
        assertEquals(IssueSeverity.BLOCKER, byKind[CompatibilityIssueKind.SET_WALLPAPER_DISALLOWED]?.severity)
        assertEquals(IssueSeverity.WARNING, byKind[CompatibilityIssueKind.NO_LIVE_WALLPAPER_PICKER]?.severity)
        assertEquals(IssueSeverity.INFO, byKind[CompatibilityIssueKind.BATTERY_OPTIMIZATION_ACTIVE]?.severity)
        assertEquals(IssueSeverity.INFO, byKind[CompatibilityIssueKind.OEM_PICKER_QUIRK]?.severity)
    }

    @Test
    fun evaluateIssues_healthyPixelReturnsEmptyList() {
        val issues = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = true,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            hasDirectLivePicker = true,
            hasLiveChooser = true,
            isIgnoringBatteryOptimizations = true,
            oemFamily = OemFamily.PIXEL,
        )
        assertTrue(issues.isEmpty())
    }

    @Test
    fun formatDiagnosticSummary_handlesEmptyListsAndIncludesAttempts() {
        val report = LiveWallpaperCompatibilityReport(
            manufacturer = "Google",
            brand = "google",
            model = "Pixel 9",
            sdkInt = 35,
            release = "15",
            oemFamily = OemFamily.PIXEL,
            hasLiveWallpaperFeature = true,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            isPinFlowActive = true,
            isIgnoringBatteryOptimizations = true,
            resolvedChangeLiveWallpaperActivities = emptyList(),
            resolvedLiveChooserActivities = emptyList(),
            resolvedSetWallpaperActivities = emptyList(),
            probedPackages = emptyList(),
            issues = emptyList(),
            timestampEpochMs = 0L,
        )
        val attempts = listOf(
            PickerAttemptRecord(
                candidate = PickerCandidateSpec(
                    kind = PickerCandidateKind.DIRECT_CHANGE_IMPLICIT,
                    action = WallpaperCompatibilityPolicy.ACTION_CHANGE_LIVE_WALLPAPER,
                    packageName = null,
                    className = null,
                    description = "Implicit ACTION_CHANGE_LIVE_WALLPAPER",
                ),
                launched = true,
            ),
        )

        val summary = WallpaperCompatibilityPolicy.formatDiagnosticSummary(report, attempts)
        assertTrue(summary.contains("OEM Family: PIXEL"))
        assertTrue(summary.contains("CHANGE_LIVE_WALLPAPER: (none)"))
        assertTrue(summary.contains("1. [OK] Implicit ACTION_CHANGE_LIVE_WALLPAPER"))
    }

    @Test
    fun firstSystemBlocker_ignoresMissingFeatureAndReturnsPolicyBlocker() {
        val bothUnsupportedAndDisallowed = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = false,
            isWallpaperSupported = false,
            isSetWallpaperAllowed = false,
            hasDirectLivePicker = false,
            hasLiveChooser = false,
            isIgnoringBatteryOptimizations = true,
            oemFamily = OemFamily.MOTOROLA,
        )
        assertEquals(
            CompatibilityIssueKind.WALLPAPER_NOT_SUPPORTED,
            WallpaperCompatibilityPolicy.firstSystemBlocker(bothUnsupportedAndDisallowed)?.kind,
        )

        val onlyDisallowed = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = false,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = false,
            hasDirectLivePicker = false,
            hasLiveChooser = false,
            isIgnoringBatteryOptimizations = true,
            oemFamily = OemFamily.MOTOROLA,
        )
        assertEquals(
            CompatibilityIssueKind.SET_WALLPAPER_DISALLOWED,
            WallpaperCompatibilityPolicy.firstSystemBlocker(onlyDisallowed)?.kind,
        )

        val onlyMissingFeature = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = false,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            hasDirectLivePicker = false,
            hasLiveChooser = false,
            isIgnoringBatteryOptimizations = true,
            oemFamily = OemFamily.MOTOROLA,
        )
        assertEquals(null, WallpaperCompatibilityPolicy.firstSystemBlocker(onlyMissingFeature))
    }

    @Test
    fun evaluateIssues_flagsDisabledAospLivePicker() {
        val withDisabled = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = false,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            hasDirectLivePicker = false,
            hasLiveChooser = false,
            isIgnoringBatteryOptimizations = false,
            oemFamily = OemFamily.MOTOROLA,
            isLivePickerDisabled = true,
        )
        assertTrue(withDisabled.any { it.kind == CompatibilityIssueKind.LIVE_WALLPAPER_PICKER_DISABLED })

        val withoutDisabled = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = true,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            hasDirectLivePicker = true,
            hasLiveChooser = true,
            isIgnoringBatteryOptimizations = true,
            oemFamily = OemFamily.PIXEL,
            isLivePickerDisabled = false,
        )
        assertFalse(withoutDisabled.any { it.kind == CompatibilityIssueKind.LIVE_WALLPAPER_PICKER_DISABLED })
        assertEquals(
            "adb shell pm enable --user 0 com.android.wallpaper.livepicker",
            WallpaperCompatibilityPolicy.ADB_ENABLE_LIVE_PICKER_CMD,
        )
    }

    @Test
    fun evaluateIssues_downgradesMissingFeatureWhenPickerAvailable() {
        val withPicker = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = false,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            hasDirectLivePicker = true,
            hasLiveChooser = true,
            isIgnoringBatteryOptimizations = false,
            oemFamily = OemFamily.MOTOROLA,
        )
        val featureIssueWithPicker = withPicker.first { it.kind == CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING }
        assertEquals(IssueSeverity.INFO, featureIssueWithPicker.severity)

        val withoutPicker = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = false,
            isWallpaperSupported = true,
            isSetWallpaperAllowed = true,
            hasDirectLivePicker = false,
            hasLiveChooser = false,
            isIgnoringBatteryOptimizations = false,
            oemFamily = OemFamily.MOTOROLA,
        )
        val featureIssueWithoutPicker = withoutPicker.first { it.kind == CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING }
        assertEquals(IssueSeverity.BLOCKER, featureIssueWithoutPicker.severity)
    }
}
