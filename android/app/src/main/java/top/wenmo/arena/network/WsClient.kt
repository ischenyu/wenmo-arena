package top.wenmo.arena.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.common.LogUtil

/**
 * WebSocket 客户端：一次性票据连接、5s 心跳测延迟、指数退避重连。
 * 单连接承载房间、练习、面对面与语音信令/中转音频全部实时业务。
 */
class WsClient(
    private val mOkHttpClient: OkHttpClient,
    private val mApi: WenmoApi,
    private val mTokenStore: TokenStore,
    private val mJson: Json
) {

    private val mConnectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = mConnectionState.asStateFlow()

    private val mLatencyMs = MutableStateFlow(0)
    val latencyMs: StateFlow<Int> = mLatencyMs.asStateFlow()

    private val mOnlineCount = MutableStateFlow(0)
    val onlineCount: StateFlow<Int> = mOnlineCount.asStateFlow()

    /** 服务端时间偏移（serverTs - clientTs），用于倒计时对齐 */
    @Volatile
    private var mServerOffsetMs = 0L

    /** 最近一次 ping 实际发出时的本地时刻，用于计算 RTT */
    @Volatile
    private var mLastPingSentAt = 0L

    /** 服务端当前时间估算 */
    fun serverNow(): Long = System.currentTimeMillis() + mServerOffsetMs

    /** 已连接才可发消息 */
    fun isConnected(): Boolean = mConnectionState.value == WsConnectionState.CONNECTED

    private val mEvents = MutableSharedFlow<WsEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<WsEvent> = mEvents.asSharedFlow()

    /** 服务端二进制帧（语音中转 PCM），供语音引擎消费 */
    private val mBinaryFrames = MutableSharedFlow<ByteArray>(
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val binaryFrames: SharedFlow<ByteArray> = mBinaryFrames.asSharedFlow()

    private var mWebSocket: WebSocket? = null
    private var mHeartbeatJob: Job? = null
    private var mReconnectJob: Job? = null
    private var mScope: CoroutineScope? = null
    private var mReconnectAttempt = 0
    private val mMaxReconnectAttempt = 6

    /** 建立连接并启动心跳，重复调用幂等 */
    fun connect(scope: CoroutineScope) {
        if (mConnectionState.value == WsConnectionState.CONNECTED ||
            mConnectionState.value == WsConnectionState.CONNECTING
        ) {
            return
        }
        mScope = scope
        mReconnectAttempt = 0
        openSocket(scope)
    }

    private fun openSocket(scope: CoroutineScope) {
        mConnectionState.value = WsConnectionState.CONNECTING
        scope.launch {
            val mTicket = fetchTicket()
            if (mTicket.isNullOrBlank()) {
                scheduleReconnect(scope)
                return@launch
            }
            val mUrl = "${BuildConfig.API_BASE_URL.replaceFirst("https:", "wss:").replaceFirst("http:", "ws:")}/ws?ticket=$mTicket"
            val mRequest = Request.Builder().url(mUrl).build()
            mWebSocket = mOkHttpClient.newWebSocket(mRequest, mWsListener(scope))
        }
    }

    private suspend fun fetchTicket(): String? {
        return try {
            val mTicketDto = mApi.createWsTicket()
            mTicketDto.ticket
        } catch (e: retrofit2.HttpException) {
            LogUtil.e("获取 ws-ticket 失败: ${e.code()}")
            null
        } catch (e: java.io.IOException) {
            LogUtil.e("获取 ws-ticket 网络异常: ${e.message}")
            null
        }
    }

    private fun mWsListener(scope: CoroutineScope) = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            // 已被新连接替换的旧 socket 直接关闭，不参与状态机
            if (webSocket !== mWebSocket) {
                webSocket.close(1000, "stale")
                return
            }
            mConnectionState.value = WsConnectionState.CONNECTED
            mReconnectAttempt = 0
            startHeartbeat(scope)
            send(WsRequests.TYPE_SYNC, buildJsonObject { })
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            handleText(text)
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            // Binary 帧为服务器中转语音（10 字节头 + PCM16LE）
            mBinaryFrames.tryEmit(bytes.toByteArray())
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            if (code == CLOSE_DUPLICATE_LOGIN) {
                mConnectionState.value = WsConnectionState.CLOSED_PERMANENT
                stopHeartbeat()
                mEvents.tryEmit(WsEvent.DuplicateLogin(reason.ifBlank { "账号已在其他窗口登录" }))
            }
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (webSocket !== mWebSocket) return
            if (code == CLOSE_DUPLICATE_LOGIN) {
                mConnectionState.value = WsConnectionState.CLOSED_PERMANENT
                stopHeartbeat()
                return
            }
            mConnectionState.value = WsConnectionState.DISCONNECTED
            mLatencyMs.value = 0
            stopHeartbeat()
            scheduleReconnect(scope)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (webSocket !== mWebSocket) return
            mConnectionState.value = WsConnectionState.DISCONNECTED
            mLatencyMs.value = 0
            stopHeartbeat()
            scheduleReconnect(scope)
        }
    }

    private fun handleText(text: String) {
        val mReceiveAt = System.currentTimeMillis()
        when (val mFrame = WsFrameParser.parse(mJson, text)) {
            is WsFrame.Pong -> {
                // 优先用本地记录的发包时刻算 RTT，回显的 clientTs 只做兜底
                val mSentAt = mLastPingSentAt.takeIf { it > 0 }
                val mRtt = LatencyMath.rttMs(mSentAt, mFrame.clientTs, mReceiveAt)
                if (mRtt != null) mLatencyMs.value = mRtt.coerceIn(0, LatencyMath.MAX_RTT_MS.toInt())
                LatencyMath.serverOffsetMs(mFrame.serverTs, mSentAt, mFrame.clientTs, mReceiveAt)
                    ?.let { mServerOffsetMs = it }
                if (mSentAt != null && mReceiveAt - mSentAt in 0..LatencyMath.MAX_RTT_MS) {
                    // 本次 ping 已收到回应，清空避免后续帧复用旧时间戳
                    mLastPingSentAt = 0L
                }
                mFrame.online?.let { mOnlineCount.value = it }
            }
            is WsFrame.Error -> mEvents.tryEmit(WsEvent.Error(mFrame.code, mFrame.message))
            is WsFrame.Toast -> mEvents.tryEmit(WsEvent.Toast(mFrame.level, mFrame.message))
            is WsFrame.Envelope -> {
                syncClockFromEnvelope(mFrame.envelope, mReceiveAt)
                mEvents.tryEmit(WsEvent.Envelope(mFrame.envelope))
            }
            null -> LogUtil.w("忽略无法解析的 WS 帧")
        }
    }

    /** 用 connected / question / answer_ack 等载荷中的 serverNow 校准时钟 */
    private fun syncClockFromEnvelope(mEnvelope: WsEnvelope, mReceiveAt: Long) {
        val mServerNow = when (mEnvelope.type) {
            WsEvents.CONNECTED, WsEvents.QUESTION, WsEvents.ANSWER_ACK, WsEvents.VOICE_ROSTER ->
                mEnvelope.payload?.get("serverNow")?.let { it as? JsonPrimitive }?.longOrNull
            else -> null
        }
        LatencyMath.offsetFromServerNow(mServerNow, mReceiveAt)?.let { mServerOffsetMs = it }
    }

    /** 外部解码出 serverNow 时也可主动校准（如 mode_result / 房间快照） */
    fun updateServerClock(mServerNow: Long?) {
        if (mServerNow == null || mServerNow <= 0) return
        mServerOffsetMs = mServerNow - System.currentTimeMillis()
    }

    private fun startHeartbeat(scope: CoroutineScope) {
        stopHeartbeat()
        mHeartbeatJob = scope.launch {
            while (isActive) {
                sendPing()
                delay(5_000)
            }
        }
    }

    private fun sendPing() {
        val mNow = System.currentTimeMillis()
        mLastPingSentAt = mNow
        send(WsRequests.TYPE_PING, WsRequests.ping(mNow))
    }

    private fun stopHeartbeat() {
        mHeartbeatJob?.cancel()
        mHeartbeatJob = null
    }

    private fun scheduleReconnect(scope: CoroutineScope) {
        if (mConnectionState.value == WsConnectionState.CLOSED_PERMANENT) return
        if (mReconnectJob?.isActive == true) return
        mReconnectJob = scope.launch {
            val mDelayMs = sequenceOf(1_000L, 2_000L, 5_000L, 10_000L, 30_000L)
                .drop(mReconnectAttempt).firstOrNull() ?: 30_000L
            if (mReconnectAttempt >= mMaxReconnectAttempt) {
                mConnectionState.value = WsConnectionState.CLOSED_PERMANENT
                return@launch
            }
            mReconnectAttempt++
            delay(mDelayMs)
            openSocket(scope)
        }
    }

    /** 发送 JSON 控制帧（信封带 ts，服务端 pong 会回显该值） */
    fun send(type: String, payload: JsonObject) {
        val mFrame = buildJsonObject {
            put("type", JsonPrimitive(type))
            put("payload", payload)
            put("ts", JsonPrimitive(System.currentTimeMillis()))
        }
        val mBody = mJson.encodeToString(JsonObject.serializer(), mFrame)
        val mSent = mWebSocket?.send(mBody) ?: false
        if (!mSent) LogUtil.w("WS 未连接，消息 $type 未发送")
    }

    /** 发送二进制帧（语音中转 PCM），未连接或缓冲满时静默丢弃 */
    fun sendBinary(mData: ByteArray): Boolean {
        val mSocket = mWebSocket ?: return false
        if (mConnectionState.value != WsConnectionState.CONNECTED) return false
        return mSocket.send(ByteString.of(*mData))
    }

    /**
     * 登录/登出后调用：旧票据对应的身份已过时，主动断开并用新身份重新建立连接。
     * 尚未建立过连接时无需处理，下次 connect 会自动取新票据。
     */
    fun reconnect() {
        val mUseScope = mScope ?: return
        if (mConnectionState.value == WsConnectionState.CLOSED_PERMANENT) return
        val mOld = mWebSocket
        mWebSocket = null
        mReconnectJob?.cancel()
        mReconnectJob = null
        mReconnectAttempt = 0
        stopHeartbeat()
        mConnectionState.value = WsConnectionState.DISCONNECTED
        mLatencyMs.value = 0
        mOld?.close(1000, "relogin")
        openSocket(mUseScope)
    }

    /** 主动断开且不再自动重连（重复窗口互踢等终态） */
    fun closePermanent() {
        mConnectionState.value = WsConnectionState.CLOSED_PERMANENT
        stopHeartbeat()
        mWebSocket?.close(1000, "client-close")
        mWebSocket = null
    }

    companion object {
        const val CLOSE_DUPLICATE_LOGIN = 4001
    }
}
