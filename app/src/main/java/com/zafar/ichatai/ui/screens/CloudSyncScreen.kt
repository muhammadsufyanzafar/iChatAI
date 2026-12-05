package com.zafar.ichatai.ui.screens

import android.app.Activity
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.AutoMode
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Merge
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.ApiException
import com.zafar.ichatai.R
import com.zafar.ichatai.data.repository.CloudStage
import com.zafar.ichatai.ui.chat.ConfirmDialog
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.IconContainer
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.SettingsSwitchRow
import com.zafar.ichatai.ui.components.StatusPill
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.CloudEvent
import com.zafar.ichatai.viewmodel.CloudFailure
import com.zafar.ichatai.viewmodel.CloudOperation
import com.zafar.ichatai.viewmodel.CloudSyncUiState
import com.zafar.ichatai.viewmodel.CloudSyncViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSyncScreen(
    viewModel: CloudSyncViewModel,
    onBackClick: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }

    var confirmRestore by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmDisconnect by rememberSaveable { mutableStateOf(false) }

    val signInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            viewModel.handleSignInResult(task.getResult(ApiException::class.java))
        } catch (e: ApiException) {
            viewModel.handleSignInResult(null, e)
        }
    }
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.refreshBackupInfo()
            snackbar.currentSnackbarData?.dismiss()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                CloudEvent.BackupDone -> context.getString(R.string.cloud_backup_done)
                is CloudEvent.RestoreDone -> with(event.stats) {
                    if (sessionsAdded + promptsAdded + memoriesAdded == 0) context.getString(R.string.cloud_restore_nothing)
                    else context.getString(R.string.cloud_restore_done, sessionsAdded, promptsAdded, memoriesAdded)
                }
                CloudEvent.Deleted -> context.getString(R.string.cloud_deleted)
                CloudEvent.SignedOut -> context.getString(R.string.cloud_signed_out)
                is CloudEvent.SignInFailed -> context.getString(R.string.cloud_signin_failed, event.statusCode)
                is CloudEvent.NeedsConsent -> {
                    consentLauncher.launch(event.intent)
                    null
                }
                is CloudEvent.Failed -> context.getString(
                    when (event.reason) {
                        CloudFailure.NETWORK -> R.string.cloud_fail_network
                        CloudFailure.PERMISSION -> R.string.cloud_fail_permission
                        CloudFailure.NO_BACKUP -> R.string.cloud_fail_no_backup
                        CloudFailure.INTEGRITY -> R.string.cloud_fail_integrity
                        CloudFailure.OTHER -> R.string.cloud_fail_other
                    }
                )
            }
            if (message != null) snackbar.showSnackbar(message)
        }
    }

    if (confirmRestore) {
        ConfirmDialog(
            title = stringResource(R.string.cloud_restore_title),
            message = stringResource(R.string.cloud_restore_body),
            confirmLabel = stringResource(R.string.cloud_restore),
            destructive = false,
            onDismiss = { confirmRestore = false },
            onConfirm = { confirmRestore = false; viewModel.restore() }
        )
    }
    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.cloud_delete_title),
            message = stringResource(R.string.cloud_delete_body),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { confirmDelete = false },
            onConfirm = { confirmDelete = false; viewModel.deleteCloudBackup() }
        )
    }
    if (confirmDisconnect) {
        ConfirmDialog(
            title = stringResource(R.string.cloud_disconnect_title),
            message = stringResource(R.string.cloud_disconnect_body),
            confirmLabel = stringResource(R.string.cloud_disconnect_confirm),
            onDismiss = { confirmDisconnect = false },
            onConfirm = { confirmDisconnect = false; viewModel.signOut() }
        )
    }
    state.conflict?.let { conflict ->
        ConflictDialog(
            deviceInfo = conflict.deviceInfo,
            whenText = relativeTime(conflict.backedUpAt),
            onMerge = { viewModel.resolveConflict(merge = true) },
            onReplace = { viewModel.resolveConflict(merge = false) },
            onDismiss = viewModel::dismissConflict
        )
    }

    AppScaffold(
        title = stringResource(R.string.cloud_title),
        onBack = onBackClick,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            when {
                !state.isSignedIn -> item(key = "connect") {
                    ConnectCard(onConnect = { signInLauncher.launch(viewModel.getSignInIntent()) }, modifier = Modifier.readableWidth())
                }
                !state.isDriveAuthorized -> item(key = "permission") {
                    PermissionCard(onAllow = { signInLauncher.launch(viewModel.getSignInIntent()) }, modifier = Modifier.readableWidth())
                }
                else -> {
                    item(key = "status") {
                        StatusCard(
                            state = state,
                            onBackup = { viewModel.backupNow() },
                            onRestore = { confirmRestore = true },
                            onRetry = viewModel::refreshBackupInfo,
                            modifier = Modifier.readableWidth().animateEnter(0)
                        )
                    }
                    item(key = "auto") {
                        Column(Modifier.readableWidth().animateEnter(1)) {
                            SectionHeader(stringResource(R.string.cloud_section_auto))
                            AutoBackupGroup(state, viewModel)
                        }
                    }
                    item(key = "include") {
                        Column(Modifier.readableWidth().animateEnter(2)) {
                            SectionHeader(stringResource(R.string.cloud_section_include))
                            IncludeGroup(state, viewModel)
                        }
                    }
                    item(key = "manage") {
                        Column(Modifier.readableWidth().animateEnter(3)) {
                            SectionHeader(stringResource(R.string.cloud_section_manage))
                            SettingsGroup {
                                SettingsRow(
                                    title = stringResource(R.string.cloud_delete),
                                    subtitle = stringResource(R.string.cloud_delete_sub),
                                    icon = Icons.Outlined.DeleteForever,
                                    destructive = true,
                                    enabled = !state.isBusy && state.backupInfo != null,
                                    onClick = { confirmDelete = true },
                                    trailing = {}
                                )
                                GroupDivider()
                                SettingsRow(
                                    title = stringResource(R.string.cloud_disconnect),
                                    subtitle = stringResource(R.string.cloud_disconnect_sub),
                                    icon = Icons.AutoMirrored.Outlined.Logout,
                                    enabled = !state.isBusy,
                                    onClick = { confirmDisconnect = true },
                                    trailing = {}
                                )
                            }
                        }
                    }
                }
            }
            if (state.errorLog.isNotBlank()) {
                item(key = "diagnostics") {
                    DiagnosticsGroup(state.errorLog, onClear = viewModel::clearErrorLog, modifier = Modifier.readableWidth())
                }
            }
            item(key = "privacy") {
                Row(Modifier.readableWidth().padding(top = Spacing.sm, start = Spacing.xs, end = Spacing.xs)) {
                    Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(
                        stringResource(R.string.cloud_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------- not connected

@Composable
private fun ConnectCard(onConnect: () -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            HeroIcon(Icons.Outlined.CloudSync, modifier = Modifier.animateEnter(0))
            Spacer(Modifier.height(Spacing.lg))
            Text(
                stringResource(R.string.cloud_connect_title),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.animateEnter(1)
            )
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.cloud_connect_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.animateEnter(2)
            )
            Spacer(Modifier.height(Spacing.xl))
            Benefit(Icons.Outlined.Shield, R.string.cloud_benefit_private_title, R.string.cloud_benefit_private_body, Modifier.animateEnter(3))
            Benefit(Icons.Outlined.Merge, R.string.cloud_benefit_merge_title, R.string.cloud_benefit_merge_body, Modifier.animateEnter(4))
            Benefit(Icons.Outlined.AutoMode, R.string.cloud_benefit_auto_title, R.string.cloud_benefit_auto_body, Modifier.animateEnter(5))
            Spacer(Modifier.height(Spacing.xl))
            Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).animateEnter(6)) {
                Icon(Icons.Outlined.AccountCircle, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(R.string.cloud_connect_button))
            }
        }
    }
}

