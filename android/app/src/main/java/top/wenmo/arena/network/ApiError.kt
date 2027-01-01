package top.wenmo.arena.network

import retrofit2.HttpException
import top.wenmo.arena.network.dto.ErrorDto

/** 从 Retrofit HttpException 中提取服务端 {"error": "..."} 文案 */
object ApiError {

    private val mJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun message(mError: HttpException, mFallback: String = "请求失败"): String {
        val mCode = mError.code()
        val mBody = try {
            mError.response()?.errorBody()?.string()
        } catch (_: Exception) {
            null
        }
        if (!mBody.isNullOrBlank()) {
            val mParsed = runCatching {
                mJson.decodeFromString(ErrorDto.serializer(), mBody).error
            }.getOrNull()
            if (!mParsed.isNullOrBlank()) return mParsed
        }
        return when (mCode) {
            400 -> "请求参数不正确"
            401 -> "登录已失效，请重新登录"
            403 -> "没有权限执行此操作"
            404 -> "内容不存在或已下线"
            409 -> "操作冲突，请稍后重试"
            413 -> "文件过大"
            429 -> "操作过于频繁，请稍后再试"
            else -> "$mFallback（$mCode）"
        }
    }
}
