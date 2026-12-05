package com.zafar.ichatai.ui.screens

import com.zafar.ichatai.ui.components.AppScaffold
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.zafar.ichatai.R
import com.zafar.ichatai.ai.MemoryCategory
import com.zafar.ichatai.data.local.entity.MemoryEntity
import com.zafar.ichatai.ui.chat.ConfirmDialog
import com.zafar.ichatai.ui.theme.AppShapes
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.utils.TimeUtils
import com.zafar.ichatai.viewmodel.MemoryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    onBackClick: () -> Unit,
    viewModel: MemoryViewModel = hiltViewModel()
) {
    val memories by viewModel.memories.collectAsState()
    val enabled by viewModel.memoryEnabled.collectAsState()

    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteAll by rememberSaveable { mutableStateOf(false) }

    if (adding || editing != null) {
        MemoryEditorDialog(
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { content, category ->
                val target = editing
                if (target == null) viewModel.add(content, category) else viewModel.update(target, content, category)
                adding = false; editing = null
            }
        )
    }
    if (confirmDeleteAll) {
        ConfirmDialog(
            title = stringResource(R.string.memory_delete_all),
            message = stringResource(R.string.memory_delete_all_msg),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { confirmDeleteAll = false },
            onConfirm = { viewModel.deleteAll(); confirmDeleteAll = false }
        )
    }

    AppScaffold(
        title = stringResource(R.string.memory_title),
        onBack = onBackClick,
        actions = {
            if (memories.isNotEmpty()) {
                IconButton(onClick = { confirmDeleteAll = true }) {
                    Icon(Icons.Outlined.DeleteSweep, stringResource(R.string.memory_delete_all))
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                icon = { Icon(Icons.Outlined.Add, null) },
                text = { Text(stringResource(R.string.memory_add)) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            item(key = "toggle") {
                Surface(shape = AppShapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                    Column(Modifier.padding(Spacing.lg)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.memory_enabled),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(checked = enabled, onCheckedChange = viewModel::setMemoryEnabled)
                        }
                        Spacer(Modifier.height(Spacing.xs))
                        Text(
                            stringResource(R.string.memory_enabled_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(Spacing.sm))
                        Text(
                            stringResource(R.string.memory_explicit_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (memories.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.memory_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = Spacing.xl)
                    )
                }
            }
            items(memories, key = { it.id }) { memory ->
                MemoryRow(
                    memory = memory,
                    globalEnabled = enabled,
                    onClick = { editing = memory },
                    onToggle = { viewModel.setEnabled(memory.id, it) },
                    onDelete = { viewModel.delete(memory.id) }
                )
            }
        }
    }
}

@Composable
private fun MemoryRow(
    memory: MemoryEntity,
    globalEnabled: Boolean,
    onClick: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val active = memory.isEnabled && globalEnabled
    Surface(
        onClick = onClick,
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(start = Spacing.lg, top = Spacing.md, bottom = Spacing.md, end = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    memory.content,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(Spacing.xs))
                val meta = buildList {
                    add(context.getString(categoryLabel(memory.category)))
                    if (!memory.isUserConfirmed) add(context.getString(R.string.memory_auto))
                    if (!memory.isEnabled) add(context.getString(R.string.memory_disabled_label))
                    add(TimeUtils.formatRelativeTime(memory.updatedAt, context))
                }.joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = memory.isEnabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(Icons.Outlined.DeleteOutline, stringResource(R.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun categoryLabel(category: String): Int = when (MemoryCategory.normalize(category)) {
    MemoryCategory.PREFERENCE -> R.string.memory_cat_preference
    MemoryCategory.INSTRUCTION -> R.string.memory_cat_instruction
    MemoryCategory.PROJECT -> R.string.memory_cat_project
    MemoryCategory.NOTE -> R.string.memory_cat_note
    else -> R.string.memory_cat_fact
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MemoryEditorDialog(
    initial: MemoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var text by rememberSaveable { mutableStateOf(initial?.content.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(MemoryCategory.normalize(initial?.category ?: MemoryCategory.PREFERENCE)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.memory_add else R.string.memory_edit)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 500) text = it },
                    placeholder = { Text(stringResource(R.string.memory_content_hint)) },
                    minLines = 2,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(Spacing.md))
                Text(stringResource(R.string.memory_category), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(Spacing.xs))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    MemoryCategory.ALL.forEach { c ->
                        FilterChip(
                            selected = category == c,
                            onClick = { category = c },
                            label = { Text(stringResource(categoryLabel(c))) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text, category) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

