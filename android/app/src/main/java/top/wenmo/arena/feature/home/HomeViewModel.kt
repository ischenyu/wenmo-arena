package top.wenmo.arena.feature.home

import androidx.lifecycle.ViewModel
import top.wenmo.arena.di.ServiceLocator
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.HttpException
import top.wenmo.arena.network.dto.AnnouncementDto
import top.wenmo.arena.network.dto.AppConfigDto
import top.wenmo.arena.network.dto.MetaDto
import java.io.IOException

/** 首页数据：应用配置、全站统计、公告、实时延迟与在线人数 */
class HomeViewModel(
    private val mApi: top.wenmo.arena.network.WenmoApi = ServiceLocator.api,
    private val mWsClient: top.wenmo.arena.network.WsClient = ServiceLocator.wsClient
) : ViewModel() {

    data class HomeData(
        val config: AppConfigDto? = null,
        val meta: MetaDto? = null,
        val announcements: List<AnnouncementDto> = emptyList()
    )

    private val mHomeState = MutableStateFlow<HomeData>(HomeData())
    val homeState: StateFlow<HomeData> = mHomeState.asStateFlow()

    private val mIsLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = mIsLoading.asStateFlow()

    private val mErrorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = mErrorMessage.asStateFlow()

    val latencyMs: StateFlow<Int> = mWsClient.latencyMs
    val onlineCount: StateFlow<Int> = mWsClient.onlineCount

    init {
        refresh()
        mWsClient.connect(viewModelScope)
    }

    fun refresh() {
        viewModelScope.launch {
            mIsLoading.value = true
            mErrorMessage.value = null
            try {
                val mConfig = mApi.getConfig()
                val mMeta = mApi.getMeta()
                val mAnnouncements = mApi.getAnnouncements()
                mHomeState.value = HomeData(mConfig, mMeta, mAnnouncements.items)
            } catch (e: HttpException) {
                mErrorMessage.value = "加载失败（${e.code()}）"
            } catch (e: IOException) {
                mErrorMessage.value = "网络连接失败，请检查服务是否在线"
            } finally {
                mIsLoading.value = false
            }
        }
    }
}
