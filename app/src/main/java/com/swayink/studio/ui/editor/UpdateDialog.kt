package com.swayink.studio.ui.editor

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.swayink.studio.i18n.LocalStrings
import com.swayink.studio.ui.theme.LocalStudioLayout
import com.swayink.studio.ui.theme.LocalStudioSemanticColors
import com.swayink.studio.ui.theme.StudioSurfaceButton
import com.swayink.studio.update.InstallLaunchResult
import com.swayink.studio.update.UpdateUiState
import kotlin.math.roundToInt

@Composable
fun UpdateDialog(
    currentVersion: String,
    repoSlug: String,
    updateState: UpdateUiState,
    onSaveAndCheck: (String) -> Unit,
    onDownloadAndInstall: (UpdateUiState.Available) -> Unit,
    onInstallReadyApk: (UpdateUiState.ReadyToInstall) -> InstallLaunchResult,
    onDismiss: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val semantic = LocalStudioSemanticColors.current
    val s = LocalStrings.current
    val context = LocalContext.current
    val layout = LocalStudioLayout.current

    var repoInput by remember(repoSlug) { mutableStateOf(repoSlug) }
    var permissionNeededPrompt by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp)
                .heightIn(max = (layout.heightDp * 0.92f).dp)
                .padding(if (layout.isPhone) 12.dp else 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = cs.surfaceContainerLow
        ) {
            Column(
                modifier = Modifier
                    .padding(if (layout.isPhone) 16.dp else 22.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = s.updateTitle,
                            color = cs.onSurface,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = s.currentVersionFmt(currentVersion),
                            color = cs.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Outlined.Close, s.close, tint = cs.onSurfaceVariant)
                    }
                }

                OutlinedTextField(
                    value = repoInput,
                    onValueChange = { repoInput = it },
                    label = { Text(s.githubRepoLabel, color = cs.onSurfaceVariant, fontSize = 12.sp) },
                    placeholder = { Text(s.githubRepoHint, color = cs.onSurfaceVariant.copy(alpha = 0.6f), fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = cs.primary,
                        unfocusedBorderColor = cs.surfaceContainerHighest,
                        focusedContainerColor = cs.surfaceContainerHigh,
                        unfocusedContainerColor = cs.surfaceContainerHigh,
                        focusedTextColor = cs.onSurface,
                        unfocusedTextColor = cs.onSurface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                when (updateState) {
                    UpdateUiState.Idle -> Unit

                    UpdateUiState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(cs.surfaceContainerHigh)
                                .padding(14.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = cs.primary)
                            Text(s.checkingUpdate, color = cs.onSurface, fontSize = 13.sp)
                        }
                    }

                    UpdateUiState.RepoNotConfigured -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = s.updateRepoMissingMsg,
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    UpdateUiState.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = semantic.success.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.CheckCircleOutline, null, tint = semantic.success)
                                Text(s.upToDateMsg, color = cs.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    is UpdateUiState.Available -> {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = cs.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = s.newVersionFoundFmt(updateState.tagName),
                                    color = cs.onPrimaryContainer,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (updateState.changelog.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 160.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = updateState.changelog,
                                            color = cs.onPrimaryContainer.copy(alpha = 0.88f),
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                                if (layout.isCompactWidth) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (updateState.apkDownloadUrl != null) {
                                            Button(
                                                onClick = { onDownloadAndInstall(updateState) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = cs.primary,
                                                    contentColor = cs.onPrimary
                                                ),
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(Icons.Outlined.Download, null, modifier = Modifier.size(17.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(s.downloadInstallBtn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        StudioSurfaceButton(
                                            onClick = {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateState.htmlUrl))
                                                context.startActivity(intent)
                                            },
                                            icon = Icons.AutoMirrored.Outlined.OpenInNew,
                                            label = s.openReleasePageBtn,
                                            height = 40.dp,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (updateState.apkDownloadUrl != null) {
                                            Button(
                                                onClick = { onDownloadAndInstall(updateState) },
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = cs.primary,
                                                    contentColor = cs.onPrimary
                                                ),
                                                shape = RoundedCornerShape(14.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(Icons.Outlined.Download, null, modifier = Modifier.size(17.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(s.downloadInstallBtn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        StudioSurfaceButton(
                                            onClick = {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(updateState.htmlUrl))
                                                context.startActivity(intent)
                                            },
                                            icon = Icons.AutoMirrored.Outlined.OpenInNew,
                                            label = s.openReleasePageBtn,
                                            height = 40.dp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    is UpdateUiState.Downloading -> {
                        val pct = (updateState.progress * 100f).roundToInt()
                        val dlMb = String.format("%.1f", updateState.downloadedBytes / (1024f * 1024f))
                        val totMb = String.format("%.1f", updateState.totalBytes / (1024f * 1024f))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            LinearProgressIndicator(
                                progress = { updateState.progress.coerceIn(0f, 1f) },
                                color = cs.primary,
                                trackColor = cs.surfaceContainerHighest,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                            Text(
                                text = s.downloadingProgressFmt(pct, dlMb, totMb),
                                color = cs.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }

                    is UpdateUiState.ReadyToInstall -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = semantic.success.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (permissionNeededPrompt) {
                                    Text(s.installPermissionHint, color = cs.onSurface, fontSize = 12.sp)
                                }
                                Button(
                                    onClick = {
                                        val res = onInstallReadyApk(updateState)
                                        permissionNeededPrompt = res == InstallLaunchResult.NEEDS_PERMISSION
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("${s.installNowBtn} (${updateState.tagName})", fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    is UpdateUiState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = cs.error.copy(alpha = 0.16f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Outlined.ErrorOutline, null, tint = cs.error)
                                Text(updateState.message, color = cs.onSurface, fontSize = 12.sp)
                            }
                        }
                    }
                }

                Button(
                    onClick = { onSaveAndCheck(repoInput.trim()) },
                    enabled = updateState !is UpdateUiState.Checking && updateState !is UpdateUiState.Downloading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = cs.surfaceContainerHighest,
                        contentColor = cs.onSurface
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                ) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(s.checkUpdateBtn, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
