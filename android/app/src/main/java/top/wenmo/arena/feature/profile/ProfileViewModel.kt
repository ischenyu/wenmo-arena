package top.wenmo.arena.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.network.dto.HistoryEntryDto
import top.wenmo.arena.network.WenmoApi

/** 我的页数据：最近对局历史 */
class ProfileViewModel(
    private val mApi: WenmoApi = ServiceLocator.api
) : ViewModel() {

    private val mHistory = MutableStateFlow<List<HistoryEntryDto>>(emptyList())
    val history: StateFlow<List<HistoryEntryDto>> = mHistory.asStateFlow()

    private val mIsLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = mIsLoading.asStateFlow()

    init {
        refreshHistory()
    }

    fun refreshHistory() {
        viewModelScope.launch {
            mIsLoading.value = true
            try {
                mHistory.value = mApi.getHistory().items
            } catch (_: Exception) {
                // 访客或未登录时无历史，静默降级
            } finally {
                mIsLoading.value = false
            }
        }
    }
}
