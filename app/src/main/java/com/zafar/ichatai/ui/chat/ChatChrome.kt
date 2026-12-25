package com.zafar.ichatai.ui.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.EmojiObjects
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zafar.ichatai.R
import com.zafar.ichatai.ai.ModelConfig
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.ui.theme.Radius
import com.zafar.ichatai.ui.theme.Spacing
import java.text.NumberFormat

// ------------------------------------------------------------------------------------------- top bar

@Composable
fun ChatTopBar(
    title: String,
    model: ModelConfig?,
    models: List<ModelConfig>,
    credits: Int,
    showChatActions: Boolean,
    onMenu: () -> Unit,
    onSelectModel: (String) -> Unit,
    onCredits: () -> Unit,
    onNewChat: () -> Unit,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onMenu) { Icon(Icons.Outlined.Menu, stringResource(R.string.action_open_menu)) }

        Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
            if (title.isNotBlank()) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = Spacing.sm)
                )
            }
            ModelSelector(model = model, models = models, onSelect = onSelectModel, compact = title.isNotBlank())
        }

        Surface(
            onClick = onCredits,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(Modifier.padding(horizontal = Spacing.md, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(Spacing.xs))
                Text(NumberFormat.getIntegerInstance().format(credits), style = MaterialTheme.typography.labelLarge)
            }
        }
        if (showChatActions) {
            IconButton(onClick = onNewChat) { Icon(Icons.Outlined.EditNote, stringResource(R.string.new_chat)) }
            IconButton(onClick = onOptions) { Icon(Icons.Outlined.MoreVert, stringResource(R.string.chat_options)) }
        } else {
            Spacer(Modifier.width(Spacing.sm))
        }
    }
}

@Composable
fun ModelSelector(
    model: ModelConfig?,
    models: List<ModelConfig>,
    onSelect: (String) -> Unit,
    compact: Boolean
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedShape)
                .clickable { expanded = true }
                .padding(horizontal = Spacing.sm, vertical = if (compact) 0.dp else Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = model?.displayName ?: stringResource(R.string.model_label),
                style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleMedium,
                color = if (compact) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                Icons.Outlined.KeyboardArrowDown,
                contentDescription = stringResource(R.string.action_select_model),
                modifier = Modifier.size(if (compact) 16.dp else 20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.widthIn(min = 260.dp)) {
            models.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(option.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                modelCaption(option),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    trailingIcon = {
                        if (option.id == model?.id) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
                    },
                    onClick = {
                        expanded = false
                        onSelect(option.id)
                    }
                )
            }
        }
    }
}

@Composable
private fun modelCaption(model: ModelConfig): String {
    val parts = mutableListOf<String>()
    if (model.description.isNotBlank()) parts += model.description
    model.contextLength?.let { parts += stringResource(R.string.model_context, compactNumber(it)) }
    if (model.supportsVision == true) parts += stringResource(R.string.model_vision)
    parts += priceLabel(model)
    if (model.contextLength == null) parts += stringResource(R.string.model_unknown_limits)
    return parts.joinToString(" · ")
}

@Composable
fun priceLabel(model: ModelConfig): String =
    if (model.credits == 0) stringResource(R.string.model_free)
    else pluralStringResource(R.plurals.model_credits, model.credits, model.credits)

fun compactNumber(n: Int): String = when {
    n >= 1_000_000 -> "${n / 1_000_000}M"
    n >= 1_000 -> "${n / 1_000}K"
    else -> n.toString()
}

// ------------------------------------------------------------------------------------------- home

data class Suggestion(val icon: ImageVector, val titleRes: Int, val promptRes: Int)

val HomeSuggestions = listOf(
    Suggestion(Icons.Outlined.EmojiObjects, R.string.suggest_explain_title, R.string.suggest_explain_prompt),
    Suggestion(Icons.Outlined.DriveFileRenameOutline, R.string.suggest_write_title, R.string.suggest_write_prompt),
    Suggestion(Icons.Outlined.Code, R.string.suggest_code_title, R.string.suggest_code_prompt),
    Suggestion(Icons.AutoMirrored.Outlined.EventNote, R.string.suggest_plan_title, R.string.suggest_plan_prompt)
)

