package com.zafar.ichatai.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoDelete
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.gson.GsonBuilder
import com.zafar.ichatai.R
import com.zafar.ichatai.ui.chat.ConfirmDialog
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.GroupDivider
import com.zafar.ichatai.ui.components.SectionHeader
import com.zafar.ichatai.ui.components.SettingsGroup
import com.zafar.ichatai.ui.components.SettingsRow
import com.zafar.ichatai.ui.components.SettingsSwitchRow
import com.zafar.ichatai.ui.components.animateEnter
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.StorageUsageState
import com.zafar.ichatai.viewmodel.StorageViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter

private enum class ExportFormat(val mime: String, val extension: String, val label: Int) {
    JSON("application/json", "json", R.string.json_format),
    CSV("text/csv", "csv", R.string.csv_format)
}

@Composable
fun StorageManagementScreen(
    onBackClick: () -> Unit = {},
    viewModel: StorageViewModel = hiltViewModel()
) {
    val storageState by viewModel.storageState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var showAutoCleanupDialog by rememberSaveable { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }

    fun notify(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun export(format: ExportFormat, uri: android.net.Uri?) {
        if (uri == null) return
        exporting = true
        scope.launch {
            val result = runCatching {
                val messages = viewModel.getAllMessages()
                withContext(Dispatchers.IO) {
                    val content = when (format) {
                        ExportFormat.JSON -> GsonBuilder().setPrettyPrinting().create().toJson(messages)
                        ExportFormat.CSV -> buildString {
                            append("id,sessionId,content,role,timestamp\n")
                            messages.forEach { msg ->
                                append("${msg.id},${msg.sessionId},\"${msg.content.replace("\"", "\"\"")}\",${msg.role},${msg.timestamp}\n")
                            }
                        }
                    }
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        OutputStreamWriter(stream, Charsets.UTF_8).use { it.write(content) }
                    } ?: error("Could not open the file")
                }
            }
            exporting = false
            notify(
                result.fold(
                    onSuccess = { context.getString(R.string.export_successful) },
                    onFailure = { context.getString(R.string.export_failed, it.message.orEmpty()) }
                )
            )
        }
    }

    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.JSON.mime)) {
        export(ExportFormat.JSON, it)
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mime)) {
        export(ExportFormat.CSV, it)
    }

    AppScaffold(
        title = stringResource(R.string.storage_management_title),
        onBack = onBackClick,
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "usage") { StorageUsageCard(storageState, Modifier.readableWidth().animateEnter(0)) }

            item(key = "cleanup") {
                Column(Modifier.readableWidth().animateEnter(1)) {
                    SectionHeader(stringResource(R.string.cleanup_tools))
                    SettingsGroup {
                        SettingsRow(
                            title = stringResource(R.string.clear_app_cache),
                            subtitle = stringResource(R.string.clear_cache_desc, storageState.cacheSizeStr),
                            icon = Icons.Outlined.CleaningServices,
                            onClick = { viewModel.clearCache { notify(context.getString(R.string.cache_cleared)) } }
                        )
                        GroupDivider()
                        SettingsRow(
                            title = stringResource(R.string.clear_chat_history),
                            subtitle = stringResource(R.string.clear_history_desc),
                            icon = Icons.Outlined.DeleteSweep,
                            destructive = true,
                            onClick = { showDeleteConfirm = true }
                        )
                    }
                }
            }

            item(key = "export") {
                Column(Modifier.readableWidth().animateEnter(2)) {
                    SectionHeader(stringResource(R.string.data_export))
                    SettingsGroup {
                        SettingsRow(
                            title = stringResource(R.string.export_chat_history),
                            subtitle = stringResource(R.string.export_desc),
                            icon = Icons.Outlined.FileDownload,
                            enabled = !exporting,
                            onClick = { showExportDialog = true },
                            trailing = if (exporting) {
                                { CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(20.dp)) }
                            } else null
                        )
                    }
                }
            }

            item(key = "auto") {
                Column(Modifier.readableWidth().animateEnter(3)) {
                    SectionHeader(stringResource(R.string.auto_cleanup_settings))
                    SettingsGroup {
                        SettingsSwitchRow(
                            title = stringResource(R.string.auto_cleanup_settings),
                            subtitle = stringResource(R.string.maintenance_policy_desc),
                            icon = Icons.Outlined.AutoDelete,
                            checked = storageState.isAutoCleanupEnabled,
                            onCheckedChange = viewModel::toggleAutoCleanup
                        )
                        GroupDivider()
                        SettingsRow(
                            title = stringResource(R.string.maintenance_policy),
                            subtitle = stringResource(R.string.delete_older_than, storageState.autoCleanupDays),
                            icon = Icons.Outlined.Tune,
                            enabled = storageState.isAutoCleanupEnabled,
                            onClick = { showAutoCleanupDialog = true }
                        )
                    }
                }
            }
        }
    }

    if (showAutoCleanupDialog) {
        AutoCleanupDialog(
            currentDays = storageState.autoCleanupDays,
            onDismiss = { showAutoCleanupDialog = false },
            onConfirm = { days ->
                viewModel.setAutoCleanupDays(days)
                showAutoCleanupDialog = false
            }
        )
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.clear_chat_history_title),
            message = stringResource(R.string.clear_chat_history_msg),
            confirmLabel = stringResource(R.string.delete_all),
            onDismiss = { showDeleteConfirm = false },
            onConfirm = {
                showDeleteConfirm = false
                viewModel.clearChatHistory { notify(context.getString(R.string.chat_history_cleared)) }
            }
        )
    }

    if (showExportDialog) {
        var format by rememberSaveable { mutableStateOf(ExportFormat.JSON) }
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            icon = { androidx.compose.material3.Icon(Icons.Outlined.FileDownload, contentDescription = null) },
            title = { Text(stringResource(R.string.select_export_format)) },
            text = {
                Column(Modifier.selectableGroup()) {
                    ExportFormat.entries.forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .selectable(selected = format == option, onClick = { format = option }, role = Role.RadioButton)
                                .padding(vertical = Spacing.md)
                        ) {
                            RadioButton(selected = format == option, onClick = null)
                            Spacer(Modifier.width(Spacing.md))
                            Text(stringResource(option.label), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showExportDialog = false
                    val fileName = "ichatai_chats_${System.currentTimeMillis()}.${format.extension}"
                    if (format == ExportFormat.JSON) jsonLauncher.launch(fileName) else csvLauncher.launch(fileName)
                }) { Text(stringResource(R.string.export)) }
            },
            dismissButton = { TextButton(onClick = { showExportDialog = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
fun StorageUsageCard(state: StorageUsageState, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val total = state.totalSpace.coerceAtLeast(1L).toFloat()
    val segments = listOf(
        Triple(colors.primary, stringResource(R.string.conversations), state.conversationsSize to state.conversationsSizeStr),
        Triple(colors.secondary, stringResource(R.string.media), state.mediaSize to state.mediaSizeStr),
        Triple(colors.tertiary, stringResource(R.string.cache), state.cacheSize to state.cacheSizeStr)
    )
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(Spacing.xl)) {
            Text(stringResource(R.string.storage_usage), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(Spacing.xs))
            Text(state.usedSpaceStr, style = MaterialTheme.typography.headlineMedium)
            Text(
                stringResource(R.string.total_format, state.totalSpaceStr),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(Spacing.lg))

            // App data is tiny next to the whole disk, so each segment is drawn on a root scale with a minimum
            // width: the bar shows proportions between categories, the labels show the real sizes.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHighest)
            ) {
                segments.forEach { (color, _, size) ->
                    val target = if (size.first > 0) Math.pow(size.first / total.toDouble(), 0.4).toFloat().coerceIn(0.04f, 0.3f) else 0f
                    val fraction by animateFloatAsState(target, tween(Motion.EXTRA_LONG, easing = Motion.EmphasizedDecelerate), label = "segment")
                    if (fraction > 0f) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(color))
                        Spacer(Modifier.width(2.dp))
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            segments.forEach { (color, label, size) -> StorageLegendItem(color, label, size.second) }
            StorageLegendItem(colors.surfaceContainerHighest, stringResource(R.string.free_space), state.freeSpaceStr)
        }
    }
}

@Composable
fun StorageLegendItem(color: Color, label: String, size: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(Spacing.md))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(size, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun AutoCleanupDialog(
    currentDays: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var days by remember { mutableFloatStateOf(currentDays.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { androidx.compose.material3.Icon(Icons.Outlined.AutoDelete, contentDescription = null) },
        title = { Text(stringResource(R.string.auto_cleanup_policy)) },
        text = {
            Column {
                Text(stringResource(R.string.delete_older_than, days.toInt()), style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(Spacing.lg))
                Slider(value = days, onValueChange = { days = it }, valueRange = 7f..90f, steps = 11)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(R.string.days_7), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(stringResource(R.string.days_90), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(days.toInt()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
