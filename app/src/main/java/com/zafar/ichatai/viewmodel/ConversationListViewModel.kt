package com.zafar.ichatai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.data.local.entity.ChatSessionWithCount
import com.zafar.ichatai.data.repository.ChatRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

enum class SortOrder { NEWEST_FIRST, OLDEST_FIRST, ALPHABETICAL, MOST_MESSAGES }

enum class FilterCriteria { ALL, TODAY, YESTERDAY, THIS_WEEK, PINNED_ONLY }

/**
 * Conversation lists: drawer, history, favourites, archive and search. Separate from the chat
 * ViewModel so neither grows into a "god object".
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class ConversationListViewModel @Inject constructor(
    private val repository: ChatRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _historySortOrder = MutableStateFlow(SortOrder.NEWEST_FIRST)
    val historySortOrder: StateFlow<SortOrder> = _historySortOrder.asStateFlow()

    private val _historyFilter = MutableStateFlow(FilterCriteria.ALL)
    val historyFilter: StateFlow<FilterCriteria> = _historyFilter.asStateFlow()

    private val _showArchived = MutableStateFlow(false)
    val showArchived: StateFlow<Boolean> = _showArchived.asStateFlow()

    private val _favoriteSearchQuery = MutableStateFlow("")
    val favoriteSearchQuery: StateFlow<String> = _favoriteSearchQuery.asStateFlow()

    private val _favoriteSortOrder = MutableStateFlow(SortOrder.NEWEST_FIRST)
    val favoriteSortOrder: StateFlow<SortOrder> = _favoriteSortOrder.asStateFlow()

    /** Active (non-archived) conversations, newest first. Used by the drawer and home screen. */
    val recentConversations: StateFlow<List<ChatSessionWithCount>> = repository.observeSessions(archived = false)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val chatHistory: StateFlow<List<ChatSessionWithCount>> = combine(
        _searchQuery.debounce(200), _historySortOrder, _historyFilter, _showArchived
    ) { query, sort, filter, archived -> Quad(query, sort, filter, archived) }
        .flatMapLatest { (query, sort, filter, archived) ->
            repository.searchSessions(query, archived).map { list ->
                list.filter { matches(it, filter) }.sortedWith(comparator(sort))
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favoriteHistory: StateFlow<List<ChatSessionWithCount>> = combine(
        _favoriteSearchQuery.debounce(200), _favoriteSortOrder
    ) { query, sort -> query to sort }
        .flatMapLatest { (query, sort) ->
            repository.searchFavoriteSessions(query).map { it.sortedWith(comparator(sort)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun onSearchQueryChange(query: String) { _searchQuery.value = query }
    fun onFavoriteSearchQueryChange(query: String) { _favoriteSearchQuery.value = query }
    fun onHistorySortChange(order: SortOrder) { _historySortOrder.value = order }
    fun onHistoryFilterChange(filter: FilterCriteria) { _historyFilter.value = filter }
    fun onFavoriteSortChange(order: SortOrder) { _favoriteSortOrder.value = order }
    fun setShowArchived(show: Boolean) { _showArchived.value = show }

    fun deleteChat(sessionId: Long) = viewModelScope.launch { repository.deleteSession(sessionId) }
    fun togglePinChat(sessionId: Long, isPinned: Boolean) = viewModelScope.launch { repository.updatePinnedStatus(sessionId, !isPinned) }
    fun toggleTopPinnedChat(sessionId: Long, isTopPinned: Boolean) =
        viewModelScope.launch { repository.updateTopPinnedStatus(sessionId, !isTopPinned) }
    fun setArchived(sessionId: Long, archived: Boolean) = viewModelScope.launch { repository.setArchived(sessionId, archived) }
    fun rename(sessionId: Long, title: String) = viewModelScope.launch {
        if (title.isNotBlank()) repository.rename(sessionId, title.take(80))
    }

    private fun matches(item: ChatSessionWithCount, filter: FilterCriteria): Boolean {
        val ts = item.session.timestamp
        return when (filter) {
            FilterCriteria.ALL -> true
            FilterCriteria.TODAY -> isSameDay(ts, 0)
            FilterCriteria.YESTERDAY -> isSameDay(ts, -1)
            FilterCriteria.THIS_WEEK -> ts >= System.currentTimeMillis() - 7 * 24 * 60 * 60 * 1000L
            FilterCriteria.PINNED_ONLY -> item.session.isPinned
        }
    }

    private fun isSameDay(timestamp: Long, dayOffset: Int): Boolean {
        val target = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, dayOffset) }
        val value = Calendar.getInstance().apply { timeInMillis = timestamp }
        return target.get(Calendar.YEAR) == value.get(Calendar.YEAR) &&
            target.get(Calendar.DAY_OF_YEAR) == value.get(Calendar.DAY_OF_YEAR)
    }

    private fun comparator(sort: SortOrder): Comparator<ChatSessionWithCount> = when (sort) {
        SortOrder.NEWEST_FIRST -> compareByDescending { it.session.timestamp }
        SortOrder.OLDEST_FIRST -> compareBy { it.session.timestamp }
        SortOrder.ALPHABETICAL -> compareBy { it.session.title.lowercase() }
        SortOrder.MOST_MESSAGES -> compareByDescending { it.messageCount }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
