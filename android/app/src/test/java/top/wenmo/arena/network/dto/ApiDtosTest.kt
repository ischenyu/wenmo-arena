package top.wenmo.arena.network.dto

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DTO 反序列化测试：样本取自线上 /api/config、/api/leaderboard、/api/works 真实响应 */
class ApiDtosTest {

    private val mJson = Json { ignoreUnknownKeys = true; explicitNulls = false }

    @Test
    fun testDecodeConfig() {
        val mText = """
            {"appName":"语文大比拼","buildId":"a9e4dd033f39226f","buildVersion":"521a814",
             "defaultRounds":8,"defaultSeconds":20,"deployment":"selfhosted","gitCommitShort":"521a814",
             "maxPlayers":6,"minPlayers":2,
             "music":{"game":"/audio/game.wav","lobby":"/audio/lobby.wav"},
             "oauthEnabled":true,"oauthProviderName":"天空岛通行证","realtimeEnabled":true,
             "releases":[{"hash":"h1","short":"521a814","date":"2026-12-26T07:31:12Z","subject":"feat: 登录页改造"}],
             "unknownField":123}
        """.trimIndent()
        val mConfig = mJson.decodeFromString(AppConfigDto.serializer(), mText)
        assertEquals("语文大比拼", mConfig.appName)
        assertEquals(6, mConfig.maxPlayers)
        assertEquals(2, mConfig.minPlayers)
        assertEquals(8, mConfig.defaultRounds)
        assertEquals(20, mConfig.defaultSeconds)
        assertEquals("/audio/game.wav", mConfig.music?.game)
        assertEquals("天空岛通行证", mConfig.oauthProviderName)
        assertTrue(mConfig.oauthEnabled == true)
        assertEquals(1, mConfig.releases.size)
        assertEquals("feat: 登录页改造", mConfig.releases[0].subject)
    }

    @Test
    fun testDecodeLeaderboard() {
        val mText = """
            {"items":[{"rank":1,"userId":1986,"nickname":"ᠲᠡᠭᠦᠰ ᠰᠠᠶᠢᠬᠠᠨ","username":"zhang123456789",
             "avatar":"/uploads/avatars/1986_x.jpg","ipLocation":"内蒙古","totalScore":187591,
             "gamesPlayed":18,"wins":12,"winRate":66,"correctCount":243,"wrongCount":84,
             "accuracy":74,"netScore":159,"rankingScore":125061}]}
        """.trimIndent()
        val mBoard = mJson.decodeFromString(LeaderboardDto.serializer(), mText)
        assertEquals(1, mBoard.items.size)
        val mEntry = mBoard.items[0]
        assertEquals(1, mEntry.rank)
        assertEquals("内蒙古", mEntry.ipLocation)
        assertEquals(187591, mEntry.totalScore)
        assertEquals(12, mEntry.wins)
        assertEquals(66, mEntry.winRate)
    }

    @Test
    fun testDecodeWorks() {
        val mText = """
            {"items":[{"id":315,"title":"七年级上册 第1单元 生物和细胞","subject":"biology",
             "book":"七年级上册","unit":"七年级上册 第1单元 生物和细胞","levelRank":1,"levelName":"初中",
             "description":"生物 · 生物体的结构层次","source":"cn-math-taxonomy","status":"published",
             "difficulty":2,"questionCount":40,"importedAt":"2026-12-13T07:53:36Z","updatedAt":"2026-12-19"}],
             "total":585,"page":1,"pageSize":2}
        """.trimIndent()
        val mPage = mJson.decodeFromString(WorkPageDto.serializer(), mText)
        assertEquals(585, mPage.total)
        val mWork = mPage.items[0]
        assertEquals(315, mWork.id)
        assertEquals("biology", mWork.subject)
        assertEquals("初中", mWork.levelName)
        assertEquals(40, mWork.questionCount)
    }

    @Test
    fun testMissingFieldsStayNull() {
        val mText = """{"items":[]}"""
        val mPage = mJson.decodeFromString(WorkPageDto.serializer(), mText)
        assertTrue(mPage.items.isEmpty())
        assertNull(mPage.total)
        assertNull(mPage.page)
        assertFalse(mPage.page != null && mPage.page < 0)
    }

    @Test
    fun testEncodeLoginRequest() {
        val mReq = LoginReq(username = "paimon", password = "secret")
        val mEncoded = mJson.encodeToString(LoginReq.serializer(), mReq)
        assertTrue(mEncoded.contains("\"username\":\"paimon\""))
        assertTrue(mEncoded.contains("\"password\":\"secret\""))
    }
}
