package com.zafar.ichatai.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zafar.ichatai.R
import com.zafar.ichatai.data.repository.CreditRepository
import com.zafar.ichatai.data.repository.NotificationRepository
import com.zafar.ichatai.network.ServerAccount
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.network.ServerConfigStore
import com.zafar.ichatai.network.serverReason
import com.zafar.ichatai.utils.VibrationHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.TimeZone
import javax.inject.Inject

@HiltViewModel
class CheckInViewModel @Inject constructor(
    private val creditRepository: CreditRepository,
    private val notificationRepository: NotificationRepository,
    private val vibrationHelper: VibrationHelper,
    server: ServerConfigStore
) : ViewModel() {

    val account: StateFlow<ServerAccount> = creditRepository.account
    val config: StateFlow<ServerConfig> = server.config

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _messages = Channel<Int>(Channel.BUFFERED)
    /** String resources to show briefly. */
    val messages: Flow<Int> = _messages.receiveAsFlow()

    init {
        viewModelScope.launch { creditRepository.refresh() }
    }

    fun performCheckIn() {
        if (!_isBusy.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                creditRepository.checkIn()
                vibrationHelper.vibrateSuccess()
                notificationRepository.scheduleStreakReminder()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val alreadyDone = e.serverReason() == "already_checked_in"
                _messages.trySend(if (alreadyDone) R.string.already_checked_in else R.string.server_unreachable)
                if (alreadyDone) creditRepository.refresh()
            } finally {
                _isBusy.value = false
            }
        }
    }
}

/** [claimed] days of the current streak; a finished or missed streak starts again at 0. */
data class Streak(val claimed: Int, val canCheckIn: Boolean)

fun ServerAccount.streakAt(now: Long, days: Int, zone: TimeZone = TimeZone.getDefault()): Streak {
    fun localDay(time: Long) = Math.floorDiv(time + zone.getOffset(time), 86_400_000L)
    val daysSince = if (lastCheckInAt == 0L) Long.MAX_VALUE else localDay(now) - localDay(lastCheckInAt)
    return when {
        daysSince <= 0 -> Streak(streak, canCheckIn = false)
        daysSince == 1L && streak < days -> Streak(streak, canCheckIn = true)
        else -> Streak(0, canCheckIn = true)
    }
}
