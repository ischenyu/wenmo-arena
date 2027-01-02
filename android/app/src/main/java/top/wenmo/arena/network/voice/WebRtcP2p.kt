package top.wenmo.arena.network.voice

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import top.wenmo.arena.common.LogUtil
import top.wenmo.arena.network.dto.IceServerDto
import top.wenmo.arena.network.SafeJson.obj
import top.wenmo.arena.network.SafeJson.str
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.sqrt

/**
 * WebRTC P2P 语音（对照 docs/VOICE.md 第 3 节与 Web 端 stores/voice.ts）：
 * - 双方都预建 RTCPeerConnection；userId 较小的一方发起 offer，避免 glare；
 * - 信令经现有 WebSocket：voice_signal { target, data: { kind: offer|answer|ice, sdp|candidate } }；
 * - 远端音频由 WebRTC 音频设备模块自动播放，本地麦克风走 JavaAudioDeviceModule 采集（带回声消除/降噪）；
 * - 连接失败/超时由 [VoiceEngine] 统一自动降级到服务器 PCM 中转。
 */
class WebRtcP2p(
    private val mContext: Context,
    private val mSelfId: Long,
    private val mScope: CoroutineScope,
    private val mIceServers: List<IceServerDto>,
    private val mSendSignal: (mTarget: Long, mData: JsonObject) -> Unit,
    private val mOnStatus: (Map<Long, String>) -> Unit,
    private val mOnLevel: (mUserId: Long, mLevel: Float) -> Unit,
    private val mOnMicLevel: (Float) -> Unit,
    private val mOnPeerFailed: () -> Unit
) {

    private class Peer(val userId: Long, val pc: PeerConnection) {
        val pending = mutableListOf<IceCandidate>()
        @Volatile
        var remoteSet = false

        @Volatile
        var status = STATUS_NEW
    }

    private var mFactory: PeerConnectionFactory? = null
    private var mAdm: JavaAudioDeviceModule? = null
    private var mAudioSource: AudioSource? = null
    private var mAudioTrack: AudioTrack? = null
    private val mPeers = ConcurrentHashMap<Long, Peer>()
    private val mStatuses = ConcurrentHashMap<Long, String>()
    private var mStatsJob: Job? = null
    @Volatile
    private var mStopped = false

    /** 初始化 WebRTC 工厂与本地音频轨；失败时回调 [mOnPeerFailed] 让外层切换中转 */
    fun start() {
        if (mFactory != null || mStopped) return
        try {
            PeerConnectionFactory.initialize(
                PeerConnectionFactory.InitializationOptions.builder(mContext.applicationContext)
                    .createInitializationOptions()
            )
            val mDeviceModule = JavaAudioDeviceModule.builder(mContext.applicationContext)
                .setUseHardwareAcousticEchoCanceler(true)
                .setUseHardwareNoiseSuppressor(true)
                .setSamplesReadyCallback { mSamples ->
                    runCatching {
                        val mData = mSamples.data
                        if (mData.size >= 2) {
                            var mSum = 0.0
                            var mCount = 0
                            var mIdx = 0
                            while (mIdx + 1 < mData.size) {
                                val mLo = mData[mIdx].toInt() and 0xFF
                                val mHi = mData[mIdx + 1].toInt()
                                val mSample = ((mHi shl 8) or mLo).toShort().toFloat()
                                val mNorm = mSample / 32768f
                                mSum += (mNorm * mNorm).toDouble()
                                mCount++
                                mIdx += 2
                            }
                            if (mCount > 0) {
                                mOnMicLevel((sqrt(mSum / mCount).toFloat() * 3f).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
                .createAudioDeviceModule()
            mAdm = mDeviceModule
            val mPcFactory = PeerConnectionFactory.builder()
                .setAudioDeviceModule(mDeviceModule)
                .createPeerConnectionFactory()
            mFactory = mPcFactory
            val mSource = mPcFactory.createAudioSource(MediaConstraints())
            mAudioSource = mSource
            mAudioTrack = mPcFactory.createAudioTrack("wenmo_audio0", mSource)
        } catch (t: Throwable) {
            LogUtil.w("WebRTC 初始化失败: ${t.message}")
            stop()
            mScope.launch { mOnPeerFailed() }
            return
        }
        mStatsJob = mScope.launch(Dispatchers.Default) {
            while (isActive && !mStopped) {
                delay(350)
                pollStats()
            }
        }
    }

    /** 语音名单变化时：清理已离开的对端，并为新成员建立连接 */
    fun onRoster(mRemoteIds: List<Long>) {
        if (mStopped || mFactory == null) return
        val mValid = mRemoteIds.toSet()
        for (mId in mPeers.keys.toList()) {
            if (mId !in mValid) closePeer(mId)
        }
        for (mId in mRemoteIds) {
            if (mPeers.containsKey(mId)) continue
            createPeer(mId, mSelfId < mId)
        }
    }

    fun setMuted(mMuted: Boolean) {
        runCatching { mAudioTrack?.setEnabled(!mMuted) }
    }

    fun handleSignal(mFrom: Long, mData: JsonObject) {
        if (mStopped || mFactory == null) return
        val mKind = mData.str("kind") ?: return
        val mPeer = mPeers[mFrom] ?: createPeer(mFrom, false) ?: return
        when (mKind) {
            "offer" -> {
                val mSdp = mData.obj("sdp")?.str("sdp") ?: return
                if (mPeer.remoteSet) return
                val mDesc = SessionDescription(SessionDescription.Type.OFFER, mSdp)
                mPeer.pc.setRemoteDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        mPeer.remoteSet = true
                        flushCandidates(mPeer)
                        mPeer.pc.createAnswer(object : SimpleSdpObserver() {
                            override fun onCreateSuccess(mAnswer: SessionDescription?) {
                                if (mAnswer == null) return
                                mPeer.pc.setLocalDescription(object : SimpleSdpObserver() {
                                    override fun onSetSuccess() {
                                        sendSdp(mFrom, TYPE_ANSWER, mAnswer)
                                    }

                                    override fun onCreateFailure(mError: String?) {
                                        onPeerError(mPeer)
                                    }

                                    override fun onSetFailure(mError: String?) {
                                        onPeerError(mPeer)
                                    }
                                }, mAnswer)
                            }

                            override fun onCreateFailure(mError: String?) {
                                onPeerError(mPeer)
                            }
                        }, MediaConstraints())
                    }

                    override fun onSetFailure(mError: String?) {
                        onPeerError(mPeer)
                    }
                }, mDesc)
            }
            "answer" -> {
                val mSdp = mData.obj("sdp")?.str("sdp") ?: return
                if (mPeer.remoteSet) return
                val mDesc = SessionDescription(SessionDescription.Type.ANSWER, mSdp)
                mPeer.pc.setRemoteDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        mPeer.remoteSet = true
                        flushCandidates(mPeer)
                    }

                    override fun onSetFailure(mError: String?) {
                        onPeerError(mPeer)
                    }
                }, mDesc)
            }
            "ice" -> {
                val mCand = mData.obj("candidate") ?: return
                val mCandText = mCand.str("candidate") ?: return
                if (mCandText.isBlank()) return
                val mMid = mCand.str("sdpMid") ?: "0"
                val mLine = mCand.str("sdpMLineIndex")?.toIntOrNull() ?: 0
                val mCandidate = IceCandidate(mMid, mLine, mCandText)
                if (mPeer.remoteSet) {
                    runCatching { mPeer.pc.addIceCandidate(mCandidate) }
                } else {
                    synchronized(mPeer.pending) { mPeer.pending.add(mCandidate) }
                }
            }
        }
    }

    fun stop() {
        mStopped = true
        mStatsJob?.cancel()
        mStatsJob = null
        for (mId in mPeers.keys.toList()) closePeer(mId, mEmit = false)
        mPeers.clear()
        mStatuses.clear()
        runCatching { mAudioTrack?.dispose() }
        mAudioTrack = null
        runCatching { mAudioSource?.dispose() }
        mAudioSource = null
        runCatching { mFactory?.dispose() }
        mFactory = null
        runCatching { mAdm?.release() }
        mAdm = null
    }

    private fun createPeer(mUserId: Long, mInitiate: Boolean): Peer? {
        val mPcFactory = mFactory ?: return null
        val mPc = try {
            mPcFactory.createPeerConnection(
                PeerConnection.RTCConfiguration(buildIceServers()),
                PeerObserver(mUserId)
            )
        } catch (t: Throwable) {
            LogUtil.w("创建 PeerConnection 失败: ${t.message}")
            null
        }
        if (mPc == null) {
            mScope.launch { mOnPeerFailed() }
            return null
        }
        val mPeer = Peer(mUserId, mPc)
        mAudioTrack?.let { mPc.addTrack(it, listOf("wenmo-audio")) }
        mPeers[mUserId] = mPeer
        updateStatus(mUserId, STATUS_NEW)
        if (mInitiate) makeOffer(mPeer)
        return mPeer
    }

    private fun makeOffer(mPeer: Peer) {
        val mConstraints = MediaConstraints().apply {
            mandatory.add(MediaConstraints.KeyValuePair("OfferToReceiveAudio", "true"))
        }
        updateStatus(mPeer.userId, STATUS_CONNECTING)
        mPeer.pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(mSdp: SessionDescription?) {
                if (mSdp == null) return
                mPeer.pc.setLocalDescription(object : SimpleSdpObserver() {
                    override fun onSetSuccess() {
                        sendSdp(mPeer.userId, TYPE_OFFER, mSdp)
                    }

                    override fun onCreateFailure(mError: String?) {
                        onPeerError(mPeer)
                    }

                    override fun onSetFailure(mError: String?) {
                        onPeerError(mPeer)
                    }
                }, mSdp)
            }

            override fun onCreateFailure(mError: String?) {
                onPeerError(mPeer)
            }
        }, mConstraints)
    }

    private fun sendSdp(mTarget: Long, mType: String, mSdp: SessionDescription) {
        val mData = buildJsonObject {
            put("kind", JsonPrimitive(mType))
            put("sdp", buildJsonObject {
                put("type", JsonPrimitive(mType))
                put("sdp", JsonPrimitive(mSdp.description))
            })
        }
        mSendSignal(mTarget, mData)
    }

    private fun flushCandidates(mPeer: Peer) {
        val mList = synchronized(mPeer.pending) {
            val mCopy = mPeer.pending.toList()
            mPeer.pending.clear()
            mCopy
        }
        for (mCandidate in mList) {
            runCatching { mPeer.pc.addIceCandidate(mCandidate) }
        }
    }

    private fun buildIceServers(): List<PeerConnection.IceServer> {
        val mList = ArrayList<PeerConnection.IceServer>()
        for (mServer in mIceServers) {
            if (mServer.urls.isEmpty()) continue
            runCatching {
                val mBuilder = PeerConnection.IceServer.builder(mServer.urls)
                if (!mServer.username.isNullOrEmpty()) mBuilder.setUsername(mServer.username)
                if (!mServer.credential.isNullOrEmpty()) mBuilder.setPassword(mServer.credential)
                mList.add(mBuilder.createIceServer())
            }
        }
        if (mList.isEmpty()) {
            runCatching {
                mList.add(
                    PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
                )
            }
        }
        return mList
    }

    private fun onPeerError(mPeer: Peer) {
        updateStatus(mPeer.userId, STATUS_FAILED)
        mScope.launch { mOnPeerFailed() }
    }

    private fun updateStatus(mUserId: Long, mStatus: String) {
        val mPeer = mPeers[mUserId]
        if (mPeer != null) mPeer.status = mStatus
        if (mStatus == STATUS_NEW && mStatuses[mUserId] == null) {
            mStatuses[mUserId] = mStatus
        } else if (mStatuses[mUserId] != mStatus) {
            mStatuses[mUserId] = mStatus
        }
        emitStatus()
    }

    private fun emitStatus() {
        val mSnapshot = mStatuses.toMap()
        mScope.launch { mOnStatus(mSnapshot) }
    }

    private fun closePeer(mUserId: Long, mEmit: Boolean = true) {
        val mPeer = mPeers.remove(mUserId) ?: return
        runCatching { mPeer.pc.close() }
        runCatching { mPeer.pc.dispose() }
        mStatuses.remove(mUserId)
        if (mEmit) emitStatus()
    }

    private fun pollStats() {
        for ((mId, mPeer) in mPeers) {
            if (mPeer.status != STATUS_CONNECTED) continue
            runCatching {
                mPeer.pc.getStats { mReport ->
                    runCatching {
                        var mBest = 0f
                        for (mStat in mReport.statsMap.values) {
                            if (mStat.type != "inbound-rtp") continue
                            val mMembers = mStat.members
                            val mKind = mMembers["kind"] ?: mMembers["mediaType"]
                            if (mKind != null && mKind.toString() != "audio") continue
                            val mRaw = mMembers["audioLevel"]
                            val mLevel = if (mRaw is Number) mRaw.toFloat() else 0f
                            if (mLevel > mBest) mBest = mLevel
                        }
                        if (mBest > 0.001f) {
                            mScope.launch {
                                mOnLevel(mId, (mBest * 3f).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
        }
    }

    private inner class PeerObserver(private val mUserId: Long) : PeerConnection.Observer {
        override fun onSignalingChange(mNewState: PeerConnection.SignalingState) = Unit

        override fun onIceConnectionChange(mNewState: PeerConnection.IceConnectionState) = Unit

        override fun onIceConnectionReceivingChange(mReceiving: Boolean) = Unit

        override fun onIceGatheringChange(mNewState: PeerConnection.IceGatheringState) = Unit

        override fun onIceCandidate(mCandidate: IceCandidate) {
            if (mCandidate.sdp.isNullOrBlank()) return
            val mCandJson = buildJsonObject {
                put("candidate", JsonPrimitive(mCandidate.sdp))
                put("sdpMid", JsonPrimitive(mCandidate.sdpMid ?: "0"))
                put("sdpMLineIndex", JsonPrimitive(mCandidate.sdpMLineIndex))
            }
            val mData = buildJsonObject {
                put("kind", JsonPrimitive("ice"))
                put("candidate", mCandJson)
            }
            mSendSignal(mUserId, mData)
        }

        override fun onIceCandidatesRemoved(mCandidates: Array<IceCandidate>) = Unit

        override fun onAddStream(mStream: MediaStream) = Unit

        override fun onRemoveStream(mStream: MediaStream) = Unit

        override fun onDataChannel(mChannel: DataChannel) = Unit

        override fun onRenegotiationNeeded() = Unit

        override fun onConnectionChange(mNewState: PeerConnection.PeerConnectionState) {
            when (mNewState) {
                PeerConnection.PeerConnectionState.CONNECTED -> updateStatus(mUserId, STATUS_CONNECTED)
                PeerConnection.PeerConnectionState.CONNECTING -> updateStatus(mUserId, STATUS_CONNECTING)
                PeerConnection.PeerConnectionState.FAILED -> {
                    updateStatus(mUserId, STATUS_FAILED)
                    mScope.launch { mOnPeerFailed() }
                }
                PeerConnection.PeerConnectionState.DISCONNECTED -> {
                    updateStatus(mUserId, STATUS_CONNECTING)
                    mScope.launch {
                        delay(DISCONNECT_FALLBACK_MS)
                        val mPeer = mPeers[mUserId]
                        if (!mStopped && mPeer != null && mPeer.status != STATUS_CONNECTED) {
                            mOnPeerFailed()
                        }
                    }
                }
                else -> Unit
            }
        }
    }

    /** 仅覆盖关心回调的 SdpObserver，减少样板代码 */
    private abstract class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(mSdp: SessionDescription?) = Unit
        override fun onSetSuccess() = Unit
        override fun onCreateFailure(mError: String?) = Unit
        override fun onSetFailure(mError: String?) = Unit
    }

    companion object {
        const val STATUS_NEW = "new"
        const val STATUS_CONNECTING = "connecting"
        const val STATUS_CONNECTED = "connected"
        const val STATUS_FAILED = "failed"
        private const val TYPE_OFFER = "offer"
        private const val TYPE_ANSWER = "answer"
        private const val DISCONNECT_FALLBACK_MS = 2500L
    }
}
