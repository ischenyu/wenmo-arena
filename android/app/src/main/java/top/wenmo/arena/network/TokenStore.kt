package top.wenmo.arena.network

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.mDataStore by preferencesDataStore(name = "wenmo_auth")

/** Token 存储：正式账号与访客身份分别持久化 */
class TokenStore(private val mContext: Context) {

    private val mAccessTokenKey = stringPreferencesKey("wenmo.token")
    private val mGuestTokenKey = stringPreferencesKey("wenmo.guest.token")

    val accessTokenFlow: Flow<String?> = mContext.mDataStore.data.map { it[mAccessTokenKey] }
    val guestTokenFlow: Flow<String?> = mContext.mDataStore.data.map { it[mGuestTokenKey] }

    suspend fun accessTokenOrNull(): String? = accessTokenFlow.first()
    suspend fun guestTokenOrNull(): String? = guestTokenFlow.first()

    suspend fun setAccessToken(token: String) {
        mContext.mDataStore.edit { it[mAccessTokenKey] = token }
    }

    suspend fun setGuestToken(token: String) {
        mContext.mDataStore.edit { it[mGuestTokenKey] = token }
    }

    suspend fun clearAccessToken() {
        mContext.mDataStore.edit { it.remove(mAccessTokenKey) }
    }

    /** 退出登录时保留访客身份，返回访客模式 */
    suspend fun logout() {
        clearAccessToken()
    }
}
