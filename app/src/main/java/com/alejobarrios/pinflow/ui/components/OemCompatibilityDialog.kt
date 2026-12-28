package com.alejobarrios.pinflow.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.wallpaper.compat.OemFamily
import com.alejobarrios.pinflow.wallpaper.compat.PickerLaunchOutcome

/**
 * Guidance dialog shown when launching the live wallpaper picker falls back to a generic static
 * chooser/app, is blocked by system policy, or finds no compatible picker.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OemCompatibilityDialog(
    outcome: PickerLaunchOutcome,
    oemFamily: OemFamily,
    onOpenDiagnostics: () -> Unit,
    onRetryPicker: () -> Unit,
    onOpenGoogleWallpapers: () -> Unit,
    onDismiss: () -> Unit,
) {
    val titleRes = when (outcome) {
        is PickerLaunchOutcome.LaunchedFallbackChooser -> R.string.oem_guidance_title_fallback
        is PickerLaunchOutcome.BlockedBySystem -> R.string.oem_guidance_title_blocked
        is PickerLaunchOutcome.NoPickerAvailable -> R.string.oem_guidance_title_none
        is PickerLaunchOutcome.LaunchedLivePicker -> R.string.oem_guidance_title_fallback
    }

    val bodyRes = when (outcome) {
        is PickerLaunchOutcome.LaunchedFallbackChooser -> R.string.oem_guidance_body_fallback
        is PickerLaunchOutcome.BlockedBySystem -> R.string.oem_guidance_body_blocked
        is PickerLaunchOutcome.NoPickerAvailable -> R.string.oem_guidance_body_none
        is PickerLaunchOutcome.LaunchedLivePicker -> R.string.oem_guidance_body_fallback
    }

    val oemTipsRes = when (oemFamily) {
        OemFamily.MOTOROLA -> R.string.oem_guidance_tips_motorola
        OemFamily.SAMSUNG -> R.string.oem_guidance_tips_samsung
        OemFamily.XIAOMI -> R.string.oem_guidance_tips_xiaomi
        OemFamily.OPLUS -> R.string.oem_guidance_tips_oplus
        OemFamily.VIVO -> R.string.oem_guidance_tips_vivo
        OemFamily.PIXEL -> R.string.oem_guidance_tips_pixel
        OemFamily.HUAWEI, OemFamily.GENERIC -> R.string.oem_guidance_tips_generic
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
            )
        },
        title = { Text(stringResource(titleRes)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(bodyRes),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = stringResource(oemTipsRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = onRetryPicker) {
                        Text(stringResource(R.string.oem_guidance_btn_retry))
                    }
                    OutlinedButton(onClick = onOpenGoogleWallpapers) {
                        Text(stringResource(R.string.oem_guidance_btn_play_store))
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenDiagnostics) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 6.dp),
                )
                Text(stringResource(R.string.oem_guidance_btn_report))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
