package top.wenmo.arena.network.dto

import kotlinx.serialization.Serializable

/** /api/config 应用配置，字段全部可空并给默认值 */
@Serializable
data class AppConfigDto(
    val appName: String? = null,
    val maxPlayers: Int? = null,
    val minPlayers: Int? = null,
    val defaultRounds: Int? = null,
    val defaultSeconds: Int? = null,
    val stun: List<String> = emptyList(),
    val music: MusicDto? = null,
    val serverTime: Long? = null,
    val realtimeEnabled: Boolean? = null,
    val deployment: String? = null,
    val version: String? = null,
    val buildVersion: String? = null,
    val gitCommitShort: String? = null,
    val gitCommitDate: String? = null,
    val buildId: String? = null,
    val oauthEnabled: Boolean? = null,
    val oauthProviderName: String? = null,
    val releases: List<ReleaseDto> = emptyList()
)

/** 双场景背景音乐地址 */
@Serializable
data class MusicDto(
    val lobby: String? = null,
    val game: String? = null
)

/** 构建历史更新记录，用于新版本功能弹窗 */
@Serializable
data class ReleaseDto(
    val hash: String? = null,
    val short: String? = null,
    val date: String? = null,
    val subject: String? = null
)

/** /api/meta 全站统计 */
@Serializable
data class MetaDto(
    val works: Int? = null,
    val questions: Int? = null,
    val players: Int? = null,
    val matches: Int? = null,
    val online: Int? = null
)

/** /api/subjects 科目 */
@Serializable
data class SubjectLevelDto(
    val rank: Int? = null,
    val name: String? = null,
    val description: String? = null
)

@Serializable
data class SubjectDto(
    val code: String? = null,
    val name: String? = null,
    val description: String? = null,
    val icon: String? = null,
    val levels: List<SubjectLevelDto> = emptyList()
)

@Serializable
data class SubjectListDto(val items: List<SubjectDto> = emptyList())

/** /api/announcements 公告 */
@Serializable
data class AnnouncementDto(
    val id: Int? = null,
    val title: String? = null,
    val content: String? = null,
    val active: Boolean? = null,
    val pinned: Boolean? = null
)

@Serializable
data class AnnouncementListDto(val items: List<AnnouncementDto> = emptyList())

/** /api/works 题库作品 */
@Serializable
data class WorkDto(
    val id: Int? = null,
    val title: String? = null,
    val subject: String? = null,
    val book: String? = null,
    val unit: String? = null,
    val description: String? = null,
    val levelRank: Int? = null,
    val levelName: String? = null,
    val difficulty: Int? = null,
    val status: String? = null,
    val questionCount: Int? = null
)

@Serializable
data class WorkPageDto(
    val items: List<WorkDto> = emptyList(),
    val total: Int? = null,
    val page: Int? = null,
    val pageSize: Int? = null
)

/** /api/leaderboard 排行榜 */
@Serializable
data class LeaderboardEntryDto(
    val rank: Int? = null,
    val userId: Int? = null,
    val username: String? = null,
    val nickname: String? = null,
    val avatar: String? = null,
    val ipLocation: String? = null,
    val totalScore: Int? = null,
    val gamesPlayed: Int? = null,
    val wins: Int? = null,
    val winRate: Int? = null,
    val correctCount: Int? = null,
    val wrongCount: Int? = null,
    val accuracy: Int? = null,
    val netScore: Int? = null,
    val rankingScore: Int? = null
)

@Serializable
data class LeaderboardDto(val items: List<LeaderboardEntryDto> = emptyList())

/** 登录/访客响应 */
@Serializable
data class TokenDto(
    val token: String? = null,
    val user: UserDto? = null
)

/** /api/auth/me 当前用户 */
@Serializable
data class UserDto(
    val id: Int? = null,
    val username: String? = null,
    val nickname: String? = null,
    val avatar: String? = null,
    val background: String? = null,
    val email: String? = null,
    val emailVerifiedAt: String? = null,
    val emailVerified: Boolean? = null,
    val role: String? = null,
    val isGuest: Boolean? = null,
    val totalScore: Int? = null,
    val gamesPlayed: Int? = null,
    val wins: Int? = null,
    val ipLocation: String? = null,
    val createdAt: String? = null,
    val lastLoginAt: String? = null
)

@Serializable
data class MeDto(val user: UserDto? = null)

/** 更新资料 / 头像上传等接口统一返回 {user, ...} */
@Serializable
data class UserWrapDto(
    val user: UserDto? = null,
    val avatar: String? = null,
    val background: String? = null
)

/** PATCH /api/auth/profile 请求体 */
@Serializable
data class ProfileUpdateReq(val nickname: String)

/** POST /api/auth/register 请求体 */
@Serializable
data class RegisterReq(val username: String, val password: String, val nickname: String)

/** POST /api/auth/oauth/exchange 请求体：用 OAuth 回调一次性换票码换本站 Token */
@Serializable
data class OAuthExchangeReq(val code: String)

/** GET /api/users/:id 公开玩家信息 */
@Serializable
data class PublicUserDto(
    val id: Int? = null,
    val username: String? = null,
    val nickname: String? = null,
    val avatar: String? = null,
    val background: String? = null,
    val ipLocation: String? = null,
    val totalScore: Int? = null,
    val gamesPlayed: Int? = null,
    val wins: Int? = null,
    val createdAt: String? = null
)

/** GET /api/users/:id 响应：公开资料 + 最近 10 场公开对局 */
@Serializable
data class PublicProfileDto(
    val user: PublicUserDto? = null,
    val history: List<HistoryEntryDto> = emptyList()
)

/** 登录请求体 */
@Serializable
data class LoginReq(val username: String, val password: String)

/** /api/question-types 科目题型 */
@Serializable
data class QuestionTypesDto(val items: List<String> = emptyList())

/** /api/auth/history 最近对局 */
@Serializable
data class HistoryEntryDto(
    val id: String? = null,
    val roomCode: String? = null,
    val score: Int? = null,
    val rank: Int? = null,
    val correctCount: Int? = null,
    val questionCount: Int? = null,
    val players: Int? = null,
    val startedAt: String? = null,
    val endedAt: String? = null
)

@Serializable
data class HistoryDto(val items: List<HistoryEntryDto> = emptyList())

/** GET /api/auth/voice-ice 返回的单个 ICE 服务器（urls 兼容数组形式） */
@Serializable
data class IceServerDto(
    val urls: List<String> = emptyList(),
    val username: String? = null,
    val credential: String? = null
)

/** GET /api/auth/voice-ice 语音 ICE 配置 */
@Serializable
data class VoiceIceDto(
    val iceServers: List<IceServerDto> = emptyList(),
    val relayFallback: Boolean = true
)

/** 错误响应统一为 {"error": "..."} */
@Serializable
data class ErrorDto(val error: String? = null)

/** POST /api/client-logs 客户端错误日志上报体 */
@Serializable
data class ClientErrorLogReq(
    val deviceId: String = "",
    val platform: String = "android",
    val appVersion: String = "",
    val osVersion: String = "",
    val deviceModel: String = "",
    val level: String = "error",
    val kind: String = "exception",
    val message: String = "",
    val stackTrace: String = "",
    val context: Map<String, String> = emptyMap(),
    val occurredAt: String = ""
)
