package top.wenmo.arena.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import top.wenmo.arena.base.UiState
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.network.ApiError
import top.wenmo.arena.network.WenmoApi
import top.wenmo.arena.network.dto.PublicProfileDto
import java.io.IOException

/** 公开玩家主页：GET /api/users/{id} */
class PublicProfileViewModel(
    private val mUserId: Int,
    private val mApi: WenmoApi = ServiceLocator.api
) : ViewModel() {

    private val mState = MutableStateFlow<UiState<PublicProfileDto>>(UiState.Loading)
    val state: StateFlow<UiState<PublicProfileDto>> = mState.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            mState.value = UiState.Loading
            try {
                if (mUserId <= 0) {
                    mState.value = UiState.Error("用户不存在或已停用")
                    return@launch
                }
                mState.value = UiState.Success(mApi.getPublicUser(mUserId))
            } catch (e: HttpException) {
                mState.value = UiState.Error(
                    if (e.code() == 404) "用户不存在或已停用" else ApiError.message(e, "玩家主页加载失败")
                )
            } catch (e: IOException) {
                mState.value = UiState.Error("网络连接失败，请检查服务是否在线")
            }
        }
    }
}
