package top.wenmo.arena.feature.auth

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import top.wenmo.arena.base.UiState
import top.wenmo.arena.di.AccountSession
import top.wenmo.arena.network.dto.UserDto

/**
 * 认证 ViewModel：只做薄代理，真正的登录态保存在进程级 [AccountSession]。
 * 登录页、我的页面、房间页看到的是同一份状态，OAuth 登录完成后立即全站生效。
 */
class AuthViewModel : ViewModel() {

    val meState: StateFlow<UiState<UserDto>> get() = AccountSession.meState
    val isLoggedIn: StateFlow<Boolean> get() = AccountSession.isLoggedIn
    val loginError: StateFlow<String?> get() = AccountSession.loginError
    val profileBusy: StateFlow<Boolean> get() = AccountSession.profileBusy
    val profileMessage: SharedFlow<String> get() = AccountSession.profileMessage
    val oauthEnabled: StateFlow<Boolean> get() = AccountSession.oauthEnabled
    val oauthProviderName: StateFlow<String> get() = AccountSession.oauthProviderName

    init {
        AccountSession.ensureStarted()
    }

    fun refreshMe() = AccountSession.refreshMe()

    fun login(mUsername: String, mPassword: String) = AccountSession.login(mUsername, mPassword)

    fun postLoginError(mMessage: String) = AccountSession.postLoginError(mMessage)

    fun loginWithOAuthCode(mCode: String) = AccountSession.loginWithOAuthCode(mCode)

    fun register(mUsername: String, mPassword: String, mNickname: String) =
        AccountSession.register(mUsername, mPassword, mNickname)

    fun updateNickname(mNickname: String) = AccountSession.updateNickname(mNickname)

    fun uploadAvatar(mBytes: ByteArray, mMimeType: String, mFileName: String = "avatar.jpg") =
        AccountSession.uploadAvatar(mBytes, mMimeType, mFileName)

    fun uploadBackground(mBytes: ByteArray, mMimeType: String, mFileName: String = "background.jpg") =
        AccountSession.uploadBackground(mBytes, mMimeType, mFileName)

    fun removeBackground() = AccountSession.removeBackground()

    fun logout() = AccountSession.logout()

    companion object {
        const val MAX_AVATAR_BYTES = AccountSession.MAX_AVATAR_BYTES
        const val MAX_BACKGROUND_BYTES = AccountSession.MAX_BACKGROUND_BYTES
    }
}
