package top.wenmo.arena.network.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.wenmo.arena.common.LogUtil
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.network.dto.IceServerDto
import top.wenmo.arena.network.SafeJson
import top.wenmo.arena.network.VoiceParticipantDto
import top.wenmo.arena.network.VoiceRosterDto
import top.wenmo.arena.network.WsClient
import top.wenmo.arena.network.WsConnectionState
import top.wenmo.arena.network.WsEvent
import top.wenmo.arena.network.WsEvents
import top.wenmo.arena.network.WsRequests
import top.wenmo.arena.network.SafeJson.long
import top.wenmo.arena.network.SafeJson.obj
import java.util.concurrent.ConcurrentHashMap

const val VOICE_MODE_P2P = "p2p"
const val VOICE_MODE_RELAY = "relay"

/** 语音界面状态 */
data class VoiceState(
    val enabled: Boolean = false,
    val connecting: Boolean = false,
    /** 当前传输模式：p2p（WebRTC 直连优先）或 relay（服务器 PCM 中转） */
    val mode: String = VOICE_MODE_P2P,
    val participants: List<VoiceParticipantDto> = emptyList(),
    /** 各对端连接状态：userId -> new / connecting / connected / failed */
    val peerStatuses: Map<Long, String> = emptyMap(),
    val levels: Map<Long, Float> = emptyMap(),
    val micLevel: Float = 0f,
    val muted: Boolean = false,
    val micAvailable: Boolean = false,
    val listenOnly: Boolean = false,
    val fallbackNotice: String? = null,
    val notice: String? = null,
    val error: String? = null
)

/**
 * 联机语音引擎（对照 docs/VOICE.md）：
 * 1. 默认尝试 WebRTC P2P 直连（[WebRtcP2p]），与 Web 端互通；
 * 2. 9 秒内未全部连通、连接失败或断线超过 2.5 秒时自动降级为服务器 WebSocket PCM 中转；
 * 3. 中转模式可手动重试 P2P；P2P 模式也可手动切到中转；
 * 4. 中转采集 16 kHz mono PCM16、20ms/帧（320 采样），加 10 字节头走二进制帧，按 slot 匹配发言人播放。
 */