@Composable
fun HomeContent(
    greeting: String,
    userName: String,
    recent: List<ChatSessionWithCount>,
    onSuggestion: (String, Boolean) -> Unit,
    onOpenChat: (Long) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.page),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(Spacing.xxl))
        Image(
            painter = painterResource(R.drawable.bot_avatar),
            contentDescription = null,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(Spacing.lg))
        Text(
            text = if (userName.isNotBlank()) "$greeting, $userName" else greeting,
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(Spacing.xs))
        Text(
            stringResource(R.string.home_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(Spacing.xl))

        SectionLabel(stringResource(R.string.home_suggestions))
        val prompts = HomeSuggestions.map { it to stringResource(it.promptRes) }
        prompts.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                row.forEach { (s, prompt) ->
                    Surface(
                        onClick = { onSuggestion(prompt, s.promptRes != R.string.suggest_code_prompt) },
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(Modifier.padding(Spacing.md)) {
                            Icon(s.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.height(Spacing.sm))
                            Text(stringResource(s.titleRes), style = MaterialTheme.typography.titleSmall)
                            Text(
                                prompt.trim(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.sm))
        }

        if (recent.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.md))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionLabel(stringResource(R.string.home_recent)) }
                TextButton(onClick = onSeeAll) { Text(stringResource(R.string.home_see_all)) }
            }
            recent.take(4).forEach { item ->
                Surface(
                    onClick = { onOpenChat(item.session.id) },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Outlined.Chat, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.md))
                        Text(
                            item.session.title,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (item.session.isPinned) {
                            Icon(Icons.Outlined.PushPin, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(Spacing.xl))
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.sm)
    )
}

// ---------------------------------------------------------------------------------- options & dialogs

@Composable
fun ChatOptionsMenu(
    expanded: Boolean,
    isPinned: Boolean,
    isArchived: Boolean,
    memoryEnabledForChat: Boolean,
    globalMemoryEnabled: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onInstructions: () -> Unit,
    onToggleMemory: (Boolean) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        MenuItem(Icons.Outlined.DriveFileRenameOutline, stringResource(R.string.chat_rename)) { onDismiss(); onRename() }
        MenuItem(Icons.Outlined.PushPin, stringResource(if (isPinned) R.string.chat_unpin else R.string.chat_pin)) { onDismiss(); onTogglePin() }
        MenuItem(Icons.Outlined.Psychology, stringResource(R.string.chat_instructions)) { onDismiss(); onInstructions() }
        if (globalMemoryEnabled) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_memory_toggle)) },
                leadingIcon = { Icon(Icons.Outlined.Visibility, null) },
                trailingIcon = { Switch(checked = memoryEnabledForChat, onCheckedChange = null, modifier = Modifier.height(24.dp)) },
                onClick = { onToggleMemory(!memoryEnabledForChat) }
            )
        }
        MenuItem(Icons.Outlined.IosShare, stringResource(R.string.chat_export)) { onDismiss(); onExport() }
        MenuItem(
            if (isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
            stringResource(if (isArchived) R.string.chat_unarchive else R.string.chat_archive)
        ) { onDismiss(); onToggleArchive() }
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.chat_delete), color = MaterialTheme.colorScheme.error) },
            leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
            onClick = { onDismiss(); onDelete() }
        )
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = onClick)
}

/** Single text-field dialog (rename, instructions, edit message). */
@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    confirmLabel: String,
    supportingText: String? = null,
    placeholder: String? = null,
    singleLine: Boolean = false,
    allowEmpty: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                if (supportingText != null) {
                    Text(supportingText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(Spacing.md))
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = singleLine,
                    maxLines = if (singleLine) 1 else 8,
                    placeholder = placeholder?.let { { Text(it) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }, enabled = allowEmpty || value.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    destructive: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

private val RoundedShape = androidx.compose.foundation.shape.RoundedCornerShape(Radius.sm)

