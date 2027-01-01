package top.wenmo.arena.feature.about

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateModelsTest {

    private val mJson = Json { ignoreUnknownKeys = true }

    @Test
    fun testVersionCompareBasic() {
        assertTrue(VersionCompare.isNewer("0.6.0", "0.5.0"))
        assertFalse(VersionCompare.isNewer("0.5.0", "0.6.0"))
        assertFalse(VersionCompare.isNewer("0.6.0", "0.6.0"))
        assertTrue(VersionCompare.isNewer("1.0", "0.9.9"))
        assertTrue(VersionCompare.isNewer("0.10.0", "0.9.9"))
    }

    @Test
    fun testVersionCompareWithTagPrefix() {
        assertTrue(VersionCompare.isNewer("android-v0.7.0", "0.6.0"))
        assertTrue(VersionCompare.isNewer("v1.2.3-beta", "1.2.2"))
        assertFalse(VersionCompare.isNewer("android-v0.6.0", "0.6.0"))
    }

    @Test
    fun testVersionCompareInvalidInputs() {
        assertFalse(VersionCompare.isNewer("", "0.6.0"))
        assertFalse(VersionCompare.isNewer("abc", "0.6.0"))
        assertFalse(VersionCompare.isNewer("0.7.0", ""))
    }

    @Test
    fun testNormalizeVersion() {
        assertEquals("0.6.0", UpdateUrls.normalizeVersion("android-v0.6.0"))
        assertEquals("0.6.0", UpdateUrls.normalizeVersion("v0.6.0"))
        assertEquals("0.6.0", UpdateUrls.normalizeVersion(" 0.6.0 "))
    }

    @Test
    fun testDownloadCandidatesOrder() {
        val mUrl = "https://github.com/ischenyu/wenmo-arena/releases/download/android-v0.6.0/app.apk"
        val mDirectFirst = UpdateUrls.downloadCandidates(mUrl, false)
        assertEquals(mUrl, mDirectFirst.first())
        assertEquals(1 + UpdateUrls.MIRROR_PREFIXES.size, mDirectFirst.size)
        val mMirrorFirst = UpdateUrls.downloadCandidates(mUrl, true)
        assertTrue(mMirrorFirst.first().endsWith(mUrl))
        assertTrue(mMirrorFirst.first().startsWith("https://"))
        assertEquals(mUrl, mMirrorFirst.last())
    }

    @Test
    fun testApiCandidatesStartWithGitHub() {
        val mList = UpdateUrls.apiCandidates()
        assertEquals(UpdateUrls.API_LATEST_URL, mList.first())
        assertTrue(mList.size > 1)
    }

    @Test
    fun testParseReleaseFromJson() {
        val mBody = """
            {
              "tag_name": "android-v0.7.0",
              "name": "Android v0.7.0",
              "body": "  - 新增 X\n- 修复 Y  ",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/ischenyu/wenmo-arena/releases/tag/android-v0.7.0",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://example.com/notes.txt", "size": 10},
                {"name": "wenmo-arena-android-0.7.0.apk", "browser_download_url": "https://example.com/app.apk", "size": 2048}
              ]
            }
        """.trimIndent()
        val mRelease = mJson.decodeFromString(GitHubReleaseDto.serializer(), mBody)
        val mInfo = UpdateUrls.parseRelease(mRelease)
        assertNotNull(mInfo)
        mInfo!!
        assertEquals("0.7.0", mInfo.versionName)
        assertEquals("Android v0.7.0", mInfo.title)
        assertEquals("https://example.com/app.apk", mInfo.apkUrl)
        assertEquals(2048L, mInfo.sizeBytes)
        assertTrue(mInfo.notes.startsWith("- 新增 X"))
        assertFalse(mInfo.notes.endsWith(" "))
    }

    @Test
    fun testParseReleaseRejectsDraftPrereleaseAndNoApk() {
        val mBase = GitHubReleaseDto(
            tagName = "android-v0.7.0",
            assets = listOf(GitHubAssetDto("app.apk", "https://example.com/app.apk", 100))
        )
        assertNull(UpdateUrls.parseRelease(mBase.copy(draft = true)))
        assertNull(UpdateUrls.parseRelease(mBase.copy(prerelease = true)))
        assertNull(UpdateUrls.parseRelease(mBase.copy(assets = emptyList())))
        assertNull(UpdateUrls.parseRelease(mBase.copy(assets = listOf(GitHubAssetDto("a.zip", "https://example.com/a.zip", 1)))))
    }

    @Test
    fun testApkFileNameSanitized() {
        assertEquals("wenmo-arena-android-0.6.0.apk", UpdateUrls.apkFileName("0.6.0"))
        assertEquals("wenmo-arena-android-0.7.0_rc_1.apk", UpdateUrls.apkFileName("0.7.0 rc/1"))
    }

    @Test
    fun testFormatSize() {
        assertEquals("未知大小", UpdateUrls.formatSize(0))
        assertEquals("2.0 MB", UpdateUrls.formatSize(2L * 1024 * 1024))
    }
}
