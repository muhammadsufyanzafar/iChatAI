package com.zafar.ichatai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.data.local.entity.ModelUsageTotals
import com.zafar.ichatai.data.local.entity.UsageTotals
import com.zafar.ichatai.data.repository.UsageRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import javax.inject.Inject

data class UsageUiState(
    val today: UsageTotals = EMPTY_TOTALS,
    val week: UsageTotals = EMPTY_TOTALS,
    val month: UsageTotals = EMPTY_TOTALS,
    val byModel: List<ModelUsageTotals> = emptyList(),
    val errors: Int = 0
) {
    val isEmpty: Boolean get() = month.requests == 0 && errors == 0
}

private val EMPTY_TOTALS = UsageTotals(0, 0, 0, 0, 0)

/** Usage dashboard: on-device record of requests and tokens (no network calls). */
@HiltViewModel
class UsageViewModel @Inject constructor(
    private val repository: UsageRepository
) : ViewModel() {

    private val startOfToday: Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    private val now = System.currentTimeMillis()
    private val weekAgo = now - 7 * DAY
    private val monthAgo = now - 30 * DAY

    val state: StateFlow<UsageUiState> = combine(
        repository.observeTotalsSince(startOfToday),
        repository.observeTotalsSince(weekAgo),
        repository.observeTotalsSince(monthAgo),
        repository.observeByModelSince(monthAgo),
        repository.observeErrorsSince(monthAgo)
    ) { today, week, month, byModel, errors ->
        UsageUiState(today, week, month, byModel, errors)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UsageUiState())

    init {
        viewModelScope.launch { repository.prune() }
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}