@Composable
private fun PermissionCard(onAllow: () -> Unit, modifier: Modifier = Modifier) {
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.animateEnter()) {
        Column(Modifier.padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
            HeroIcon(Icons.Outlined.Lock)
            Spacer(Modifier.height(Spacing.lg))
            Text(stringResource(R.string.cloud_permission_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Spacing.sm))
            Text(
                stringResource(R.string.cloud_permission_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(Spacing.xl))
            Button(onClick = onAllow, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(stringResource(R.string.cloud_permission_button))
            }
        }
    }
}

@Composable
private fun HeroIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier
            .size(96.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(colors.primary, colors.tertiary))),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(48.dp))
    }
}

@Composable
private fun Benefit(icon: ImageVector, titleRes: Int, bodyRes: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = Spacing.sm), verticalAlignment = Alignment.Top) {
        IconContainer(icon, size = 36)
        Spacer(Modifier.width(Spacing.md))
        Column {
            Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(bodyRes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------------------------- connected

@Composable
private fun StatusCard(
    state: CloudSyncUiState,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val info = state.backupInfo
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(Spacing.lg).animateContentSize(tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate))) {
            // Account
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountAvatar(state.accountPhotoUrl, state.accountName ?: state.accountEmail.orEmpty())
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(state.accountName ?: state.accountEmail.orEmpty(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    if (state.accountName != null) {
                        Text(state.accountEmail.orEmpty(), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
                    }
                }
                val (label, color, icon) = when {
                    state.isBusy -> Triple(stringResource(R.string.cloud_status_working), colors.primary, Icons.Outlined.CloudSync)
                    info != null -> Triple(stringResource(R.string.cloud_status_protected), colors.tertiary, Icons.Outlined.CheckCircle)
                    else -> Triple(stringResource(R.string.cloud_status_none), colors.error, Icons.Outlined.CloudOff)
                }
                StatusPill(label, color, icon = icon)
            }

            Spacer(Modifier.height(Spacing.lg))
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
            Spacer(Modifier.height(Spacing.lg))

            // Backup details / progress
            AnimatedContent(
                targetState = state.operation,
                transitionSpec = { fadeIn(tween(Motion.MEDIUM)) togetherWith fadeOut(tween(Motion.SHORT)) },
                label = "cloudStatus"
            ) { operation ->
                if (operation != null) {
                    OperationProgress(operation, state.stage)
                } else {
                    BackupDetails(state, onRetry)
                }
            }

            Spacer(Modifier.height(Spacing.lg))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Button(
                    onClick = onBackup,
                    enabled = !state.isBusy && !state.nothingSelected,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.CloudUpload, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.cloud_backup_now))
                }
                OutlinedButton(
                    onClick = onRestore,
                    enabled = !state.isBusy && info != null,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Outlined.CloudDownload, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.cloud_restore))
                }
            }
            AnimatedVisibility(state.nothingSelected) {
                Text(
                    stringResource(R.string.cloud_include_nothing),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.error,
                    modifier = Modifier.padding(top = Spacing.sm)
                )
            }
        }
    }
}

