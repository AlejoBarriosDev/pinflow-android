package com.alejobarrios.pinflow.ui.components

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alejobarrios.pinflow.R
import com.alejobarrios.pinflow.diagnostics.DiagnosticsReportBuilder

/**
 * Reusable Material 3 dialog presenting a scrollable monospace diagnostic report with one-tap
 * actions to copy, share via Android Sharesheet, open a pre-filled GitHub Issue, or clear logs.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiagnosticsReportDialog(
    reportText: String,
    onClearLogs: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val shareTitle = stringResource(R.string.diagnostics_share_title)
    val issueTitle = stringResource(R.string.diagnostics_github_issue_title)
    val copiedMsg = stringResource(R.string.diagnostics_copied_toast)
    val copyFailedMsg = stringResource(R.string.diagnostics_copy_failed)
    val shareFailedMsg = stringResource(R.string.diagnostics_share_failed)
    val githubFailedMsg = stringResource(R.string.diagnostics_github_open_failed)
    val clearedMsg = stringResource(R.string.diagnostics_logs_cleared)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.extraLarge,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(stringResource(R.string.diagnostics_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.diagnostics_dialog_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 260.dp),
                ) {
                    Text(
                        text = reportText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val ok = DiagnosticsReportBuilder.copyToClipboard(context, reportText)
                            Toast.makeText(
                                context,
                                if (ok) copiedMsg else copyFailedMsg,
                                Toast.LENGTH_SHORT,
                            ).show()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.diagnostics_btn_copy),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }

                    FilledTonalButton(
                        onClick = {
                            val shareIntent = DiagnosticsReportBuilder.createShareIntent(
                                report = reportText,
                                chooserTitle = shareTitle,
                            )
                            runCatching { context.startActivity(shareIntent) }
                                .onFailure {
                                    Toast.makeText(context, shareFailedMsg, Toast.LENGTH_SHORT).show()
                                }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.diagnostics_btn_share),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }

                    Button(
                        onClick = {
                            val opened = DiagnosticsReportBuilder.openGitHubIssue(
                                context = context,
                                report = reportText,
                                title = issueTitle,
                            )
                            if (!opened) {
                                Toast.makeText(context, githubFailedMsg, Toast.LENGTH_SHORT).show()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BugReport,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.diagnostics_btn_github),
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    onClearLogs()
                    Toast.makeText(context, clearedMsg, Toast.LENGTH_SHORT).show()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.diagnostics_btn_clear),
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}
