package com.alejobarrios.pinflow.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.wallpaper.compat.CompatibilityIssue
import com.alejobarrios.pinflow.wallpaper.compat.CompatibilityIssueKind
import com.alejobarrios.pinflow.wallpaper.compat.IssueSeverity
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityReport

/**
 * Non-blocking collapsible card displaying startup permission and live wallpaper compatibility
 * checks with direct remediation actions.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RequirementsStatusCard(
    report: LiveWallpaperCompatibilityReport,
    onOpenDiagnostics: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenGoogleWallpapers: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val issues = report.issues
    if (issues.isEmpty()) return

    val hasBlocker = report.hasBlocker
    val hasBatteryWarning = issues.any { it.kind == CompatibilityIssueKind.BATTERY_OPTIMIZATION_ACTIVE }
    var expanded by rememberSaveable { mutableStateOf(hasBlocker || hasBatteryWarning) }

    val containerColor = if (hasBlocker) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
    }
    val contentColor = if (hasBlocker) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val headerIcon = if (hasBlocker) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber
    val titleRes = if (hasBlocker) {
        R.string.requirements_title_blocked
    } else {
        R.string.requirements_title_issues
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = headerIcon,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = stringResource(titleRes, issues.size),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (!hasBlocker) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = stringResource(R.string.requirements_btn_dismiss),
                            color = contentColor,
                        )
                    }
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = stringResource(
                            if (expanded) R.string.requirements_cd_collapse else R.string.requirements_cd_expand,
                        ),
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    issues.forEachIndexed { index, issue ->
                        if (index > 0) {
                            HorizontalDivider(color = contentColor.copy(alpha = 0.2f))
                        }
                        RequirementIssueRow(
                            issue = issue,
                            onOpenDiagnostics = onOpenDiagnostics,
                            onOpenBatterySettings = onOpenBatterySettings,
                            onOpenAppSettings = onOpenAppSettings,
                            onOpenGoogleWallpapers = onOpenGoogleWallpapers,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RequirementIssueRow(
    issue: CompatibilityIssue,
    onOpenDiagnostics: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenGoogleWallpapers: () -> Unit,
) {
    val icon: ImageVector = when (issue.kind) {
        CompatibilityIssueKind.BATTERY_OPTIMIZATION_ACTIVE -> Icons.Rounded.BatterySaver
        CompatibilityIssueKind.OEM_PICKER_QUIRK -> Icons.Rounded.Info
        else -> when (issue.severity) {
            IssueSeverity.BLOCKER -> Icons.Rounded.ErrorOutline
            IssueSeverity.WARNING -> Icons.Rounded.WarningAmber
            IssueSeverity.INFO -> Icons.Rounded.Info
        }
    }

    val context = androidx.compose.ui.platform.LocalContext.current

    val title = when (issue.kind) {
        CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING ->
            stringResource(R.string.requirements_live_feature_title)
        CompatibilityIssueKind.WALLPAPER_NOT_SUPPORTED ->
            stringResource(R.string.requirements_wallpaper_supported_title)
        CompatibilityIssueKind.SET_WALLPAPER_DISALLOWED ->
            stringResource(R.string.requirements_wallpaper_allowed_title)
        CompatibilityIssueKind.LIVE_WALLPAPER_PICKER_DISABLED ->
            stringResource(R.string.requirements_picker_disabled_title)
        CompatibilityIssueKind.NO_LIVE_WALLPAPER_PICKER ->
            stringResource(R.string.requirements_picker_title)
        CompatibilityIssueKind.BATTERY_OPTIMIZATION_ACTIVE ->
            stringResource(R.string.requirements_battery_title)
        CompatibilityIssueKind.OEM_PICKER_QUIRK ->
            stringResource(R.string.requirements_oem_quirk_title, issue.oemFamily.name)
    }

    val body = when (issue.kind) {
        CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING ->
            stringResource(R.string.requirements_live_feature_missing)
        CompatibilityIssueKind.WALLPAPER_NOT_SUPPORTED ->
            stringResource(R.string.requirements_wallpaper_not_supported)
        CompatibilityIssueKind.SET_WALLPAPER_DISALLOWED ->
            stringResource(R.string.error_apply_wallpaper_disallowed)
        CompatibilityIssueKind.LIVE_WALLPAPER_PICKER_DISABLED ->
            stringResource(R.string.requirements_picker_disabled_body)
        CompatibilityIssueKind.NO_LIVE_WALLPAPER_PICKER ->
            stringResource(R.string.requirements_picker_missing)
        CompatibilityIssueKind.BATTERY_OPTIMIZATION_ACTIVE ->
            stringResource(R.string.requirements_battery_active)
        CompatibilityIssueKind.OEM_PICKER_QUIRK ->
            stringResource(R.string.requirements_oem_quirk_body)
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when (issue.kind) {
                CompatibilityIssueKind.BATTERY_OPTIMIZATION_ACTIVE -> {
                    OutlinedButton(onClick = onOpenBatterySettings) {
                        Text(stringResource(R.string.requirements_btn_battery_settings))
                    }
                }
                CompatibilityIssueKind.LIVE_WALLPAPER_PICKER_DISABLED -> {
                    OutlinedButton(
                        onClick = {
                            val intent = android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts(
                                    "package",
                                    com.alejobarrios.pinflow.wallpaper.compat.WallpaperCompatibilityPolicy.PKG_AOSP_LIVE_PICKER,
                                    null,
                                ),
                            )
                            runCatching { context.startActivity(intent) }
                        },
                    ) {
                        Text(stringResource(R.string.requirements_btn_open_live_picker_info))
                    }
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            clipboard?.setPrimaryClip(
                                android.content.ClipData.newPlainText(
                                    "ADB command",
                                    com.alejobarrios.pinflow.wallpaper.compat.WallpaperCompatibilityPolicy.ADB_ENABLE_LIVE_PICKER_CMD,
                                ),
                            )
                            android.widget.Toast.makeText(
                                context,
                                R.string.requirements_adb_copied,
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        },
                    ) {
                        Text(stringResource(R.string.requirements_btn_copy_adb))
                    }
                }
                CompatibilityIssueKind.NO_LIVE_WALLPAPER_PICKER,
                CompatibilityIssueKind.OEM_PICKER_QUIRK,
                -> {
                    OutlinedButton(onClick = onOpenGoogleWallpapers) {
                        Text(stringResource(R.string.requirements_btn_google_wallpapers))
                    }
                    OutlinedButton(onClick = onOpenDiagnostics) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = stringResource(R.string.requirements_btn_diagnostics),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
                CompatibilityIssueKind.SET_WALLPAPER_DISALLOWED,
                CompatibilityIssueKind.WALLPAPER_NOT_SUPPORTED,
                -> {
                    OutlinedButton(onClick = onOpenAppSettings) {
                        Text(stringResource(R.string.requirements_btn_app_settings))
                    }
                    OutlinedButton(onClick = onOpenDiagnostics) {
                        Text(stringResource(R.string.requirements_btn_diagnostics))
                    }
                }
                CompatibilityIssueKind.LIVE_WALLPAPER_FEATURE_MISSING -> {
                    OutlinedButton(onClick = onOpenDiagnostics) {
                        Text(stringResource(R.string.requirements_btn_diagnostics))
                    }
                }
            }
        }
    }
}
