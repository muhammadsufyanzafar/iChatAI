package com.zafar.ichatai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.zafar.ichatai.R
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.ui.chat.ConfirmDialog
import com.zafar.ichatai.ui.components.AppScaffold
import com.zafar.ichatai.ui.components.ConversationAction
import com.zafar.ichatai.ui.components.ConversationCard
import com.zafar.ichatai.ui.components.EmptyState
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.ConversationListViewModel
import com.zafar.ichatai.viewmodel.SortOrder

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoriteChatScreen(
    viewModel: ConversationListViewModel,
    onBackClick: () -> Unit,
    onChatClick: (Long) -> Unit
) {
    val favoriteHistory by viewModel.favoriteHistory.collectAsState()
    val searchQuery by viewModel.favoriteSearchQuery.collectAsState()
    val currentSort by viewModel.favoriteSortOrder.collectAsState()
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }

    deleteId?.let { id ->
        ConfirmDialog(
            title = stringResource(R.string.delete_chat_title),
            message = stringResource(R.string.delete_favorite_msg),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { deleteId = null },
            onConfirm = { viewModel.deleteChat(id); deleteId = null }
        )
    }

    val topPinned = favoriteHistory.filter { it.session.isTopPinned }
    val regular = favoriteHistory.filter { !it.session.isTopPinned }

    AppScaffold(
        title = stringResource(R.string.favorites_title),
        onBack = onBackClick,
        actions = {
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.history_sort))
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    SortOrder.entries.forEach { order ->
                        DropdownMenuItem(
                            text = { Text(stringResource(order.labelRes())) },
                            onClick = { viewModel.onFavoriteSortChange(order); showSortMenu = false },
                            leadingIcon = { if (currentSort == order) Icon(Icons.Filled.Check, contentDescription = null) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "search") {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = viewModel::onFavoriteSearchQueryChange,
                    modifier = Modifier.readableWidth(),
                    placeholder = { Text(stringResource(R.string.search_favorites)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        AnimatedVisibility(searchQuery.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                            IconButton(onClick = { viewModel.onFavoriteSearchQueryChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.history_clear_search))
                            }
                        }
                    },
                    shape = MaterialTheme.shapes.extraLarge,
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                )
            }

            if (favoriteHistory.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Outlined.StarBorder,
                        title = stringResource(R.string.no_favorites_found),
                        message = if (searchQuery.isBlank()) stringResource(R.string.favorites_empty_msg) else null,
                        modifier = Modifier.readableWidth()
                    )
                }
            }

            fun section(header: Int, list: List<ChatSessionWithCount>) {
                if (list.isEmpty()) return
                item(key = "h_$header") {
                    Text(
                        stringResource(header),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .readableWidth()
                            .padding(start = Spacing.xs, top = Spacing.md, bottom = Spacing.xs)
                            .semantics { heading() }
                            .animateItemPlacement()
                    )
                }
                items(list, key = { it.session.id }) { item ->
                    val pinLabel = stringResource(if (item.session.isTopPinned) R.string.favorites_unpin_top else R.string.favorites_pin_top)
                    val deleteLabel = stringResource(R.string.delete)
                    ConversationCard(
                        item = item,
                        topPinned = item.session.isTopPinned,
                        onClick = { onChatClick(item.session.id) },
                        onToggleStar = { viewModel.togglePinChat(item.session.id, item.session.isPinned) },
                        actions = listOf(
                            ConversationAction(pinLabel, Icons.Outlined.PushPin) {
                                viewModel.toggleTopPinnedChat(item.session.id, item.session.isTopPinned)
                            },
                            ConversationAction(deleteLabel, Icons.Outlined.Delete, destructive = true) { deleteId = item.session.id }
                        ),
                        modifier = Modifier.readableWidth().animateItemPlacement()
                    )
                }
            }
            section(R.string.top_pinned_favorites, topPinned)
            section(R.string.regular_favorites, regular)
        }
    }
}
