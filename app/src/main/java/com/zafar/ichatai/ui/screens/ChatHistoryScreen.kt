package com.zafar.ichatai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import com.zafar.ichatai.ui.components.SwipeToArchive
import com.zafar.ichatai.ui.components.readableWidth
import com.zafar.ichatai.ui.components.screenContentPadding
import com.zafar.ichatai.ui.theme.Spacing
import com.zafar.ichatai.viewmodel.ConversationListViewModel
import com.zafar.ichatai.viewmodel.FilterCriteria
import com.zafar.ichatai.viewmodel.SortOrder
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChatHistoryScreen(
    viewModel: ConversationListViewModel,
    onBackClick: () -> Unit,
    onChatClick: (Long) -> Unit,
    archived: Boolean = false
) {
    LaunchedEffect(archived) { viewModel.setShowArchived(archived) }
    val chatHistory by viewModel.chatHistory.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val currentSort by viewModel.historySortOrder.collectAsState()
    val currentFilter by viewModel.historyFilter.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }

    fun toggleArchive(item: ChatSessionWithCount) {
        val id = item.session.id
        viewModel.setArchived(id, !archived)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(
                message = context.getString(if (archived) R.string.history_unarchived_snack else R.string.history_archived_snack),
                actionLabel = context.getString(R.string.history_undo),
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.setArchived(id, archived)
        }
    }

    deleteId?.let { id ->
        ConfirmDialog(
            title = stringResource(R.string.delete_chat_title),
            message = stringResource(R.string.delete_chat_msg),
            confirmLabel = stringResource(R.string.delete),
            onDismiss = { deleteId = null },
            onConfirm = { viewModel.deleteChat(id); deleteId = null }
        )
    }

    AppScaffold(
        title = stringResource(if (archived) R.string.archived_chats else R.string.chat_history),
        onBack = onBackClick,
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            Box {
                IconButton(onClick = { showSortMenu = true }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.history_sort))
                }
                DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                    SortOrder.entries.forEach { order ->
                        DropdownMenuItem(
                            text = { Text(stringResource(order.labelRes())) },
                            onClick = { viewModel.onHistorySortChange(order); showSortMenu = false },
                            leadingIcon = { if (currentSort == order) Icon(Icons.Filled.Check, contentDescription = null) }
                        )
                    }
                }
            }
        }
    ) { padding ->
        val grouped = remember(chatHistory) { groupHistoryByDate(chatHistory, context) }
        LazyColumn(
            contentPadding = screenContentPadding(padding),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "search") {
                Column(Modifier.readableWidth()) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = viewModel::onSearchQueryChange,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.search_history)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            AnimatedVisibility(searchQuery.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                                IconButton(onClick = { viewModel.onSearchQueryChange("") }) {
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
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        FilterCriteria.entries.forEach { criteria ->
                            val selected = currentFilter == criteria
                            FilterChip(
                                selected = selected,
                                onClick = { viewModel.onHistoryFilterChange(criteria) },
                                label = { Text(stringResource(criteria.labelRes())) },
                                leadingIcon = if (selected) {
                                    { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                                } else null
                            )
                        }
                    }
                }
            }

            if (chatHistory.isEmpty()) {
                item(key = "empty") {
                    when {
                        searchQuery.isNotBlank() -> EmptyState(
                            icon = Icons.Outlined.SearchOff,
                            title = stringResource(R.string.history_no_results, searchQuery),
                            modifier = Modifier.readableWidth().animateItemPlacement()
                        )
                        archived -> EmptyState(
                            icon = Icons.Outlined.Archive,
                            title = stringResource(R.string.archived_empty_title),
                            message = stringResource(R.string.archived_empty_msg),
                            modifier = Modifier.readableWidth().animateItemPlacement()
                        )
                        else -> EmptyState(
                            icon = Icons.AutoMirrored.Outlined.Chat,
                            title = stringResource(R.string.history_empty_title),
                            message = stringResource(R.string.history_empty_msg),
                            modifier = Modifier.readableWidth().animateItemPlacement()
                        )
                    }
                }
            } else {
                grouped.forEach { (header, sessions) ->
                    item(key = "h_$header") {
                        Text(
                            text = header,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .readableWidth()
                                .padding(start = Spacing.xs, top = Spacing.md, bottom = Spacing.xs)
                                .semantics { heading() }
                                .animateItemPlacement()
                        )
                    }
                    items(sessions, key = { it.session.id }) { item ->
                        val archiveLabel = stringResource(if (archived) R.string.chat_unarchive else R.string.chat_archive)
                        val deleteLabel = stringResource(R.string.delete)
                        SwipeToArchive(
                            archived = archived,
                            onSwiped = { toggleArchive(item) },
                            modifier = Modifier.readableWidth().animateItemPlacement()
                        ) {
                            ConversationCard(
                                item = item,
                                onClick = { onChatClick(item.session.id) },
                                onToggleStar = { viewModel.togglePinChat(item.session.id, item.session.isPinned) },
                                actions = listOf(
                                    ConversationAction(archiveLabel, if (archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive) { toggleArchive(item) },
                                    ConversationAction(deleteLabel, Icons.Outlined.Delete, destructive = true) { deleteId = item.session.id }
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

fun SortOrder.labelRes(): Int = when (this) {
    SortOrder.NEWEST_FIRST -> R.string.sort_newest
    SortOrder.OLDEST_FIRST -> R.string.sort_oldest
    SortOrder.ALPHABETICAL -> R.string.sort_alphabetical
    SortOrder.MOST_MESSAGES -> R.string.sort_most_messages
}

private fun FilterCriteria.labelRes(): Int = when (this) {
    FilterCriteria.ALL -> R.string.filter_all
    FilterCriteria.TODAY -> R.string.filter_today
    FilterCriteria.YESTERDAY -> R.string.filter_yesterday
    FilterCriteria.THIS_WEEK -> R.string.filter_this_week
    FilterCriteria.PINNED_ONLY -> R.string.filter_pinned_only
}

fun groupHistoryByDate(sessions: List<ChatSessionWithCount>, context: android.content.Context): Map<String, List<ChatSessionWithCount>> {
    val grouped = linkedMapOf<String, MutableList<ChatSessionWithCount>>()
    val today = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    val yesterday = (today.clone() as Calendar).apply { add(Calendar.DATE, -1) }
    val lastWeek = (today.clone() as Calendar).apply { add(Calendar.DATE, -7) }

    sessions.forEach { item ->
        val sessionDate = Calendar.getInstance().apply { timeInMillis = item.session.timestamp }
        val header = when {
            sessionDate.after(today) -> context.getString(R.string.today)
            sessionDate.after(yesterday) -> context.getString(R.string.yesterday)
            sessionDate.after(lastWeek) -> context.getString(R.string.this_week)
            else -> context.getString(R.string.older)
        }
        grouped.getOrPut(header) { mutableListOf() }.add(item)
    }
    return grouped
}
