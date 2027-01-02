package top.wenmo.arena.report

import top.wenmo.arena.network.dto.ClientErrorLogReq
import java.time.Instant

data class ErrorReportMeta(
    val deviceId: String,
    val appVersion: String,
    val osVersion: String,
    val deviceModel: String,
    val locale: String,
    val sdkInt: Int,
    val isDebug: Boolean
)

/** 错误上报内容格式化与脱敏（纯函数，便于单元测试） */
object ErrorReportFormatter {

    const val MAX_MESSAGE_CHARS = 1000
    const val MAX_STACK_CHARS = 20000

    private val mBearerPattern = Regex("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]+")
    private val mJwtPattern = Regex("eyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}")
    private val mSecretPattern = Regex(
        "(?i)(password|passwd|token|secret|authorization)([\"']?\\s*[:=]\\s*[\"']?)[^\\s\"',;&}]+"
    )

    fun sanitize(mValue: String): String {
        val mNoBearer = mBearerPattern.replace(mValue) { "${it.groupValues[1]}***" }
        val mNoJwt = mJwtPattern.replace(mNoBearer, "[JWT]")
        return mSecretPattern.replace(mNoJwt) { "${it.groupValues[1]}${it.groupValues[2]}***" }
    }

    fun truncate(mValue: String, mMaxChars: Int): String {
        if (mMaxChars <= 0 || mValue.length <= mMaxChars) return mValue
        if (mMaxChars == 1) return "…"
        return mValue.take(mMaxChars - 1) + "…"
    }

    fun buildMessage(mThrowable: Throwable): String {
        val mRaw = buildString {
            append(mThrowable.javaClass.name)
            val mDetail = mThrowable.message?.trim().orEmpty()
            if (mDetail.isNotEmpty()) {
                append(": ")
                append(mDetail)
            }
        }
        return truncate(sanitize(mRaw), MAX_MESSAGE_CHARS)
    }

    fun buildStackTrace(mThrowable: Throwable): String {
        val mRaw = runCatching { mThrowable.stackTraceToString() }.getOrElse { mThrowable.toString() }
        return truncate(sanitize(mRaw), MAX_STACK_CHARS)
    }

    fun isoTime(mEpochMs: Long): String = Instant.ofEpochMilli(mEpochMs).toString()

    fun buildRequest(
        mThrowable: Throwable,
        mMeta: ErrorReportMeta,
        mThreadName: String,
        mNowMs: Long
    ): ClientErrorLogReq {
        val mContext = linkedMapOf(
            "locale" to mMeta.locale,
            "sdkInt" to mMeta.sdkInt.toString(),
            "debug" to mMeta.isDebug.toString(),
            "thread" to mThreadName
        )
        return ClientErrorLogReq(
            deviceId = mMeta.deviceId,
            platform = "android",
            appVersion = mMeta.appVersion,
            osVersion = mMeta.osVersion,
            deviceModel = mMeta.deviceModel,
            level = "fatal",
            kind = "exception",
            message = buildMessage(mThrowable),
            stackTrace = buildStackTrace(mThrowable),
            context = mContext,
            occurredAt = isoTime(mNowMs)
        )
    }
}
