package top.wenmo.arena.feature.library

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
import top.wenmo.arena.network.dto.WorkDto
import java.io.IOException

class LibraryViewModel(
    private val mApi: WenmoApi = ServiceLocator.api
) : ViewModel() {

    private val mWorksState = MutableStateFlow<UiState<List<WorkDto>>>(UiState.Idle)
    val worksState: StateFlow<UiState<List<WorkDto>>> = mWorksState.asStateFlow()

    private val mSearchKey = MutableStateFlow("")
    val searchKey: StateFlow<String> = mSearchKey.asStateFlow()

    private val mPage = MutableStateFlow(1)

    init {
        loadWorks(reset = true)
    }

    fun updateSearch(mKey: String) {
        mSearchKey.value = mKey
        loadWorks(reset = true)
    }

    fun loadMore() {
        loadWorks(reset = false)
    }

    fun refresh() = loadWorks(reset = true)

    private fun loadWorks(reset: Boolean) {
        viewModelScope.launch {
            if (reset) mPage.value = 1
            mWorksState.value = UiState.Loading
            try {
                val mResult = mApi.getWorks(
                    page = mPage.value,
                    pageSize = 20,
                    search = mSearchKey.value.takeIf { it.isNotBlank() }
                )
                val mItems = mResult.items
                mWorksState.value = UiState.Success(mItems)
                if (mItems.isNotEmpty()) mPage.value = mPage.value + 1
            } catch (e: HttpException) {
                mWorksState.value = UiState.Error("加载失败（${e.code()}）")
            } catch (e: IOException) {
                mWorksState.value = UiState.Error("网络连接失败，请检查服务是否在线")
            }
        }
    }
}
