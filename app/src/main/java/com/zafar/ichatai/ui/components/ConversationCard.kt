package com.zafar.ichatai.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zafar.ichatai.R
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.ui.theme.Motion
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.utils.TimeUtils

/** One secondary action in a conversation card's overflow menu (and its TalkBack custom action). */
data class ConversationAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * A conversation in History, Archived or Favorites: title, relative time and message count, a star toggle
 * and an overflow menu. Every menu action is also exposed to TalkBack as a custom action.
 */
@Composable
fun ConversationCard(
    item: ChatSessionWithCount,
    onClick: () -> Unit,
    onToggleStar: () -> Unit,
    actions: List<ConversationAction>,
    modifier: Modifier = Modifier,
    topPinned: Boolean = false
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val starred = item.session.isPinned
    var menuOpen by remember { mutableStateOf(false) }
    val starTint by animateColorAsState(if (starred) colors.tertiary else colors.onSurfaceVariant, tween(Motion.SHORT), label = "star")
    val subtitle = stringResource(
        R.string.last_accessed_format,
        TimeUtils.formatRelativeTime(item.session.timestamp, context),
        item.messageCount
    )
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainer,
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                customActions = actions.map { action -> CustomAccessibilityAction(action.label) { action.onClick(); true } }
            }
    ) {
        Row(
            Modifier.padding(start = Spacing.lg, top = Spacing.md, bottom = Spacing.md, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconContainer(if (topPinned) Icons.Outlined.PushPin else Icons.AutoMirrored.Outlined.Chat, size = 44)
            Spacer(Modifier.width(Spacing.lg))
            Column(Modifier.weight(1f)) {
                Text(
                    item.session.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1)
            }
            IconButton(onClick = onToggleStar) {
                Icon(
                    if (starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = stringResource(if (starred) R.string.unstar else R.string.history_star),
                    tint = starTint
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.history_more_options))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    actions.forEach { action ->
                        val tint = if (action.destructive) colors.error else colors.onSurface
                        DropdownMenuItem(
                            text = { Text(action.label, color = tint) },
                            leadingIcon = { Icon(action.icon, contentDescription = null, tint = tint) },
                            onClick = { menuOpen = false; action.onClick() }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Wraps [content] so it can be swiped end-to-start to archive (or unarchive). The swipe settles back
 * immediately; the caller removes the row by updating its list and offers Undo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeToArchive(
    archived: Boolean,
    onSwiped: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onSwiped()
            false
        }
    )
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        modifier = modifier,
        backgroundContent = {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxSize()
            ) {
                Row(
                    Modifier.padding(horizontal = Spacing.xl),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(if (archived) R.string.chat_unarchive else R.string.chat_archive),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    Icon(
                        if (archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    ) { content() }
}
