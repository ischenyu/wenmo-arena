package top.wenmo.arena.feature.about

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

/** GitHub Release 资产 */
@Serializable
data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val downloadUrl: String = "",
    val size: Long = 0L
)

/** GitHub Release 响应（只取需要的字段） */
@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAssetDto> = emptyList()
)

/** 解析后的更新信息 */
data class UpdateInfo(
    val versionName: String,
    val title: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val htmlUrl: String
)

/** 语义化版本比较：只关心数字段，忽略前缀与后缀 */
object VersionCompare {

    /** 从 "android-v0.6.0"、"v1.2"、"0.6.0-beta" 提取数字段 */
    fun parse(mVersion: String): List<Int>? {
        val mStart = mVersion.indexOfFirst { it.isDigit() }
        if (mStart < 0) return null
        val mDigits = mVersion.substring(mStart)
        val mParts = mDigits.split('.', '-', '_', ' ').mapNotNull { mPart ->
            Regex("^\\d+").find(mPart)?.value?.toIntOrNull()
        }
        return mParts.takeIf { it.isNotEmpty() }
    }

    /** 远端版本是否比当前版本新 */
    fun isNewer(mRemote: String, mCurrent: String): Boolean {
        val mRemoteParts = parse(mRemote) ?: return false
        val mCurrentParts = parse(mCurrent) ?: return false
        val mMax = maxOf(mRemoteParts.size, mCurrentParts.size)
        for (mIndex in 0 until mMax) {
            val mR = mRemoteParts.getOrElse(mIndex) { 0 }
            val mC = mCurrentParts.getOrElse(mIndex) { 0 }
            if (mR != mC) return mR > mC
        }
        return false
    }
}

/** 更新相关的地址与解析规则（纯逻辑，便于单测） */
object UpdateUrls {
    const val REPO_URL = "https://github.com/ischenyu/wenmo-arena"
    const val RELEASES_URL = "https://github.com/ischenyu/wenmo-arena/releases"
    const val ISSUES_URL = "https://github.com/ischenyu/wenmo-arena/issues"
    const val WEB_URL = "https://game.alistnas.top"
    const val API_LATEST_URL = "https://api.github.com/repos/ischenyu/wenmo-arena/releases/latest"

    /** 国内 GitHub 加速代理前缀（下载时按顺序回退） */
    val MIRROR_PREFIXES = listOf(
        "https://ghfast.top/",
        "https://gh-proxy.com/",
        "https://ghproxy.net/"
    )

    /** 检查更新接口的候选地址：GitHub 直连 + 代理回退 */
    fun apiCandidates(): List<String> =
        listOf(API_LATEST_URL) + MIRROR_PREFIXES.map { "$it$API_LATEST_URL" }

    /** 安装包下载候选地址：按偏好把代理或直连排在前面 */
    fun downloadCandidates(mApkUrl: String, mPreferMirror: Boolean): List<String> {
        if (mApkUrl.isBlank()) return emptyList()
        val mDirect = listOf(mApkUrl)
        val mMirrors = MIRROR_PREFIXES.map { "$it$mApkUrl" }
        return (if (mPreferMirror) mMirrors + mDirect else mDirect + mMirrors).distinct()
    }

    /** 把 tag 归一成展示用版本号 */
    fun normalizeVersion(mRaw: String): String {
        val mTrimmed = mRaw.trim()
        val mIndex = mTrimmed.indexOfFirst { it.isDigit() }
        return if (mIndex >= 0) mTrimmed.substring(mIndex) else mTrimmed
    }

    /** 下载到本地的安装包文件名 */
    fun apkFileName(mVersionName: String): String {
        val mSafe = mVersionName.replace(Regex("[^0-9A-Za-z._-]"), "_")
        return "wenmo-arena-android-$mSafe.apk"
    }

    /** 解析 Release：跳过草稿/预发布，取第一个 apk 资产 */
    fun parseRelease(mRelease: GitHubReleaseDto): UpdateInfo? {
        if (mRelease.draft || mRelease.prerelease) return null
        val mVersion = normalizeVersion(mRelease.tagName)
        if (mVersion.isBlank()) return null
        val mAsset = mRelease.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) } ?: return null
        if (mAsset.downloadUrl.isBlank()) return null
        return UpdateInfo(
            versionName = mVersion,
            title = mRelease.name.ifBlank { "v$mVersion" },
            notes = mRelease.body.trim(),
            apkUrl = mAsset.downloadUrl,
            sizeBytes = mAsset.size,
            htmlUrl = mRelease.htmlUrl.ifBlank { RELEASES_URL }
        )
    }

    /** 字节数格式化为 MB */
    fun formatSize(mBytes: Long): String {
        if (mBytes <= 0L) return "未知大小"
        val mMb = mBytes / (1024.0 * 1024.0)
        return try {
            String.format(Locale.US, "%.1f MB", mMb)
        } catch (_: Exception) {
            "${mMb.toInt()} MB"
        }
    }
}
