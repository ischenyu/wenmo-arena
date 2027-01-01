package top.wenmo.arena.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/** WS 帧解析结果 */
sealed interface WsFrame {
    data class Pong(val clientTs: Long?, val serverTs: Long?, val online: Int?) : WsFrame
    data class Error(val code: String, val message: String) : WsFrame
    data class Toast(val level: String, val message: String) : WsFrame
    data class Envelope(val envelope: WsEnvelope) : WsFrame
}

/** WS 文本帧解析：{type, payload, ts} 信封 → 类型化事件，解析失败返回 null（永不抛异常） */
object WsFrameParser {

    fun parse(mJson: Json, mText: String): WsFrame? {
        return try {
            val mRoot = mJson.parseToJsonElement(mText)
            if (mRoot !is JsonObject) return null
            val mTypeValue = mRoot["type"] as? JsonPrimitive
            if (mTypeValue == null || !mTypeValue.isString) return null
            val mType = mTypeValue.content
            val mPayload = mRoot["payload"] as? JsonObject
            val mTs = (mRoot["ts"] as? JsonPrimitive)?.longOrNull
            when (mType) {
                WsEvents.PONG -> WsFrame.Pong(
                    clientTs = (mPayload?.get("clientTs") as? JsonPrimitive)?.longOrNull,
                    serverTs = (mPayload?.get("serverTs") as? JsonPrimitive)?.longOrNull,
                    online = (mPayload?.get("online") as? JsonPrimitive)?.longOrNull?.toInt()
                )
                WsEvents.ERROR -> WsFrame.Error(
                    code = (mPayload?.get("code") as? JsonPrimitive)?.content ?: "",
                    message = (mPayload?.get("message") as? JsonPrimitive)?.content ?: "未知错误"
                )
                WsEvents.TOAST -> WsFrame.Toast(
                    level = (mPayload?.get("level") as? JsonPrimitive)?.content ?: "info",
                    message = (mPayload?.get("message") as? JsonPrimitive)?.content ?: ""
                )
                else -> WsFrame.Envelope(WsEnvelope(mType, mPayload, mTs))
            }
        } catch (e: kotlinx.serialization.SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
