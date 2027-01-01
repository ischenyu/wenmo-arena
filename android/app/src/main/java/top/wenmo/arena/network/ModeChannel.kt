package top.wenmo.arena.network

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** mode_request 请求/应答通道：按 requestId 配对 mode_result，超时抛 ModeRequestException */
class ModeChannel(
    private val mWs: WsClient,
    private val mJson: Json,
    mScope: CoroutineScope
) {

    class ModeRequestException(val mError: String) : Exception(mError)

    private val mPending = ConcurrentHashMap<String, CompletableDeferred<JsonObject?>>()

    init {
        mScope.launch {
            mWs.events.collect { mEvent ->
                if (mEvent is WsEvent.Envelope && mEvent.envelope.type == WsEvents.MODE_RESULT) {
                    handleResult(mEvent.envelope.payload)
                }
            }
        }
    }

    private fun handleResult(mPayload: JsonObject?) {
        val mRequestId = mPayload?.get("requestId")?.let { it as? JsonPrimitive }?.content ?: return
        val mDeferred = mPending.remove(mRequestId) ?: return
        val mOk = mPayload["ok"]?.let { it as? JsonPrimitive }?.content?.toBooleanStrictOrNull() ?: false
        if (mOk) {
            mDeferred.complete(mPayload["data"] as? JsonObject)
        } else {
            val mError = mPayload["error"]?.let { it as? JsonPrimitive }?.content ?: "请求失败"
            mDeferred.completeExceptionally(ModeRequestException(mError))
        }
    }

    /** 发送 mode_request 并挂起等待 mode_result.data，失败/超时抛异常 */
    suspend fun call(mBuild: (mRequestId: String) -> JsonObject, mTimeoutMs: Long = 15_000): JsonObject? {
        val mRequestId = UUID.randomUUID().toString()
        val mDeferred = CompletableDeferred<JsonObject?>()
        mPending[mRequestId] = mDeferred
        try {
            mWs.send(WsRequests.TYPE_MODE_REQUEST, mBuild(mRequestId))
            return withTimeout(mTimeoutMs) { mDeferred.await() }
        } finally {
            mPending.remove(mRequestId)
        }
    }

    /** call + 类型化解码 data（mBuild 用尾随 lambda 调用） */
    suspend fun <T> callDecoded(
        mDeserializer: kotlinx.serialization.DeserializationStrategy<T>,
        mTimeoutMs: Long = 15_000,
        mBuild: (mRequestId: String) -> JsonObject
    ): T? {
        val mData = call(mBuild, mTimeoutMs) ?: return null
        return mJson.decodeFromJsonElement(mDeserializer, mData)
    }
}

/** 便捷构造 mode_request 载荷 */
fun modeRequestPayload(
    mRequestId: String,
    mAction: String,
    mParams: JsonObject = buildJsonObject { }
): JsonObject = buildJsonObject {
    put("requestId", JsonPrimitive(mRequestId))
    put("action", JsonPrimitive(mAction))
    mParams.forEach { (mKey, mValue) -> put(mKey, mValue) }
}
