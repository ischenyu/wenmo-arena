package top.wenmo.arena.network

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response

/** 统一注入 Authorization 头：正式 token 优先，其次访客 token */
class AuthInterceptor(private val mTokenStore: TokenStore) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val mOriginal = chain.request()
        val mToken = runBlocking {
            mTokenStore.accessTokenOrNull() ?: mTokenStore.guestTokenOrNull()
        }
        val mRequest = if (mToken.isNullOrBlank()) {
            mOriginal
        } else {
            mOriginal.newBuilder()
                .header("Authorization", "Bearer $mToken")
                .build()
        }
        return chain.proceed(mRequest)
    }
}
