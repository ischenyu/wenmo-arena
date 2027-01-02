package top.wenmo.arena.report

import android.content.Context
import android.os.Build
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import top.wenmo.arena.BuildConfig
import top.wenmo.arena.common.LogUtil
import top.wenmo.arena.di.ServiceLocator
import top.wenmo.arena.network.dto.ClientErrorLogReq
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** 全局崩溃捕获与错误日志上报：崩溃先落盘，再尽力直传，剩余队列在下次启动后补传 */
object ErrorReporter {

    private const val PREFS_NAME = "wenmo_error_report"
    private const val KEY_DEVICE_ID = "device_id"
    private const val QUEUE_DIR = "error_reports"
    private const val MAX_QUEUE_FILES = 20
    private const val CRASH_UPLOAD_TIMEOUT_MS = 2200L

    private val mJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }
    private val mUploadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .build()
    }
    private val mInstalled = AtomicBoolean(false)
    private val mQueueLock = Any()
    private val mUploading = AtomicBoolean(false)

    private lateinit var mContext: Context
    private lateinit var mQueueDir: File
    private lateinit var mDeviceId: String

    fun install(mContext: Context) {
        if (!mInstalled.compareAndSet(false, true)) return
        this.mContext = mContext.applicationContext
        mQueueDir = File(this.mContext.filesDir, QUEUE_DIR)
        mQueueDir.mkdirs()
        mDeviceId = loadDeviceId()
        val mPrevious = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(CrashHandler(mPrevious))
    }

    /** 在应用启动后调用：补传上次崩溃遗留的日志 */
    fun flushAsync() {
        if (!mInstalled.get() || !isEnabled()) return
        if (!mUploading.compareAndSet(false, true)) return
        ServiceLocator.appScope.launch(Dispatchers.IO) {
            try {
                flushPendingBlocking()
            } finally {
                mUploading.set(false)
            }
        }
    }

    /** 关闭上报时清空尚未上传的本地队列 */
    fun clearPending() {
        if (!mInstalled.get()) return
        synchronized(mQueueLock) {
            pendingFiles().forEach { runCatching { it.delete() } }
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        ServiceLocator.settings.settings.value.isErrorReport
    }.getOrDefault(true)

    private fun loadDeviceId(): String {
        val mPrefs = mContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mExisting = mPrefs.getString(KEY_DEVICE_ID, null)
        if (!mExisting.isNullOrBlank()) return mExisting
        val mCreated = UUID.randomUUID().toString()
        mPrefs.edit().putString(KEY_DEVICE_ID, mCreated).apply()
        return mCreated
    }

    private fun buildMeta(): ErrorReportMeta {
        val mModel = listOf(Build.MANUFACTURER.orEmpty().trim(), Build.MODEL.orEmpty().trim())
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" ")
        return ErrorReportMeta(
            deviceId = mDeviceId,
            appVersion = BuildConfig.VERSION_NAME,
            osVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceModel = mModel.ifBlank { "unknown" },
            locale = Locale.getDefault().toLanguageTag(),
            sdkInt = Build.VERSION.SDK_INT,
            isDebug = BuildConfig.DEBUG
        )
    }

    private class CrashHandler(
        private val mPrevious: Thread.UncaughtExceptionHandler?
    ) : Thread.UncaughtExceptionHandler {

        override fun uncaughtException(mThread: Thread, mError: Throwable) {
            if (ErrorReporter.isEnabled()) {
                runCatching {
                    val mReport = ErrorReportFormatter.buildRequest(
                        mThrowable = mError,
                        mMeta = ErrorReporter.buildMeta(),
                        mThreadName = mThread.name,
                        mNowMs = System.currentTimeMillis()
                    )
                    val mFile = ErrorReporter.savePending(mReport)
                    if (mFile != null) ErrorReporter.uploadImmediately(mReport, mFile)
                }.onFailure { LogUtil.e("保存崩溃日志失败", it) }
            }
            if (mPrevious != null && mPrevious !== this) {
                mPrevious.uncaughtException(mThread, mError)
            } else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    private fun savePending(mReport: ClientErrorLogReq): File? {
        return runCatching {
            synchronized(mQueueLock) {
                if (!mQueueDir.exists()) mQueueDir.mkdirs()
                val mFile = File(mQueueDir, "report-${System.currentTimeMillis()}-${UUID.randomUUID()}.json")
                mFile.writeText(mJson.encodeToString(ClientErrorLogReq.serializer(), mReport))
                val mAll = pendingFiles()
                if (mAll.size > MAX_QUEUE_FILES) {
                    mAll.take(mAll.size - MAX_QUEUE_FILES).forEach { it.delete() }
                }
                mFile
            }
        }.getOrNull()
    }

    private fun pendingFiles(): List<File> =
        mQueueDir.listFiles { mFile -> mFile.isFile && mFile.name.endsWith(".json") }
            ?.sortedBy { it.name } ?: emptyList()

    private fun uploadImmediately(mReport: ClientErrorLogReq, mFile: File) {
        val mWorker = Thread({
            val mResult = runCatching {
                val mToken = runCatching {
                    runBlocking {
                        withTimeoutOrNull(400L) {
                            ServiceLocator.tokenStore.accessTokenOrNull()
                                ?: ServiceLocator.tokenStore.guestTokenOrNull()
                        }
                    }
                }.getOrNull()
                postDirect(mReport, mToken)
            }.getOrDefault(UploadResult.RETRY)
            if (mResult != UploadResult.RETRY) runCatching { mFile.delete() }
        }, "wenmo-crash-upload")
        mWorker.isDaemon = true
        mWorker.start()
        runCatching { mWorker.join(CRASH_UPLOAD_TIMEOUT_MS) }
    }

    private fun postDirect(mReport: ClientErrorLogReq, mToken: String?): UploadResult {
        val mBody = mJson.encodeToString(ClientErrorLogReq.serializer(), mReport)
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val mBuilder = Request.Builder()
            .url("${BuildConfig.API_BASE_URL}/api/client-logs")
            .header("Accept", "application/json")
            .post(mBody)
        if (!mToken.isNullOrBlank()) {
            mBuilder.header("Authorization", "Bearer $mToken")
        }
        val mRequest = mBuilder.build()
        mUploadClient.newCall(mRequest).execute().use { mResponse ->
            return classifyCode(mResponse.code)
        }
    }

    private suspend fun flushPendingBlocking() {
        if (!isEnabled()) return
        val mFiles = synchronized(mQueueLock) { pendingFiles() }
        if (mFiles.isEmpty()) return
        for (mFile in mFiles) {
            if (!isEnabled()) return
            val mReport = runCatching {
                mJson.decodeFromString(ClientErrorLogReq.serializer(), mFile.readText())
            }.getOrNull()
            if (mReport == null) {
                mFile.delete()
                continue
            }
            val mResult = runCatching {
                val mResponse = ServiceLocator.api.reportClientError(mReport)
                classifyCode(mResponse.code())
            }.getOrDefault(UploadResult.RETRY)
            if (mResult != UploadResult.RETRY) runCatching { mFile.delete() }
        }
    }

    private enum class UploadResult { SUCCESS, DROP, RETRY }

    private fun classifyCode(mCode: Int): UploadResult = when {
        mCode in 200..299 -> UploadResult.SUCCESS
        mCode == 408 || mCode == 429 || mCode >= 500 -> UploadResult.RETRY
        mCode in 400..499 -> UploadResult.DROP
        else -> UploadResult.RETRY
    }
}
