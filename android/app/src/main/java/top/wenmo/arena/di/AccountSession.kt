package top.wenmo.arena.di

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import top.wenmo.arena.base.UiState
import top.wenmo.arena.common.LogUtil
import top.wenmo.arena.network.ApiError
import top.wenmo.arena.network.dto.LoginReq
import top.wenmo.arena.network.dto.OAuthExchangeReq
import top.wenmo.arena.network.dto.ProfileUpdateReq
import top.wenmo.arena.network.dto.RegisterReq
import top.wenmo.arena.network.dto.UserDto
import java.io.IOException

/**
 * 进程级账号会话：全应用共享同一份登录态与用户资料。
 *
 * 之前每个页面的 AuthViewModel 各自持有一份状态，OAuth 登录完成后只有登录页自己的实例刷新，
 * 「我的」页面（存活在自己的 ViewModelStore 里）仍停留在访客状态。
 * 现在所有 AuthViewModel 都只是本对象的薄代理，任何入口登录/登出/改资料都会立刻同步到全站。
 */
object AccountSession {

    private val mApi get() = ServiceLocator.api
    private val mTokenStore get() = ServiceLocator.tokenStore
    private val mScope get() = ServiceLocator.appScope

    private val mMeState = MutableStateFlow<UiState<UserDto>>(UiState.Idle)
    val meState: StateFlow<UiState<UserDto>> = mMeState.asStateFlow()

    private val mIsLoggedIn = MutableStateFlow(false)
    val isLoggedIn: StateFlow<Boolean> = mIsLoggedIn.asStateFlow()

    private val mLoginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = mLoginError.asStateFlow()

    private val mProfileBusy = MutableStateFlow(false)
    val profileBusy: StateFlow<Boolean> = mProfileBusy.asStateFlow()

    private val mProfileMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val profileMessage: SharedFlow<String> = mProfileMessage.asSharedFlow()

    private val mOauthEnabled = MutableStateFlow(true)
    val oauthEnabled: StateFlow<Boolean> = mOauthEnabled.asStateFlow()

    private val mOauthProviderName = MutableStateFlow("天空岛通行证")
    val oauthProviderName: StateFlow<String> = mOauthProviderName.asStateFlow()

    private val mRefreshMutex = Mutex()
    private val mStartedLock = Any()
    @Volatile
    private var mStarted = false

    /** 应用启动时调用一次：创建访客身份、拉取资料与 OAuth 配置 */
    fun ensureStarted() {
        if (mStarted) return
        synchronized(mStartedLock) {
            if (mStarted) return
            mStarted = true
        }
        mScope.launch {
            ensureGuestIdentity()
            fetchMe(true)
            refreshOAuthConfig()
        }
    }

    private suspend fun ensureGuestIdentity() {
        val mHasAccess = !mTokenStore.accessTokenOrNull().isNullOrBlank()
        val mHasGuest = !mTokenStore.guestTokenOrNull().isNullOrBlank()
        if (mHasAccess || mHasGuest) return
        try {
            val mTokenDto = mApi.createGuest()
            mTokenDto.token?.let { mTokenStore.setGuestToken(it) }
            LogUtil.i("访客身份创建成功")
        } catch (e: IOException) {
            LogUtil.w("访客身份创建失败: ${e.message}")
        } catch (e: HttpException) {
            LogUtil.w("访客身份创建失败: ${e.code()}")
        }
    }

    private suspend fun refreshOAuthConfig() {
        try {
            val mConfig = mApi.getConfig()
            mConfig.oauthEnabled?.let { mOauthEnabled.value = it }
            mConfig.oauthProviderName?.takeIf { it.isNotBlank() }?.let { mOauthProviderName.value = it }
        } catch (_: Exception) {
        }
    }

    /** 拉取当前账号资料（供页面手动刷新） */
    fun refreshMe() {
        mScope.launch { fetchMe(false) }
    }

    /** 同步拉取资料并等待完成，只影响调用方协程 */
    suspend fun refreshMeNow() {
        fetchMe(false)
    }

