package top.wenmo.arena.feature.about

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.di.ServiceLocator
import java.io.File

/** 更新流程状态 */
sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class Latest(val versionName: String) : UpdateUiState
    data class Available(val info: UpdateInfo) : UpdateUiState
    data class Downloading(
        val info: UpdateInfo,
        val progress: Float?,
        val downloaded: Long,
        val total: Long
    ) : UpdateUiState
    data class Ready(val info: UpdateInfo, val file: File) : UpdateUiState
    data class Failed(val message: String) : UpdateUiState
}

/** 关于页 ViewModel：检查更新、下载与安装 */
class AboutViewModel(
    mContext: Context = ServiceLocator.appContext,
    private val mManager: UpdateManager = UpdateManager(mContext)
) : ViewModel() {

    private val mState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = mState.asStateFlow()

    private val mPreferMirror = MutableStateFlow(false)
    val preferMirror: StateFlow<Boolean> = mPreferMirror.asStateFlow()

    private var mJob: Job? = null

    fun setPreferMirror(mValue: Boolean) {
        mPreferMirror.value = mValue
    }

    /** 检查更新；已是最新时提示，有新版本时展示更新说明 */
    fun checkUpdate() {
        val mCurrent = mState.value
        if (mCurrent is UpdateUiState.Checking || mCurrent is UpdateUiState.Downloading) return
        mJob?.cancel()
        mJob = viewModelScope.launch {
            mState.value = UpdateUiState.Checking
            try {
                val mInfo = mManager.fetchLatest()
                mState.value = if (VersionCompare.isNewer(mInfo.versionName, BuildConfig.VERSION_NAME)) {
                    UpdateUiState.Available(mInfo)
                } else {
                    UpdateUiState.Latest(BuildConfig.VERSION_NAME)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mState.value = UpdateUiState.Failed(errorText(e, "检查更新失败"))
            }
        }
    }

    /** 按当前偏好下载安装包（直连或国内代理） */
    fun download() {
        val mInfo = (mState.value as? UpdateUiState.Available)?.info ?: return
        mJob?.cancel()
        mJob = viewModelScope.launch {
            mState.value = UpdateUiState.Downloading(mInfo, null, 0L, mInfo.sizeBytes)
            try {
                val mFile = mManager.download(mInfo, mPreferMirror.value) { mDone, mTotal ->
                    val mProgress = if (mTotal > 0L) (mDone.toFloat() / mTotal).coerceIn(0f, 1f) else null
                    mState.value = UpdateUiState.Downloading(mInfo, mProgress, mDone, mTotal)
                }
                mState.value = UpdateUiState.Ready(mInfo, mFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mState.value = UpdateUiState.Failed(errorText(e, "下载失败"))
            }
        }
    }

    fun downloadFailedAgain() {
        if (mState.value is UpdateUiState.Failed) {
            mState.value = UpdateUiState.Idle
            checkUpdate()
        }
    }

    fun hasInstallPermission(): Boolean = mManager.canInstallPackages()

    fun install() {
        val mReady = mState.value as? UpdateUiState.Ready ?: return
        mManager.install(mReady.file)
    }

    fun installPermissionIntent() = mManager.installPermissionIntent()

    private fun errorText(mError: Exception, mFallback: String): String {
        val mRaw = mError.message.orEmpty().trim()
        return when {
            mRaw.startsWith("HTTP ") -> "$mFallback：服务器返回 $mRaw"
            mRaw.contains("没有可用的安装包") -> "$mFallback：发布页暂无安装包"
            mRaw.contains("安装包大小不一致") || mRaw.contains("下载内容为空") -> "$mFallback：$mRaw"
            else -> "$mFallback：网络连接失败，请检查网络后重试"
        }
    }
}