@Composable
private fun AccountAvatar(photoUrl: String?, name: String) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(colors.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium, color = colors.onPrimaryContainer)
        if (photoUrl != null) {
            AsyncImage(model = photoUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BackupDetails(state: CloudSyncUiState, onRetry: () -> Unit) {
    val context = LocalContext.current
    val info = state.backupInfo
    Column {
        Text(stringResource(R.string.cloud_last_backup), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = info?.modifiedAt?.takeIf { it > 0 }?.let { relativeTime(it) } ?: stringResource(R.string.cloud_never),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            if (state.isLoadingInfo) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.height(Spacing.md))
        when {
            state.infoUnavailable -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.WarningAmber, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.cloud_info_unavailable), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
            info == null && !state.isLoadingInfo -> Text(
                stringResource(R.string.cloud_no_backup_yet),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            info != null -> Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                Detail(stringResource(R.string.cloud_size), Formatter.formatShortFileSize(context, info.sizeBytes), Modifier.weight(1f))
                Detail(
                    stringResource(R.string.cloud_device),
                    if (info.isFromThisDevice) stringResource(R.string.cloud_this_device) else info.deviceInfo ?: "—",
                    Modifier.weight(1f)
                )
                if (info.chatCount != null && info.messageCount != null) {
                    Detail(stringResource(R.string.cloud_contents), stringResource(R.string.cloud_contents_value, info.chatCount, info.messageCount), Modifier.weight(1.4f))
                }
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
    }
}

@Composable
private fun OperationProgress(operation: CloudOperation, stage: CloudStage?) {
    val target = when (stage) {
        CloudStage.CHECKING -> 0.15f
        CloudStage.MERGING -> 0.35f
        CloudStage.PREPARING -> 0.5f
        CloudStage.UPLOADING -> 0.8f
        CloudStage.DOWNLOADING -> 0.3f
        CloudStage.VERIFYING -> 0.55f
        CloudStage.RESTORING -> 0.85f
        null -> 0.05f
    }
    val progress by animateFloatAsState(target, tween(Motion.EXTRA_LONG, easing = Motion.EmphasizedDecelerate), label = "cloudProgress")
    val label = stringResource(
        when {
            operation == CloudOperation.DELETE -> R.string.cloud_stage_deleting
            stage == null -> R.string.cloud_stage_starting
            stage == CloudStage.CHECKING -> R.string.cloud_stage_checking
            stage == CloudStage.MERGING -> R.string.cloud_stage_merging
            stage == CloudStage.PREPARING -> R.string.cloud_stage_preparing
            stage == CloudStage.UPLOADING -> R.string.cloud_stage_uploading
            stage == CloudStage.DOWNLOADING -> R.string.cloud_stage_downloading
            stage == CloudStage.VERIFYING -> R.string.cloud_stage_verifying
            else -> R.string.cloud_stage_restoring
        }
    )
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Spacing.md))
        if (operation == CloudOperation.DELETE) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
        } else {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AutoBackupGroup(state: CloudSyncUiState, viewModel: CloudSyncViewModel) {
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.cloud_auto_title),
            subtitle = stringResource(R.string.cloud_auto_subtitle),
            icon = Icons.Outlined.Schedule,
            checked = state.isAutoSyncEnabled,
            onCheckedChange = viewModel::toggleAutoSync
        )
        AnimatedVisibility(
            visible = state.isAutoSyncEnabled,
            enter = expandVertically(tween(Motion.MEDIUM, easing = Motion.EmphasizedDecelerate)) + fadeIn(),
            exit = shrinkVertically(tween(Motion.SHORT, easing = Motion.EmphasizedAccelerate)) + fadeOut()
        ) {
            Column {
                GroupDivider()
                Column(Modifier.padding(start = 72.dp, end = Spacing.lg, top = Spacing.md, bottom = Spacing.md)) {
                    Text(stringResource(R.string.cloud_frequency), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(Spacing.sm))
                    val options = listOf(24 to R.string.cloud_daily, 168 to R.string.cloud_weekly)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        options.forEachIndexed { index, (hours, label) ->
                            SegmentedButton(
                                selected = state.syncIntervalHours == hours,
                                onClick = { viewModel.setSyncInterval(hours) },
                                shape = SegmentedButtonDefaults.itemShape(index, options.size)
                            ) { Text(stringResource(label)) }
                        }
                    }
                }
                GroupDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.cloud_wifi_only),
                    subtitle = stringResource(R.string.cloud_wifi_only_subtitle),
                    icon = Icons.Outlined.Wifi,
                    checked = state.isSyncOverWifiOnly,
                    onCheckedChange = viewModel::toggleSyncOverWifi
                )
            }
        }
    }
}

