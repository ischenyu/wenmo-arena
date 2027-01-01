package top.wenmo.arena.network

import kotlinx.serialization.Serializable

/**
 * 对战/练习/面对面全量下行模型（对照 docs/PROTOCOL.md 与服务端 internal/modules/realtime/protocol.go）。
 * 字段全部给默认值，容忍服务端省略字段。
 */

/** 房间配置（room_state.config / create_room 入参共用） */
@Serializable
data class RoomConfigView(
    val maxPlayers: Int = 4,
    val rounds: Int = 8,
    val secondsPerQuestion: Int = 20,
    val subject: String = "chinese",
    val maxLevel: Int = 0,
    val workIds: List<Int> = emptyList(),
    val qtypes: List<String> = emptyList(),
    val difficulty: List<Int> = emptyList(),
    val mode: String? = null,
    val durationMinutes: Int? = null
)

/** 房间内玩家 */
@Serializable
data class PlayerInRoom(
    val userId: Int = 0,
    val username: String? = null,
    val nickname: String = "",
    val avatar: String? = null,
    val ipLocation: String? = null,
    val isGuest: Boolean = false,
    val ready: Boolean = false,
    val online: Boolean = false,
    val host: Boolean = false,
    val score: Int = 0,
    val correctCount: Int = 0,
    val streak: Int = 0,
    val voiceEnabled: Boolean = false,
    val voiceMode: String = "p2p",
    val voiceSlot: Int = 0
)

/** 题目视图（question 阶段绝不含正确答案） */
@Serializable
data class QuestionView(
    val id: Long = 0,
    val index: Int = 0,
    val total: Int = 0,
    val qtype: String? = null,
    val workTitle: String? = null,
    val question: String = "",
    val options: List<String> = emptyList(),
    val mode: String = "choice",
    val difficulty: Int = 1,
    val deadline: Long? = null,
    val duration: Int? = null
)

@Serializable
data class MyAnswerView(val index: Int? = null, val text: String? = null, val submittedAt: Long? = null)

/** 揭晓阶段的单名玩家作答明细 */
@Serializable
data class AnswerEntry(
    val userId: Int = 0,
    val nickname: String = "",
    val avatar: String? = null,
    val index: Int? = null,
    val answerText: String? = null,
    val correct: Boolean = false,
    val points: Int = 0,
    val elapsedMs: Int? = null,
    val speedBonus: Int? = null,
    val streakBonus: Int? = null
)

@Serializable
data class RevealView(
    val correctIndex: Int? = null,
    val correctText: String? = null,
    val explanation: String? = null,
    val answers: List<AnswerEntry> = emptyList(),
    val nextAt: Long? = null
)

@Serializable
data class PlayerScoreView(
    val userId: Int = 0,
    val nickname: String = "",
    val score: Int = 0,
    val correctCount: Int = 0,
    val streak: Int = 0
)

/** 对局视图（room_state.game / question / game_start.game） */
@Serializable
data class GameView(
    val matchId: String? = null,
    val phase: String = "question",
    val index: Int = 0,
    val total: Int = 0,
    val startedAt: Long? = null,
    val deadline: Long? = null,
    val serverNow: Long? = null,
    val question: QuestionView? = null,
    val myAnswer: MyAnswerView? = null,
    val answeredIds: List<Int> = emptyList(),
    val scores: List<PlayerScoreView> = emptyList(),
    val secondsPerQuestion: Int? = null,
    val reveal: RevealView? = null
)

@Serializable
data class StandingsEntry(
    val rank: Int = 0,
    val userId: Int = 0,
    val nickname: String = "",
    val avatar: String? = null,
    val score: Int = 0,
    val correctCount: Int = 0,
    val streak: Int = 0
)

@Serializable
data class GameOverView(
    val matchId: String? = null,
    val standings: List<StandingsEntry> = emptyList(),
    val questionCount: Int = 0,
    val winners: List<Int> = emptyList(),
    val startedAt: Long? = null,
    val endedAt: Long? = null
)

/** 房间完整快照 */
@Serializable
data class RoomSnapshot(
    val code: String = "",
    val hostId: Int = 0,
    val status: String = "waiting",
    val config: RoomConfigView? = null,
    val players: List<PlayerInRoom> = emptyList(),
    val myId: Int = 0,
    val createdAt: Long? = null,
    val game: GameView? = null
)

