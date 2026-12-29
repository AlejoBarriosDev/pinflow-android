package com.alejobarrios.pinflow.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alejobarrios.pinflow.BuildConfig
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.ads.BannerAdView
import com.alejobarrios.pinflow.ads.BannerPlacement
import com.alejobarrios.pinflow.diagnostics.DiagnosticsLogStore
import com.alejobarrios.pinflow.diagnostics.DiagnosticsReportBuilder
import com.alejobarrios.pinflow.domain.model.AppLanguage
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import com.alejobarrios.pinflow.domain.model.ScaleMode
import com.alejobarrios.pinflow.domain.model.ThemeMode
import com.alejobarrios.pinflow.ui.components.DiagnosticsReportDialog
import com.alejobarrios.pinflow.ui.components.formatBytesToMb
import com.alejobarrios.pinflow.ui.components.formatSpeedLabel
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityManager
import kotlinx.coroutines.launch

private const val PRIVACY_POLICY_URL = "https://alejobarriosdev.github.io/pinflow-android/"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    compatibilityManager: LiveWallpaperCompatibilityManager? = null,
    diagnosticsLogStore: DiagnosticsLogStore? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val privacyOpenFailedMsg = stringResource(R.string.settings_privacy_open_failed)
    val adPreferencesUnavailableMsg = stringResource(R.string.settings_ad_preferences_unavailable)
    val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var diagnosticsReportText by remember { mutableStateOf("") }
    var hasPendingCrash by remember {
        mutableStateOf(diagnosticsLogStore?.hasPendingCrash() == true)
    }

    LaunchedEffect(Unit) {
        viewModel.refreshStorageUsage()
        hasPendingCrash = diagnosticsLogStore?.hasPendingCrash() == true
    }

    val feedbackText = when (state.feedback) {
        SettingsFeedback.HLS_CLEARED -> stringResource(R.string.settings_hls_cleared)
        SettingsFeedback.LIBRARY_CLEARED -> stringResource(R.string.settings_library_cleared)
        null -> null
    }
    LaunchedEffect(state.feedback) {
        if (feedbackText != null) {
            snackbarHostState.showSnackbar(feedbackText)
            viewModel.onFeedbackConsumed()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            // Default Playback Section
            SettingsSectionCard(title = stringResource(R.string.settings_section_playback)) {
                val playback = state.preferences.defaultPlaybackSettings

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_default_muted),
                    description = stringResource(R.string.settings_default_muted_desc),
                    checked = playback.isMuted,
                    onCheckedChange = { viewModel.onToggleDefaultMuted() },
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_default_scale),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        val scales = listOf(
                            ScaleMode.CENTER_CROP to R.string.preview_scale_center_crop,
                            ScaleMode.FIT to R.string.preview_scale_fit,
                        )
                        scales.forEachIndexed { index, (mode, labelRes) ->
                            SegmentedButton(
                                selected = playback.scaleMode == mode,
                                onClick = { viewModel.onDefaultScaleModeSelected(mode) },
                                shape = SegmentedButtonDefaults.itemShape(index, scales.size),
                                label = { Text(stringResource(labelRes)) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_default_speed),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PlaybackSettings.SUPPORTED_SPEEDS.forEach { speed ->
                            FilterChip(
                                selected = playback.playbackSpeed == speed,
                                onClick = { viewModel.onDefaultSpeedSelected(speed) },
                                label = { Text(formatSpeedLabel(speed)) },
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_pause_power_save),
                    description = stringResource(R.string.settings_pause_power_save_desc),
                    checked = playback.pauseOnPowerSave,
                    onCheckedChange = { viewModel.onTogglePauseOnPowerSave() },
                )

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_double_tap_pause),
                    description = stringResource(R.string.settings_double_tap_pause_desc),
                    checked = playback.doubleTapToPause,
                    onCheckedChange = { viewModel.onToggleDoubleTapToPause() },
                )
            }

            // Local Storage & Cache Section
            SettingsSectionCard(title = stringResource(R.string.settings_section_storage)) {
                StorageStatRow(
                    label = stringResource(R.string.settings_storage_library_label),
                    value = formatBytesToMb(context, state.librarySizeBytes),
                )
                StorageStatRow(
                    label = stringResource(R.string.settings_storage_hls_label),
                    value = formatBytesToMb(context, state.hlsCacheSizeBytes),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                StorageStatRow(
                    label = stringResource(R.string.settings_storage_total_label),
                    value = formatBytesToMb(context, state.totalSizeBytes),
                    emphasize = true,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = viewModel::onClearHlsCache,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_btn_clear_hls),
                            maxLines = 1,
                        )
                    }
                    OutlinedButton(
                        onClick = viewModel::onRequestClearLibrary,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_btn_clear_library),
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Appearance Section
            SettingsSectionCard(title = stringResource(R.string.settings_section_appearance)) {
                Text(
                    text = stringResource(R.string.settings_theme_label),
                    style = MaterialTheme.typography.bodyMedium,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val themes = listOf(
                        ThemeMode.DARK to R.string.settings_theme_dark,
                        ThemeMode.LIGHT to R.string.settings_theme_light,
                        ThemeMode.SYSTEM to R.string.settings_theme_system,
                    )
                    themes.forEachIndexed { index, (mode, labelRes) ->
                        SegmentedButton(
                            selected = state.preferences.themeMode == mode,
                            onClick = { viewModel.onThemeModeSelected(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, themes.size),
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_dynamic_color),
                    description = stringResource(
                        if (supportsDynamicColor) {
                            R.string.settings_dynamic_color_desc
                        } else {
                            R.string.settings_dynamic_color_unavailable
                        },
                    ),
                    checked = supportsDynamicColor && state.preferences.dynamicColor,
                    enabled = supportsDynamicColor,
                    onCheckedChange = { viewModel.onToggleDynamicColor() },
                )
            }

            // Language Section
            SettingsSectionCard(title = stringResource(R.string.settings_section_language)) {
                Text(
                    text = stringResource(R.string.settings_language_label),
                    style = MaterialTheme.typography.bodyMedium,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val languages = listOf(
                        AppLanguage.SPANISH to R.string.settings_language_es,
                        AppLanguage.ENGLISH to R.string.settings_language_en,
                    )
                    languages.forEachIndexed { index, (lang, labelRes) ->
                        SegmentedButton(
                            selected = state.preferences.language == lang,
                            onClick = { viewModel.onLanguageSelected(lang) },
                            shape = SegmentedButtonDefaults.itemShape(index, languages.size),
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
            }

            // Diagnostics & Support Section
            SettingsSectionCard(title = stringResource(R.string.settings_section_diagnostics)) {
                Text(
                    text = stringResource(R.string.settings_diagnostics_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (hasPendingCrash) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_diagnostics_pending_crash),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        val store = diagnosticsLogStore ?: DiagnosticsLogStore(context.filesDir)
                        val manager = compatibilityManager ?: LiveWallpaperCompatibilityManager(context.applicationContext)
                        diagnosticsReportText = DiagnosticsReportBuilder.buildReport(
                            compatibilityReport = manager.inspectDevice(),
                            lastPickerAttempts = manager.getLastAttempts(),
                            logStore = store,
                        )
                        store.clearPendingCrash()
                        hasPendingCrash = false
                        showDiagnosticsDialog = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(stringResource(R.string.settings_diagnostics_btn_view))
                }
            }

            // About Section
            SettingsSectionCard(title = stringResource(R.string.settings_section_about)) {
                Text(
                    text = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = stringResource(R.string.settings_about_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_about_ads_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = {
                            val opened = runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }.isSuccess
                            if (!opened) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(privacyOpenFailedMsg)
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Policy,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(stringResource(R.string.settings_btn_privacy_policy))
                    }
                    OutlinedButton(
                        onClick = {
                            val opened = runCatching {
                                val intent = Intent("com.google.android.gms.settings.ADS_PRIVACY").apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }.isSuccess || runCatching {
                                val fallback = Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(fallback)
                            }.isSuccess
                            if (!opened) {
                                scope.launch {
                                    snackbarHostState.showSnackbar(adPreferencesUnavailableMsg)
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(stringResource(R.string.settings_btn_ad_preferences))
                    }
                }
            }

            BannerAdView(placement = BannerPlacement.SETTINGS)

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showDiagnosticsDialog) {
        DiagnosticsReportDialog(
            reportText = diagnosticsReportText,
            onClearLogs = {
                val store = diagnosticsLogStore ?: DiagnosticsLogStore(context.filesDir)
                val manager = compatibilityManager ?: LiveWallpaperCompatibilityManager(context.applicationContext)
                store.clearAll()
                hasPendingCrash = false
                diagnosticsReportText = DiagnosticsReportBuilder.buildReport(
                    compatibilityReport = manager.inspectDevice(),
                    lastPickerAttempts = manager.getLastAttempts(),
                    logStore = store,
                )
            },
            onDismiss = { showDiagnosticsDialog = false },
        )
    }

    if (state.showClearLibraryDialog) {
        AlertDialog(
            onDismissRequest = viewModel::onDismissClearLibraryDialog,
            title = { Text(stringResource(R.string.settings_clear_library_title)) },
            text = { Text(stringResource(R.string.settings_clear_library_message)) },
            confirmButton = {
                TextButton(onClick = viewModel::onConfirmClearLibrary) {
                    Text(
                        text = stringResource(R.string.action_clear),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onDismissClearLibraryDialog) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                },
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun StorageStatRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = if (emphasize) {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = if (emphasize) {
                MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
            } else {
                MaterialTheme.typography.bodyMedium
            },
            color = if (emphasize) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}
