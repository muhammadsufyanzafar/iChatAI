package com.zafar.ichatai.viewmodel

import android.app.Application
import android.app.Activity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.zafar.ichatai.R
import com.zafar.ichatai.data.repository.CreditRepository
import com.zafar.ichatai.network.ServerAccount
import com.zafar.ichatai.network.ServerConfig
import com.zafar.ichatai.network.ServerConfigStore
import com.zafar.ichatai.network.serverReason
import com.zafar.ichatai.utils.VibrationHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class CreditsViewModel @Inject constructor(
    application: Application,
    private val repository: CreditRepository,
    private val vibrationHelper: VibrationHelper,
    server: ServerConfigStore
) : AndroidViewModel(application) {

    val account: StateFlow<ServerAccount> = repository.account
    val config: StateFlow<ServerConfig> = server.config

    private val _messages = Channel<Int>(Channel.BUFFERED)
    /** String resources to show briefly. */
    val messages: Flow<Int> = _messages.receiveAsFlow()

    private var rewardedAd: RewardedAd? = null
    private val adUnitId = "ca-app-pub-3940256099942544/5224354917" // Test ID

    init {
        if (config.value.features.ads) loadRewardedAd()
        refresh()
    }

    fun refresh() {
        viewModelScope.launch { repository.refresh() }
    }

    fun loadRewardedAd() {
        val adRequest = AdRequest.Builder().build()
        RewardedAd.load(getApplication(), adUnitId, adRequest, object : RewardedAdLoadCallback() {
            override fun onAdFailedToLoad(adError: LoadAdError) {
                rewardedAd = null
            }

            override fun onAdLoaded(ad: RewardedAd) {
                rewardedAd = ad
            }
        })
    }

    fun showRewardedAd(activity: Activity) {
        rewardedAd?.let { ad ->
            ad.show(activity) { claimAdReward() }
            rewardedAd = null
            loadRewardedAd()
        } ?: run {
            _messages.trySend(R.string.ad_not_ready)
            loadRewardedAd()
        }
    }

    private fun claimAdReward() {
        viewModelScope.launch {
            try {
                repository.rewardAd()
                vibrationHelper.vibrateSuccess()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.trySend(if (e.serverReason() == "ad_limit") R.string.ad_limit_reached else R.string.server_unreachable)
            }
        }
    }
}
