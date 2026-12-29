package com.alejobarrios.pinflow.ui.preview

import android.app.WallpaperManager
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.ads.AdManager
import com.alejobarrios.pinflow.ads.AdPlacement
import com.alejobarrios.pinflow.ads.NoOpAdManager
import com.alejobarrios.pinflow.ads.findActivity
import com.alejobarrios.pinflow.diagnostics.DiagnosticsLogStore
import com.alejobarrios.pinflow.diagnostics.DiagnosticsReportBuilder
import com.alejobarrios.pinflow.domain.contract.HlsCacheProvider
import com.alejobarrios.pinflow.domain.model.MediaType
import com.alejobarrios.pinflow.domain.model.PlaybackSettings
import com.alejobarrios.pinflow.domain.model.ScaleMode
import com.alejobarrios.pinflow.domain.model.ScreenSlotConfig
import com.alejobarrios.pinflow.domain.model.TargetMode
import com.alejobarrios.pinflow.domain.model.WallpaperItem
import com.alejobarrios.pinflow.ui.components.DiagnosticsReportDialog
import com.alejobarrios.pinflow.ui.components.OemCompatibilityDialog
import com.alejobarrios.pinflow.ui.components.WallpaperThumbnail
import com.alejobarrios.pinflow.ui.components.formatSpeedLabel
import com.alejobarrios.pinflow.ui.theme.PinFlowSolidColorSwatches
import com.alejobarrios.pinflow.wallpaper.compat.LiveWallpaperCompatibilityManager
import com.alejobarrios.pinflow.wallpaper.compat.WallpaperCompatibilityPolicy
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PreviewApplyScreen(
    viewModel: PreviewApplyViewModel,
    hlsCacheProvider: HlsCacheProvider,
    onNavigateBack: () -> Unit,
    compatibilityManager: LiveWallpaperCompatibilityManager? = null,
    diagnosticsLogStore: DiagnosticsLogStore? = null,
    adManager: AdManager = remember { NoOpAdManager() },
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val resolvedCompatManager = remember(compatibilityManager, context) {
        compatibilityManager ?: LiveWallpaperCompatibilityManager(context.applicationContext)
    }
    val resolvedLogStore = remember(diagnosticsLogStore, context) {
        diagnosticsLogStore ?: DiagnosticsLogStore(context.filesDir)
    }

    var pendingGalleryTarget by remember { mutableStateOf<SlotPickerTarget?>(null) }
    var videoPickerTarget by remember { mutableStateOf<SlotPickerTarget?>(null) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var diagnosticsReportText by remember { mutableStateOf("") }

    val galleryPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val target = pendingGalleryTarget
        pendingGalleryTarget = null
        if (uri != null && target != null) {
            viewModel.onGalleryImagePicked(target, uri.toString())
        }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshLiveWallpaperStatus(context)
    }

    LaunchedEffect(state.launchPickerEvent) {
        if (state.launchPickerEvent) {
            viewModel.onPickerLaunchConsumed(context, resolvedCompatManager)
        }
    }

    val feedbackMessage = when (state.feedback) {
        PreviewFeedback.APPLIED_INSTANT -> stringResource(R.string.preview_applied_instant)
        PreviewFeedback.APPLIED_STATIC -> stringResource(R.string.preview_applied_static_success)
        PreviewFeedback.STATIC_APPLY_ERROR -> stringResource(R.string.preview_apply_static_error)
        PreviewFeedback.STATIC_BG_COPY_ERROR -> stringResource(R.string.error_static_bg_copy_failed)
        PreviewFeedback.UNSUPPORTED_LIVE_WALLPAPER -> stringResource(R.string.preview_unsupported_live_wallpaper)
        null -> null
    }
    LaunchedEffect(state.feedback) {
        if (feedbackMessage != null) {
            snackbarHostState.showSnackbar(feedbackMessage)
            viewModel.onFeedbackConsumed()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.item?.title ?: stringResource(R.string.preview_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (state.item != null) {
                Surface(
                    tonalElevation = 3.dp,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Button(
                            onClick = {
                                adManager.showVideoAd(activity, AdPlacement.APPLY_WALLPAPER) {
                                    viewModel.onApplyLiveWallpaperClick(context)
                                }
                            },
                            enabled = !state.isApplying,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Wallpaper,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (state.isLiveWallpaperActive) {
                                        R.string.preview_btn_apply_live_instant
                                    } else {
                                        R.string.preview_btn_apply_live
                                    },
                                ),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        when {
            state.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.item == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.preview_item_not_found),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            else -> {
                val item = state.item!!
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 9:16 Live Preview Frame
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                            .aspectRatio(9f / 16f)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color.Black)
                            .pointerInput(state.playbackSettings.doubleTapToPause) {
                                if (state.playbackSettings.doubleTapToPause) {
                                    detectTapGestures(
                                        onDoubleTap = { viewModel.onTogglePreviewPaused() },
                                    )
                                }
                            },
                    ) {
                        MediaPreviewSurface(
                            item = item,
                            playbackSettings = state.playbackSettings,
                            isPaused = state.isPausedInPreview,
                            hlsCacheProvider = hlsCacheProvider,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // Simulation overlays
                        when (state.overlayMode) {
                            PreviewOverlayMode.OFF -> Unit
                            PreviewOverlayMode.LOCK -> LockScreenOverlay(Modifier.fillMaxSize())
                            PreviewOverlayMode.HOME -> HomeScreenOverlay(Modifier.fillMaxSize())
                        }

                        if (state.isPausedInPreview) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.55f),
                                contentColor = Color.White,
                                modifier = Modifier.align(Alignment.Center),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = stringResource(R.string.cd_play_pause),
                                    modifier = Modifier
                                        .padding(14.dp)
                                        .size(32.dp),
                                )
                            }
                        }
                    }

                    // Overlay Toggle Chips
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.preview_overlay_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val options = listOf(
                                PreviewOverlayMode.OFF to R.string.preview_overlay_off,
                                PreviewOverlayMode.LOCK to R.string.preview_overlay_lock,
                                PreviewOverlayMode.HOME to R.string.preview_overlay_home,
                            )
                            options.forEachIndexed { index, (mode, labelRes) ->
                                SegmentedButton(
                                    selected = state.overlayMode == mode,
                                    onClick = { viewModel.onOverlayModeChange(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                                    label = { Text(stringResource(labelRes)) },
                                )
                            }
                        }
                    }

                    // Static Image Direct Apply Section
                    if (item.mediaType == MediaType.STATIC_IMAGE) {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.preview_static_apply_title),
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = stringResource(R.string.preview_static_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            adManager.showVideoAd(activity, AdPlacement.APPLY_WALLPAPER) {
                                                viewModel.onApplyStaticWallpaper(
                                                    context,
                                                    PreviewApplyViewModel.STATIC_FLAG_BOTH,
                                                )
                                            }
                                        },
                                        enabled = !state.isApplying,
                                    ) {
                                        Text(stringResource(R.string.preview_btn_apply_static_both))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            adManager.showVideoAd(activity, AdPlacement.APPLY_WALLPAPER) {
                                                viewModel.onApplyStaticWallpaper(
                                                    context,
                                                    WallpaperManager.FLAG_SYSTEM,
                                                )
                                            }
                                        },
                                        enabled = !state.isApplying,
                                    ) {
                                        Text(stringResource(R.string.preview_btn_apply_static_home))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            adManager.showVideoAd(activity, AdPlacement.APPLY_WALLPAPER) {
                                                viewModel.onApplyStaticWallpaper(
                                                    context,
                                                    WallpaperManager.FLAG_LOCK,
                                                )
                                            }
                                        },
                                        enabled = !state.isApplying,
                                    ) {
                                        Text(stringResource(R.string.preview_btn_apply_static_lock))
                                    }
                                }
                            }
                        }
                    }

                    // Target Mode Selector
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.preview_target_title),
                                style = MaterialTheme.typography.titleMedium,
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                val targets = listOf(
                                    TargetMode.BOTH to R.string.preview_target_both,
                                    TargetMode.HOME_ONLY to R.string.preview_target_home_only,
                                    TargetMode.LOCK_ONLY to R.string.preview_target_lock_only,
                                    TargetMode.CUSTOM_DUAL to R.string.preview_target_custom_dual,
                                )
                                targets.forEach { (mode, labelRes) ->
                                    FilterChip(
                                        selected = state.targetMode == mode,
                                        onClick = { viewModel.onTargetModeSelected(mode) },
                                        label = { Text(stringResource(labelRes)) },
                                        leadingIcon = if (state.targetMode == mode) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }

                            val targetDescRes = when (state.targetMode) {
                                TargetMode.BOTH -> R.string.preview_target_both_desc
                                TargetMode.HOME_ONLY -> R.string.preview_target_home_only_desc
                                TargetMode.LOCK_ONLY -> R.string.preview_target_lock_only_desc
                                TargetMode.CUSTOM_DUAL -> R.string.preview_target_custom_dual_desc
                            }
                            Text(
                                text = stringResource(targetDescRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Complementary Slot Pickers
                    if (state.targetMode == TargetMode.LOCK_ONLY || state.targetMode == TargetMode.CUSTOM_DUAL) {
                        ComplementarySlotCard(
                            title = stringResource(R.string.preview_complementary_home_title),
                            slot = state.homeSlot,
                            onFrozenClick = { viewModel.onSetFrozenFrameSlot(SlotPickerTarget.HOME) },
                            onGalleryClick = {
                                pendingGalleryTarget = SlotPickerTarget.HOME
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onColorClick = { color ->
                                viewModel.onSetSolidColorSlot(SlotPickerTarget.HOME, color)
                            },
                            onLibraryVideoClick = { videoPickerTarget = SlotPickerTarget.HOME },
                        )
                    }

                    if (state.targetMode == TargetMode.CUSTOM_DUAL) {
                        ComplementarySlotCard(
                            title = stringResource(R.string.preview_complementary_lock_title),
                            slot = state.lockSlot,
                            onFrozenClick = { viewModel.onSetFrozenFrameSlot(SlotPickerTarget.LOCK) },
                            onGalleryClick = {
                                pendingGalleryTarget = SlotPickerTarget.LOCK
                                galleryPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                            onColorClick = { color ->
                                viewModel.onSetSolidColorSlot(SlotPickerTarget.LOCK, color)
                            },
                            onLibraryVideoClick = { videoPickerTarget = SlotPickerTarget.LOCK },
                        )
                    }

                    // Playback Controls Panel
                    if (item.mediaType != MediaType.STATIC_IMAGE) {
                        PlaybackControlsCard(
                            settings = state.playbackSettings,
                            onToggleMuted = viewModel::onToggleMuted,
                            onScaleModeSelected = viewModel::onScaleModeSelected,
                            onSpeedSelected = viewModel::onSpeedSelected,
                            onToggleDoubleTap = viewModel::onToggleDoubleTapToPause,
                            onTogglePauseOnPowerSave = viewModel::onTogglePauseOnPowerSave,
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }

    // First-time Native Picker Guidance Dialog
    if (state.showPickerGuideDialog) {
        val bodyRes = if (state.targetMode == TargetMode.HOME_ONLY) {
            R.string.preview_picker_guide_home_only
        } else {
            R.string.preview_picker_guide_both_screens
        }
        AlertDialog(
            onDismissRequest = viewModel::onDismissPickerGuide,
            title = { Text(stringResource(R.string.preview_picker_guide_title)) },
            text = { Text(stringResource(bodyRes)) },
            confirmButton = {
                Button(onClick = viewModel::onConfirmPickerGuide) {
                    Text(stringResource(R.string.preview_picker_guide_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::onDismissPickerGuide) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    // Library Video Picker Dialog
    videoPickerTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { videoPickerTarget = null },
            title = { Text(stringResource(R.string.preview_slot_pick_video_title)) },
            text = {
                if (state.otherLibraryVideos.isEmpty()) {
                    Text(
                        text = stringResource(R.string.preview_slot_no_other_videos),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.otherLibraryVideos.forEach { video ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        viewModel.onSetVideoSlot(target, video.id)
                                        videoPickerTarget = null
                                    }
                                    .padding(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                WallpaperThumbnail(
                                    item = video,
                                    modifier = Modifier
                                        .size(width = 40.dp, height = 56.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                )
                                Text(
                                    text = video.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { videoPickerTarget = null }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }

    // OEM / Fallback Compatibility Guidance Dialog
    state.oemGuidanceOutcome?.let { outcome ->
        val oemFamily = remember(resolvedCompatManager) {
            WallpaperCompatibilityPolicy.detectOemFamily(
                manufacturer = android.os.Build.MANUFACTURER.orEmpty(),
                brand = android.os.Build.BRAND.orEmpty(),
            )
        }
        OemCompatibilityDialog(
            outcome = outcome,
            oemFamily = oemFamily,
            onOpenDiagnostics = {
                viewModel.onDismissOemGuidance()
                diagnosticsReportText = DiagnosticsReportBuilder.buildReport(
                    compatibilityReport = resolvedCompatManager.inspectDevice(),
                    lastPickerAttempts = resolvedCompatManager.getLastAttempts(),
                    logStore = resolvedLogStore,
                )
                resolvedLogStore.clearPendingCrash()
                showDiagnosticsDialog = true
            },
            onRetryPicker = viewModel::onRetryPickerFromGuidance,
            onOpenGoogleWallpapers = {
                resolvedCompatManager.openPlayStoreListing(context)
            },
            onDismiss = viewModel::onDismissOemGuidance,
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

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MediaPreviewSurface(
    item: WallpaperItem,
    playbackSettings: PlaybackSettings,
    isPaused: Boolean,
    hlsCacheProvider: HlsCacheProvider,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    if (item.mediaType == MediaType.VIDEO_MP4 || item.mediaType == MediaType.VIDEO_HLS) {
        val exoPlayer = remember(item.id) {
            ExoPlayer.Builder(context)
                .build()
                .apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(C.USAGE_MEDIA)
                            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                            .build(),
                        false,
                    )
                    repeatMode = Player.REPEAT_MODE_ALL
                    if (item.mediaType == MediaType.VIDEO_HLS) {
                        val mediaItem = MediaItem.Builder()
                            .setUri(Uri.parse(item.resolvedMediaUrl))
                            .setMimeType(MimeTypes.APPLICATION_M3U8)
                            .build()
                        val source = HlsMediaSource.Factory(
                            hlsCacheProvider.createReadOnlyCacheDataSourceFactory(),
                        ).createMediaSource(mediaItem)
                        setMediaSource(source)
                    } else {
                        val file = File(item.localFilePath)
                        val uri = if (file.exists()) Uri.fromFile(file) else Uri.parse(item.resolvedMediaUrl)
                        setMediaItem(MediaItem.fromUri(uri))
                    }
                    prepare()
                    playWhenReady = true
                }
        }

        LaunchedEffect(playbackSettings.isMuted, playbackSettings.playbackSpeed, isPaused) {
            exoPlayer.volume = if (playbackSettings.isMuted) 0f else 1f
            exoPlayer.playbackParameters = PlaybackParameters(playbackSettings.clampedSpeed())
            exoPlayer.playWhenReady = !isPaused
        }

        val lifecycleOwner = LocalLifecycleOwner.current
        val currentIsPaused by rememberUpdatedState(isPaused)

        DisposableEffect(exoPlayer, lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_STOP -> exoPlayer.pause()
                    Lifecycle.Event.ON_START -> {
                        if (!currentIsPaused) {
                            exoPlayer.playWhenReady = true
                        }
                    }
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                exoPlayer.release()
            }
        }

        val resizeMode = if (playbackSettings.scaleMode == ScaleMode.CENTER_CROP) {
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        } else {
            AspectRatioFrameLayout.RESIZE_MODE_FIT
        }

        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                    this.resizeMode = resizeMode
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { view ->
                view.resizeMode = resizeMode
            },
        )
    } else {
        val file = File(item.localFilePath)
        val model: Any = if (file.exists()) file else item.resolvedMediaUrl
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(model)
                .crossfade(true)
                .build(),
            contentDescription = item.title,
            contentScale = if (playbackSettings.scaleMode == ScaleMode.CENTER_CROP) {
                ContentScale.Crop
            } else {
                ContentScale.Fit
            },
            modifier = modifier,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComplementarySlotCard(
    title: String,
    slot: ScreenSlotConfig,
    onFrozenClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onColorClick: (Long) -> Unit,
    onLibraryVideoClick: () -> Unit,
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = slot is ScreenSlotConfig.FrozenFrameSlot,
                    onClick = onFrozenClick,
                    label = { Text(stringResource(R.string.preview_slot_option_frozen)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
                FilterChip(
                    selected = slot is ScreenSlotConfig.StaticImageSlot,
                    onClick = onGalleryClick,
                    label = { Text(stringResource(R.string.preview_slot_option_gallery)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
                FilterChip(
                    selected = slot is ScreenSlotConfig.VideoSlot,
                    onClick = onLibraryVideoClick,
                    label = { Text(stringResource(R.string.preview_slot_option_library_video)) },
                    leadingIcon = {
                        Icon(Icons.Rounded.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.preview_slot_pick_color),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PinFlowSolidColorSwatches.forEach { argb ->
                    val selected = slot is ScreenSlotConfig.SolidColorSlot && slot.argbColor == argb
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                border = BorderStroke(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                shape = CircleShape,
                            )
                            .clickable { onColorClick(argb) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = if (argb == 0xFFF3EFEAL) Color.Black else Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackControlsCard(
    settings: PlaybackSettings,
    onToggleMuted: () -> Unit,
    onScaleModeSelected: (ScaleMode) -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onToggleDoubleTap: () -> Unit,
    onTogglePauseOnPowerSave: () -> Unit,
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.preview_controls_title),
                style = MaterialTheme.typography.titleMedium,
            )

            // Mute / Unmute
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = if (settings.isMuted) {
                            Icons.AutoMirrored.Rounded.VolumeOff
                        } else {
                            Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = null,
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.preview_control_audio),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = stringResource(
                                if (settings.isMuted) R.string.preview_control_muted else R.string.preview_control_unmuted,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Switch(
                    checked = !settings.isMuted,
                    onCheckedChange = { onToggleMuted() },
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Scale Mode
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.preview_control_scale),
                    style = MaterialTheme.typography.bodyMedium,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val modes = listOf(
                        ScaleMode.CENTER_CROP to R.string.preview_scale_center_crop,
                        ScaleMode.FIT to R.string.preview_scale_fit,
                    )
                    modes.forEachIndexed { index, (mode, labelRes) ->
                        SegmentedButton(
                            selected = settings.scaleMode == mode,
                            onClick = { onScaleModeSelected(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
            }

            // Speed chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.preview_control_speed),
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PlaybackSettings.SUPPORTED_SPEEDS.forEach { speed ->
                        FilterChip(
                            selected = settings.playbackSpeed == speed,
                            onClick = { onSpeedSelected(speed) },
                            label = { Text(formatSpeedLabel(speed)) },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Pause on power save
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_pause_power_save),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = settings.pauseOnPowerSave,
                    onCheckedChange = { onTogglePauseOnPowerSave() },
                )
            }

            // Double-tap to pause
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.preview_control_double_tap),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = settings.doubleTapToPause,
                    onCheckedChange = { onToggleDoubleTap() },
                )
            }
        }
    }
}

@Composable
private fun LockScreenOverlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.18f))
            .padding(20.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.preview_sim_clock_time),
                style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            Text(
                text = stringResource(R.string.preview_sim_clock_date),
                style = MaterialTheme.typography.labelLarge,
                color = Color.White.copy(alpha = 0.9f),
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(16.dp),
                )
            }
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                Icon(
                    imageVector = Icons.Rounded.PhotoCamera,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun HomeScreenOverlay(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.14f))
            .padding(18.dp),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Simulated search bar
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.White.copy(alpha = 0.25f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(28.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            // Simulated app icon rows
            repeat(2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    repeat(4) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = 0.28f)),
                        )
                    }
                }
            }
        }
    }
}
