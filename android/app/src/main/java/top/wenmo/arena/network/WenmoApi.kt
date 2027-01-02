package top.wenmo.arena.network

import top.wenmo.arena.network.dto.AnnouncementListDto
import top.wenmo.arena.network.dto.ClientErrorLogReq
import top.wenmo.arena.network.dto.AppConfigDto
import top.wenmo.arena.network.dto.HistoryDto
import top.wenmo.arena.network.dto.LeaderboardDto
import top.wenmo.arena.network.dto.LoginReq
import top.wenmo.arena.network.dto.MeDto
import top.wenmo.arena.network.dto.MetaDto
import top.wenmo.arena.network.dto.VoiceIceDto
import top.wenmo.arena.network.dto.OAuthExchangeReq
import top.wenmo.arena.network.dto.ProfileUpdateReq
import top.wenmo.arena.network.dto.PublicProfileDto
import top.wenmo.arena.network.dto.QuestionTypesDto
import top.wenmo.arena.network.dto.RegisterReq
import top.wenmo.arena.network.dto.SubjectListDto
import top.wenmo.arena.network.dto.TokenDto
import top.wenmo.arena.network.dto.UserWrapDto
import top.wenmo.arena.network.dto.WorkPageDto
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/** 对照服务端 docs/API.md 的 REST 接口 */
interface WenmoApi {

    @GET("api/config")
    suspend fun getConfig(): AppConfigDto

    @GET("api/meta")
    suspend fun getMeta(): MetaDto

    @GET("api/subjects")
    suspend fun getSubjects(): SubjectListDto

    @GET("api/announcements")
    suspend fun getAnnouncements(): AnnouncementListDto

    @GET("api/works")
    suspend fun getWorks(
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20,
        @Query("search") search: String? = null,
        @Query("subject") subject: String? = null,
        @Query("maxLevel") maxLevel: Int? = null
    ): WorkPageDto

    @GET("api/leaderboard")
    suspend fun getLeaderboard(@Query("limit") limit: Int = 20): LeaderboardDto

    @POST("api/auth/register")
    suspend fun register(@Body body: RegisterReq): TokenDto

    @POST("api/auth/login")
    suspend fun login(@Body body: LoginReq): TokenDto

    @POST("api/auth/guest")
    suspend fun createGuest(): TokenDto

    /** 用 OAuth 回调一次性换票码换取本站 Token（Casdoor 登录） */
    @POST("api/auth/oauth/exchange")
    suspend fun oauthExchange(@Body body: OAuthExchangeReq): TokenDto

    @GET("api/auth/me")
    suspend fun getMe(): MeDto

    @GET("api/auth/history")
    suspend fun getHistory(): HistoryDto

    /** 公开玩家主页：非访客且状态正常的玩家资料 + 最近 10 场公开对局 */
    @GET("api/users/{id}")
    suspend fun getPublicUser(@Path("id") id: Int): PublicProfileDto

    /** 修改昵称（头像只能走上传接口） */
    @PATCH("api/auth/profile")
    suspend fun updateProfile(@Body body: ProfileUpdateReq): UserWrapDto

    /** 上传头像 multipart 字段 avatar，≤2MB */
    @Multipart
    @POST("api/auth/avatar")
    suspend fun uploadAvatar(@Part avatar: MultipartBody.Part): UserWrapDto

    /** 上传公开主页背景 multipart 字段 background，≤5MB */
    @Multipart
    @POST("api/auth/background")
    suspend fun uploadBackground(@Part background: MultipartBody.Part): UserWrapDto

    @DELETE("api/auth/background")
    suspend fun deleteBackground(): UserWrapDto

    @GET("api/question-types")
    suspend fun getQuestionTypes(@Query("subject") subject: String): QuestionTypesDto

    @POST("api/auth/logout")
    suspend fun logout(): Response<Unit>

    @POST("api/auth/ws-ticket")
    suspend fun createWsTicket(): TicketDto

    /** 语音 ICE 配置（STUN / 可选 TURN） */
    @GET("api/auth/voice-ice")
    suspend fun voiceIce(): VoiceIceDto

    /** 上报客户端崩溃与错误日志（未登录也可上报） */
    @POST("api/client-logs")
    suspend fun reportClientError(@Body body: ClientErrorLogReq): Response<Unit>
}

/** /api/auth/ws-ticket 一次性 90s WebSocket 票据 */
@kotlinx.serialization.Serializable
data class TicketDto(val ticket: String? = null, val expiresIn: Int? = null)
