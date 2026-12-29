package com.alejobarrios.pinflow.ui.home

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.ads.AdManager
import com.alejobarrios.pinflow.ads.AdPlacement
import com.alejobarrios.pinflow.ads.BannerAdView
import com.alejobarrios.pinflow.ads.BannerPlacement
import com.alejobarrios.pinflow.ads.NoOpAdManager
import com.alejobarrios.pinflow.ads.findActivity
import com.alejobarrios.pinflow.diagnostics.DiagnosticsLogStore
import com.alejobarrios.pinflow.diagnostics.DiagnosticsReportBuilder
import com.alejobarrios.pinflow.domain.model.DownloadState
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import com.alejobarrios.pinflow.ui.components.DiagnosticsReportDialog
import com.alejobarrios.pinflow.ui.components.MediaBadgePill
import com.alejobarrios.pinflow.ui.components.RequirementsStatusCard
import com.alejobarrios.pinflow.ui.components.WallpaperThumbnail
import com.alejobarrios.pinflow.ui.components.extractionErrorMessage
import com.alejobarrios.pinflow.ui.components.slotSummaryLabel
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityManager
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    pendingSharedText: String?,
    onSharedTextConsumed: () -> Unit,
    onNavigateToPreview: (String) -> Unit,
    compatibilityManager: LiveWallpaperCompatibilityManager? = null,
    diagnosticsLogStore: DiagnosticsLogStore? = null,
    adManager: AdManager = remember { NoOpAdManager() },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val resolvedCompatManager = remember(compatibilityManager, context) {
        compatibilityManager ?: LiveWallpaperCompatibilityManager(context.applicationContext)
    }
    val resolvedLogStore = remember(diagnosticsLogStore, context) {
        diagnosticsLogStore ?: DiagnosticsLogStore(context.filesDir)
    }

    var compatibilityReport by remember {
        mutableStateOf(resolvedCompatManager.inspectDevice())
    }
    var dismissRequirementsCard by remember { mutableStateOf(false) }
    var showPendingCrashDialog by remember {
        mutableStateOf(resolvedLogStore.hasPendingCrash())
    }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var diagnosticsReportText by remember { mutableStateOf("") }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.onImportLocalUri(uri.toString())
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshLiveWallpaperStatus(context)
        showPendingCrashDialog = resolvedLogStore.hasPendingCrash()
    }

    DisposableEffect(lifecycleOwner, resolvedCompatManager, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshLiveWallpaperStatus(context)
                compatibilityReport = resolvedCompatManager.inspectDevice()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(pendingSharedText) {
        if (!pendingSharedText.isNullOrBlank()) {
            viewModel.onSharedTextReceived(pendingSharedText)
            onSharedTextConsumed()
        }
    }

    LaunchedEffect(state.navigateToPreviewId) {
        val targetId = state.navigateToPreviewId
        if (!targetId.isNullOrBlank()) {
            viewModel.onPreviewNavigated()
            onNavigateToPreview(targetId)
        }
    }

    val noticeText = when (state.notice) {
        HomeNotice.SHARED_URL_RECEIVED -> stringResource(R.string.home_shared_url_received)
        HomeNotice.DOWNLOAD_CANCELLED -> stringResource(R.string.home_status_cancelled)
        HomeNotice.CLIPBOARD_EMPTY -> stringResource(R.string.home_clipboard_empty)
        HomeNotice.CLIPBOARD_NO_URL -> stringResource(R.string.home_clipboard_no_url)
        null -> null
    }
    LaunchedEffect(state.notice) {
        if (noticeText != null) {
            snackbarHostState.showSnackbar(noticeText)
            viewModel.onNoticeConsumed()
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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.home_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Wallpaper,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(10.dp)
                            .size(24.dp),
                    )
                }
            }

            // Non-blocking Startup Permissions & Compatibility Checks
            val shouldShowRequirements = compatibilityReport.issues.isNotEmpty() &&
                (compatibilityReport.hasBlocker || !dismissRequirementsCard)
            if (shouldShowRequirements) {
                RequirementsStatusCard(
                    report = compatibilityReport,
                    onOpenDiagnostics = {
                        diagnosticsReportText = DiagnosticsReportBuilder.buildReport(
                            compatibilityReport = resolvedCompatManager.inspectDevice(),
                            lastPickerAttempts = resolvedCompatManager.getLastAttempts(),
                            logStore = resolvedLogStore,
                        )
                        resolvedLogStore.clearPendingCrash()
                        showPendingCrashDialog = false
                        showDiagnosticsDialog = true
                    },
                    onOpenBatterySettings = {
                        resolvedCompatManager.openBatteryOptimizationSettings(context)
                    },
                    onOpenAppSettings = {
                        resolvedCompatManager.openAppDetailsSettings(context)
                    },
                    onOpenGoogleWallpapers = {
                        resolvedCompatManager.openPlayStoreListing(context)
                    },
                    onDismiss = { dismissRequirementsCard = true },
                )
            }

            // URL Paste Card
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
                        text = stringResource(R.string.home_url_card_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    OutlinedTextField(
                        value = state.urlInput,
                        onValueChange = viewModel::onUrlInputChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.home_url_input_label)) },
                        placeholder = { Text(stringResource(R.string.home_url_input_placeholder)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                if (!state.isBusy && state.urlInput.isNotBlank()) {
                                    adManager.showVideoAd(activity, AdPlacement.EXTRACT_URL) {
                                        viewModel.onExtractClick()
                                    }
                                }
                            },
                        ),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (state.urlInput.isNotEmpty()) {
                                    IconButton(onClick = viewModel::onClearUrl) {
                                        Icon(
                                            imageVector = Icons.Rounded.Clear,
                                            contentDescription = stringResource(R.string.cd_clear_url),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val text = clipboard?.primaryClip
                                            ?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)
                                            ?.coerceToText(context)
                                            ?.toString()
                                        adManager.showVideoAd(activity, AdPlacement.PASTE_URL) {
                                            viewModel.onClipboardText(text)
                                        }
                                    },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentPaste,
                                        contentDescription = stringResource(R.string.cd_paste_url),
                                    )
                                }
                            }
                        },
                        shape = MaterialTheme.shapes.medium,
                    )

                    Button(
                        onClick = {
                            adManager.showVideoAd(activity, AdPlacement.EXTRACT_URL) {
                                viewModel.onExtractClick()
                            }
                        },
                        enabled = state.urlInput.isNotBlank() && !state.isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.home_btn_extract),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }

                    // Supported source chips
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SourceChip(stringResource(R.string.home_chip_pinterest))
                        SourceChip(stringResource(R.string.home_chip_mp4))
                        SourceChip(stringResource(R.string.home_chip_hls))
                        SourceChip(stringResource(R.string.home_chip_gif))
                        SourceChip(stringResource(R.string.home_chip_web))
                    }
                }
            }

            // Progress / Error Card
            if (state.isBusy || state.extractionError != null || state.importError != null || state.downloadState is DownloadState.Failed) {
                TransferStatusCard(
                    state = state,
                    onCancel = viewModel::onCancelTransfer,
                    onRetry = viewModel::onRetry,
                )
            }

            // Import Local Media button
            OutlinedButton(
                onClick = {
                    adManager.showVideoAd(activity, AdPlacement.IMPORT_LOCAL) {
                        mediaPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                        )
                    }
                },
                enabled = !state.isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(
                    imageVector = Icons.Rounded.UploadFile,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_btn_import_local),
                    style = MaterialTheme.typography.labelLarge,
                )
            }

            // Active Wallpapers section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.home_active_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    val isActive = state.isLiveWallpaperActive
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        contentColor = if (isActive) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                text = stringResource(
                                    if (isActive) R.string.home_active_live_badge else R.string.home_active_inactive_badge,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ActiveSlotPreviewCard(
                        title = stringResource(R.string.label_home_screen),
                        icon = Icons.Rounded.Home,
                        slot = state.activeConfig.homeSlot,
                        items = state.libraryItems,
                        onOpenWallpaper = onNavigateToPreview,
                        modifier = Modifier.weight(1f),
                    )
                    ActiveSlotPreviewCard(
                        title = stringResource(R.string.label_lock_screen),
                        icon = Icons.Rounded.Lock,
                        slot = state.activeConfig.lockSlot,
                        items = state.libraryItems,
                        onOpenWallpaper = onNavigateToPreview,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Share from Pinterest Guide Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(20.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.home_pinterest_guide_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.home_pinterest_guide_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            BannerAdView(placement = BannerPlacement.HOME)

            Spacer(Modifier.height(8.dp))
        }
    }

    if (showPendingCrashDialog) {
        AlertDialog(
            onDismissRequest = {
                resolvedLogStore.clearPendingCrash()
                showPendingCrashDialog = false
            },
            title = { Text(stringResource(R.string.diagnostics_crash_dialog_title)) },
            text = { Text(stringResource(R.string.diagnostics_crash_dialog_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        diagnosticsReportText = DiagnosticsReportBuilder.buildReport(
                            compatibilityReport = resolvedCompatManager.inspectDevice(),
                            lastPickerAttempts = resolvedCompatManager.getLastAttempts(),
                            logStore = resolvedLogStore,
                        )
                        resolvedLogStore.clearPendingCrash()
                        showPendingCrashDialog = false
                        showDiagnosticsDialog = true
                    },
                ) {
                    Text(stringResource(R.string.diagnostics_crash_btn_view))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        resolvedLogStore.clearPendingCrash()
                        showPendingCrashDialog = false
                    },
                ) {
                    Text(stringResource(R.string.diagnostics_crash_btn_dismiss))
                }
            },
        )
    }

    if (showDiagnosticsDialog) {
        DiagnosticsReportDialog(
            reportText = diagnosticsReportText,
            onClearLogs = {
                resolvedLogStore.clearAll()
                diagnosticsReportText = DiagnosticsReportBuilder.buildReport(
                    compatibilityReport = resolvedCompatManager.inspectDevice(),
                    lastPickerAttempts = resolvedCompatManager.getLastAttempts(),
                    logStore = resolvedLogStore,
                )
            },
            onDismiss = { showDiagnosticsDialog = false },
        )
    }
}