class VoiceEngine(
    private val mWs: WsClient,
    private val mContext: Context,
    private val mJson: Json,
    private val mScope: CoroutineScope
) {

    private val mState = MutableStateFlow(VoiceState())
    val state: StateFlow<VoiceState> = mState.asStateFlow()

    @Volatile
    private var mSelfId: Long = 0L

    @Volatile
    private var mAudioRecord: AudioRecord? = null
    private var mCaptureJob: Job? = null
    @Volatile
    private var mLastMicRms: Float = 0f
    private val mRawLevels = ConcurrentHashMap<Long, Float>()
    private val mPlayers = ConcurrentHashMap<Long, VoicePlayer>()
    @Volatile
    private var mRoutingApplied = false

    private var mP2p: WebRtcP2p? = null
    @Volatile
    private var mIceServers: List<IceServerDto> = emptyList()
    private var mFallbackJob: Job? = null

    init {
        mScope.launch {
            mWs.events.collect { mEvent -> handleEvent(mEvent) }
        }
        mScope.launch {
            mWs.binaryFrames.collect { mData -> handleFrame(mData) }
        }
        mScope.launch {
            mWs.connectionState.collect { mConnState ->
                if (mConnState != WsConnectionState.CONNECTED && mState.value.enabled) {
                    stop(mNotifyServer = false)
                    mState.update { it.copy(notice = "实时连接已断开，语音已停止") }
                }
            }
        }
        mScope.launch {
            while (currentCoroutineContext().isActive) {
                delay(LEVEL_TICK_MS)
                tickLevels()
            }
        }
    }

    fun setSelfId(mUserId: Long) {
        mSelfId = mUserId
    }

    /** 开启语音；allowMic=false 时进入只听模式（走中转收听他人语音） */
    fun start(mAllowMic: Boolean) {
        val mCurrent = mState.value
        if (mCurrent.enabled || mCurrent.connecting) return
        mState.value = VoiceState(connecting = true)
        applyAudioRouting()
        val mHasMic = mAllowMic
        mScope.launch {
            // 优先取服务端 ICE 配置（STUN/可选 TURN），失败退回公共 STUN（与 Web 端一致）
            val mIce = runCatching { ServiceLocator.api.voiceIce().iceServers }
                .getOrElse { emptyList() }
            mIceServers = mIce
            mState.value = VoiceState(
                enabled = true,
                connecting = false,
                mode = if (mHasMic) VOICE_MODE_P2P else VOICE_MODE_RELAY,
                muted = !mHasMic,
                micAvailable = mHasMic,
                listenOnly = !mHasMic,
                notice = when {
                    mHasMic -> "正在尝试 P2P 直连"
                    mAllowMic -> "没有可用的麦克风，已进入只听模式"
                    else -> "未授予麦克风权限，已进入只听模式"
                }
            )
            mWs.send(WsRequests.TYPE_VOICE_JOIN, buildJsonObject { })
            if (mHasMic) {
                startP2p()
            } else {
                // 只听模式不走 P2P，直接声明中转以便接收他人语音
                mWs.send(WsRequests.TYPE_VOICE_MODE, buildJsonObject { put("mode", VOICE_MODE_RELAY) })
            }
        }
    }

    /** 关闭语音并释放音频资源 */
    fun stop(mNotifyServer: Boolean) {
        val mCurrent = mState.value
        if (!mCurrent.enabled && !mCurrent.connecting) {
            releaseAll()
            return
        }
        if (mNotifyServer && mCurrent.enabled && mWs.isConnected()) {
            mWs.send(WsRequests.TYPE_VOICE_LEAVE, buildJsonObject { })
        }
        releaseAll()
        mState.value = VoiceState()
    }

    fun toggleMute() {
        val mCurrent = mState.value
        if (!mCurrent.enabled) return
        if (!mCurrent.micAvailable) {
            mState.update { it.copy(notice = "当前是只听模式，没有可静音的麦克风") }
            return
        }
        val mNext = !mCurrent.muted
        if (mNext) mLastMicRms = 0f
        if (mCurrent.mode == VOICE_MODE_P2P) {
            mP2p?.setMuted(mNext)
        }
        mState.update { it.copy(muted = mNext, micLevel = if (mNext) 0f else it.micLevel) }
    }

    /** 手动切换到服务器中转 */
    fun switchToRelay() {
        switchToRelayInternal("已切换到服务器中转", true)
    }

    /** 中转模式下手动重试 P2P 直连 */
    fun switchToP2P() {
        val mCur = mState.value
        if (!mCur.enabled || mCur.mode == VOICE_MODE_P2P) return
        if (!mCur.micAvailable) {
            mState.update { it.copy(notice = "只听模式下无法发起 P2P，保持服务器中转") }
            return
        }
        stopRelayCapture()
        mRawLevels.clear()
        mState.update {
            it.copy(
                mode = VOICE_MODE_P2P,
                peerStatuses = emptyMap(),
                fallbackNotice = null,
                notice = "正在重新尝试 P2P 直连"
            )
        }
        mWs.send(WsRequests.TYPE_VOICE_MODE, buildJsonObject { put("mode", VOICE_MODE_P2P) })
        startP2p()
        if (currentRemoteIds().isNotEmpty()) armFallback(FALLBACK_P2P_MS)
    }

    /** 清空提示（界面消费后调用） */
    fun clearNotice() {
        mState.update { it.copy(notice = null) }
    }

    private suspend fun handleEvent(mEvent: WsEvent) {
        when (mEvent) {
            is WsEvent.Envelope -> {
                when (mEvent.envelope.type) {
                    WsEvents.VOICE_ROSTER -> {
                        val mRoster = SafeJson.decodeObject(mJson, VoiceRosterDto.serializer(), mEvent.envelope.payload)
                        if (mRoster != null) applyRoster(mRoster)
                    }
                    WsEvents.VOICE_SIGNAL -> {
                        if (!mState.value.enabled || mState.value.mode != VOICE_MODE_P2P) return
                        val mPayload = mEvent.envelope.payload
                        val mFrom = mPayload.long("from") ?: return
                        val mData = mPayload.obj("data") ?: return
                        mP2p?.handleSignal(mFrom, mData)
                    }
                    else -> Unit
                }
            }
            is WsEvent.Error -> {
                if (mState.value.enabled) mState.update { it.copy(error = mEvent.message) }
            }
            else -> Unit
        }
    }

    private fun applyRoster(mRoster: VoiceRosterDto) {
        if (!mState.value.enabled) return
        val mIds = mRoster.participants.map { it.userId }.toSet()
        // 自己已不在语音名单中（被移出房间/被踢/语音被服务端关闭）
        if (mSelfId > 0 && mSelfId !in mIds) {
            stop(mNotifyServer = false)
            mState.update { it.copy(notice = "已退出语音") }
            return
        }
        val mValidRemote = mIds - mSelfId
        mPlayers.keys.filter { it !in mValidRemote }.forEach { mId ->
            mPlayers.remove(mId)?.stop()
            mRawLevels.remove(mId)
        }
        mState.update { it.copy(participants = mRoster.participants) }
        val mCur = mState.value
        if (mCur.mode == VOICE_MODE_P2P && mCur.micAvailable) {
            val mRemoteIds = mRoster.participants.map { it.userId }.filter { it != mSelfId }
            mP2p?.onRoster(mRemoteIds)
            checkAllConnected()
            if (mRemoteIds.isNotEmpty()) {
                val mStatuses = mState.value.peerStatuses
                if (mRemoteIds.any { mStatuses[it] != WebRtcP2p.STATUS_CONNECTED }) {
                    armFallback(FALLBACK_P2P_MS)
                }
            }
        } else if (mCur.mode == VOICE_MODE_RELAY && mCur.micAvailable) {
            startRelayCapture()
        }
    }

    private fun handleFrame(mData: ByteArray) {
        if (!mState.value.enabled) return
        val mFrame = VoiceFrameCodec.parse(mData) ?: return
        val mSender = mState.value.participants.firstOrNull { it.slot == mFrame.slot } ?: return
        if (mSender.userId == mSelfId) return
        // 双方都为 P2P 时忽略中转帧，避免重复播放（与 Web 端一致）
        if (mState.value.mode == VOICE_MODE_P2P && mSender.mode == VOICE_MODE_P2P) return
        val mSamples = VoiceFrameCodec.bytesToShorts(mFrame.pcm)
        if (mSamples.isEmpty()) return
        val mPlayer = mPlayers.getOrPut(mSender.userId) {
            VoicePlayer().also { it.start() }
        }
        mPlayer.enqueue(mSamples)
        val mLevel = (VoiceFrameCodec.rmsLevel(mFrame.pcm) * 3f).coerceIn(0f, 1f)
        mRawLevels.merge(mSender.userId, mLevel) { mOld, mNew -> maxOf(mOld, mNew) }
    }

    private fun tickLevels() {
        val mCurrent = mState.value
        if (!mCurrent.enabled) return
        val mLevels = HashMap<Long, Float>()
        for (mKey in mRawLevels.keys.toList()) {
            val mValue = (mRawLevels[mKey] ?: 0f) * 0.72f
            if (mValue < 0.01f) {
                mRawLevels.remove(mKey)
            } else {
                mRawLevels[mKey] = mValue
                mLevels[mKey] = mValue
            }
        }
        val mMic = if (mCurrent.muted) 0f else (mLastMicRms * 0.72f).coerceIn(0f, 1f)
        if (mLastMicRms > 0f) mLastMicRms = mMic
        mState.update { it.copy(levels = mLevels, micLevel = mMic) }
    }

    // ============ P2P（WebRTC） ============

    private fun currentRemoteIds(): List<Long> =
        mState.value.participants.map { it.userId }.filter { it != mSelfId }

    private fun startP2p() {
        stopRelayCapture()
        val mPeer = WebRtcP2p(
            mContext = mContext,
            mSelfId = mSelfId,
            mScope = mScope,
            mIceServers = mIceServers,
            mSendSignal = { mTarget, mData ->
                if (mWs.isConnected()) {
                    mWs.send(WsRequests.TYPE_VOICE_SIGNAL, buildJsonObject {
                        put("target", JsonPrimitive(mTarget))
                        put("data", mData)
                    })
                }
            },
            mOnStatus = { mMap ->
                val mCur = mState.value
                if (mCur.enabled && mCur.mode == VOICE_MODE_P2P) {
                    mState.update { it.copy(peerStatuses = mMap) }
                    checkAllConnected()
                }
            },
            mOnLevel = { mId, mLevel ->
                mRawLevels.merge(mId, mLevel) { mOld, mNew -> maxOf(mOld, mNew) }
            },
            mOnMicLevel = { mLevel ->
                if (!mState.value.muted) {
                    mLastMicRms = maxOf(mLastMicRms * 0.6f, mLevel)
                }
            },
            mOnPeerFailed = {
                if (mState.value.enabled && mState.value.mode == VOICE_MODE_P2P) {
                    scheduleFallback(600)
                }
            }
        )
        mP2p = mPeer
        mPeer.start()
        mPeer.setMuted(mState.value.muted)
        val mRemoteIds = currentRemoteIds()
        if (mRemoteIds.isNotEmpty()) {
            mPeer.onRoster(mRemoteIds)
            armFallback(FALLBACK_P2P_MS)
        }
    }

    private fun checkAllConnected() {
        val mIds = currentRemoteIds()
        if (mIds.isEmpty()) return
        val mStatuses = mState.value.peerStatuses
        if (mIds.all { mStatuses[it] == WebRtcP2p.STATUS_CONNECTED }) {
            mFallbackJob?.cancel()
            mFallbackJob = null
            if (mState.value.fallbackNotice != null) {
                mState.update { it.copy(fallbackNotice = null) }
            }
        }
    }

    private fun armFallback(mDelayMs: Long) {
        mFallbackJob?.cancel()
        if (!mState.value.enabled || mState.value.mode != VOICE_MODE_P2P) return
        mFallbackJob = mScope.launch {
            delay(mDelayMs)
            val mCur = mState.value
            if (!mCur.enabled || mCur.mode != VOICE_MODE_P2P) return@launch
            val mIds = currentRemoteIds()
            if (mIds.isEmpty()) return@launch
            val mStatuses = mCur.peerStatuses
            if (mIds.all { mStatuses[it] == WebRtcP2p.STATUS_CONNECTED }) return@launch
            switchToRelayInternal("P2P 直连未建立，已自动切换服务器中转", true)
        }
    }

    private fun scheduleFallback(mDelayMs: Long) {
        mFallbackJob?.cancel()
        if (!mState.value.enabled || mState.value.mode != VOICE_MODE_P2P) return
        mFallbackJob = mScope.launch {
            delay(mDelayMs)
            val mCur = mState.value
            if (!mCur.enabled || mCur.mode != VOICE_MODE_P2P) return@launch
            val mIds = currentRemoteIds()
            if (mIds.isEmpty()) return@launch
            val mStatuses = mCur.peerStatuses
            if (mIds.all { mStatuses[it] == WebRtcP2p.STATUS_CONNECTED }) return@launch
            switchToRelayInternal("P2P 链路不稳定，已切换服务器中转", true)
        }
    }

    private fun switchToRelayInternal(mMessage: String, mShowNotice: Boolean) {
        val mCur = mState.value
        if (!mCur.enabled || mCur.mode == VOICE_MODE_RELAY) return
        mFallbackJob?.cancel()
        mFallbackJob = null
        mP2p?.stop()
        mP2p = null
        mRawLevels.clear()
        mState.update {
            it.copy(
                mode = VOICE_MODE_RELAY,
                peerStatuses = emptyMap(),
                fallbackNotice = mMessage.takeIf { mShowNotice },
                notice = if (mShowNotice) mMessage else it.notice
            )
        }
        if (mWs.isConnected()) {
            mWs.send(WsRequests.TYPE_VOICE_MODE, buildJsonObject { put("mode", VOICE_MODE_RELAY) })
        }
        startRelayCapture()
    }

    // ============ 服务器中转（WS PCM） ============

    private fun startRelayCapture() {
        if (mCaptureJob != null) return
        val mCur = mState.value
        if (!mCur.micAvailable) return
        val mRecord = mAudioRecord ?: createRecorder()
        if (mRecord == null) {
            mState.update {
                it.copy(
                    micAvailable = false,
                    listenOnly = true,
                    muted = true,
                    notice = "没有可用的麦克风，已进入只听模式"
                )
            }
            return
        }
        mAudioRecord = mRecord
        mCaptureJob = mScope.launch(Dispatchers.IO) { captureLoop(mRecord) }
    }

    private fun stopRelayCapture() {
        val mJob = mCaptureJob
        val mRecord = mAudioRecord
        mCaptureJob = null
        mAudioRecord = null
        if (mRecord != null) {
            runCatching { mRecord.stop() }
            if (mJob == null) {
                runCatching { mRecord.release() }
            }
        }
        mJob?.cancel()
    }

    @SuppressLint("MissingPermission")
    private fun captureLoop(mRecord: AudioRecord) {
        val mBuffer = ShortArray(VoiceFrameCodec.FRAME_SAMPLES)
        var mSeq = 0L
        try {
            mRecord.startRecording()
            while (mState.value.enabled && mRecord === mAudioRecord) {
                val mRead = mRecord.read(mBuffer, 0, mBuffer.size)
                if (mRead <= 0) {
                    if (mRead < 0) break
                    continue
                }
                val mBytes = VoiceFrameCodec.shortsToBytes(mBuffer, mRead)
                val mLevel = (VoiceFrameCodec.rmsLevel(mBytes) * 3f).coerceIn(0f, 1f)
                mLastMicRms = maxOf(mLastMicRms * 0.6f, mLevel)
                val mCur = mState.value
                if (mCur.muted || mCur.mode != VOICE_MODE_RELAY) continue
                val mFrame = VoiceFrameCodec.build(mSeq++, mBytes)
                mWs.sendBinary(mFrame)
            }
        } catch (t: Throwable) {
            LogUtil.w("语音采集异常: ${t.message}")
        } finally {
            runCatching { mRecord.stop() }
            runCatching { mRecord.release() }
            if (mAudioRecord === mRecord) mAudioRecord = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(): AudioRecord? {
        val mSources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )
        for (mSource in mSources) {
            try {
                val mMin = AudioRecord.getMinBufferSize(
                    VoiceFrameCodec.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                val mBuf = maxOf(mMin, VoiceFrameCodec.FRAME_BYTES * 4)
                val mRecord = AudioRecord(
                    mSource,
                    VoiceFrameCodec.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    mBuf
                )
                if (mRecord.state == AudioRecord.STATE_INITIALIZED) return mRecord
                runCatching { mRecord.release() }
            } catch (t: Throwable) {
                LogUtil.w("创建 AudioRecord 失败($mSource): ${t.message}")
            }
        }
        return null
    }

    private fun applyAudioRouting() {
        try {
            val mAudioManager = mContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            mAudioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            mAudioManager.isSpeakerphoneOn = true
            mRoutingApplied = true
        } catch (t: Throwable) {
            LogUtil.w("语音音频路由设置失败: ${t.message}")
        }
    }

    private fun restoreAudioRouting() {
        if (!mRoutingApplied) return
        try {
            val mAudioManager = mContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            mAudioManager.mode = AudioManager.MODE_NORMAL
            mAudioManager.isSpeakerphoneOn = false
        } catch (t: Throwable) {
            LogUtil.w("语音音频路由恢复失败: ${t.message}")
        }
        mRoutingApplied = false
    }

    private fun releaseAll() {
        mFallbackJob?.cancel()
        mFallbackJob = null
        mP2p?.stop()
        mP2p = null
        stopRelayCapture()
        mPlayers.values.forEach { it.stop() }
        mPlayers.clear()
        mRawLevels.clear()
        mLastMicRms = 0f
        restoreAudioRouting()
    }

    companion object {
        private const val LEVEL_TICK_MS = 110L
        private const val FALLBACK_P2P_MS = 8500L
    }
}
