package top.wenmo.arena.di

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.common.LogUtil
import top.wenmo.arena.network.AuthInterceptor
import top.wenmo.arena.network.ModeChannel
import top.wenmo.arena.network.TokenStore
import top.wenmo.arena.network.WenmoApi
import top.wenmo.arena.network.WsClient
import java.util.concurrent.TimeUnit

/** 轻量服务定位器：Application 启动时初始化一次 */
object ServiceLocator {

    private const val CONNECT_TIMEOUT_SECONDS = 30L
    private const val READ_TIMEOUT_SECONDS = 30L

    private val mJson: Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    /** 进程级协程作用域：承载 WS 重连与 mode_result 分发 */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private lateinit var mTokenStore: TokenStore
    private lateinit var mSettings: SettingsRepository
    private lateinit var mOkHttpClient: OkHttpClient
    private lateinit var mRetrofit: Retrofit
    private lateinit var mApi: WenmoApi
    private lateinit var mWsClient: WsClient
    private lateinit var mModeChannel: ModeChannel
    private lateinit var mAppContext: android.content.Context

    val appContext: android.content.Context get() = mAppContext

    val tokenStore: TokenStore get() = mTokenStore
    val settings: SettingsRepository get() = mSettings
    val api: WenmoApi get() = mApi
    val wsClient: WsClient get() = mWsClient
    val modeChannel: ModeChannel get() = mModeChannel
    val json: Json get() = mJson

    fun init(mContext: Context) {
        mAppContext = mContext.applicationContext
        mSettings = SettingsRepository(mContext)
        mTokenStore = TokenStore(mContext)
        val mBuilder = OkHttpClient.Builder()
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .addInterceptor(AuthInterceptor(mTokenStore))
        if (BuildConfig.DEBUG) {
            mBuilder.addInterceptor(
                okhttp3.logging.HttpLoggingInterceptor { LogUtil.i(it) }.apply {
                    level = okhttp3.logging.HttpLoggingInterceptor.Level.BASIC
                }
            )
        }
        mOkHttpClient = mBuilder.build()
        mRetrofit = Retrofit.Builder()
            .baseUrl("${BuildConfig.API_BASE_URL}/")
            .client(mOkHttpClient)
            .addConverterFactory(mJson.asConverterFactory("application/json".toMediaType()))
            .build()
        mApi = mRetrofit.create(WenmoApi::class.java)
        mWsClient = WsClient(mOkHttpClient, mApi, mTokenStore, mJson)
        mModeChannel = ModeChannel(mWsClient, mJson, appScope)
    }
}