/** 大厅房间摘要（服务端 RoomSummary） */
@Serializable
data class RoomSummary(
    val code: String = "",
    val hostName: String? = null,
    val playerCount: Int = 0,
    val maxPlayers: Int = 0,
    val rounds: Int = 0,
    val status: String = "waiting",
    val createdAt: Long? = null
)

/** 聊天消息（服务端 ChatMessage 结构） */
@Serializable
data class ChatMsgView(
    val userId: Long = 0,
    val nickname: String = "",
    val avatar: String? = null,
    val ipLocation: String? = null,
    val isGuest: Boolean = false,
    val content: String = "",
    val time: Long? = null,
    val system: Boolean = false
)

// ============ 单人练习（mode_request data）============

@Serializable
data class PracticeQuestion(
    val id: Long = 0,
    val workId: Long? = null,
    val workTitle: String? = null,
    val qtype: String? = null,
    val question: String = "",
    val options: List<String> = emptyList(),
    val mode: String = "choice",
    val difficulty: Int = 1
)

@Serializable
data class PracticeSession(
    val sessionId: String = "",
    val questions: List<PracticeQuestion> = emptyList(),
    val total: Int = 0,
    val mode: String = "standard",
    val endsAt: Long? = null,
    val score: Int? = null,
    val answered: Int? = null
)

@Serializable
data class PracticeAnswerResult(
    val correct: Boolean = false,
    val correctIndex: Int? = null,
    val correctText: String? = null,
    val selectedText: String? = null,
    val points: Int = 0,
    val score: Int = 0,
    val correctCount: Int = 0,
    val answered: Int = 0,
    val total: Int = 0,
    val finished: Boolean = false,
    val explanation: String? = null,
    val nextQuestion: PracticeQuestion? = null
)

// ============ 面对面 PK（mode_request data）============

@Serializable
data class FaceQuestion(
    val id: Long = 0,
    val question: String = "",
    val options: List<String> = emptyList(),
    val mode: String = "choice",
    val qtype: String? = null,
    val workTitle: String? = null,
    val difficulty: Int? = null
)

@Serializable
data class FaceSide(
    val nickname: String = "",
    val score: Int = 0,
    val answeredCount: Int = 0,
    val total: Int = 0,
    val finished: Boolean = false,
    val question: FaceQuestion? = null
)

@Serializable
data class FaceState(
    val matchId: String = "",
    val status: String = "playing",
    val total: Int = 0,
    val mode: String? = null,
    val endsAt: Long? = null,
    val host: FaceSide? = null,
    val guest: FaceSide? = null,
    val guestToken: String? = null,
    val playerId: Long? = null,
    val standings: List<StandingsEntry> = emptyList(),
    /** face_answer 应答附带的本次揭晓 */
    val reveal: FaceReveal? = null,
    /** 极限模式追加的下一题 */
    val nextQuestion: FaceQuestion? = null
)

/** face_answer 返回的本次揭晓 */
@Serializable
data class FaceReveal(
    val correct: Boolean = false,
    val correctIndex: Int? = null,
    val correctText: String? = null,
    val selectedText: String? = null,
    val points: Int = 0,
    val speedBonus: Int? = null,
    val streakBonus: Int? = null,
    val elapsedMs: Int? = null,
    val explanation: String? = null,
    val userId: Long? = null
)

/** mode_result 统一信封 {requestId, ok, data?, error?} */
@Serializable
data class ModeResultView(
    val requestId: String = "",
    val ok: Boolean = false,
    val error: String? = null
)

/** connected 下行：连接建立后的身份与服务器时间 */
@Serializable
data class ConnectedView(
    val roomCode: String? = null,
    val serverNow: Long? = null
)

/** answer_ack 下行 */
@Serializable
data class AnswerAckView(
    val accepted: Boolean = true,
    val serverNow: Long? = null
)

// ============ 联机语音（WS 中转，对照 docs/VOICE.md 与服务端 voice.go）============

@Serializable
data class VoiceParticipantDto(
    val userId: Long = 0,
    val nickname: String = "",
    val slot: Int = 0,
    val mode: String = "p2p",
    val muted: Boolean = false
)

@Serializable
data class VoiceRosterDto(
    val participants: List<VoiceParticipantDto> = emptyList(),
    val relay: Boolean = true,
    val serverNow: Long? = null
)

/** 语音信号事件（P2P 信令，中转模式下不消费） */
@Serializable
data class VoiceSignalEventDto(
    val from: Long = 0,
    val data: kotlinx.serialization.json.JsonElement? = null
)