@Composable
private fun SourceChip(label: String) {
    AssistChip(
        onClick = {},
        enabled = false,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
            )
        },
    )
}

@Composable
private fun TransferStatusCard(
    state: HomeUiState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
) {
    val extractionErr = state.extractionError
    val downloadFailed = state.downloadState as? DownloadState.Failed
    val isError = extractionErr != null || downloadFailed != null || state.importError != null

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isError) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    val message = when {
                        extractionErr != null -> extractionErrorMessage(extractionErr)
                        downloadFailed != null -> {
                            if (downloadFailed.reason.isBlank()) {
                                stringResource(R.string.error_download_failed)
                            } else {
                                stringResource(R.string.error_download_failed_detail, downloadFailed.reason)
                            }
                        }
                        else -> state.importError?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.error_import_failed)
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.importError == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onRetry) {
                            Text(stringResource(R.string.action_retry))
                        }
                    }
                }
            } else {
                val progressState = state.downloadState as? DownloadState.Progress
                val fraction = progressState?.fraction
                val label = when {
                    state.isExtracting -> stringResource(R.string.home_status_extracting)
                    state.isImporting -> stringResource(R.string.home_status_importing)
                    state.activeMediaType == MediaType.VIDEO_HLS -> stringResource(R.string.home_status_caching_hls)
                    fraction != null -> stringResource(
                        R.string.home_status_downloading_percent,
                        (fraction * 100f).roundToInt().coerceIn(0, 100),
                    )
                    else -> stringResource(R.string.home_status_downloading)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }

                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun ActiveSlotPreviewCard(
    title: String,
    icon: ImageVector,
    slot: ScreenSlotConfig,
    items: List<WallpaperItem>,
    onOpenWallpaper: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetWallpaperId = when (slot) {
        is ScreenSlotConfig.VideoSlot -> slot.wallpaperId
        is ScreenSlotConfig.FrozenFrameSlot -> slot.wallpaperId
        is ScreenSlotConfig.StaticImageSlot,
        is ScreenSlotConfig.SolidColorSlot,
        ScreenSlotConfig.Unset,
        -> null
    }
    val item = targetWallpaperId?.let { id -> items.firstOrNull { it.id == id } }

    Card(
        modifier = modifier.clickable(enabled = item != null) {
            if (item != null) onOpenWallpaper(item.id)
        },
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(9f / 12f),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    item != null -> {
                        WallpaperThumbnail(
                            item = item,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    slot is ScreenSlotConfig.SolidColorSlot -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(slot.argbColor)),
                        )
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                }

                MediaBadgePill(
                    text = title,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = slotSummaryLabel(slot, items),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item != null) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
