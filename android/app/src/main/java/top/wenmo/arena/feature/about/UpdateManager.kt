package top.wenmo.arena.feature.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import top.wenmo.arena.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 更新管理器：查询 GitHub Releases → 下载 APK（直连或国内代理自动回退）→ 调起系统安装。
 */
class UpdateManager(private val mContext: Context) {

    private val mJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val mClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** 查询最新版本；直连失败时依次尝试代理 */
    suspend fun fetchLatest(): UpdateInfo = withContext(Dispatchers.IO) {
        var mLastError: Exception? = null
        for (mUrl in UpdateUrls.apiCandidates()) {
            try {
                val mRequest = Request.Builder()
                    .url(mUrl)
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "WenmoArenaAndroid/${BuildConfig.VERSION_NAME}")
                    .build()
                mClient.newCall(mRequest).execute().use { mResponse ->
                    if (!mResponse.isSuccessful) throw IOException("HTTP ${mResponse.code}")
                    val mBody = mResponse.body?.string().orEmpty()
                    val mRelease = mJson.decodeFromString(GitHubReleaseDto.serializer(), mBody)
                    val mInfo = UpdateUrls.parseRelease(mRelease)
                        ?: throw IOException("发布页没有可用的安装包")
                    return@withContext mInfo
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mLastError = e
            }
        }
        throw mLastError ?: IOException("无法连接更新服务")
    }

    /** 下载安装包；候选地址依次回退，支持进度回调 */
    suspend fun download(
        mInfo: UpdateInfo,
        mPreferMirror: Boolean,
        mOnProgress: (Long, Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val mBaseDir = mContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: mContext.filesDir
        val mDir = File(mBaseDir, "updates").apply { mkdirs() }
        val mTarget = File(mDir, UpdateUrls.apkFileName(mInfo.versionName))
        // 已有同版本完整包时直接复用
        if (mTarget.exists() && mTarget.length() > 0L &&
            (mInfo.sizeBytes <= 0L || mTarget.length() == mInfo.sizeBytes)
        ) {
            mOnProgress(mTarget.length(), mTarget.length())
            return@withContext mTarget
        }
        var mLastError: Exception? = null
        for (mUrl in UpdateUrls.downloadCandidates(mInfo.apkUrl, mPreferMirror)) {
            val mPart = File(mDir, "${mTarget.name}.part")
            try {
                if (mPart.exists()) mPart.delete()
                val mRequest = Request.Builder()
                    .url(mUrl)
                    .header("User-Agent", "WenmoArenaAndroid/${BuildConfig.VERSION_NAME}")
                    .build()
                mClient.newCall(mRequest).execute().use { mResponse ->
                    if (!mResponse.isSuccessful) throw IOException("HTTP ${mResponse.code}")
                    val mBody = mResponse.body ?: throw IOException("响应为空")
                    val mTotal = mBody.contentLength().takeIf { it > 0L } ?: mInfo.sizeBytes
                    var mDownloaded = 0L
                    var mLastNotify = 0L
                    mBody.byteStream().use { mInput ->
                        FileOutputStream(mPart).use { mOutput ->
                            val mBuffer = ByteArray(16 * 1024)
                            while (true) {
                                if (!currentCoroutineContext().isActive) {
                                    throw CancellationException("已取消下载")
                                }
                                val mRead = mInput.read(mBuffer)
                                if (mRead < 0) break
                                mOutput.write(mBuffer, 0, mRead)
                                mDownloaded += mRead
                                val mNow = SystemClock.elapsedRealtime()
                                if (mNow - mLastNotify >= 120L || (mTotal > 0L && mDownloaded >= mTotal)) {
                                    mLastNotify = mNow
                                    mOnProgress(mDownloaded, mTotal)
                                }
                            }
                        }
                    }
                }
                if (mPart.length() <= 0L) throw IOException("下载内容为空")
                if (mInfo.sizeBytes > 0L && mPart.length() != mInfo.sizeBytes) {
                    throw IOException("安装包大小不一致")
                }
                if (mTarget.exists()) mTarget.delete()
                if (!mPart.renameTo(mTarget)) throw IOException("保存安装包失败")
                return@withContext mTarget
            } catch (e: CancellationException) {
                mPart.delete()
                throw e
            } catch (e: Exception) {
                mPart.delete()
                mLastError = e
            }
        }
        throw mLastError ?: IOException("下载失败，请检查网络")
    }

    /** 是否已允许安装未知来源应用 */
    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            mContext.packageManager.canRequestPackageInstalls()

    /** 打开「安装未知应用」授权页 */
    fun installPermissionIntent(): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${mContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** 调起系统安装器 */
    fun install(mFile: File) {
        val mUri = FileProvider.getUriForFile(
            mContext,
            "${mContext.packageName}.fileprovider",
            mFile
        )
        val mIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(mUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        mContext.startActivity(mIntent)
    }
}
