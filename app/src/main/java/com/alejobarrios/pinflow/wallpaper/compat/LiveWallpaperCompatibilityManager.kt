package com.alejobarrios.pinflow.wallpaper.compat

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.alejobarrios.pinflow.wallpaper.PinFlowWallpaperService
import kotlinx.coroutines.CancellationException

/**
 * Android framework adapter for inspecting live wallpaper capabilities, probing known OEM/AOSP
 * picker packages, launching the live wallpaper picker with full attempt tracing, and opening
 * system remediation settings.
 */
class LiveWallpaperCompatibilityManager(
    private val appContext: Context,
    private val onAttemptLog: ((List<PickerAttemptRecord>) -> Unit)? = null,
    private val onWarningLog: ((String) -> Unit)? = null,
    private val clockEpochMs: () -> Long = { System.currentTimeMillis() },
) {

    @Volatile
    private var lastAttempts: List<PickerAttemptRecord> = emptyList()

    fun getLastAttempts(): List<PickerAttemptRecord> = lastAttempts

    fun inspectDevice(): LiveWallpaperCompatibilityReport {
        val pm = appContext.packageManager
        val wm = runCatching { WallpaperManager.getInstance(appContext) }
            .onFailure { onWarningLog?.invoke("WallpaperManager.getInstance failed: ${it.javaClass.simpleName}: ${it.message}") }
            .getOrNull()

        val manufacturer = Build.MANUFACTURER.orEmpty()
        val brand = Build.BRAND.orEmpty()
        val model = Build.MODEL.orEmpty()
        val release = Build.VERSION.RELEASE.orEmpty()
        val sdkInt = Build.VERSION.SDK_INT
        val oemFamily = WallpaperCompatibilityPolicy.detectOemFamily(manufacturer, brand)

        val hasLiveFeature = runCatching {
            pm.hasSystemFeature(PackageManager.FEATURE_LIVE_WALLPAPER)
        }.onFailure {
            onWarningLog?.invoke("hasSystemFeature failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)

        val isWallpaperSupported = runCatching {
            wm?.isWallpaperSupported ?: false
        }.onFailure {
            onWarningLog?.invoke("isWallpaperSupported failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(true)

        val isSetWallpaperAllowed = runCatching {
            wm?.isSetWallpaperAllowed ?: false
        }.onFailure {
            onWarningLog?.invoke("isSetWallpaperAllowed failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(true)

        val isPinFlowActive = runCatching {
            val info = wm?.wallpaperInfo
            info != null &&
                info.packageName == appContext.packageName &&
                info.serviceName == PinFlowWallpaperService::class.java.name
        }.getOrDefault(false)

        val isIgnoringBattery = runCatching {
            val powerManager = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isIgnoringBatteryOptimizations(appContext.packageName) ?: false
        }.onFailure {
            onWarningLog?.invoke("isIgnoringBatteryOptimizations failed: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)

        val changeActivities = queryActivities(pm, Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER))
        val chooserActivities = queryActivities(pm, Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        val setWallpaperActivities = queryActivities(pm, Intent(Intent.ACTION_SET_WALLPAPER))

        val probedPackages = WallpaperCompatibilityPolicy.knownPickerPackages().map { pkg ->
            probePackage(pm, pkg)
        }

        val isLivePickerDisabled = probedPackages.any {
            it.packageName == WallpaperCompatibilityPolicy.PKG_AOSP_LIVE_PICKER &&
                it.state == PackageProbeState.INSTALLED_DISABLED
        }

        val issues = WallpaperCompatibilityPolicy.evaluateIssues(
            hasLiveWallpaperFeature = hasLiveFeature,
            isWallpaperSupported = isWallpaperSupported,
            isSetWallpaperAllowed = isSetWallpaperAllowed,
            hasDirectLivePicker = changeActivities.isNotEmpty(),
            hasLiveChooser = chooserActivities.isNotEmpty(),
            isIgnoringBatteryOptimizations = isIgnoringBattery,
            oemFamily = oemFamily,
            isLivePickerDisabled = isLivePickerDisabled,
        )

        return LiveWallpaperCompatibilityReport(
            manufacturer = manufacturer,
            brand = brand,
            model = model,
            sdkInt = sdkInt,
            release = release,
            oemFamily = oemFamily,
            hasLiveWallpaperFeature = hasLiveFeature,
            isWallpaperSupported = isWallpaperSupported,
            isSetWallpaperAllowed = isSetWallpaperAllowed,
            isPinFlowActive = isPinFlowActive,
            isIgnoringBatteryOptimizations = isIgnoringBattery,
            resolvedChangeLiveWallpaperActivities = changeActivities,
            resolvedLiveChooserActivities = chooserActivities,
            resolvedSetWallpaperActivities = setWallpaperActivities,
            probedPackages = probedPackages,
            issues = issues,
            timestampEpochMs = clockEpochMs(),
        )
    }

    /**
     * Attempts to open a live wallpaper picker using the prioritized launch plan, recording every
     * attempt and returning a typed [PickerLaunchOutcome] so fallback choosers are never masked
     * as live-picker successes.
     */
    fun launchLiveWallpaperPicker(
        context: Context,
        serviceClass: Class<*> = PinFlowWallpaperService::class.java,
    ): PickerLaunchOutcome {
        val report = inspectDevice()
        val attempts = mutableListOf<PickerAttemptRecord>()

        val blocker = WallpaperCompatibilityPolicy.firstSystemBlocker(report.issues)
        if (blocker != null) {
            lastAttempts = attempts
            onAttemptLog?.invoke(attempts)
            return PickerLaunchOutcome.BlockedBySystem(
                reason = blocker.kind,
                attempts = attempts,
            )
        }

        val plan = WallpaperCompatibilityPolicy.buildLaunchPlan(
            oemFamily = report.oemFamily,
            probeResults = report.probedPackages,
        )
        val serviceComponent = ComponentName(context, serviceClass)

        for (candidate in plan) {
            val intent = buildIntentForCandidate(context, candidate, serviceComponent)
            if (intent == null) {
                attempts += PickerAttemptRecord(
                    candidate = candidate,
                    launched = false,
                    errorClass = "NullIntent",
                    errorMessage = "No launch intent available for ${candidate.packageName ?: candidate.action}",
                )
                continue
            }

            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            val record = try {
                context.startActivity(intent)
                PickerAttemptRecord(candidate = candidate, launched = true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                PickerAttemptRecord(
                    candidate = candidate,
                    launched = false,
                    errorClass = e.javaClass.simpleName,
                    errorMessage = e.message,
                )
            }

            attempts += record
            if (record.launched) {
                lastAttempts = attempts.toList()
                onAttemptLog?.invoke(lastAttempts)
                return if (candidate.isLiveWallpaperCandidate) {
                    PickerLaunchOutcome.LaunchedLivePicker(candidate, lastAttempts)
                } else {
                    PickerLaunchOutcome.LaunchedFallbackChooser(candidate, lastAttempts)
                }
            }
        }

        lastAttempts = attempts.toList()
        onAttemptLog?.invoke(lastAttempts)
        return PickerLaunchOutcome.NoPickerAvailable(lastAttempts)
    }

    fun openBatteryOptimizationSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            onWarningLog?.invoke("Failed to open battery optimization settings: ${it.javaClass.simpleName}: ${it.message}")
            openAppDetailsSettings(context)
        }
    }

    fun openAppDetailsSettings(context: Context): Boolean =
        openPackageAppDetailsSettings(context, context.packageName)

    fun openPackageAppDetailsSettings(context: Context, packageName: String): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.onFailure {
            onWarningLog?.invoke("Failed to open app details for $packageName: ${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
    }

    fun openPlayStoreListing(
        context: Context,
        packageName: String = WallpaperCompatibilityPolicy.PKG_GOOGLE_WALLPAPERS,
    ): Boolean {
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$packageName"),
        )
        for (intent in listOf(marketIntent, webIntent)) {
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val started = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return true
        }
        return false
    }

    private fun buildIntentForCandidate(
        context: Context,
        candidate: PickerCandidateSpec,
        serviceComponent: ComponentName,
    ): Intent? = when (candidate.kind) {
        PickerCandidateKind.DIRECT_CHANGE_IMPLICIT ->
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, serviceComponent)
            }

        PickerCandidateKind.DIRECT_CHANGE_EXPLICIT_COMPONENT -> {
            val pkg = candidate.packageName ?: return null
            val cls = candidate.className ?: return null
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                component = ComponentName(pkg, cls)
                putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, serviceComponent)
            }
        }

        PickerCandidateKind.DIRECT_CHANGE_PACKAGE -> {
            val pkg = candidate.packageName ?: return null
            Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
                setPackage(pkg)
                putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, serviceComponent)
            }
        }

        PickerCandidateKind.LIVE_CHOOSER_IMPLICIT ->
            Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)

        PickerCandidateKind.LIVE_CHOOSER_EXPLICIT_COMPONENT -> {
            val pkg = candidate.packageName ?: return null
            val cls = candidate.className ?: return null
            Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
                component = ComponentName(pkg, cls)
            }
        }

        PickerCandidateKind.OEM_WALLPAPER_APP -> {
            val pkg = candidate.packageName ?: return null
            context.packageManager?.getLaunchIntentForPackage(pkg)
        }

        PickerCandidateKind.STATIC_SET_WALLPAPER_CHOOSER ->
            Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null)
    }

    @Suppress("DEPRECATION")
    private fun queryActivities(pm: PackageManager, intent: Intent): List<String> =
        runCatching {
            val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                pm.queryIntentActivities(intent, 0)
            }
            list.mapNotNull { info ->
                val activity = info.activityInfo ?: return@mapNotNull null
                "${activity.packageName}/${activity.name}"
            }.distinct().sorted()
        }.getOrDefault(emptyList())

    @Suppress("DEPRECATION")
    private fun probePackage(pm: PackageManager, packageName: String): PackageProbeResult =
        try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                pm.getPackageInfo(packageName, 0)
            }
            val enabled = info.applicationInfo?.enabled ?: true
            PackageProbeResult(
                packageName = packageName,
                state = if (enabled) {
                    PackageProbeState.INSTALLED_ENABLED
                } else {
                    PackageProbeState.INSTALLED_DISABLED
                },
                versionName = info.versionName,
            )
        } catch (_: PackageManager.NameNotFoundException) {
            PackageProbeResult(
                packageName = packageName,
                state = PackageProbeState.NOT_FOUND,
            )
        } catch (e: Exception) {
            PackageProbeResult(
                packageName = packageName,
                state = PackageProbeState.ERROR,
                error = "${e.javaClass.simpleName}: ${e.message}",
            )
        }
}
