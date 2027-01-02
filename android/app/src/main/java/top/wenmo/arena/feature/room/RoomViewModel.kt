package top.wenmo.arena.feature.room

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.network.AnswerAckView
import top.wenmo.arena.network.ChatMsgView
import top.wenmo.arena.network.ConnectedView
import top.wenmo.arena.network.GameOverView
import top.wenmo.arena.network.GameView
import top.wenmo.arena.network.MODE_EXTREME
import top.wenmo.arena.network.MODE_STANDARD
import top.wenmo.arena.network.PlayerScoreView
import top.wenmo.arena.network.QuestionView
import top.wenmo.arena.network.RevealView
import top.wenmo.arena.network.RoomSnapshot
import top.wenmo.arena.network.RoomSummary
import top.wenmo.arena.network.SafeJson.decodeList
import top.wenmo.arena.network.SafeJson.decodeObject
import top.wenmo.arena.network.SafeJson.obj
import top.wenmo.arena.network.WsClient
import top.wenmo.arena.network.WsEvent
import top.wenmo.arena.network.WsEvents
import top.wenmo.arena.network.WsRequests
import top.wenmo.arena.network.dto.SubjectDto
import top.wenmo.arena.network.voice.VoiceEngine
import top.wenmo.arena.network.voice.VoiceState
import top.wenmo.arena.notify.RoomNotifier

/** 房间阶段 */
enum class RoomStage { BROWSE, LOBBY, PLAYING, RESULTS }