@Composable
private fun IncludeGroup(state: CloudSyncUiState, viewModel: CloudSyncViewModel) {
    SettingsGroup {
        SettingsSwitchRow(
            title = stringResource(R.string.cloud_include_chats),
            subtitle = stringResource(R.string.cloud_include_chats_sub),
            icon = Icons.Outlined.ChatBubbleOutline,
            checked = state.isSyncHistoryEnabled,
            onCheckedChange = viewModel::toggleSyncHistory,
            enabled = !state.isBusy
        )
        GroupDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.cloud_include_prompts),
            subtitle = stringResource(R.string.cloud_include_prompts_sub),
            icon = Icons.Outlined.Bookmarks,
            checked = state.isSyncPromptsEnabled,
            onCheckedChange = viewModel::toggleSyncPrompts,
            enabled = !state.isBusy
        )
        GroupDivider()
        SettingsSwitchRow(
            title = stringResource(R.string.cloud_include_settings),
            subtitle = stringResource(R.string.cloud_include_settings_sub),
            icon = Icons.Outlined.Tune,
            checked = state.isSyncSettingsEnabled,
            onCheckedChange = viewModel::toggleSyncSettings,
            enabled = !state.isBusy
        )
    }
}

@Composable
private fun DiagnosticsGroup(log: String, onClear: () -> Unit, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    Column(modifier) {
        SectionHeader(stringResource(R.string.cloud_diagnostics))
        SettingsGroup {
            SettingsRow(
                title = stringResource(R.string.cloud_diagnostics),
                subtitle = stringResource(R.string.cloud_diagnostics_sub),
                icon = Icons.Outlined.BugReport,
                iconTint = MaterialTheme.colorScheme.secondary,
                onClick = { expanded = !expanded }
            )
            AnimatedVisibility(expanded) {
                Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Text(
                            log.takeLast(4_000),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier
                                .padding(Spacing.md)
                                .horizontalScroll(rememberScrollState())
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(log)) }) { Text(stringResource(R.string.cloud_copy_log)) }
                        TextButton(onClick = onClear) { Text(stringResource(R.string.cloud_clear_log)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConflictDialog(
    deviceInfo: String,
    whenText: String,
    onMerge: () -> Unit,
    onReplace: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.CloudDone, null) },
        title = { Text(stringResource(R.string.cloud_conflict_title), textAlign = TextAlign.Center) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(stringResource(R.string.cloud_conflict_body, deviceInfo, whenText))
                SettingsGroup {
                    SettingsRow(
                        title = stringResource(R.string.cloud_conflict_merge),
                        subtitle = stringResource(R.string.cloud_conflict_merge_sub),
                        icon = Icons.Outlined.Merge,
                        onClick = onMerge
                    )
                    GroupDivider()
                    SettingsRow(
                        title = stringResource(R.string.cloud_conflict_replace),
                        subtitle = stringResource(R.string.cloud_conflict_replace_sub),
                        icon = Icons.Outlined.CloudUpload,
                        iconTint = MaterialTheme.colorScheme.error,
                        onClick = onReplace
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private fun relativeTime(timestamp: Long): String =
    DateUtils.getRelativeTimeSpanString(timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
