package top.wenmo.arena.feature.leaderboard

import androidx.lifecycle.ViewModel
import top.wenmo.arena.di.ServiceLocator
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import top.wenmo.arena.base.UiState
import top.wenmo.arena.network.WenmoApi
import top.wenmo.arena.network.dto.LeaderboardEntryDto
import java.io.IOException

class LeaderboardViewModel(
    private val mApi: WenmoApi = ServiceLocator.api
) : ViewModel() {

    private val mBoardState = MutableStateFlow<UiState<List<LeaderboardEntryDto>>>(UiState.Idle)
    val boardState: StateFlow<UiState<List<LeaderboardEntryDto>>> = mBoardState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            mBoardState.value = UiState.Loading
            try {
                val mBoard = mApi.getLeaderboard(limit = 50)
                mBoardState.value = UiState.Success(mBoard.items)
            } catch (e: HttpException) {
                mBoardState.value = UiState.Error("加载失败（${e.code()}）")
            } catch (e: IOException) {
                mBoardState.value = UiState.Error("网络连接失败，请检查服务是否在线")
            }
        }
    }
}
