package top.wenmo.arena.network.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.wenmo.arena.common.LogUtil
import top.wenmo.arena.network.SafeJson
import top.wenmo.arena.network.VoiceParticipantDto
import top.wenmo.arena.network.VoiceRosterDto
import top.wenmo.arena.network.WsClient
import top.wenmo.arena.network.WsConnectionState
import top.wenmo.arena.network.WsEvent
import top.wenmo.arena.network.WsEvents
import top.wenmo.arena.network.WsRequests
import java.util.concurrent.ConcurrentHashMap

/** 语音界面状态 */
data class VoiceState(
    val enabled: Boolean = false,
    val connecting: Boolean = false,
    val participants: List<VoiceParticipantDto> = emptyList(),
    val levels: Map<Long, Float> = emptyMap(),
    val micLevel: Float = 0f,
    val muted: Boolean = false,
    val micAvailable: Boolean = false,
    val listenOnly: Boolean = false,
    val notice: String? = null,
    val error: String? = null
)

/**
 * 联机语音引擎：走服务端 WebSocket PCM 中转（docs/VOICE.md 第 4/5 节），
 * 不依赖 WebRTC，与 Web 端可互通（Web 端 P2P 超时后同样会降级到中转）。
 *
 * 采集 16 kHz mono PCM16、20ms 一帧（320 采样），加 10 字节头后走二进制帧发送；
 * 接收端按 slot 匹配发言人，经 [VoicePlayer] 抖动缓冲播放。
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

    /** 开启语音；allowMic=false 时进入只听模式（仍可收听他人中转语音） */
    @SuppressLint("MissingPermission")
    fun start(mAllowMic: Boolean) {
        val mCurrent = mState.value
        if (mCurrent.enabled || mCurrent.connecting) return
        mState.value = VoiceState(connecting = true)
        applyAudioRouting()

        var mRecord: AudioRecord? = null
        if (mAllowMic) {
            mRecord = createRecorder()
        }
        val mHasMic = mRecord != null
        mAudioRecord = mRecord
        val mNotice = when {
            mHasMic -> null
            mAllowMic -> "没有可用的麦克风，已进入只听模式"
            else -> "未授予麦克风权限，已进入只听模式"
        }

        mState.value = VoiceState(
            enabled = true,
            connecting = false,
            muted = !mHasMic,
            micAvailable = mHasMic,
            listenOnly = !mHasMic,
            notice = mNotice
        )
        // 服务端默认模式为 p2p，本端固定中转；先加入再声明模式，服务端会广播 roster
        mWs.send(WsRequests.TYPE_VOICE_JOIN, buildJsonObject { })
        mWs.send(WsRequests.TYPE_VOICE_MODE, buildJsonObject {
            put("mode", "relay")
        })
        if (mHasMic) {
            mCaptureJob = mScope.launch(kotlinx.coroutines.Dispatchers.IO) { captureLoop(mRecord!!) }
        }
    }

    /** 关闭语音并释放音频资源 */
    fun stop(mNotifyServer: Boolean) {
        val mCurrent = mState.value
        if (!mCurrent.enabled && !mCurrent.connecting) {
            releaseAudio()
            return
        }
        if (mNotifyServer && mCurrent.enabled && mWs.isConnected()) {
            mWs.send(WsRequests.TYPE_VOICE_LEAVE, buildJsonObject { })
        }
        releaseAudio()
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
        mState.update { it.copy(muted = mNext, micLevel = if (mNext) 0f else it.micLevel) }
    }

    /** 清空提示（界面消费后调用） */
    fun clearNotice() {
        mState.update { it.copy(notice = null) }
    }

    private suspend fun handleEvent(mEvent: WsEvent) {
        when (mEvent) {
            is WsEvent.Envelope -> {
                if (mEvent.envelope.type == WsEvents.VOICE_ROSTER) {
                    val mRoster = SafeJson.decodeObject(mJson, VoiceRosterDto.serializer(), mEvent.envelope.payload)
                    if (mRoster != null) applyRoster(mRoster)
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
    }

    private fun handleFrame(mData: ByteArray) {
        if (!mState.value.enabled) return
        val mFrame = VoiceFrameCodec.parse(mData) ?: return
        val mSender = mState.value.participants.firstOrNull { it.slot == mFrame.slot } ?: return
        if (mSender.userId == mSelfId) return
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
        val mNow = System.currentTimeMillis()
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

    @SuppressLint("MissingPermission")
    private fun captureLoop(mRecord: AudioRecord) {
        val mBuffer = ShortArray(VoiceFrameCodec.FRAME_SAMPLES)
        val mPcm = ByteArray(VoiceFrameCodec.FRAME_BYTES)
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
                if (mState.value.muted) continue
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

    private fun releaseAudio() {
        mState.value = mState.value.copy(enabled = false, connecting = false)
        mCaptureJob?.cancel()
        mCaptureJob = null
        mAudioRecord?.let { mRecord ->
            runCatching { mRecord.stop() }
        }
        mPlayers.values.forEach { it.stop() }
        mPlayers.clear()
        mRawLevels.clear()
        mLastMicRms = 0f
        restoreAudioRouting()
    }

    companion object {
        private const val LEVEL_TICK_MS = 110L
    }
}