/** 房间页状态：入口 → 等待大厅 → 对局 → 结算 */
data class RoomUiState(
    val stage: RoomStage = RoomStage.BROWSE,
    // 入口
    val roomList: List<RoomSummary> = emptyList(),
    val joinCode: String = "",
    // 创建配置
    val cfgMaxPlayers: Int = 4,
    val cfgRounds: Int = 8,
    val cfgSeconds: Int = 20,
    val cfgSubject: String = "chinese",
    val cfgMaxLevel: Int = 0,
    val cfgDifficulty: Set<Int> = emptySet(),
    val cfgMode: String = MODE_STANDARD,
    val cfgDurationMinutes: Int = 5,
    val subjects: List<SubjectDto> = emptyList(),
    val levels: List<Pair<Int, String>> = emptyList(),
    // 大厅 / 对局
    val room: RoomSnapshot? = null,
    val game: GameView? = null,
    val gameOver: GameOverView? = null,
    // 本题作答状态
    val myAnswered: Boolean = false,
    val selectedOption: Int = -1,
    // 聊天
    val chat: List<ChatMsgView> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

/** 房间 ViewModel：消费 WsClient 全量事件，维护房间状态机、服务端权威判分与联机语音 */
class RoomViewModel(
    private val mWs: WsClient = ServiceLocator.wsClient,
    private val mApi: top.wenmo.arena.network.WenmoApi = ServiceLocator.api
) : ViewModel() {

    private val mJson = ServiceLocator.json

    private val mState = MutableStateFlow(RoomUiState())
    val state: StateFlow<RoomUiState> = mState.asStateFlow()

    private val mToast = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toast: SharedFlow<String> = mToast.asSharedFlow()

    /** 联机语音（WS 中转 PCM） */
    val voice: VoiceEngine = VoiceEngine(mWs, ServiceLocator.appContext, mJson, viewModelScope)
    val voiceState: StateFlow<VoiceState> = voice.state

    init {
        viewModelScope.launch {
            mWs.connect(ServiceLocator.appScope)
            mWs.events.collect { handleEvent(it) }
        }
        refreshSubjects()
    }

    fun serverNow(): Long = mWs.serverNow()

    override fun onCleared() {
        voice.stop(mNotifyServer = false)
        RoomNotifier.clear()
        super.onCleared()
    }

    private fun refreshSubjects() {
        viewModelScope.launch {
            try {
                val mItems = mApi.getSubjects().items
                mState.update {
                    it.copy(
                        subjects = mItems,
                        cfgSubject = it.cfgSubject.ifBlank { mItems.firstOrNull()?.code ?: "chinese" },
                        levels = mItems.firstOrNull()?.levels?.mapNotNull { l ->
                            l.rank?.let { r -> r to (l.name ?: "L$r") }
                        } ?: emptyList()
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    // ============ 事件处理 ============

    private suspend fun handleEvent(mEvent: WsEvent) {
        when (mEvent) {
            is WsEvent.Error -> mToast.emit(mEvent.message)
            is WsEvent.Toast -> if (mEvent.message.isNotBlank()) mToast.emit(mEvent.message)
            is WsEvent.DuplicateLogin -> mToast.emit(mEvent.reason)
            is WsEvent.Envelope -> handleEnvelope(mEvent.envelope)
        }
    }

    /**
     * 下行消息统一入口：所有解码都走 SafeJson，单条消息字段异常只丢弃本条，绝不让整页崩溃。
     */
    private suspend fun handleEnvelope(mEnvelope: top.wenmo.arena.network.WsEnvelope) {
        val mPayload = mEnvelope.payload
        try {
            when (mEnvelope.type) {
                WsEvents.ROOM_STATE -> {
                    val mRoomElement = mPayload?.get("room")
                    if (mRoomElement == null || mRoomElement is JsonNull) {
                        // {room: null} 表示已不在房间（离开/被踢/断线清理）
                        mState.update {
                            it.copy(
                                stage = RoomStage.BROWSE,
                                room = null,
                                game = null,
                                gameOver = null,
                                chat = emptyList(),
                                myAnswered = false,
                                selectedOption = -1
                            )
                        }
                        voice.stop(mNotifyServer = false)
                        RoomNotifier.clear()
                    } else {
                        val mRoom = decodeObject(mJson, RoomSnapshot.serializer(), mRoomElement)
                        if (mRoom != null) applyRoom(mRoom)
                    }
                }
                WsEvents.ROOM_LIST_DATA -> {
                    val mRooms = decodeList(
                        mJson,
                        RoomSummary.serializer(),
                        mPayload?.get("rooms")
                    )
                    mState.update { it.copy(roomList = mRooms) }
                }
                WsEvents.GAME_START -> {
                    val mGame = decodeObject(mJson, GameView.serializer(), mPayload?.obj("game"))
                    if (mGame != null) {
                        mState.update {
                            it.copy(
                                stage = RoomStage.PLAYING,
                                game = mGame,
                                myAnswered = false,
                                selectedOption = -1,
                                gameOver = null
                            )
                        }
                        RoomNotifier.notifyGameStart(mState.value.room?.code.orEmpty())
                    }
                }
                WsEvents.QUESTION -> {
                    val mQuestion = decodeObject(mJson, QuestionView.serializer(), mPayload?.obj("question"))
                    if (mQuestion != null) {
                        mState.update { mS ->
                            val mGame = (mS.game ?: GameView()).copy(
                                phase = "question",
                                question = mQuestion,
                                index = mQuestion.index,
                                total = mQuestion.total,
                                deadline = mQuestion.deadline,
                                myAnswer = null,
                                reveal = null
                            )
                            mS.copy(
                                stage = RoomStage.PLAYING,
                                game = mGame,
                                myAnswered = false,
                                selectedOption = -1
                            )
                        }
                        RoomNotifier.notifyQuestion(
                            mCode = mState.value.room?.code.orEmpty(),
                            mIndex = mQuestion.index,
                            mTotal = mQuestion.total
                        )
                    }
                }
                WsEvents.ANSWER_ACK -> {
                    val mAck = decodeObject(mJson, AnswerAckView.serializer(), mPayload as? JsonObject)
                    if (mAck != null && !mAck.accepted) {
                        mToast.emit("作答未生效，可能已超时")
                    } else {
                        mState.update { it.copy(myAnswered = true) }
                        mToast.emit("已提交，等待其他玩家")
                    }
                }
                WsEvents.ANSWER_STATUS -> {
                    val mIds = decodeList(mJson, Int.serializer(), mPayload?.get("answeredIds"))
                    mState.update { mS -> mS.copy(game = mS.game?.copy(answeredIds = mIds)) }
                }
                WsEvents.QUESTION_RESULT -> {
                    val mReveal = decodeObject(mJson, RevealView.serializer(), mPayload?.obj("reveal"))
                    val mScores = decodeList(mJson, PlayerScoreView.serializer(), mPayload?.get("scores"))
                    if (mReveal != null) {
                        mState.update { mS ->
                            val mGame = mS.game?.copy(
                                phase = "reveal",
                                reveal = mReveal,
                                scores = if (mScores.isNotEmpty()) mScores else mS.game.scores
                            )
                            mS.copy(game = mGame)
                        }
                    }
                }
                WsEvents.GAME_OVER -> {
                    val mOver = decodeObject(mJson, GameOverView.serializer(), mPayload as? JsonObject)
                    if (mOver != null) {
                        mState.update { it.copy(stage = RoomStage.RESULTS, gameOver = mOver) }
                        RoomNotifier.notifyGameOver(mState.value.room?.code.orEmpty())
                    }
                }
                WsEvents.CHAT_MESSAGE -> {
                    val mMsg = decodeObject(mJson, ChatMsgView.serializer(), mPayload as? JsonObject)
                    if (mMsg != null) {
                        mState.update { mS -> mS.copy(chat = (mS.chat + mMsg).takeLast(100)) }
                        if (!mMsg.system) {
                            RoomNotifier.notifyChat(
                                mCode = mState.value.room?.code.orEmpty(),
                                mSender = mMsg.nickname.ifBlank { "玩家" },
                                mContent = mMsg.content
                            )
                        }
                    }
                }
                WsEvents.CONNECTED -> {
                    val mConnected = decodeObject(mJson, ConnectedView.serializer(), mPayload as? JsonObject)
                    mWs.updateServerClock(mConnected?.serverNow)
                }
                WsEvents.MODE_RESULT -> { /* 由 ModeChannel 处理 */ }
            }
        } catch (e: Exception) {
            // 防御：任何单条消息解码异常都不应终止事件收集协程
            mToast.emit("收到无法解析的消息（${mEnvelope.type}）")
        }
    }

    /** 应用房间快照：waiting → LOBBY，playing → PLAYING */
    private fun applyRoom(mRoom: RoomSnapshot) {
        voice.setSelfId(mRoom.myId.toLong())
        mState.update { mS ->
            if (mRoom.status == "playing" && mRoom.game != null) {
                mS.copy(
                    room = mRoom,
                    game = mRoom.game,
                    stage = RoomStage.PLAYING,
                    myAnswered = mRoom.game.myAnswer != null
                )
            } else {
                // 结算页保持显示，直到玩家操作
                if (mS.stage == RoomStage.RESULTS) {
                    mS.copy(room = mRoom)
                } else {
                    mS.copy(room = mRoom, game = null, stage = RoomStage.LOBBY)
                }
            }
        }
    }

    // ============ 配置操作 ============

    fun setJoinCode(mCode: String) = mState.update { it.copy(joinCode = mCode.uppercase().take(6)) }
    fun setCfgSubject(mCode: String) {
        mState.update { it.copy(cfgSubject = mCode, cfgMaxLevel = 0) }
        val mSubject = mState.value.subjects.firstOrNull { it.code == mCode }
        mState.update {
            it.copy(levels = mSubject?.levels?.mapNotNull { l -> l.rank?.let { r -> r to (l.name ?: "L$r") } } ?: emptyList())
        }
    }
    fun setCfgMaxPlayers(mV: Int) = mState.update { it.copy(cfgMaxPlayers = mV) }
    fun setCfgRounds(mV: Int) = mState.update { it.copy(cfgRounds = mV) }
    fun setCfgSeconds(mV: Int) = mState.update { it.copy(cfgSeconds = mV) }
    fun setCfgMode(mV: String) = mState.update { it.copy(cfgMode = mV) }
    fun setCfgDuration(mV: Int) = mState.update { it.copy(cfgDurationMinutes = mV) }
    fun setCfgMaxLevel(mV: Int) = mState.update { it.copy(cfgMaxLevel = mV) }
    fun toggleCfgDifficulty(mV: Int) = mState.update {
        it.copy(cfgDifficulty = if (it.cfgDifficulty.contains(mV)) it.cfgDifficulty - mV else it.cfgDifficulty + mV)
    }

    // ============ WS 操作 ============

    private fun send(mType: String, mPayload: JsonObject) {
        if (!mWs.isConnected()) {
            viewModelScope.launch { mToast.emit("连接已断开，正在重连…") }
        }
        mWs.send(mType, mPayload)
    }

    fun refreshRoomList() = send(WsRequests.TYPE_ROOM_LIST, buildJsonObject { })

    fun quickMatch() = send(WsRequests.TYPE_QUICK_MATCH, buildJsonObject { })

    fun joinByCode() {
        val mCode = mState.value.joinCode
        if (mCode.length != 6) {
            viewModelScope.launch { mToast.emit("请输入 6 位房间号") }
            return
        }
        send(WsRequests.TYPE_JOIN_ROOM, WsRequests.joinRoom(mCode))
    }

    fun joinRoom(mCode: String) {
        mState.update { it.copy(joinCode = mCode.uppercase().take(6)) }
        send(WsRequests.TYPE_JOIN_ROOM, WsRequests.joinRoom(mCode.uppercase()))
    }

    fun createRoom() {
        val mS = mState.value
        send(WsRequests.TYPE_CREATE_ROOM, buildJsonObject {
            put("maxPlayers", mS.cfgMaxPlayers)
            put("rounds", mS.cfgRounds)
            put("secondsPerQuestion", mS.cfgSeconds)
            put("subject", mS.cfgSubject)
            if (mS.cfgMaxLevel > 0) put("maxLevel", mS.cfgMaxLevel)
            putJsonArray("difficulty") { mS.cfgDifficulty.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            put("mode", mS.cfgMode)
            if (mS.cfgMode == MODE_EXTREME) put("durationMinutes", mS.cfgDurationMinutes)
        })
    }

    fun leaveRoom() = send(WsRequests.TYPE_LEAVE_ROOM, buildJsonObject { })

    fun toggleReady() {
        val mRoom = mState.value.room ?: return
        val mMe = mRoom.players.firstOrNull { it.userId == mRoom.myId } ?: return
        send(WsRequests.TYPE_READY, WsRequests.ready(!mMe.ready))
    }

    fun startGame() = send(WsRequests.TYPE_START_GAME, buildJsonObject { })

    /** 房主修改设置 */
    fun updateRoom() {
        val mS = mState.value
        send(WsRequests.TYPE_UPDATE_ROOM, buildJsonObject {
            put("maxPlayers", mS.cfgMaxPlayers)
            put("rounds", mS.cfgRounds)
            put("secondsPerQuestion", mS.cfgSeconds)
            put("subject", mS.cfgSubject)
            if (mS.cfgMaxLevel > 0) put("maxLevel", mS.cfgMaxLevel)
            putJsonArray("difficulty") { mS.cfgDifficulty.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
            put("mode", mS.cfgMode)
            if (mS.cfgMode == MODE_EXTREME) put("durationMinutes", mS.cfgDurationMinutes)
        })
    }

    /** 提交选择题答案 */
    fun submitChoice(mIndex: Int) {
        val mGame = mState.value.game ?: return
        if (mState.value.myAnswered) return
        if (!mWs.isConnected()) {
            viewModelScope.launch { mToast.emit("连接已断开，正在重连…") }
            return
        }
        mState.update { it.copy(selectedOption = mIndex, myAnswered = true) }
        send(
            WsRequests.TYPE_ANSWER,
            WsRequests.answer(index = mIndex, text = mGame.question?.options?.getOrNull(mIndex) ?: "")
        )
    }

    /** 提交输入题答案 */
    fun submitText(mText: String) {
        if (mState.value.myAnswered || mText.isBlank()) return
        if (!mWs.isConnected()) {
            viewModelScope.launch { mToast.emit("连接已断开，正在重连…") }
            return
        }
        mState.update { it.copy(myAnswered = true) }
        send(WsRequests.TYPE_ANSWER, WsRequests.answer(index = null, text = mText))
    }

    fun sendChat(mContent: String) {
        if (mContent.isBlank()) return
        send(WsRequests.TYPE_CHAT, WsRequests.chat(mContent.take(200)))
    }

    /** 结算后回大厅续局 */
    fun backToLobby() = mState.update { it.copy(stage = RoomStage.LOBBY, gameOver = null, game = null) }

    // ============ 联机语音 ============

    fun startVoice(mAllowMic: Boolean) = voice.start(mAllowMic)

    fun stopVoice() = voice.stop(mNotifyServer = true)

    fun toggleVoiceMute() = voice.toggleMute()

    fun switchVoiceToRelay() = voice.switchToRelay()

    fun switchVoiceToP2P() = voice.switchToP2P()

    fun clearVoiceNotice() = voice.clearNotice()
}