    private suspend fun fetchMe(mShowLoading: Boolean) {
        mRefreshMutex.withLock {
            if (mShowLoading || mMeState.value !is UiState.Success) {
                mMeState.value = UiState.Loading
            }
            try {
                val mMe = mApi.getMe()
                val mUser = mMe.user
                if (mUser == null) {
                    mMeState.value = UiState.Error("未登录")
                    mIsLoggedIn.value = false
                    SessionCache.clear()
                } else {
                    applyUser(mUser)
                }
            } catch (e: HttpException) {
                // 401 表示访客或未登录态，属正常流程
                mMeState.value = UiState.Error("未登录")
                mIsLoggedIn.value = false
                SessionCache.clear()
            } catch (e: IOException) {
                mMeState.value = UiState.Error("网络异常，请检查连接")
            }
        }
    }

    private fun applyUser(mUser: UserDto) {
        mMeState.value = UiState.Success(mUser)
        // 访客也有 username（guest_xxx），必须以 isGuest 区分是否为正式账号
        val mMember = mUser.isGuest != true && !mUser.username.isNullOrBlank()
        mIsLoggedIn.value = mMember
        SessionCache.update(mUser.id, mMember)
        runCatching { top.wenmo.arena.widget.WidgetUpdater.pushUser(ServiceLocator.appContext, mUser) }    }

    /** 登录成功：写入 Token → 用新身份重建实时连接 → 拉取资料广播到全站 */
    private suspend fun completeLogin(mToken: String?) {
        if (mToken.isNullOrBlank()) {
            failLogin("登录失败，请重试")
            return
        }
        mTokenStore.setAccessToken(mToken)
        // 之前可能以访客身份连着 WebSocket，必须换新票据重连，否则房间/语音仍是旧身份
        ServiceLocator.wsClient.reconnect()
        fetchMe(true)
    }

    private fun failLogin(mMessage: String) {
        mLoginError.value = mMessage
        mMeState.value = UiState.Error(mMessage)
    }

    fun login(mUsername: String, mPassword: String) {
        mScope.launch {
            mLoginError.value = null
            mMeState.value = UiState.Loading
            try {
                val mTokenDto = mApi.login(LoginReq(mUsername.trim(), mPassword))
                completeLogin(mTokenDto.token)
            } catch (e: HttpException) {
                failLogin(ApiError.message(e, "登录失败"))
            } catch (e: IOException) {
                failLogin("网络异常，请检查连接")
            }
        }
    }

    /** 设置登录错误提示（如 OAuth 取消/失败） */
    fun postLoginError(mMessage: String) {
        mLoginError.value = mMessage
    }

    /** OAuth 回调换票码登录（Casdoor / 天空岛通行证） */
    fun loginWithOAuthCode(mCode: String) {
        mScope.launch {
            mLoginError.value = null
            mMeState.value = UiState.Loading
            try {
                val mTokenDto = mApi.oauthExchange(OAuthExchangeReq(mCode))
                if (mTokenDto.token.isNullOrBlank()) {
                    failLogin("OAuth 登录失败，请重试")
                } else {
                    completeLogin(mTokenDto.token)
                }
            } catch (e: HttpException) {
                failLogin(ApiError.message(e, "OAuth 登录失败"))
            } catch (e: IOException) {
                failLogin("网络异常，请检查连接")
            }
        }
    }

    /** 注册并自动登录 */
    fun register(mUsername: String, mPassword: String, mNickname: String) {
        mScope.launch {
            mLoginError.value = null
            if (mUsername.trim().length < 3) {
                mLoginError.value = "用户名至少 3 个字符"
                return@launch
            }
            if (mPassword.length < 6) {
                mLoginError.value = "密码至少 6 位"
                return@launch
            }
            if (mNickname.trim().length < 2) {
                mLoginError.value = "昵称至少 2 个字符"
                return@launch
            }
            mMeState.value = UiState.Loading
            try {
                val mTokenDto = mApi.register(
                    RegisterReq(mUsername.trim(), mPassword, mNickname.trim())
                )
                if (mTokenDto.token.isNullOrBlank()) {
                    failLogin("注册失败，请重试")
                } else {
                    completeLogin(mTokenDto.token)
                }
            } catch (e: HttpException) {
                failLogin(ApiError.message(e, "注册失败"))
            } catch (e: IOException) {
                failLogin("网络异常，请检查连接")
            }
        }
    }

