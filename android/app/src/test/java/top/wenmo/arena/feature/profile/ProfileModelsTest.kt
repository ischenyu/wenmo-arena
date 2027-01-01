package top.wenmo.arena.feature.profile

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.wenmo.arena.network.dto.PublicProfileDto

/** 主页成就/胜率推导与公开主页解码测试（对照 Web 端 usePublicProfile / useProfile） */
class ProfileModelsTest {

    @Test
    fun testWinRateRounding() {
        assertEquals(0, winRatePercent(0, 0))
        assertEquals(75, winRatePercent(4, 3))
        assertEquals(33, winRatePercent(3, 1))
        assertEquals(100, winRatePercent(2, 5))
    }

    @Test
    fun testAchievementsLockedForNewPlayer() {
        val mList = buildAchievements(0, 0)
        assertEquals(4, mList.size)
        assertTrue(mList.none { it.unlocked })
    }

    @Test
    fun testAchievementsUnlockRules() {
        val mOneGame = buildAchievements(1, 0).associateBy { it.key }
        assertTrue(mOneGame.getValue("first").unlocked)
        assertFalse(mOneGame.getValue("ten").unlocked)
        assertFalse(mOneGame.getValue("win").unlocked)
        assertFalse(mOneGame.getValue("rate").unlocked)

        val mTenGames = buildAchievements(10, 6).associateBy { it.key }
        assertTrue(mTenGames.getValue("ten").unlocked)
        assertTrue(mTenGames.getValue("win").unlocked)
        assertTrue(mTenGames.getValue("rate").unlocked)

        // 胜率 60% 但不足 5 局不解锁常胜将军
        val mFewGames = buildAchievements(4, 4).associateBy { it.key }
        assertFalse(mFewGames.getValue("rate").unlocked)
    }

    @Test
    fun testDateFormatting() {
        assertEquals("2026-12-07", formatJoinDate("2026-12-07T23:14:21.789695+08:00"))
        assertEquals("—", formatJoinDate(null))
        assertEquals("—", formatJoinDate(""))
        assertEquals("2026-12-07 23:14", formatHistoryTime("2026-12-07T23:14:21Z"))
    }

    @Test
    fun testPublicProfileDecode() {
        val mJson = Json { ignoreUnknownKeys = true; explicitNulls = false }
        val mData = """
            {"user":{"id":513,"username":"baba","nickname":"老叟戏顽童","avatar":"/uploads/avatars/x.png",
                     "background":"/uploads/backgrounds/y.jpg","totalScore":7424,"gamesPlayed":4,"wins":3,
                     "createdAt":"2026-12-07T23:14:21+08:00"},
             "history":[{"id":"m1","roomCode":"AB12CD","score":1540,"rank":1,"correctCount":7,
                         "questionCount":8,"players":4,"startedAt":"2026-12-06T06:00:00Z","endedAt":"2026-12-06T06:05:00Z"}]}
        """.trimIndent()
        val mProfile = mJson.decodeFromString(PublicProfileDto.serializer(), mData)
        assertEquals(513, mProfile.user?.id)
        assertEquals("老叟戏顽童", mProfile.user?.nickname)
        assertEquals("/uploads/avatars/x.png", mProfile.user?.avatar)
        assertEquals(1, mProfile.history.size)
        assertEquals(1540, mProfile.history.first().score)
        assertEquals(1, mProfile.history.first().rank)
    }
}
