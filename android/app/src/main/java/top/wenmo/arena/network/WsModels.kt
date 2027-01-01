package top.wenmo.arena.network

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** 服务端下行 JSON 信封 {type, payload, ts} */
data class WsEnvelope(val type: String, val payload: JsonObject?, val ts: Long? = null)

/** 下行事件流 */
sealed interface WsEvent {
    data class Envelope(val envelope: WsEnvelope) : WsEvent
    data class Error(val code: String, val message: String) : WsEvent
    data class Toast(val level: String, val message: String) : WsEvent
    data class DuplicateLogin(val reason: String) : WsEvent
}

/** 连接状态 */
enum class WsConnectionState { DISCONNECTED, CONNECTING, CONNECTED, CLOSED_PERMANENT }

/** 房间模式 */
const val MODE_STANDARD = "standard"
const val MODE_EXTREME = "extreme"

/** 客户端上行消息构造（对照 docs/PROTOCOL.md 第 3 节与服务端 protocol.go） */
object WsRequests {
    const val TYPE_PING = "ping"
    const val TYPE_ROOM_LIST = "room_list"
    const val TYPE_CREATE_ROOM = "create_room"
    const val TYPE_JOIN_ROOM = "join_room"
    const val TYPE_QUICK_MATCH = "quick_match"
    const val TYPE_LEAVE_ROOM = "leave_room"
    const val TYPE_READY = "ready"
    const val TYPE_UPDATE_ROOM = "update_room"
    const val TYPE_START_GAME = "start_game"
    const val TYPE_ANSWER = "answer"
    const val TYPE_CHAT = "chat"
    const val TYPE_SYNC = "sync"
    const val TYPE_MODE_REQUEST = "mode_request"
    const val TYPE_VOICE_JOIN = "voice_join"
    const val TYPE_VOICE_LEAVE = "voice_leave"
    const val TYPE_VOICE_MODE = "voice_mode"
    const val TYPE_VOICE_SIGNAL = "voice_signal"

    fun ping(clientTs: Long): JsonObject = buildJsonObject {
        put("clientTs", JsonPrimitive(clientTs))
    }

    fun joinRoom(code: String): JsonObject = buildJsonObject {
        put("code", JsonPrimitive(code))
    }

    fun answer(index: Int? = null, text: String? = null): JsonObject = buildJsonObject {
        index?.let { put("index", JsonPrimitive(it)) }
        text?.let { put("text", JsonPrimitive(text)) }
    }

    fun chat(content: String): JsonObject = buildJsonObject {
        put("content", JsonPrimitive(content))
    }

    fun ready(ready: Boolean): JsonObject = buildJsonObject {
        put("ready", JsonPrimitive(ready))
    }

    /** mode_request 统一载荷（对照服务端 ModeRequestPayload） */
    fun modeRequest(
        mRequestId: String,
        mAction: String,
        mSessionId: String? = null,
        mMatchId: String? = null,
        mMode: String? = null,
        mDurationMinutes: Int? = null,
        mRounds: Int? = null,
        mSubject: String? = null,
        mMaxLevel: Int? = null,
        mWorkIds: List<Int>? = null,
        mQTypes: List<String>? = null,
        mDifficulty: List<Int>? = null,
        mOpponentUsername: String? = null,
        mOpponentPassword: String? = null,
        mOpponentNickname: String? = null,
        mGuestToken: String? = null,
        mQuestionId: Long? = null,
        mIndex: Int? = null,
        mText: String? = null
    ): JsonObject = buildJsonObject {
        put("requestId", JsonPrimitive(mRequestId))
        put("action", JsonPrimitive(mAction))
        mSessionId?.let { put("sessionId", JsonPrimitive(it)) }
        mMatchId?.let { put("matchId", JsonPrimitive(it)) }
        mMode?.let { put("mode", JsonPrimitive(it)) }
        mDurationMinutes?.let { put("durationMinutes", JsonPrimitive(it)) }
        mRounds?.let { put("rounds", JsonPrimitive(it)) }
        mSubject?.let { put("subject", JsonPrimitive(it)) }
        if ((mMaxLevel ?: 0) > 0) put("maxLevel", JsonPrimitive(mMaxLevel))
        mWorkIds?.takeIf { it.isNotEmpty() }?.let {
            put("workIds", kotlinx.serialization.json.JsonArray(it.map { w -> JsonPrimitive(w) }))
        }
        mQTypes?.takeIf { it.isNotEmpty() }?.let {
            put("qtypes", kotlinx.serialization.json.JsonArray(it.map { q -> JsonPrimitive(q) }))
        }
        mDifficulty?.takeIf { it.isNotEmpty() }?.let {
            put("difficulty", kotlinx.serialization.json.JsonArray(it.map { d -> JsonPrimitive(d) }))
        }
        mOpponentUsername?.let { put("opponentUsername", JsonPrimitive(it)) }
        mOpponentPassword?.let { put("opponentPassword", JsonPrimitive(it)) }
        mOpponentNickname?.let { put("opponentNickname", JsonPrimitive(it)) }
        mGuestToken?.let { put("guestToken", JsonPrimitive(it)) }
        mQuestionId?.let { put("questionId", JsonPrimitive(it)) }
        mIndex?.let { put("index", JsonPrimitive(it)) }
        mText?.let { put("text", JsonPrimitive(it)) }
    }
}

/** 服务端下行 type 常量（对照 docs/PROTOCOL.md 第 4 节） */
object WsEvents {
    const val CONNECTED = "connected"
    const val PONG = "pong"
    const val ONLINE_COUNT = "online_count"
    const val ROOM_STATE = "room_state"
    const val ROOM_LIST_DATA = "room_list_data"
    const val GAME_START = "game_start"
    const val QUESTION = "question"
    const val ANSWER_ACK = "answer_ack"
    const val ANSWER_STATUS = "answer_status"
    const val QUESTION_RESULT = "question_result"
    const val GAME_OVER = "game_over"
    const val CHAT_MESSAGE = "chat_message"
    const val VOICE_ROSTER = "voice_roster"
    const val VOICE_SIGNAL = "voice_signal"
    const val MODE_RESULT = "mode_result"
    const val TOAST = "toast"
    const val ERROR = "error"
}