    /** 修改昵称 */
    fun updateNickname(mNickname: String) {
        val mTrimmed = mNickname.trim()
        if (mTrimmed.length < 2) {
            emitMessage("昵称至少 2 个字符")
            return
        }
        if (mProfileBusy.value) return
        mScope.launch {
            mProfileBusy.value = true
            try {
                val mResult = mApi.updateProfile(ProfileUpdateReq(mTrimmed))
                applyUpdatedUser(mResult.user)
                emitMessage("昵称已更新")
            } catch (e: HttpException) {
                emitMessage(ApiError.message(e, "昵称修改失败"))
            } catch (e: IOException) {
                emitMessage("网络异常，昵称修改失败")
            } finally {
                mProfileBusy.value = false
            }
        }
    }

    /** 上传头像（≤2MB，JPG/PNG/GIF/WebP） */
    fun uploadAvatar(mBytes: ByteArray, mMimeType: String, mFileName: String = "avatar.jpg") {
        if (mBytes.isEmpty()) {
            emitMessage("图片内容为空")
            return
        }
        if (mBytes.size > MAX_AVATAR_BYTES) {
            emitMessage("头像不能超过 2MB")
            return
        }
        if (mProfileBusy.value) return
        mScope.launch {
            mProfileBusy.value = true
            try {
                val mPart = MultipartBody.Part.createFormData(
                    "avatar",
                    mFileName,
                    mBytes.toRequestBody(mMimeType.toMediaTypeOrNull())
                )
                val mResult = mApi.uploadAvatar(mPart)
                applyUpdatedUser(mResult.user)
                emitMessage("头像已更新")
            } catch (e: HttpException) {
                emitMessage(ApiError.message(e, "头像上传失败"))
            } catch (e: IOException) {
                emitMessage("网络异常，头像上传失败")
            } finally {
                mProfileBusy.value = false
            }
        }
    }

    /** 上传公开主页背景（≤5MB） */
    fun uploadBackground(mBytes: ByteArray, mMimeType: String, mFileName: String = "background.jpg") {
        if (mBytes.isEmpty()) {
            emitMessage("图片内容为空")
            return
        }
        if (mBytes.size > MAX_BACKGROUND_BYTES) {
            emitMessage("背景图不能超过 5MB")
            return
        }
        if (mProfileBusy.value) return
        mScope.launch {
            mProfileBusy.value = true
            try {
                val mPart = MultipartBody.Part.createFormData(
                    "background",
                    mFileName,
                    mBytes.toRequestBody(mMimeType.toMediaTypeOrNull())
                )
                val mResult = mApi.uploadBackground(mPart)
                applyUpdatedUser(mResult.user)
                emitMessage("主页背景已更新")
            } catch (e: HttpException) {
                emitMessage(ApiError.message(e, "背景上传失败"))
            } catch (e: IOException) {
                emitMessage("网络异常，背景上传失败")
            } finally {
                mProfileBusy.value = false
            }
        }
    }

    /** 移除主页背景 */
    fun removeBackground() {
        if (mProfileBusy.value) return
        mScope.launch {
            mProfileBusy.value = true
            try {
                val mResult = mApi.deleteBackground()
                applyUpdatedUser(mResult.user)
                emitMessage("主页背景已移除")
            } catch (e: HttpException) {
                emitMessage(ApiError.message(e, "背景移除失败"))
            } catch (e: IOException) {
                emitMessage("网络异常，背景移除失败")
            } finally {
                mProfileBusy.value = false
            }
        }
    }

    private fun applyUpdatedUser(mUser: UserDto?) {
        if (mUser == null) return
        applyUser(mUser)
    }

    private fun emitMessage(mText: String) {
        mProfileMessage.tryEmit(mText)
    }

    /** 退出登录并回到访客模式 */
    fun logout() {
        mScope.launch {
            try {
                mApi.logout()
            } catch (e: HttpException) {
                LogUtil.w("登出接口返回 ${e.code()}")
            } catch (e: IOException) {
                LogUtil.w("登出网络异常: ${e.message}")
            }
            mTokenStore.logout()
            mIsLoggedIn.value = false
            mLoginError.value = null
            ServiceLocator.wsClient.reconnect()
            fetchMe(false)
        }
    }

    const val MAX_AVATAR_BYTES = 2 * 1024 * 1024
    const val MAX_BACKGROUND_BYTES = 5 * 1024 * 1024
}
